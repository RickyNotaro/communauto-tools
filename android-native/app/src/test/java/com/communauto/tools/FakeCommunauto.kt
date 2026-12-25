package com.communauto.tools

import com.communauto.tools.data.api.NetworkModule
import com.communauto.tools.data.auth.AuthRequest
import com.communauto.tools.data.auth.Endpoints
import com.communauto.tools.data.auth.OidcClient
import com.communauto.tools.data.auth.SessionManager
import com.communauto.tools.data.auth.SessionStore
import com.communauto.tools.data.auth.StoredSession
import com.communauto.tools.data.auth.WebCookies
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import java.net.URLDecoder

class MemoryCookies : WebCookies {
    val values = linkedMapOf<String, String>()
    var flushed = 0
    override fun get(url: String) = synchronized(values) {
        values.entries.joinToString("; ") { "${it.key}=${it.value}" }.ifEmpty { null }
    }
    override fun set(url: String, setCookie: String) = synchronized(values) {
        val (name, value) = setCookie.substringBefore(';').split('=', limit = 2)
        values[name] = value
    }
    override fun flush() { flushed++ }
    override suspend fun clear() = values.clear()
}

class MemoryStore(var saved: StoredSession? = null) : SessionStore {
    override fun load() = saved
    override fun save(session: StoredSession) { saved = session }
    override fun clear() { saved = null }
}

/**
 * Behaves like Communauto's servers as observed: refresh tokens work once, booking
 * calls answer 401 `{"d":null}` without a live session cookie, and the identity
 * provider answers `prompt=none` according to its own cookie.
 */
class FakeCommunauto : AutoCloseable {
    val server = MockWebServer()
    val calls = mutableListOf<String>()

    var validRefreshToken = "refresh-0"
    var validCode = "good-code"
    var identityKnowsUser = false
    var legacyAcceptsLogin = true
    var sendsUidCookie = true
    var offline = false
    var expiresIn = 3600L

    /** Legacy session cookie currently accepted; anything else gets a 401. */
    var liveSession: String? = null
    var bookingResponse = """{"d":{"Success":true}}"""
    var currentBookingResponse = """{"d":{"Success":true,"Booking":null}}"""
    var lastVerifier: String? = null

    private var issued = 0

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = synchronized(calls) { answer(request) }
        }
        server.start()
    }

    fun count(name: String) = synchronized(calls) { calls.count { it == name } }

    val cookies = MemoryCookies()
    val store = MemoryStore()
    var time = 1_000_000_000L
    val endpoints = server.url("/").let { Endpoints(identity = it, legacy = it, rest = it) }
    private val http = NetworkModule.httpClient(cookies)
    val api = NetworkModule.api(http, endpoints.legacy)
    fun session() = SessionManager(OidcClient(http, endpoints), store, cookies, endpoints) { time }

    fun storedSession(
        refreshToken: String? = "refresh-0",
        expiresInMs: Long = 3_600_000,
        renewedAgoMs: Long = 0,
    ) = StoredSession(42, 1, "access-0", refreshToken, time + expiresInMs, time - renewedAgoMs)

    private fun answer(request: RecordedRequest): MockResponse {
        if (offline) return MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
        val url = request.requestUrl!!
        val name = url.pathSegments.last()
        return when (name) {
            "token" -> token(form(request.body.readUtf8()))
            "authorize" -> {
                calls += "authorize"
                val target = url.queryParameter("redirect_uri")!!.toHttpUrl().newBuilder()
                    .addQueryParameter("state", url.queryParameter("state"))
                if (identityKnowsUser) target.addQueryParameter("code", validCode)
                else target.addQueryParameter("error", "login_required")
                MockResponse().setResponseCode(302).setHeader("Location", target.build())
            }
            "CustomerSpaceLogin" -> {
                calls += name
                if (!legacyAcceptsLogin) return json("""{"d":{"Success":false}}""")
                liveSession = "session-${++issued}"
                json("""{"d":{"Success":true}}""")
                    .addHeader("Set-Cookie", "mySession=$liveSession; path=/; HttpOnly; SameSite=None; Secure")
                    .apply { if (sendsUidCookie) addHeader("Set-Cookie", "uid=42; path=/") }
            }
            "Logout", "revocation" -> { calls += name; json("""{"d":{"Success":true}}""") }
            "Customer" -> { calls += name; json("""{"customerId":77}""") }
            else -> {
                calls += name
                val sent = Regex("mySession=([^;]+)").find(request.getHeader("Cookie").orEmpty())
                if (liveSession == null || sent?.groupValues?.get(1) != liveSession) {
                    return json("""{"d":null}""").setResponseCode(401)
                }
                json(if (name == "GetCurrentBooking") currentBookingResponse else bookingResponse)
            }
        }
    }

    private fun token(form: Map<String, String>): MockResponse {
        calls += form["grant_type"]!!
        lastVerifier = form["code_verifier"]
        val accepted = form["client_id"] == AuthRequest.CLIENT_ID && when (form["grant_type"]) {
            "refresh_token" -> form["refresh_token"] == validRefreshToken
            else -> form["code"] == validCode
        }
        if (!accepted) return json("""{"error":"invalid_grant"}""").setResponseCode(400)
        validRefreshToken = "refresh-${++issued}"
        return json(
            """{"access_token":"access-$issued","refresh_token":"$validRefreshToken","expires_in":$expiresIn}"""
        )
    }

    private fun json(body: String) =
        MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun form(body: String) = body.split('&').associate {
        val (key, value) = it.split('=', limit = 2)
        key to URLDecoder.decode(value, "UTF-8")
    }

    override fun close() = server.shutdown()
}
