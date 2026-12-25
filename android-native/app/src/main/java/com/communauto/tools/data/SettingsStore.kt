package com.communauto.tools.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.SortMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.settings by preferencesDataStore("settings")

data class Settings(
    val radiusMeters: Float = 1000f,
    val fuel: FuelFilter = FuelFilter.ALL,
    val sort: SortMode = SortMode.DISTANCE,
    val refreshSeconds: Int = 0,
    val showZones: Boolean = true,
)

/** Remembers the search preferences between launches. */
class SettingsStore(private val context: Context) {

    val settings: Flow<Settings> = context.settings.data.map { it.toSettings() }.distinctUntilChanged()

    suspend fun update(change: (Settings) -> Settings) {
        context.settings.edit { prefs ->
            val new = change(prefs.toSettings())
            prefs[RADIUS] = new.radiusMeters
            prefs[FUEL] = new.fuel.name
            prefs[SORT] = new.sort.name
            prefs[REFRESH] = new.refreshSeconds
            prefs[ZONES] = new.showZones
        }
    }

    private fun Preferences.toSettings(): Settings {
        val default = Settings()
        return Settings(
            radiusMeters = this[RADIUS] ?: default.radiusMeters,
            fuel = FuelFilter.entries.find { it.name == this[FUEL] } ?: default.fuel,
            sort = SortMode.entries.find { it.name == this[SORT] } ?: default.sort,
            refreshSeconds = this[REFRESH] ?: default.refreshSeconds,
            showZones = this[ZONES] ?: default.showZones,
        )
    }

    private companion object {
        val RADIUS = floatPreferencesKey("radius")
        val FUEL = stringPreferencesKey("fuel")
        val SORT = stringPreferencesKey("sort")
        val REFRESH = intPreferencesKey("refresh")
        val ZONES = booleanPreferencesKey("zones")
    }
}
