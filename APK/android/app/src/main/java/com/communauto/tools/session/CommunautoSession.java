package com.communauto.tools.session;

import android.net.Uri;
import android.webkit.CookieManager;
import android.webkit.WebStorage;
import androidx.webkit.CookieManagerCompat;
import androidx.webkit.WebViewFeature;
import java.util.List;

/**
 * The Communauto session, as held by the WebView cookie jar.
 *
 * <p>The jar is the only copy: the login WebView writes it, CapacitorHttp and the auto-book service
 * read it. Capacitor deletes session cookies every time the app starts, so after each login they are
 * stored again with an expiry date. The server still decides when the session really ends.
 */
public final class CommunautoSession {

    private static final long MAX_AGE_SECONDS = 30L * 24 * 60 * 60;
    private static final String EXPIRED = "=; Max-Age=0";

    private CommunautoSession() {}

    /** {@code Cookie} header to send to the WCF API, or null when the jar is empty. */
    public static String cookieHeader() {
        return CookieManager.getInstance().getCookie(Endpoints.apiBase() + "/WCF/");
    }

    /** Customer ID of the signed-in user, or null when signed out. */
    public static Integer uid() {
        return SessionCookies.uid(cookieHeader());
    }

    /** Makes the current session survive an app restart. */
    static void persist() {
        persist(Endpoints.apiBase() + "/WCF/");
        persist(Endpoints.identityBase() + "/connect/authorize");
        CookieManager.getInstance().flush();
    }

    private static void persist(String url) {
        CookieManager jar = CookieManager.getInstance();
        if (WebViewFeature.isFeatureSupported(WebViewFeature.GET_COOKIE_INFO)) {
            List<String> cookies = CookieManagerCompat.getCookieInfo(jar, url);
            for (String cookie : cookies) {
                String persistent = SessionCookies.toPersistent(cookie, MAX_AGE_SECONDS);
                if (persistent != null) jar.setCookie(url, persistent);
            }
            return;
        }
        // Old WebView: cookie attributes are unknown, so only rewrite the cookies we know.
        if (!url.startsWith(Endpoints.apiBase())) return;
        String header = jar.getCookie(url);
        clearApiCookies();
        for (String name : SessionCookies.NAMES) {
            String value = SessionCookies.value(header, name);
            if (value != null) jar.setCookie(Endpoints.apiBase(), name + "=" + value + "; Path=/; Max-Age=" + MAX_AGE_SECONDS);
        }
    }

    /**
     * Drops the API session cookies, whatever domain they were set on. A stale copy left on another
     * domain would be sent along with the new one and make the API answer 401.
     */
    static void clearApiCookies() {
        CookieManager jar = CookieManager.getInstance();
        String host = Uri.parse(Endpoints.apiBase()).getHost();
        String parent = host.substring(host.indexOf('.') + 1);
        for (String name : SessionCookies.NAMES) {
            for (String path : new String[] { "/", "/WCF" }) {
                String expired = name + EXPIRED + "; Path=" + path;
                jar.setCookie(Endpoints.apiBase(), expired);
                jar.setCookie(Endpoints.apiBase(), expired + "; Domain=" + host);
                jar.setCookie(Endpoints.apiBase(), expired + "; Domain=" + parent);
            }
        }
    }

    /** Signs out of Communauto on this device, including the identity provider. */
    static void signOut(Runnable done) {
        Uri customerSpace = Uri.parse(Endpoints.loginUrl());
        // Holds the OAuth tokens of the customer space site.
        WebStorage.getInstance().deleteOrigin(customerSpace.getScheme() + "://" + customerSpace.getEncodedAuthority());
        CookieManager jar = CookieManager.getInstance();
        jar.removeAllCookies(removed -> {
            jar.flush();
            done.run();
        });
    }
}
