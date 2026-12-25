package com.communauto.tools.data.api

import com.communauto.tools.data.model.BookingResponse
import com.communauto.tools.data.model.VehicleResponse
import com.communauto.tools.data.model.VehiclesResponse
import com.communauto.tools.data.model.WcfResponse
import com.google.gson.JsonObject
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

/** `LanguageID` as defined by the service itself: 1 = French, 2 = English. */
private const val FRENCH = 1

interface CommunautoApi {

    // --- Public ---

    @GET("$LSI/GetAvailableVehicles")
    suspend fun getAvailableVehicles(
        @Query("BranchID") branchId: Int,
        @Query("LanguageID") languageId: Int = FRENCH,
    ): WcfResponse<VehiclesResponse>

    @GET("$LSI/GetVehicle")
    suspend fun getVehicle(
        @Query("CarID") carId: Int,
        @Query("BranchID") branchId: Int,
        @Query("LanguageID") languageId: Int = FRENCH,
    ): WcfResponse<VehicleResponse>

    /** Flex zones, as GeoJSON. */
    @GET("WCF/Reservauto/Zone/ZonesService.svc/GetLSIZones")
    suspend fun getFlexZones(): ResponseBody

    // --- Need a session (401 without one) ---

    @GET("$LSI/CreateBooking")
    suspend fun createBooking(
        @Query("CustomerID") customerId: Int,
        @Query("CarID") carId: Int,
        @Query("BranchID") branchId: Int,
    ): WcfResponse<BookingResponse>

    @GET("$LSI/CancelBooking")
    suspend fun cancelBooking(
        @Query("CustomerID") customerId: Int,
        @Query("BranchID") branchId: Int,
    ): WcfResponse<BookingResponse>

    @GET("$LSI/GetCurrentBooking")
    suspend fun getCurrentBooking(
        @Query("CustomerID") customerId: Int,
        @Query("BranchID") branchId: Int,
    ): WcfResponse<JsonObject>

    private companion object {
        const val LSI = "WCF/LSI/LSIBookingServiceV3.svc"
    }
}
