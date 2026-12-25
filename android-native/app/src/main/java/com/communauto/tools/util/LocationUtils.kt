package com.communauto.tools.util

import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.data.model.VehicleWithDistance
import java.util.Locale
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Downtown Montreal, used until the user's position is known. */
val MONTREAL = GeoPoint(45.5017, -73.5673)

private const val EARTH_RADIUS_M = 6_371_000.0

/** Haversine distance in meters. */
fun GeoPoint.distanceTo(other: GeoPoint): Double {
    val dLat = Math.toRadians(other.latitude - latitude)
    val dLng = Math.toRadians(other.longitude - longitude)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(latitude)) * cos(Math.toRadians(other.latitude)) *
        sin(dLng / 2) * sin(dLng / 2)
    return EARTH_RADIUS_M * 2 * atan2(sqrt(a), sqrt(1 - a))
}

/** The point [meters] away in the direction [bearing] (degrees clockwise from north). */
fun GeoPoint.offset(meters: Double, bearing: Double): GeoPoint {
    val d = meters / EARTH_RADIUS_M
    val b = Math.toRadians(bearing)
    val lat = Math.toRadians(latitude)
    val newLat = asin(sin(lat) * cos(d) + cos(lat) * sin(d) * cos(b))
    val dLng = atan2(sin(b) * sin(d) * cos(lat), cos(d) - sin(lat) * sin(newLat))
    return GeoPoint(Math.toDegrees(newLat), longitude + Math.toDegrees(dLng))
}

val Vehicle.position: GeoPoint get() = GeoPoint(latitude, longitude)

fun List<Vehicle>.withDistanceFrom(origin: GeoPoint): List<VehicleWithDistance> =
    map { VehicleWithDistance(it, origin.distanceTo(it.position)) }

fun formatDistance(meters: Double): String =
    if (meters < 1000) "${meters.toInt()} m"
    else String.format(Locale.CANADA_FRENCH, "%.1f km", meters / 1000)
