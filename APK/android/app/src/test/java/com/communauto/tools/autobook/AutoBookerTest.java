package com.communauto.tools.autobook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.communauto.tools.autobook.AutoBooker.Outcome;
import com.communauto.tools.autobook.AutoBooker.Status;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class AutoBookerTest {

    private static final double LAT = 45.5230;
    private static final double LNG = -73.5820;
    private static final MockResponse UNAUTHORIZED = new MockResponse().setResponseCode(401).setBody("{\"d\":null}");
    private static final MockResponse NO_ANSWER = new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST);

    private final MockWebServer server = new MockWebServer();
    private final List<String> cars = new ArrayList<>();
    private final Map<Integer, MockResponse> bookings = new HashMap<>();
    private final List<Integer> attempts = new ArrayList<>();
    private final List<String> cookiesSent = new ArrayList<>();
    private MockResponse currentBooking = json("{\"Success\":false}");
    private boolean serverDown;

    private String cookie = "uid=42; bid=1; mySession=old";
    private boolean canRenew;
    private int renewals;

    @Before
    public void startServer() throws Exception {
        server.setDispatcher(new Dispatcher() {
            @Override
            public MockResponse dispatch(RecordedRequest request) {
                if (serverDown) return NO_ANSWER;
                String path = request.getRequestUrl().encodedPath();
                if (path.endsWith("/GetAvailableVehicles")) return json("{\"Success\":true,\"Vehicles\":[" + String.join(",", cars) + "]}");
                if (path.endsWith("/GetCurrentBooking")) return currentBooking;
                if (path.endsWith("/CreateBooking")) {
                    assertEquals("42", request.getRequestUrl().queryParameter("CustomerID"));
                    int car = Integer.parseInt(request.getRequestUrl().queryParameter("CarID"));
                    attempts.add(car);
                    cookiesSent.add(request.getHeader("Cookie"));
                    if (request.getHeader("Cookie").contains("mySession=expired")) return UNAUTHORIZED;
                    return bookings.getOrDefault(car, json("{\"Success\":true}"));
                }
                return new MockResponse().setResponseCode(404);
            }
        });
        server.start();
    }

    @After
    public void stopServer() throws Exception {
        server.shutdown();
    }

    @Test
    public void booksTheClosestVehicle() throws Exception {
        addCar(1, 0.004, false);
        addCar(2, 0.001, false);

        Outcome outcome = booker(1000, "all").scan(0);

        assertEquals(Status.BOOKED, outcome.status());
        assertEquals(List.of(2), attempts);
        assertEquals("#1002 Kia Niro, à 111 m", outcome.message());
        assertEquals("uid=42; bid=1; mySession=old", cookiesSent.get(0));
    }

    @Test
    public void ignoresVehiclesOutsideTheRadiusOrOfAnotherType() throws Exception {
        addCar(1, 0.02, true); // 2.2 km
        addCar(2, 0.001, false);

        Outcome outcome = booker(1000, "electric").scan(0);

        assertEquals(Status.SEARCHING, outcome.status());
        assertTrue(attempts.isEmpty());
    }

    @Test
    public void triesTheNextVehicleWhenOneIsRefusedAndLeavesItAloneForAWhile() throws Exception {
        addCar(1, 0.001, false);
        bookings.put(1, json("{\"Success\":false,\"ErrorType\":3,\"ErrorMessage\":null}"));
        AutoBooker booker = booker(1000, "all");

        assertEquals(Status.SEARCHING, booker.scan(0).status());
        assertEquals(Status.SEARCHING, booker.scan(15_000).status());
        assertEquals("not retried during the pause", List.of(1), attempts);

        booker.scan(AutoBooker.REFUSED_PAUSE_MS);
        assertEquals("retried after the pause", List.of(1, 1), attempts);

        addCar(2, 0.002, false);
        assertEquals(Status.BOOKED, booker.scan(AutoBooker.REFUSED_PAUSE_MS + 15_000).status());
        assertEquals(List.of(1, 1, 2), attempts);
    }

    @Test
    public void stopsWhenEveryVehicleIsRefused() throws Exception {
        for (int car = 1; car <= 5; car++) {
            addCar(car, 0.001 * car, false);
            bookings.put(car, json("{\"Success\":false,\"ErrorType\":1,\"ErrorMessage\":\"Compte suspendu\"}"));
        }

        Outcome outcome = booker(1000, "all").scan(0);

        assertEquals(Status.FAILED, outcome.status());
        assertEquals("Compte suspendu", outcome.message());
        assertEquals(AutoBooker.MAX_REFUSALS, attempts.size());
    }

    @Test
    public void renewsAnExpiredSessionAndRetriesTheSameVehicle() throws Exception {
        addCar(1, 0.001, false);
        cookie = "uid=42; bid=1; mySession=expired";
        canRenew = true;

        assertEquals(Status.BOOKED, booker(1000, "all").scan(0).status());
        assertEquals(1, renewals);
        assertEquals(List.of(1, 1), attempts);
        assertEquals("uid=42; bid=1; mySession=new", cookiesSent.get(1));
    }

    @Test
    public void asksToSignInWhenTheSessionCannotBeRenewed() throws Exception {
        addCar(1, 0.001, false);
        cookie = "uid=42; bid=1; mySession=expired";

        assertEquals(Status.SIGNED_OUT, booker(1000, "all").scan(0).status());
        assertEquals(1, attempts.size());
    }

    @Test
    public void neverBooksASecondVehicleWhenTheFirstAnswerIsLost() throws Exception {
        addCar(1, 0.001, false);
        addCar(2, 0.002, false);
        bookings.put(1, NO_ANSWER);
        currentBooking = json("{\"Success\":true,\"CarID\":1}");

        assertEquals(Status.BOOKED, booker(1000, "all").scan(0).status());
        assertEquals(List.of(1), attempts);
    }

    @Test
    public void stopsWhenALostBookingCannotBeConfirmed() throws Exception {
        addCar(1, 0.001, false);
        addCar(2, 0.002, false);
        bookings.put(1, NO_ANSWER);
        currentBooking = NO_ANSWER;

        assertEquals(Status.FAILED, booker(1000, "all").scan(0).status());
        assertEquals(List.of(1), attempts);
    }

    @Test
    public void keepsSearchingWhenTheNetworkIsDown() throws Exception {
        serverDown = true;
        assertEquals(Status.SEARCHING, booker(1000, "all").scan(0).status());
    }

    private AutoBooker booker(int radius, String fuel) {
        CommunautoApi api = new CommunautoApi(server.url("/").toString(), () -> cookie);
        AutoBooker.Session session = new AutoBooker.Session() {
            @Override
            public Integer uid() {
                return 42;
            }

            @Override
            public boolean renew() {
                renewals++;
                if (canRenew) cookie = "uid=42; bid=1; mySession=new";
                return canRenew;
            }
        };
        return new AutoBooker(api, session, new SearchArea(LAT, LNG, radius, SearchArea.Fuel.parse(fuel))) {
            @Override
            void pauseBeforeRetry() {}
        };
    }

    private void addCar(int id, double latitudeOffset, boolean electric) {
        cars.add(
            "{\"CarId\":" + id + ",\"CarNo\":" + (1000 + id) + ",\"CarBrand\":\"Kia\",\"CarModel\":\"Niro\",\"Latitude\":" +
            (LAT + latitudeOffset) + ",\"Longitude\":" + LNG + ",\"IsElectric\":" + electric + "}"
        );
    }

    private static MockResponse json(String data) {
        return new MockResponse().setBody("{\"d\":" + data + "}");
    }
}
