package com.communauto.tools.session;

import android.net.Uri;
import androidx.annotation.VisibleForTesting;

/** Communauto hosts used by the native side. Overridable so tests can target a local server. */
public final class Endpoints {

    /** Customer space page that creates the legacy (WCF) session once the user is signed in. */
    private static volatile String loginUrl = "https://quebec.client.reservauto.net/bookCar";

    /** Host of the WCF API. The session cookies (uid, bid, mySession) live here. */
    private static volatile String apiBase = "https://www.reservauto.net";

    /** OAuth identity provider. Its cookies allow renewing the session without a password. */
    private static volatile String identityBase = "https://foidentityprovider.reservauto.net";

    private Endpoints() {}

    public static String loginUrl() {
        return loginUrl;
    }

    public static String apiBase() {
        return apiBase;
    }

    public static String identityBase() {
        return identityBase;
    }

    @VisibleForTesting
    public static void override(String login, String api, String identity) {
        loginUrl = login;
        apiBase = api;
        identityBase = identity;
    }

    static boolean isCustomerSpace(Uri uri) {
        return sameHost(uri, loginUrl);
    }

    static boolean isIdentityProvider(Uri uri) {
        return sameHost(uri, identityBase);
    }

    /** Whether the login WebView may display this page itself. */
    static boolean isTrusted(Uri uri) {
        if (isCustomerSpace(uri) || isIdentityProvider(uri) || sameHost(uri, apiBase)) return true;
        String host = uri.getHost();
        return (
            "https".equals(uri.getScheme()) &&
            host != null &&
            (host.endsWith(".reservauto.net") || host.endsWith(".communauto.com") || host.equals("communauto.com"))
        );
    }

    private static boolean sameHost(Uri uri, String base) {
        Uri other = Uri.parse(base);
        return uri.getScheme() != null && uri.getScheme().equals(other.getScheme()) && uri.getAuthority() != null && uri.getAuthority().equals(other.getAuthority());
    }
}
