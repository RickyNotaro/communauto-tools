package com.communauto.tools.data.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OidcTest {
    @Test fun `challenge matches the RFC 7636 example`() = assertEquals(
        "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
        AuthRequest.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
    )

    @Test fun `authorize url carries the region and a fresh state`() {
        val request = AuthRequest(Branch.ONTARIO)
        val url = request.url(Endpoints())
        assertEquals("foidentityprovider.reservauto.net", url.host)
        assertEquals(
            "https://ontario.client.reservauto.net/signin-callback?branchId=2",
            url.queryParameter("redirect_uri"),
        )
        assertEquals("tenant:2", url.queryParameter("acr_values"))
        assertNull(url.queryParameter("prompt"))
        assertEquals("none", request.url(Endpoints(), silent = true).queryParameter("prompt"))
        assertNotEquals(request.state, AuthRequest(Branch.ONTARIO).state)
    }

    @Test fun `parses a real callback`() = assertEquals(
        AuthCallback(Branch.QUEBEC, state = "abc", code = null, error = "login_required"),
        AuthCallback.parse(
            "https://quebec.client.reservauto.net/signin-callback" +
                "?branchId=1&error=login_required&state=abc&session_state=Rhm.940#_"
        ),
    )

    @Test fun `ignores look-alikes`() {
        listOf(
            null,
            "about:blank",
            "http://quebec.client.reservauto.net/signin-callback?code=x",
            "https://quebec.client.reservauto.net.evil.com/signin-callback?code=x",
            "https://evil.com/signin-callback?code=x",
            "https://quebec.client.reservauto.net/bookCar?code=x",
        ).forEach { assertNull(it, AuthCallback.parse(it)) }
    }
}
