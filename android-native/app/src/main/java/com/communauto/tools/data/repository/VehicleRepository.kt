package com.communauto.tools.data.repository

import com.communauto.tools.data.api.CommunautoApi
import com.communauto.tools.data.model.Vehicle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/** Available vehicles, shared by the list, the radar and auto-booking. */
class VehicleRepository(
    private val api: CommunautoApi,
    private val branchId: () -> Int,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private var fetchedAt = 0L
    private var fetchedBranch = 0

    private val _vehicles = MutableStateFlow<List<Vehicle>>(emptyList())
    val vehicles = _vehicles.asStateFlow()

    private var flexZones: String? = null

    /** Fetches the vehicles, joining a request made moments ago by another screen. */
    suspend fun refresh(): List<Vehicle> = mutex.withLock {
        val branch = branchId()
        if (branch == fetchedBranch && now() - fetchedAt < REUSE_MS) return _vehicles.value

        val response = api.getAvailableVehicles(branch).d
        if (response?.success != true) {
            throw IOException(response?.errorMessage ?: "Réponse invalide de Communauto")
        }
        response.vehicles.orEmpty().also {
            _vehicles.value = it
            fetchedBranch = branch
            fetchedAt = now()
        }
    }

    /** Flex zones as GeoJSON. About 1 MB and rarely changing, so fetched once. */
    suspend fun flexZones(): String =
        flexZones ?: api.getFlexZones().string().also { flexZones = it }

    private companion object {
        const val REUSE_MS = 3_000L
    }
}
