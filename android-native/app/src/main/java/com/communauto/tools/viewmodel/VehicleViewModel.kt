package com.communauto.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.communauto.tools.CommunautoApp
import com.communauto.tools.data.Settings
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.SortMode
import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.util.userMessage
import com.communauto.tools.util.withDistanceFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

class VehicleViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CommunautoApp

    val location = app.location.location

    val settings = app.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    /** The car shown in the detail sheet, whichever screen it was picked from. */
    private val _selected = MutableStateFlow<VehicleWithDistance?>(null)
    val selected = _selected.asStateFlow()

    val vehicles = combine(app.vehicles.vehicles, location, _query, settings) { all, here, query, s ->
        filterAndSort(all.withDistanceFrom(here.point), query, s.fuel, s.sort)
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setQuery(query: String) { _query.value = query }
    fun select(vehicle: VehicleWithDistance?) { _selected.value = vehicle }
    fun setSort(sort: SortMode) = updateSettings { it.copy(sort = sort) }
    fun setFuel(fuel: FuelFilter) = updateSettings { it.copy(fuel = fuel) }

    fun refresh() {
        viewModelScope.launch {
            _loading.value = true
            try {
                app.vehicles.refresh()
                _error.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = e.userMessage()
            } finally {
                _loading.value = false
            }
        }
    }

    fun refreshLocation() {
        viewModelScope.launch { app.location.refresh() }
    }

    private fun updateSettings(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }
}

fun filterAndSort(
    vehicles: List<VehicleWithDistance>,
    query: String,
    fuel: FuelFilter,
    sort: SortMode,
): List<VehicleWithDistance> {
    val words = query.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
    return vehicles
        .filter { (v, _) ->
            val text = "${v.carNo} ${v.name} ${v.carColor} ${v.carPlate}".lowercase(Locale.ROOT)
            fuel.matches(v) && words.all { it in text }
        }
        .sortedWith(
            when (sort) {
                SortMode.DISTANCE -> compareBy { it.distanceMeters }
                SortMode.NUMBER -> compareBy { it.vehicle.carNo }
                SortMode.BATTERY -> compareByDescending<VehicleWithDistance> {
                    it.vehicle.energyLevel ?: -1
                }.thenBy { it.distanceMeters }
                SortMode.BRAND -> compareBy({ it.vehicle.name }, { it.distanceMeters })
            }
        )
}
