package com.communauto.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.communauto.tools.CommunautoApp
import com.communauto.tools.autobook.AutoBookService
import com.communauto.tools.autobook.AutoBookTarget
import com.communauto.tools.data.Settings
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.util.userMessage
import com.communauto.tools.util.withDistanceFrom
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

class RadarViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as CommunautoApp

    val location = app.location.location
    val autoBook = app.autoBooker.state

    val settings = app.settings.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, Settings())

    /** Follows the slider; written to the settings only once it is released. */
    private val _radius = MutableStateFlow(Settings().radiusMeters)
    val radius = _radius.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    /** Seconds until the next automatic refresh, or null when it is off. */
    private val _countdown = MutableStateFlow<Int?>(null)
    val countdown = _countdown.asStateFlow()

    private val _zones = MutableStateFlow<String?>(null)
    val zones = _zones.asStateFlow()

    val vehicles = combine(app.vehicles.vehicles, location, settings) { all, here, s ->
        all.withDistanceFrom(here.point)
            .filter { s.fuel.matches(it.vehicle) }
            .sortedBy { it.distanceMeters }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vehiclesInRadius = combine(vehicles, _radius) { cars, r ->
        cars.filter { it.distanceMeters <= r }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch { _radius.value = app.settings.settings.first().radiusMeters }
    }

    fun setRadius(meters: Float) { _radius.value = meters }
    fun saveRadius() = updateSettings { it.copy(radiusMeters = _radius.value) }
    fun setFuel(fuel: FuelFilter) = updateSettings { it.copy(fuel = fuel) }
    fun setRefreshSeconds(seconds: Int) = updateSettings { it.copy(refreshSeconds = seconds) }
    fun setShowZones(show: Boolean) = updateSettings { it.copy(showZones = show) }

    fun refresh() {
        viewModelScope.launch { load() }
    }

    fun refreshLocation() {
        viewModelScope.launch { app.location.refresh() }
    }

    fun loadZones() {
        if (_zones.value != null) return
        viewModelScope.launch {
            // Decorative: the map is fully usable without them.
            _zones.value = runCatching { app.vehicles.flexZones() }.getOrNull()
        }
    }

    /** Runs while the radar is on screen. One request at a time, then the countdown. */
    suspend fun autoRefresh() {
        app.settings.settings.map { it.refreshSeconds }.distinctUntilChanged()
            .collectLatest { seconds ->
                _countdown.value = null
                load()
                while (seconds > 0) {
                    for (left in seconds downTo 1) {
                        _countdown.value = left
                        delay(1000)
                    }
                    load()
                }
            }
    }

    private suspend fun load() {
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

    fun startAutoBook() {
        AutoBookService.start(
            app,
            AutoBookTarget(
                center = location.value.point,
                radiusMeters = _radius.value,
                fuel = settings.value.fuel,
                intervalSeconds = settings.value.refreshSeconds.takeIf { it > 0 } ?: 15,
            ),
        )
    }

    fun stopAutoBook() = AutoBookService.stop(app)

    fun dismissAutoBookResult() = app.autoBooker.dismiss()

    private fun updateSettings(change: (Settings) -> Settings) {
        viewModelScope.launch { app.settings.update(change) }
    }
}
