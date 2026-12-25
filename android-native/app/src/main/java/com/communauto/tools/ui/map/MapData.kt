package com.communauto.tools.ui.map

import com.communauto.tools.data.model.VehicleWithDistance
import com.communauto.tools.util.GeoPoint
import com.communauto.tools.util.offset
import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** GeoJSON for the map layers. Coordinates are longitude first. */

const val PROP_CAR_ID = "carId"
const val PROP_ELECTRIC = "electric"
const val PROP_IN_RADIUS = "inRadius"

fun vehiclesGeoJson(vehicles: List<VehicleWithDistance>, radiusMeters: Float): String =
    featureCollection(
        vehicles.map { (vehicle, distance) ->
            feature(
                type = "Point",
                coordinates = position(GeoPoint(vehicle.latitude, vehicle.longitude)),
                properties = JsonObject().apply {
                    addProperty(PROP_CAR_ID, vehicle.carId)
                    addProperty(PROP_ELECTRIC, vehicle.isElectric)
                    addProperty(PROP_IN_RADIUS, distance <= radiusMeters)
                },
            )
        }
    )

fun pointGeoJson(point: GeoPoint): String =
    featureCollection(listOf(feature("Point", position(point))))

/** A circle of a real-world size, which the map can only draw as a polygon. */
fun circleGeoJson(center: GeoPoint, radiusMeters: Float): String {
    val ring = JsonArray()
    for (i in 0..CIRCLE_STEPS) {
        // `%` closes the ring on exactly the first point.
        ring.add(position(center.offset(radiusMeters.toDouble(), (i % CIRCLE_STEPS) * 360.0 / CIRCLE_STEPS)))
    }
    return featureCollection(listOf(feature("Polygon", JsonArray().apply { add(ring) })))
}

private const val CIRCLE_STEPS = 72

private fun position(point: GeoPoint) = JsonArray().apply {
    add(point.longitude)
    add(point.latitude)
}

private fun feature(
    type: String,
    coordinates: JsonArray,
    properties: JsonObject = JsonObject(),
) = JsonObject().apply {
    addProperty("type", "Feature")
    add("properties", properties)
    add("geometry", JsonObject().apply {
        addProperty("type", type)
        add("coordinates", coordinates)
    })
}

private fun featureCollection(features: List<JsonObject>): String = JsonObject().apply {
    addProperty("type", "FeatureCollection")
    add("features", JsonArray().apply { features.forEach(::add) })
}.toString()
