package com.communauto.tools

import com.communauto.tools.data.model.Vehicle
import com.communauto.tools.util.MONTREAL
import com.communauto.tools.util.offset

/** A car [meters] north of downtown Montreal. */
fun car(id: Int, meters: Double = 100.0, electric: Boolean = false, status: Int = 1): Vehicle {
    val position = MONTREAL.offset(meters, bearing = 0.0)
    return Vehicle(
        carId = id, carPlate = "FWB$id", carModel = if (electric) "Niro EV" else "Rio", carNo = 1000 + id,
        carBrand = "Kia", carColor = "argent", carSeatNb = 5,
        latitude = position.latitude, longitude = position.longitude,
        energyLevel = if (electric) 80 else null, isElectric = electric, lastUse = 1,
        isPromo = false, bookingStatus = status, vehiclePromotions = null,
    )
}
