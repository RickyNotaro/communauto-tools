package com.communauto.tools.session;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.webkit.CookieManager;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/** Signs in to {@link FakeCommunauto} with the real WebView. */
@RunWith(AndroidJUnit4.class)
public class LoginTest {

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final FakeCommunauto communauto = new FakeCommunauto();

    @Before
    public void setUp() throws Exception {
        communauto.start();
        signOut();
    }

    @After
    public void tearDown() throws Exception {
        communauto.stop();
    }

    @Test
    public void closesItselfOnceTheSessionExists() {
        assertEquals(Activity.RESULT_OK, login());
        assertEquals(Integer.valueOf(446674), CommunautoSession.uid());
    }

    @Test
    public void getsNewCookiesEvenWhenTheSiteThinksItAlreadyHasThem() throws Exception {
        login();
        // The cookies are lost, but the site's localStorage still says the session exists.
        onMainThread(CommunautoSession::clearApiCookies);
        assertNull(CommunautoSession.uid());

        assertEquals(Activity.RESULT_OK, login());
        assertEquals(2, communauto.sessionsCreated.get());
        assertEquals(Integer.valueOf(446674), CommunautoSession.uid());
    }

    @Test
    public void replacesStaleCookiesWhateverTheirDomain() {
        CookieManager jar = CookieManager.getInstance();
        jar.setCookie(Endpoints.apiBase(), "mySession=stale-host; Path=/; Max-Age=600");
        jar.setCookie(Endpoints.apiBase(), "uid=1; Path=/; Max-Age=600");
        jar.setCookie(Endpoints.apiBase(), "mySession=stale-parent; Path=/; Domain=test.localhost; Max-Age=600");

        assertEquals(Activity.RESULT_OK, login());

        String header = CommunautoSession.cookieHeader();
        assertFalse(header, header.contains("stale"));
        assertEquals(header, 1, count(header, "mySession="));
        assertEquals(header, 1, count(header, "uid="));
    }

    @Test
    public void survivesAnAppRestart() throws Exception {
        login();
        // What Capacitor does every time the activity is created or destroyed.
        CountDownLatch removed = new CountDownLatch(1);
        onMainThread(() -> CookieManager.getInstance().removeSessionCookies(any -> removed.countDown()));
        assertTrue(removed.await(10, TimeUnit.SECONDS));

        assertEquals(Integer.valueOf(446674), CommunautoSession.uid());
        String header = CommunautoSession.cookieHeader();
        assertEquals(header, 1, count(header, "mySession="));
        assertTrue(CookieManager.getInstance().getCookie(Endpoints.identityBase()).contains("idsrv=known"));
    }

    @Test
    public void renewsTheSessionWithoutTheUser() throws Exception {
        login();
        communauto.userSignsIn = false;

        assertTrue(SilentLogin.renewBlocking(context));
        assertTrue(CommunautoSession.cookieHeader().contains("mySession=session-2"));
    }

    @Test
    public void givesUpRenewingWhenAPasswordIsNeeded() throws Exception {
        communauto.userSignsIn = false;

        assertFalse(SilentLogin.renewBlocking(context));
        assertNull(CommunautoSession.uid());
    }

    @Test
    public void signingOutForgetsTheAccount() throws Exception {
        login();
        signOut();
        communauto.userSignsIn = false;

        assertNull(CommunautoSession.uid());
        assertFalse("still signed in on the site", SilentLogin.renewBlocking(context));
    }

    private int login() {
        try (ActivityScenario<LoginActivity> scenario = ActivityScenario.launchActivityForResult(new Intent(context, LoginActivity.class))) {
            return scenario.getResult().getResultCode();
        }
    }

    private void signOut() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        onMainThread(() -> CommunautoSession.signOut(done::countDown));
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }

    private static void onMainThread(Runnable action) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(action);
    }

    private static int count(String text, String part) {
        return text.split(part, -1).length - 1;
    }
}
