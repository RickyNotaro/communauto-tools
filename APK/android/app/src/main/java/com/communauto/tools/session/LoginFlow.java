package com.communauto.tools.session;

import android.annotation.SuppressLint;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import org.json.JSONObject;

/**
 * Drives a WebView through the Communauto sign-in until the API session exists.
 *
 * <p>Signing in with OAuth is not enough: the WCF API needs the uid/mySession cookies, which the
 * customer space obtains by calling CustomerSpaceLogin with its access token. The site remembers in
 * localStorage that it already did so and then never calls it again, even when the cookies are gone.
 * When they are late, this flow makes the same call from the page.
 */
final class LoginFlow {

    private static final long POLL_MS = 400;
    private static final long REQUEST_DELAY_MS = 1500;
    private static final long REQUEST_RETRY_MS = 4000;

    private final WebView webView;
    private final Runnable onSignedIn;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable poll = this::poll;
    private long nextRequestAt = Long.MAX_VALUE;
    private boolean finished;

    LoginFlow(WebView webView, Runnable onSignedIn) {
        this.webView = webView;
        this.onSignedIn = onSignedIn;
    }

    @SuppressLint("SetJavaScriptEnabled")
    void start() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        // Whatever is in the jar did not work, and must not be mistaken for the new session.
        CommunautoSession.clearApiCookies();
        webView.loadUrl(Endpoints.loginUrl());
        handler.postDelayed(poll, POLL_MS);
    }

    /** To be called from WebViewClient.onPageFinished. */
    void onPageFinished(String url) {
        boolean customerSpace = url != null && Endpoints.isCustomerSpace(Uri.parse(url));
        nextRequestAt = customerSpace ? SystemClock.elapsedRealtime() + REQUEST_DELAY_MS : Long.MAX_VALUE;
    }

    /** Stops polling and releases the WebView. */
    void destroy() {
        finished = true;
        handler.removeCallbacks(poll);
        webView.stopLoading();
        webView.destroy();
    }

    private void poll() {
        if (finished) return;
        if (CommunautoSession.uid() != null) {
            finished = true;
            CommunautoSession.persist();
            onSignedIn.run();
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now >= nextRequestAt) {
            nextRequestAt = now + REQUEST_RETRY_MS;
            webView.evaluateJavascript(requestSessionScript(), null);
        }
        handler.postDelayed(poll, POLL_MS);
    }

    private static String requestSessionScript() {
        String url = Endpoints.apiBase() + "/WCF/Reservauto/Authentication/AuthenticationService.svc/CustomerSpaceLogin";
        return """
        (function (url) {
          try {
            var keys = Object.keys(localStorage);
            keys.filter(function (k) { return /_IframeIsAuthenticated$/.test(k); })
              .forEach(function (k) { localStorage.removeItem(k); });
            var key = keys.find(function (k) { return k.indexOf('oidc.user:') === 0; });
            var user = key ? JSON.parse(localStorage.getItem(key)) : null;
            if (!user || !user.access_token || user.expires_at * 1000 < Date.now()) return;
            fetch(url, {
              method: 'POST',
              credentials: 'include',
              headers: {
                'Content-Type': 'application/json; charset=utf-8',
                'Accept-Language': 'fr-CA',
                Authorization: 'Bearer ' + user.access_token
              }
            }).catch(function () {});
          } catch (e) {}
        })(""" + JSONObject.quote(url) + ")";
    }
}
