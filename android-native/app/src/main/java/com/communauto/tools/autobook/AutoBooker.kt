package com.communauto.tools.autobook

import com.communauto.tools.data.auth.LoginRequiredException
import com.communauto.tools.data.model.BookingResult
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.Refusal
import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.util.GeoPoint
import com.communauto.tools.util.userMessage
import com.communauto.tools.util.withDistanceFrom
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

data class AutoBookTarget(
    val center: GeoPoint,
    val radiusMeters: Float,
    val fuel: FuelFilter,
    val intervalSeconds: Int,
) {
    fun matches(car: VehicleWithDistance): Boolean =
        car.distanceMeters <= radiusMeters && fuel.matches(car.vehicle) && car.vehicle.isAvailable
}

sealed interface AutoBookState {
    data object Idle : AutoBookState
    data class Searching(val target: AutoBookTarget, val note: String? = null) : AutoBookState
    data class Booked(val car: VehicleWithDistance) : AutoBookState
    data class Failed(val message: String) : AutoBookState
}

/** Books the closest matching car as soon as there is one. */
class AutoBooker(
    private val fetchVehicles: suspend () -> List<Vehicle>,
    private val book: suspend (Vehicle) -> BookingResult,
) {
    private val _state = MutableStateFlow<AutoBookState>(AutoBookState.Idle)
    val state = _state.asStateFlow()

    /** Suspends until a car is booked, booking becomes impossible, or it is cancelled. */
    suspend fun run(target: AutoBookTarget) {
        // Cars Communauto refused to give us: asking again would get the same answer.
        val refused = mutableSetOf<Int>()
        _state.value = AutoBookState.Searching(target)
        while (true) {
            val note = try {
                if (attempt(target, refused)) return
                null
            } catch (e: LoginRequiredException) {
                _state.value = AutoBookState.Failed(e.userMessage())
                return
            } catch (e: IOException) {
                e.userMessage()
            } catch (e: HttpException) {
                e.userMessage()
            }
            if (note != null) _state.value = AutoBookState.Searching(target, note)
            delay(target.intervalSeconds * 1000L)
        }
    }

    fun stop() {
        // Never hides an outcome the user has not seen.
        if (_state.value is AutoBookState.Searching) _state.value = AutoBookState.Idle
    }

    fun giveUp(message: String) {
        if (_state.value is AutoBookState.Searching) _state.value = AutoBookState.Failed(message)
    }

    fun dismiss() {
        if (_state.value !is AutoBookState.Searching) _state.value = AutoBookState.Idle
    }

    /** Returns true when the search is over. */
    private suspend fun attempt(target: AutoBookTarget, refused: MutableSet<Int>): Boolean {
        val candidates = fetchVehicles()
            .withDistanceFrom(target.center)
            .filter { target.matches(it) && it.vehicle.carId !in refused }
            .sortedBy { it.distanceMeters }
        _state.value = AutoBookState.Searching(target)

        for (car in candidates) {
            currentCoroutineContext().ensureActive()
            // The outcome is recorded even if the user hits stop while we wait for it.
            val over = withContext(NonCancellable) {
                when (val result = book(car.vehicle)) {
                    is BookingResult.Booked -> {
                        _state.value = AutoBookState.Booked(car)
                        true
                    }
                    is BookingResult.Refused -> when (result.reason) {
                        Refusal.THIS_VEHICLE -> {
                            refused += car.vehicle.carId
                            _state.value = AutoBookState.Searching(
                                target, "#${car.vehicle.carNo} : ${result.message}",
                            )
                            false
                        }
                        Refusal.TEMPORARY -> throw IOException(result.message)
                        Refusal.ACCOUNT -> {
                            _state.value = AutoBookState.Failed(result.message)
                            true
                        }
                    }
                }
            }
            if (over) return true
        }
        return false
    }
}
