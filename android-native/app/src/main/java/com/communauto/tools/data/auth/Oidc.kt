package com.communauto.tools.data.auth

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Communauto regions that offer FLEX vehicles. [id] is the API's `BranchID`. */
enum class Branch(val id: Int, val urlPart: String, val label: String) {
    QUEBEC(1, "quebec", "Québec"),
    ONTARIO(2, "ontario", "Ontario"),
    ATLANTIC(3, "atlantic", "Atlantique"),
    ALBERTA(10, "alberta", "Alberta");

    companion object {
        fun fromId(id: Int): Branch = entries.find { it.id == id } ?: QUEBEC
        fun fromHost(host: String): Branch? =
            entries.find { host == "${it.urlPart}.client.reservauto.net" }
    }
}

/** Servers involved in signing in. Overridable so tests can point at a local server. */
data class Endpoints(
    val identity: HttpUrl = "https://foidentityprovider.reservauto.net/".toHttpUrl(),
    val legacy: HttpUrl = "https://www.reservauto.net/".toHttpUrl(),
    val rest: HttpUrl = "https://restapifrontoffice.reservauto.net/".toHttpUrl(),
)

/**
 * One OAuth authorization attempt (authorization code + PKCE).
 *
 * Uses the public client of Communauto's own web app, so the redirect URI has to
 * be that site's callback. The page is never loaded: the WebView hands us the URL.
 */
data class AuthRequest(
    val branch: Branch,
    val state: String = randomToken(),
    val verifier: String = randomToken(),
) {
    val redirectUri: String
        get() = "https://${branch.urlPart}.client.reservauto.net$CALLBACK_PATH?branchId=${branch.id}"

    fun url(endpoints: Endpoints, silent: Boolean = false): HttpUrl =
        endpoints.identity.newBuilder("connect/authorize")!!
            .addQueryParameter("client_id", CLIENT_ID)
            .addQueryParameter("redirect_uri", redirectUri)
            .addQueryParameter("response_type", "code")
            .addQueryParameter("response_mode", "query")
            .addQueryParameter("scope", SCOPE)
            .addQueryParameter("state", state)
            .addQueryParameter("code_challenge", challenge(verifier))
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("acr_values", "tenant:${branch.id}")
            .addQueryParameter("branch_id", branch.id.toString())
            .addQueryParameter("ui_locales", "fr-CA")
            .apply { if (silent) addQueryParameter("prompt", "none") }
            .build()

    companion object {
        const val CLIENT_ID = "CustomerSpaceClient"
        private const val SCOPE =
            "openid profile reservautofrontofficerestapi communautorestapi offline_access"

        fun challenge(verifier: String): String =
            base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
    }
}

private const val CALLBACK_PATH = "/signin-callback"

/** What the identity provider sent back to the callback URL. */
data class AuthCallback(
    val branch: Branch,
    val state: String?,
    val code: String?,
    val error: String?,
) {
    companion object {
        /** Returns null when [url] is not a sign-in callback. */
        fun parse(url: String?): AuthCallback? {
            val parsed = url?.toHttpUrlOrNull() ?: return null
            if (!parsed.isHttps || parsed.encodedPath != CALLBACK_PATH) return null
            val branch = Branch.fromHost(parsed.host) ?: return null
            return AuthCallback(
                branch = branch,
                state = parsed.queryParameter("state"),
                code = parsed.queryParameter("code"),
                error = parsed.queryParameter("error"),
            )
        }
    }
}

private fun randomToken(): String =
    base64Url(ByteArray(32).also { SecureRandom().nextBytes(it) })

private fun base64Url(bytes: ByteArray): String =
    Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
