package com.communauto.tools.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.communauto.tools.util.GeoPoint
import com.communauto.tools.util.MONTREAL
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

data class UserLocation(val point: GeoPoint, val isReal: Boolean)

/** Where the user is, or downtown Montreal until we know. */
class LocationRepository(private val context: Context) {

    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }

    private val _location = MutableStateFlow(UserLocation(MONTREAL, isReal = false))
    val location = _location.asStateFlow()

    /** An approximate position is enough to be useful. */
    val hasPermission: Boolean
        get() = PERMISSIONS.any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    /** Uses the last known position right away, then a fresh one. */
    @SuppressLint("MissingPermission")
    suspend fun refresh() {
        if (!hasPermission) return
        if (!_location.value.isReal) {
            client.lastLocation.awaitOrNull()?.let { publish(it.latitude, it.longitude) }
        }
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_HIGH_ACCURACY)
            .setMaxUpdateAgeMillis(30_000)
            .setDurationMillis(15_000)
            .build()
        client.getCurrentLocation(request, null).awaitOrNull()
            ?.let { publish(it.latitude, it.longitude) }
    }

    private fun publish(latitude: Double, longitude: Double) {
        _location.value = UserLocation(GeoPoint(latitude, longitude), isReal = true)
    }

    private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { done ->
        addOnCompleteListener { done.resume(if (it.isSuccessful) it.result else null) }
    }

    companion object {
        val PERMISSIONS = listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
    }
}
