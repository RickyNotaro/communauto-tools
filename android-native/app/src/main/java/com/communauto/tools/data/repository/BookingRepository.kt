package com.communauto.tools.data.repository

import com.communauto.tools.data.api.CommunautoApi
import com.communauto.tools.data.auth.SessionManager
import com.communauto.tools.data.model.Booking
import com.communauto.tools.data.model.BookingResult
import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.data.model.bookingRefusal
import com.communauto.tools.data.model.cancelRefusal
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException

class BookingRepository(
    private val api: CommunautoApi,
    private val session: SessionManager,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _current = MutableStateFlow<Booking?>(null)
    val current = _current.asStateFlow()

    /** Not cancellable: once sent, the booking exists whether or not we wait for it. */
    suspend fun book(vehicle: Vehicle): BookingResult = withContext(NonCancellable) {
        val response = session.authorized {
            api.createBooking(it.id, vehicle.carId, it.branchId).d
        } ?: throw IOException("Réponse invalide de Communauto")

        if (response.success) {
            val booking = Booking(vehicle.carId, vehicle, bookedAt = now())
            _current.value = booking
            BookingResult.Booked(booking)
        } else {
            bookingRefusal(response.errorType, response.errorMessage)
        }
    }

    /** Returns null once cancelled, or why it was refused. */
    suspend fun cancel(): String? = withContext(NonCancellable) {
        val response = session.authorized { api.cancelBooking(it.id, it.branchId).d }
            ?: throw IOException("Réponse invalide de Communauto")
        if (response.success) {
            _current.value = null
            null
        } else {
            cancelRefusal(response.errorType, response.errorMessage)
        }
    }

    /** Asks Communauto what is booked, including from their own app. */
    suspend fun refresh() {
        val (response, branchId) = session.authorized {
            api.getCurrentBooking(it.id, it.branchId).d to it.branchId
        }
        if (response?.get("Success")?.takeIf { it.isJsonPrimitive }?.asBoolean != true) {
            return // Unknown is not "nothing booked": keep what we know.
        }
        val carId = findCarId(response.get("Booking"))
        val known = _current.value
        _current.value = when {
            response.get("Booking")?.isJsonObject != true -> null
            carId == null -> known
            carId == known?.carId -> known
            else -> Booking(carId, runCatching { api.getVehicle(carId, branchId).d?.vehicle }.getOrNull())
        }
    }

    fun forget() {
        _current.value = null
    }

    /**
     * The service does not document the fields of `Booking`, and its own spelling
     * varies ("CarId" in vehicles, "CarID" in parameters), so look for either.
     */
    private fun findCarId(element: JsonElement?): Int? {
        val json = element as? JsonObject ?: return null
        json.entrySet().firstOrNull { (key, value) ->
            key.equals("CarId", ignoreCase = true) && value.isJsonPrimitive
        }?.let { return runCatching { it.value.asInt }.getOrNull() }
        return json.entrySet().firstNotNullOfOrNull { (_, value) -> findCarId(value) }
    }
}
