package com.communauto.tools.session;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SessionCookiesTest {

    @Test
    public void readsTheCustomerIdOfACompleteSession() {
        assertEquals(Integer.valueOf(446674), SessionCookies.uid("cf_clearance=a=b; uid=446674; bid=1; mySession=0060f6fa"));
    }

    @Test
    public void rejectsIncompleteSessions() {
        assertNull(SessionCookies.uid(null));
        assertNull(SessionCookies.uid(""));
        assertNull(SessionCookies.uid("cf_clearance=abc"));
        assertNull(SessionCookies.uid("uid=446674; bid=1"));
        assertNull(SessionCookies.uid("bid=1; mySession=0060f6fa"));
        assertNull(SessionCookies.uid("uid=; mySession=0060f6fa"));
        assertNull(SessionCookies.uid("uid=0; mySession=0060f6fa"));
        assertNull(SessionCookies.uid("uid=abc; mySession=0060f6fa"));
    }

    @Test
    public void doesNotConfuseCookiesWithSimilarNames() {
        assertNull(SessionCookies.uid("guid=12; mySession=x"));
    }

    @Test
    public void addsAnExpiryToSessionCookies() {
        assertEquals(
            "mySession=abc; domain=.reservauto.net; path=/; secure; httponly; Max-Age=60",
            SessionCookies.toPersistent("mySession=abc; domain=.reservauto.net; path=/; secure; httponly", 60)
        );
    }

    @Test
    public void keepsHostOnlyCookiesHostOnly() {
        assertEquals("uid=1; path=/; Max-Age=60", SessionCookies.toPersistent("uid=1; domain=www.reservauto.net; path=/", 60));
    }

    @Test
    public void leavesPersistentCookiesAlone() {
        assertNull(SessionCookies.toPersistent("cf_clearance=x; domain=.reservauto.net; path=/; expires=Fri, 25 Dec 2027 00:00:00 GMT", 60));
    }
}
