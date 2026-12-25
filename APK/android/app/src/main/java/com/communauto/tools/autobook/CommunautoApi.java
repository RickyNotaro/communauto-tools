package com.communauto.tools.autobook;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The WCF calls behind auto-booking. Used off the main thread, without the WebView. */
class CommunautoApi {

    /** The session is missing or no longer accepted. The request was not processed. */
    static class SessionExpiredException extends IOException {}

    record BookingResult(boolean success, int errorType, String message) {}

    private static final String SERVICE = "WCF/LSI/LSIBookingServiceV3.svc/";

    // OkHttp rather than HttpURLConnection: Capacitor installs a global CookieHandler that would
    // add a second Cookie header to the one set here.
    private final OkHttpClient client = new OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).retryOnConnectionFailure(false).build();
    private final HttpUrl base;
    private final Supplier<String> cookies;

    CommunautoApi(String base, Supplier<String> cookies) {
        this.base = HttpUrl.get(base);
        this.cookies = cookies;
    }

    List<Vehicle> availableVehicles() throws IOException {
        JSONObject data = get("GetAvailableVehicles", "BranchID", 1, "LanguageID", 2);
        JSONArray list = data.optJSONArray("Vehicles");
        if (list == null) throw new IOException("Réponse inattendue de Communauto");
        List<Vehicle> vehicles = new ArrayList<>(list.length());
        for (int i = 0; i < list.length(); i++) vehicles.add(Vehicle.fromJson(list.optJSONObject(i)));
        return vehicles;
    }

    BookingResult createBooking(int uid, int carId) throws IOException {
        JSONObject data = get("CreateBooking", "CustomerID", uid, "CarID", carId);
        String message = data.isNull("ErrorMessage") ? "" : data.optString("ErrorMessage");
        return new BookingResult(data.optBoolean("Success"), data.optInt("ErrorType"), message);
    }

    /** ID of the vehicle currently booked, or 0. */
    int bookedCarId(int uid) throws IOException {
        JSONObject data = get("GetCurrentBooking", "CustomerID", uid);
        if (!data.optBoolean("Success")) return 0;
        return data.optInt("CarID", data.optInt("CarId"));
    }

    private JSONObject get(String method, Object... params) throws IOException {
        HttpUrl.Builder url = base.newBuilder().addPathSegments(SERVICE + method);
        for (int i = 0; i < params.length; i += 2) url.addQueryParameter((String) params[i], params[i + 1].toString());
        Request.Builder request = new Request.Builder().url(url.build()).header("Accept", "application/json");
        String cookie = cookies.get();
        if (cookie != null) request.header("Cookie", cookie);

        try (Response response = client.newCall(request.build()).execute()) {
            if (response.code() == 401) throw new SessionExpiredException();
            if (!response.isSuccessful()) throw new IOException("Erreur " + response.code() + " de Communauto");
            JSONObject body = new JSONObject(response.body().string());
            JSONObject data = body.optJSONObject("d");
            return data != null ? data : body;
        } catch (JSONException e) {
            throw new IOException("Réponse inattendue de Communauto", e);
        }
    }
}
