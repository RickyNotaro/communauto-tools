package com.communauto.tools.data.model

import com.google.gson.annotations.SerializedName

/** Wrapper for all WCF responses (everything is nested under `.d`). */
data class WcfResponse<T>(val d: T?)

data class VehiclesResponse(
    @SerializedName("Success") val success: Boolean,
    @SerializedName("Vehicles") val vehicles: List<Vehicle>?,
    @SerializedName("ErrorMessage") val errorMessage: String?,
)

data class VehicleResponse(
    @SerializedName("Success") val success: Boolean,
    @SerializedName("Vehicle") val vehicle: Vehicle?,
)

data class BookingResponse(
    @SerializedName("Success") val success: Boolean,
    @SerializedName("ErrorMessage") val errorMessage: String?,
    @SerializedName("ErrorType") val errorType: Int?,
)

data class Vehicle(
    @SerializedName("CarId") val carId: Int,
    @SerializedName("CarPlate") val carPlate: String?,
    @SerializedName("CarModel") val carModel: String?,
    @SerializedName("CarNo") val carNo: Int,
    @SerializedName("CarBrand") val carBrand: String?,
    @SerializedName("CarColor") val carColor: String?,
    @SerializedName("CarSeatNb") val carSeatNb: Int,
    @SerializedName("Latitude") val latitude: Double,
    @SerializedName("Longitude") val longitude: Double,
    /** Battery level in %, only sent for electric cars. */
    @SerializedName("EnergyLevel") val energyLevel: Int?,
    @SerializedName("IsElectric") val isElectric: Boolean,
    /** Hours since the car was last used. */
    @SerializedName("LastUse") val lastUse: Int?,
    @SerializedName("isPromo") val isPromo: Boolean,
    @SerializedName("BookingStatus") val bookingStatus: Int,
    @SerializedName("VehiclePromotions") val vehiclePromotions: List<VehiclePromotion>?,
) {
    val name: String get() = listOfNotNull(carBrand, carModel).joinToString(" ")

    /** `BookingStatusEnum.Available`; 0 is "Booked" in that enum. */
    val isAvailable: Boolean get() = bookingStatus == 1
}

data class VehiclePromotion(
    @SerializedName("VehiclePromotionType") val type: Int,
)

/** Reason a car is discounted (`EVehiclePromotionType`), or null if it is not. */
fun Vehicle.promotionLabel(): String? = when (vehiclePromotions?.firstOrNull()?.type) {
    1 -> "Promo relocalisation"
    2 -> "Promo déneigement"
    else -> if (isPromo) "Promo" else null
}

fun Vehicle.idleLabel(): String? = when (val hours = lastUse) {
    null -> null
    0 -> "Libre depuis moins d'une heure"
    in 1..47 -> "Libre depuis environ $hours h"
    else -> "Libre depuis ${hours / 24} jours"
}

/** Vehicle enriched with distance from user. */
data class VehicleWithDistance(
    val vehicle: Vehicle,
    val distanceMeters: Double,
)

enum class FuelFilter(val label: String) {
    ALL("Tous"),
    ELECTRIC("Électrique"),
    GAS("Essence");

    fun matches(vehicle: Vehicle): Boolean = when (this) {
        ALL -> true
        ELECTRIC -> vehicle.isElectric
        GAS -> !vehicle.isElectric
    }
}

enum class SortMode(val label: String) {
    DISTANCE("Distance"),
    NUMBER("Numéro"),
    BATTERY("Batterie"),
    BRAND("Marque"),
}
