package com.communauto.tools.autobook;

import org.json.JSONObject;

/** The part of GetAvailableVehicles that auto-booking needs. */
record Vehicle(int id, int number, String name, double latitude, double longitude, boolean electric) {

    static Vehicle fromJson(JSONObject json) {
        return new Vehicle(
            json.optInt("CarId"),
            json.optInt("CarNo"),
            (json.optString("CarBrand") + " " + json.optString("CarModel")).trim(),
            json.optDouble("Latitude"),
            json.optDouble("Longitude"),
            json.optBoolean("IsElectric")
        );
    }

    /** Distance in meters (haversine). */
    double distanceTo(double lat, double lng) {
        double dLat = Math.toRadians(lat - latitude);
        double dLng = Math.toRadians(lng - longitude);
        double h =
            Math.pow(Math.sin(dLat / 2), 2) +
            Math.cos(Math.toRadians(latitude)) * Math.cos(Math.toRadians(lat)) * Math.pow(Math.sin(dLng / 2), 2);
        return 6_371_000 * 2 * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h));
    }
}
