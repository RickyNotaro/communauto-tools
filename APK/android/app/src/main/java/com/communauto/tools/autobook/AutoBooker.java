package com.communauto.tools.autobook;

import com.communauto.tools.autobook.CommunautoApi.BookingResult;
import com.communauto.tools.autobook.CommunautoApi.SessionExpiredException;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Decides what to do at each scan. Has no Android dependency so it can be unit tested. */
class AutoBooker {

    interface Session {
        /** Customer ID, or null when signed out. */
        Integer uid();

        /** Tries to renew the session without the user. */
        boolean renew() throws InterruptedException;
    }

    enum Status {
        /** Nothing booked yet, keep scanning. */
        SEARCHING,
        BOOKED,
        /** Stopped because the user has to sign in again. */
        SIGNED_OUT,
        FAILED
    }

    record Outcome(Status status, String message, Vehicle vehicle) {
        boolean isFinal() {
            return status != Status.SEARCHING;
        }
    }

    /** CreateBooking error returned when the user may not book this vehicle again for now. */
    static final int ERROR_CAR_LIMIT = 3;
    /** How long a refused vehicle is left alone. */
    static final long REFUSED_PAUSE_MS = 5 * 60_000;
    /** Vehicles refused in one scan before we conclude the problem is the account, not the vehicles. */
    static final int MAX_REFUSALS = 3;
    private static final int CONFIRM_ATTEMPTS = 3;

    private final CommunautoApi api;
    private final Session session;
    private final SearchArea area;
    private final Map<Integer, Long> pausedCars = new HashMap<>();
    private int scans;
    private int refusals;
    private String lastRefusal = "";

    AutoBooker(CommunautoApi api, Session session, SearchArea area) {
        this.api = api;
        this.session = session;
        this.area = area;
    }

    int scans() {
        return scans;
    }

    Outcome scan(long nowMs) throws InterruptedException {
        scans++;
        refusals = 0;
        List<Vehicle> candidates;
        try {
            candidates = area.filter(api.availableVehicles());
        } catch (IOException e) {
            return searching("Erreur réseau, nouvel essai au prochain scan");
        }

        for (Vehicle vehicle : candidates) {
            Long pausedUntil = pausedCars.get(vehicle.id());
            if (pausedUntil != null && nowMs < pausedUntil) continue;

            Outcome outcome = book(vehicle, nowMs);
            if (outcome != null) return outcome;
        }
        if (candidates.isEmpty()) return searching("Scan " + scans + " : aucun véhicule à moins de " + area.radius() + " m");
        return searching("Scan " + scans + " : " + lastRefusal);
    }

    /** Returns null when the next vehicle should be tried. */
    private Outcome book(Vehicle vehicle, long nowMs) throws InterruptedException {
        BookingResult result;
        try {
            result = createBooking(vehicle);
        } catch (SessionExpiredException e) {
            return new Outcome(Status.SIGNED_OUT, "Session expirée. Reconnectez-vous pour continuer.", null);
        } catch (IOException e) {
            return confirm(vehicle);
        }

        if (result.success()) return booked(vehicle);

        pausedCars.put(vehicle.id(), nowMs + REFUSED_PAUSE_MS);
        String reason = result.message().isEmpty() ? "réservation refusée par Communauto" : result.message();
        lastRefusal = "#" + vehicle.number() + ", " + reason;
        if (result.errorType() == ERROR_CAR_LIMIT || ++refusals < MAX_REFUSALS) return null;
        return new Outcome(Status.FAILED, reason, null);
    }

    private BookingResult createBooking(Vehicle vehicle) throws IOException, InterruptedException {
        Integer uid = session.uid();
        if (uid != null) {
            try {
                return api.createBooking(uid, vehicle.id());
            } catch (SessionExpiredException e) {
                // Renewed below, then tried once more. A 401 means nothing was booked.
            }
        }
        if (!session.renew() || (uid = session.uid()) == null) throw new SessionExpiredException();
        return api.createBooking(uid, vehicle.id());
    }

    /**
     * The booking request got no answer, but it may have gone through. Trying another vehicle now
     * could book two, so ask the server first.
     */
    private Outcome confirm(Vehicle vehicle) throws InterruptedException {
        for (int attempt = 0; attempt < CONFIRM_ATTEMPTS; attempt++) {
            try {
                Integer uid = session.uid();
                if (uid == null) break;
                return api.bookedCarId(uid) == 0 ? searching("Erreur réseau, nouvel essai au prochain scan") : booked(vehicle);
            } catch (IOException e) {
                pauseBeforeRetry();
            }
        }
        return new Outcome(
            Status.FAILED,
            "Connexion perdue pendant la réservation du #" + vehicle.number() + ". Vérifiez dans l'application Communauto.",
            vehicle
        );
    }

    void pauseBeforeRetry() throws InterruptedException {
        Thread.sleep(3_000);
    }

    private Outcome booked(Vehicle vehicle) {
        String message = "#" + vehicle.number() + " " + vehicle.name() + ", à " + Math.round(area.distanceTo(vehicle)) + " m";
        return new Outcome(Status.BOOKED, message, vehicle);
    }

    private Outcome searching(String message) {
        return new Outcome(Status.SEARCHING, message, null);
    }
}
