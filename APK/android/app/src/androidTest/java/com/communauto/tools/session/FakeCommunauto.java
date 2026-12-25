package com.communauto.tools.session;

import java.net.InetAddress;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

/**
 * Stands in for the three Communauto hosts, with the behaviours that matter for signing in:
 * the customer space redirects to the identity provider when it has no token, asks the API for a
 * session with that token, and does so only once because it remembers it in localStorage.
 */
final class FakeCommunauto extends Dispatcher {

    static final String TOKEN = "fake-access-token";
    private static final String CLIENT = "quebec.client.test.localhost";
    private static final String API = "www.test.localhost";
    private static final String IDENTITY = "id.test.localhost";

    private final MockWebServer server = new MockWebServer();
    final AtomicInteger sessionsCreated = new AtomicInteger();
    /** Simulates the user typing their password as soon as the login page shows. */
    volatile boolean userSignsIn = true;

    void start() throws Exception {
        server.setDispatcher(this);
        server.start(InetAddress.getByName("127.0.0.1"), 0);
        Endpoints.override(url(CLIENT) + "/bookCar", url(API), url(IDENTITY));
    }

    void stop() throws Exception {
        server.shutdown();
    }


    private String url(String host) {
        return "http://" + host + ":" + server.getPort();
    }

    @Override
    public MockResponse dispatch(RecordedRequest request) {
        String host = request.getHeader("Host").split(":")[0];
        String path = request.getRequestUrl().encodedPath();
        String cookies = String.valueOf(request.getHeader("Cookie"));
        switch (host) {
            case CLIENT:
                if (path.equals("/bookCar")) return html(BOOK_CAR);
                if (path.equals("/signin-callback")) return html(SIGNIN_CALLBACK);
                if (path.equals("/blank")) return html("");
                break;
            case IDENTITY:
                if (path.equals("/connect/authorize")) {
                    return cookies.contains("idsrv=known") ? redirect(url(CLIENT) + "/signin-callback") : redirect("/Login");
                }
                if (path.equals("/Login")) return html(userSignsIn ? "<script>location.href='/submit'</script>" : "<form>Mot de passe</form>");
                if (path.equals("/submit")) return redirect("/connect/authorize").addHeader("Set-Cookie", "idsrv=known; Path=/; HttpOnly");
                break;
            case API:
                if (path.endsWith("/CustomerSpaceLogin")) return createSession(request);
                break;
            default:
                break;
        }
        return new MockResponse().setResponseCode(404);
    }

    private MockResponse createSession(RecordedRequest request) {
        MockResponse response = new MockResponse()
            .addHeader("Access-Control-Allow-Origin", url(CLIENT))
            .addHeader("Access-Control-Allow-Credentials", "true")
            .addHeader("Access-Control-Allow-Headers", "authorization, content-type, accept-language");
        if (request.getMethod().equals("OPTIONS")) return response;
        if (!("Bearer " + TOKEN).equals(request.getHeader("Authorization"))) return response.setBody("{\"d\":{\"Success\":false}}");
        int session = sessionsCreated.incrementAndGet();
        return response
            .addHeader("Set-Cookie", "uid=446674; Domain=test.localhost; Path=/")
            .addHeader("Set-Cookie", "bid=1; Domain=test.localhost; Path=/")
            .addHeader("Set-Cookie", "mySession=session-" + session + "; Domain=test.localhost; Path=/; HttpOnly")
            .setBody("{\"d\":{\"Success\":true}}");
    }

    private static MockResponse html(String body) {
        return new MockResponse().addHeader("Content-Type", "text/html").setBody("<!DOCTYPE html><html><body>" + body + "</body></html>");
    }

    private static MockResponse redirect(String location) {
        return new MockResponse().setResponseCode(302).addHeader("Location", location);
    }

    private final String BOOK_CAR = """
        <script>
        const user = JSON.parse(localStorage.getItem('oidc.user:fake') || 'null');
        if (!user) {
          location.replace('http://id.test.localhost:' + location.port + '/connect/authorize');
        } else if (localStorage.getItem('CustomerSpace_1_IframeIsAuthenticated') !== 'true') {
          fetch('http://www.test.localhost:' + location.port + '/WCF/Reservauto/Authentication/AuthenticationService.svc/CustomerSpaceLogin', {
            method: 'POST', credentials: 'include', headers: { Authorization: 'Bearer ' + user.access_token }
          }).then(() => localStorage.setItem('CustomerSpace_1_IframeIsAuthenticated', 'true'));
        }
        </script>
        """;

    private final String SIGNIN_CALLBACK = """
        <script>
        localStorage.setItem('oidc.user:fake', JSON.stringify({ access_token: 'fake-access-token', expires_at: Date.now() / 1000 + 3600 }));
        localStorage.setItem('CustomerSpace_1_IframeIsAuthenticated', 'false');
        location.replace('/bookCar');
        </script>
        """;
}
