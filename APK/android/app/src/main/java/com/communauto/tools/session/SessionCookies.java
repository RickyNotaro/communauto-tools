package com.communauto.tools.session;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Pure helpers for reading and rewriting the Communauto session cookies. */
final class SessionCookies {

    static final String UID = "uid";
    static final String SESSION = "mySession";
    static final List<String> NAMES = Collections.unmodifiableList(Arrays.asList(UID, "bid", SESSION));

    private SessionCookies() {}

    /** Value of a cookie in a {@code Cookie} header, or null when absent or blank. */
    static String value(String header, String name) {
        if (header == null) return null;
        for (String pair : header.split(";")) {
            int eq = pair.indexOf('=');
            if (eq < 0 || !pair.substring(0, eq).trim().equals(name)) continue;
            String value = pair.substring(eq + 1).trim();
            return value.isEmpty() ? null : value;
        }
        return null;
    }

    /** Customer ID of the signed-in user, or null when the header carries no usable session. */
    static Integer uid(String header) {
        String uid = value(header, UID);
        if (uid == null || value(header, SESSION) == null) return null;
        try {
            int id = Integer.parseInt(uid);
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Turns a session cookie into a persistent one.
     *
     * @param cookie a cookie in {@code Set-Cookie} format, as returned by CookieManagerCompat.getCookieInfo
     * @return the cookie to store again, or null when it already has an expiry date
     */
    static String toPersistent(String cookie, long maxAgeSeconds) {
        StringBuilder result = new StringBuilder();
        for (String part : cookie.split(";")) {
            String attribute = part.trim();
            String lower = attribute.toLowerCase(Locale.ROOT);
            if (result.length() == 0) {
                result.append(attribute);
                continue;
            }
            if (lower.startsWith("expires=") || lower.startsWith("max-age=")) return null;
            // A host-only cookie is reported without a leading dot. Sending the attribute back
            // would widen it to subdomains and create a duplicate next to the original.
            if (lower.startsWith("domain=") && !lower.startsWith("domain=.")) continue;
            if (!attribute.isEmpty()) result.append("; ").append(attribute);
        }
        return result.append("; Max-Age=").append(maxAgeSeconds).toString();
    }
}
