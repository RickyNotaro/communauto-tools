package com.communauto.tools.data.auth

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The user has to sign in again: no stored credential is accepted any more. */
class LoginRequiredException(message: String = "Session Communauto expirée") : Exception(message)

data class Tokens(
    val accessToken: String,
    val refreshToken: String?,
    val expiresInSeconds: Long,
)

/**
 * Talks to Communauto's sign-in servers, the same way their web app does.
 *
 * Network trouble always surfaces as [IOException] and a refusal as
 * [LoginRequiredException], so callers never confuse "offline" with "signed out".
 */
class OidcClient(
    http: OkHttpClient,
    private val endpoints: Endpoints = Endpoints(),
) {
    private val http = http.newBuilder().followRedirects(false).build()

    /** Signing out must not hang on a slow server. */
    private val impatientHttp = this.http.newBuilder().callTimeout(5, TimeUnit.SECONDS).build()

    suspend fun exchangeCode(request: AuthRequest, code: String): Tokens = token(
        FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", request.redirectUri)
            .add("code_verifier", request.verifier)
    )

    suspend fun refresh(refreshToken: String): Tokens = token(
        FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
    )

    /**
     * Gets a new authorization code without any UI, using the identity provider's
     * own cookies left by the last interactive login (`prompt=none`).
     */
    suspend fun authorizeSilently(request: AuthRequest): String = withContext(Dispatchers.IO) {
        var url = request.url(endpoints, silent = true)
        repeat(MAX_REDIRECTS) {
            val location = http.newCall(Request.Builder().url(url).build()).execute().use {
                it.failOnServerError()
                it.header("Location")
            } ?: throw LoginRequiredException()

            AuthCallback.parse(location)?.let { callback ->
                if (callback.state != request.state || callback.code == null) {
                    throw LoginRequiredException()
                }
                return@withContext callback.code
            }
            val next = url.resolve(location)
            // Anything but another hop on the authorize endpoint is a login page.
            if (next == null || next.host != endpoints.identity.host ||
                !next.encodedPath.startsWith("/connect/")
            ) {
                throw LoginRequiredException()
            }
            url = next
        }
        throw LoginRequiredException()
    }

    /**
     * Trades the access token for `www.reservauto.net` session cookies, which the
     * booking API needs. Returns false when the token is not accepted.
     */
    suspend fun openLegacySession(accessToken: String): Boolean =
        legacyAuthCall(http, "CustomerSpaceLogin", accessToken)

    suspend fun closeLegacySession(accessToken: String): Boolean =
        legacyAuthCall(impatientHttp, "Logout", accessToken)

    suspend fun revoke(refreshToken: String) {
        withContext(Dispatchers.IO) {
            val body = FormBody.Builder()
                .add("client_id", AuthRequest.CLIENT_ID)
                .add("token", refreshToken)
                .add("token_type_hint", "refresh_token")
                .build()
            impatientHttp.newCall(
                Request.Builder().url(endpoints.identity.resolve("connect/revocation")!!)
                    .post(body).build()
            ).execute().close()
        }
    }

    /** Customer number from the REST API, for when the session cookies lack `uid`. */
    suspend fun fetchCustomerId(accessToken: String): Int? = withContext(Dispatchers.IO) {
        http.newCall(
            Request.Builder().url(endpoints.rest.resolve("api/v2/Customer")!!)
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .build()
        ).execute().use {
            it.failOnServerError()
            it.json()?.get("customerId")?.takeIf { id -> id.isJsonPrimitive }?.asInt
        }
    }

    private suspend fun token(form: FormBody.Builder): Tokens = withContext(Dispatchers.IO) {
        val body = form.add("client_id", AuthRequest.CLIENT_ID).build()
        http.newCall(
            Request.Builder().url(endpoints.identity.resolve("connect/token")!!).post(body).build()
        ).execute().use { response ->
            val json = response.json()
            if (response.isSuccessful && json?.has("access_token") == true) {
                return@use Tokens(
                    accessToken = json["access_token"].asString,
                    refreshToken = json["refresh_token"]?.takeIf { !it.isJsonNull }?.asString,
                    expiresInSeconds = json["expires_in"]?.asLong ?: 0,
                )
            }
            if (response.code == 400 && json?.get("error")?.asString == "invalid_grant") {
                throw LoginRequiredException()
            }
            throw IOException("Service de connexion indisponible (${response.code})")
        }
    }

    private suspend fun legacyAuthCall(
        client: OkHttpClient,
        method: String,
        accessToken: String,
    ): Boolean =
        withContext(Dispatchers.IO) {
            client.newCall(
                Request.Builder()
                    .url(endpoints.legacy.resolve("$LEGACY_AUTH_PATH/$method")!!)
                    .header("Authorization", "Bearer $accessToken")
                    .post("".toRequestBody("application/json".toMediaType()))
                    .build()
            ).execute().use { response ->
                if (response.code == 401) return@use false
                if (!response.isSuccessful) {
                    throw IOException("Communauto indisponible (${response.code})")
                }
                response.json()?.getAsJsonObject("d")?.get("Success")?.asBoolean == true
            }
        }

    private fun Response.failOnServerError() {
        if (code >= 500 || code == 429) throw IOException("Service de connexion indisponible ($code)")
    }

    private fun Response.json(): JsonObject? = runCatching {
        JsonParser.parseString(body?.string().orEmpty()).asJsonObject
    }.getOrNull()

    private companion object {
        const val MAX_REDIRECTS = 5
        const val LEGACY_AUTH_PATH = "WCF/Reservauto/Authentication/AuthenticationService.svc"
    }
}
