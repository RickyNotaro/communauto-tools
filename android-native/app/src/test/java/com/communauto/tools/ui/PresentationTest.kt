package com.communauto.tools.ui

import com.communauto.tools.car
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.data.model.SortMode
import com.communauto.tools.data.model.VehiclesResponse
import com.communauto.tools.data.model.WcfResponse
import com.communauto.tools.data.model.promotionLabel
import com.communauto.tools.ui.map.circleGeoJson
import com.communauto.tools.ui.map.vehiclesGeoJson
import com.communauto.tools.util.GeoPoint
import com.communauto.tools.util.MONTREAL
import com.communauto.tools.util.distanceTo
import com.communauto.tools.util.formatDistance
import com.communauto.tools.util.withDistanceFrom
import com.communauto.tools.viewmodel.filterAndSort
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentationTest {
    private val cars = listOf(car(3, 300.0), car(1, 100.0, electric = true), car(2, 200.0))
        .withDistanceFrom(MONTREAL)

    private fun ids(query: String = "", fuel: FuelFilter = FuelFilter.ALL, sort: SortMode = SortMode.DISTANCE) =
        filterAndSort(cars, query, fuel, sort).map { it.vehicle.carId }

    @Test fun `filters and sorts`() {
        assertEquals(listOf(1, 2, 3), ids())
        assertEquals(listOf(1), ids(fuel = FuelFilter.ELECTRIC))
        assertEquals(listOf(2, 3), ids(query = "  KIA rio "))
        assertEquals(listOf(2), ids(query = "1002"))
        assertEquals(listOf(3), ids(query = "fwb3"))
        assertEquals(1, ids(sort = SortMode.BATTERY).first())
    }

    /** Taken from the live service on 2026-12-25. */
    @Test fun `reads a real vehicle`() {
        val json = """{"d":{"Success":true,"Vehicles":[{"CarId":15157,"CarVin":"X","CarPlate":"FWB8733",
            "CarModel":"K4","CarNo":12234,"Latitude":46.79565,"Longitude":-71.25057,"EnergyLevel":null,
            "LastUseDate":"2026-12-24T23:04:20","LastUse":1,"isPromo":true,"BoardComputerType":3,
            "BookingStatus":1,"CarBrand":"Kia","CarColor":"gris","CarSeatNb":5,"CarAccessories":[4,16],
            "IsElectric":false,"VehiclePromotions":[{"VehiclePromotionType":1,"EndDate":null,"PriorityOrder":1}],
            "CityID":90,"IsVehicleReturnFlex":false,"CarStationId":null}]}}"""
        val type = object : TypeToken<WcfResponse<VehiclesResponse>>() {}
        val car = Gson().fromJson(json, type).d!!.vehicles!!.single()
        assertTrue(car.isAvailable)
        assertEquals("Kia K4", car.name)
        assertEquals("Promo relocalisation", car.promotionLabel())
    }

    @Test fun `formats distances`() {
        assertEquals("999 m", formatDistance(999.9))
        assertEquals("1,5 km", formatDistance(1500.0))
    }

    @Test fun `radius is a closed ring at the right distance`() {
        val ring = JsonParser.parseString(circleGeoJson(MONTREAL, 1000f)).asJsonObject["features"]
            .asJsonArray[0].asJsonObject["geometry"].asJsonObject["coordinates"].asJsonArray[0].asJsonArray
        assertEquals(ring.first(), ring.last())
        ring.forEach {
            val point = GeoPoint(it.asJsonArray[1].asDouble, it.asJsonArray[0].asDouble)
            assertEquals(1000.0, MONTREAL.distanceTo(point), 0.5)
        }
    }

    @Test fun `map points say which cars are in the radius`() {
        val features = JsonParser.parseString(vehiclesGeoJson(cars, 250f)).asJsonObject["features"].asJsonArray
        assertEquals(
            listOf(false, true, true),
            features.map { it.asJsonObject["properties"].asJsonObject["inRadius"].asBoolean },
        )
    }
}
