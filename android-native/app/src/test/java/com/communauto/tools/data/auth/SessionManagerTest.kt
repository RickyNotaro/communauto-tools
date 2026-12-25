package com.communauto.tools.data.auth

import com.communauto.tools.FakeCommunauto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SessionManagerTest {
    private val fake = FakeCommunauto()

    @After fun tearDown() = fake.close()

    private suspend fun SessionManager.book() =
        authorized { fake.api.createBooking(it.id, 1, it.branchId).d }

    private val signedIn = AuthState.SignedIn(42, Branch.QUEBEC)

    @Test fun `login exchanges the code, opens the booking session and is remembered`() = runBlocking {
        val session = fake.session()
        session.restore()
        assertEquals(AuthState.SignedOut, session.state.value)

        val request = AuthRequest(Branch.QUEBEC)
        session.completeLogin(request, "good-code")

        assertEquals(signedIn, session.state.value)
        assertEquals(request.verifier, fake.lastVerifier)
        assertTrue(session.book()!!.success)
        assertTrue("cookies must reach the disk", fake.cookies.flushed > 0)

        // A new process with the same storage is still signed in, without any request.
        val before = fake.calls.size
        val restarted = fake.session().also { it.restore() }
        assertEquals(signedIn, restarted.state.value)
        assertEquals(before, fake.calls.size)
    }

    @Test fun `customer number comes from the REST API when the cookie is missing`() = runBlocking {
        fake.sendsUidCookie = false
        val session = fake.session().also { it.restore() }
        session.completeLogin(AuthRequest(Branch.QUEBEC), "good-code")
        assertEquals(AuthState.SignedIn(77, Branch.QUEBEC), session.state.value)
    }

    @Test fun `dead cookies are recreated and the call is retried`() = runBlocking {
        fake.store.saved = fake.storedSession()
        fake.cookies.values["mySession"] = "dead"
        val session = fake.session()

        assertTrue(session.book()!!.success)
        assertEquals(listOf("CreateBooking", "CustomerSpaceLogin", "CreateBooking"), fake.calls)
    }

    @Test fun `token about to expire is renewed before the call and the new refresh token kept`() = runBlocking {
        fake.store.saved = fake.storedSession(expiresInMs = 60_000)
        val session = fake.session()

        assertTrue(session.book()!!.success)
        assertEquals(listOf("refresh_token", "CustomerSpaceLogin", "CreateBooking"), fake.calls)
        assertEquals(fake.validRefreshToken, fake.store.saved!!.refreshToken)
        assertEquals(fake.time + 3_600_000, fake.store.saved!!.accessTokenExpiresAt)
    }

    @Test fun `spent refresh token falls back to a silent login`() = runBlocking {
        fake.store.saved = fake.storedSession(refreshToken = "already-used", expiresInMs = 0)
        fake.identityKnowsUser = true
        val session = fake.session()

        assertTrue(session.book()!!.success)
        assertEquals(
            listOf("refresh_token", "authorize", "authorization_code", "CustomerSpaceLogin", "CreateBooking"),
            fake.calls,
        )
        assertEquals(signedIn, session.state.value)
    }

    @Test fun `session expires only when every credential is refused`() {
        fake.store.saved = fake.storedSession(refreshToken = "already-used", expiresInMs = 0)
        val session = fake.session()

        assertThrows(LoginRequiredException::class.java) { runBlocking { session.book() } }
        assertEquals(AuthState.Expired(42, Branch.QUEBEC), session.state.value)
        assertNull(fake.store.saved!!.refreshToken)

        // Still known as expired, not signed out, after a restart.
        val restarted = fake.session()
        runBlocking { restarted.restore() }
        assertEquals(AuthState.Expired(42, Branch.QUEBEC), restarted.state.value)
    }

    @Test fun `being offline never signs out`() {
        fake.store.saved = fake.storedSession(expiresInMs = 0, renewedAgoMs = 7_200_000)
        fake.offline = true
        val session = fake.session()

        assertThrows(IOException::class.java) { runBlocking { session.book() } }
        assertThrows(IOException::class.java) { runBlocking { session.keepAlive() } }
        assertEquals(signedIn, session.state.value)
        assertEquals("refresh-0", fake.store.saved!!.refreshToken)

        fake.offline = false
        assertTrue(runBlocking { session.book() }!!.success)
    }

    @Test fun `renewed token survives a failure of the booking server`() {
        fake.store.saved = fake.storedSession(expiresInMs = 0)
        fake.legacyAcceptsLogin = false
        val session = fake.session()

        assertThrows(IOException::class.java) { runBlocking { session.book() } }
        assertEquals(signedIn, session.state.value)
        assertEquals(fake.validRefreshToken, fake.store.saved!!.refreshToken)

        fake.legacyAcceptsLogin = true
        assertTrue(runBlocking { session.book() }!!.success)
    }

    @Test fun `simultaneous calls spend the refresh token once`() = runBlocking {
        fake.store.saved = fake.storedSession(expiresInMs = 0)
        val session = fake.session()

        val results = List(8) { async(Dispatchers.IO) { session.book()!!.success } }.awaitAll()

        assertTrue(results.all { it })
        assertEquals(1, fake.count("refresh_token"))
        assertEquals(1, fake.count("CustomerSpaceLogin"))
    }

    @Test fun `simultaneous 401s reopen the session once`() = runBlocking {
        fake.store.saved = fake.storedSession()
        val session = fake.session()
        List(8) { async(Dispatchers.IO) { session.book()!!.success } }.awaitAll()
        assertEquals(1, fake.count("CustomerSpaceLogin"))
    }

    @Test fun `keepAlive renews old sessions and leaves recent ones alone`() = runBlocking {
        fake.store.saved = fake.storedSession(renewedAgoMs = 60_000)
        val session = fake.session()
        session.keepAlive()
        assertTrue(fake.calls.isEmpty())

        fake.time += 3_600_000
        session.keepAlive()
        assertEquals(listOf("refresh_token", "CustomerSpaceLogin"), fake.calls)
        session.keepAlive()
        assertEquals(1, fake.count("refresh_token"))
    }

    @Test fun `keepAlive does nothing when signed out`() = runBlocking {
        fake.session().keepAlive()
        assertTrue(fake.calls.isEmpty())
    }

    @Test fun `signing out revokes and forgets everything`() = runBlocking {
        fake.store.saved = fake.storedSession()
        fake.cookies.values["mySession"] = "x"
        val session = fake.session()
        session.signOut()

        assertEquals(AuthState.SignedOut, session.state.value)
        assertNull(fake.store.saved)
        assertTrue(fake.cookies.values.isEmpty())
        assertEquals(listOf("Logout", "revocation"), fake.calls)
    }

    @Test fun `signing out works offline`() = runBlocking {
        fake.store.saved = fake.storedSession()
        fake.offline = true
        val session = fake.session()
        session.signOut()
        assertEquals(AuthState.SignedOut, session.state.value)
        assertNull(fake.store.saved)
    }

    @Test fun `refused code does not create a session`() {
        val session = fake.session()
        assertThrows(LoginRequiredException::class.java) {
            runBlocking { session.completeLogin(AuthRequest(Branch.QUEBEC), "stolen") }
        }
        assertNull(fake.store.saved)
        assertNotNull(session.state.value)
    }
}
