package com.communauto.tools.data.auth

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

sealed interface AuthState {
    /** The stored session has not been read yet. */
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class SignedIn(val customerId: Int, val branch: Branch) : AuthState

    /** Was signed in, but Communauto now wants the password again. */
    data class Expired(val customerId: Int, val branch: Branch) : AuthState
}

/** The identity to use for one authenticated API call. */
data class Customer(val id: Int, val branchId: Int)

/**
 * Keeps the user signed in to Communauto.
 *
 * Three credentials are involved, each one able to recreate the previous:
 *  1. `www.reservauto.net` cookies, required by the booking API, recreated from
 *  2. the OAuth access token, renewed with a single-use refresh token, or from
 *  3. the identity provider's own cookies (`prompt=none`).
 *
 * Only when the third is refused is the user asked to sign in again. Being
 * offline never signs anyone out.
 */
class SessionManager(
    private val oidc: OidcClient,
    private val store: SessionStore,
    private val cookies: WebCookies,
    private val endpoints: Endpoints = Endpoints(),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()
    private var session: StoredSession? = null

    /** Bumped every time the legacy cookies are recreated. */
    private var generation = 0

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state = _state.asStateFlow()

    /** Region whose vehicles should be shown. */
    val branch: Branch
        get() = when (val s = _state.value) {
            is AuthState.SignedIn -> s.branch
            is AuthState.Expired -> s.branch
            else -> Branch.QUEBEC
        }

    /** Reads the stored session. Safe to call repeatedly and does not use the network. */
    suspend fun restore() = locked { ensureLoaded() }

    suspend fun completeLogin(request: AuthRequest, code: String) = locked {
        val tokens = oidc.exchangeCode(request, code)
        if (!oidc.openLegacySession(tokens.accessToken)) {
            throw IOException("Communauto n'a pas ouvert la session. Réessayez.")
        }
        generation++
        val customerId = customerIdFromCookies()
            ?: oidc.fetchCustomerId(tokens.accessToken)
            ?: throw IOException("Numéro de client introuvable. Réessayez.")
        update(tokens.toSession(customerId, request.branch.id, previousRefreshToken = null))
        cookies.flush()
    }

    /**
     * Runs [block] with a live session, renewing it before the call if it is about
     * to expire and once more if the server answers 401.
     */
    suspend fun <T> authorized(block: suspend (Customer) -> T): T {
        val seen = locked {
            val current = requireSession()
            if (current.accessTokenExpiresAt - now() < EXPIRY_MARGIN_MS) renew(current)
            generation
        }
        return try {
            block(currentCustomer())
        } catch (e: HttpException) {
            if (e.code() != 401) throw e
            // Someone else may have reopened the session while this call was in flight.
            locked { if (generation == seen) reopen(requireSession()) }
            block(currentCustomer())
        }
    }

    /**
     * Renews the session if it has not been for [maxAgeMs]. Communauto drops
     * refresh tokens left unused for two hours, so this has to run regularly.
     */
    suspend fun keepAlive(maxAgeMs: Long = KEEP_ALIVE_MS) = locked {
        ensureLoaded()
        val current = session?.takeIf { it.accessToken != null } ?: return@locked
        if (now() - current.renewedAt >= maxAgeMs) renew(current)
    }

    suspend fun signOut() = locked {
        ensureLoaded()
        val old = session
        session = null
        store.clear()
        // Best effort: the user is signed out on this phone whatever the server says.
        old?.accessToken?.let { runCatching { oidc.closeLegacySession(it) } }
        old?.refreshToken?.let { runCatching { oidc.revoke(it) } }
        cookies.clear()
        // Last, so that a new login cannot start and have its cookies wiped.
        _state.value = AuthState.SignedOut
    }

    // --- Everything below runs with the mutex held ---

    /**
     * Not cancellable: refresh tokens are single-use, so abandoning a renewal
     * between the server's answer and the save would lose the session.
     */
    private suspend fun <T> locked(block: suspend () -> T): T =
        withContext(NonCancellable + Dispatchers.IO) { mutex.withLock { block() } }

    private fun ensureLoaded() {
        if (_state.value != AuthState.Loading) return
        session = store.load()
        publish()
    }

    private fun requireSession(): StoredSession {
        ensureLoaded()
        return session?.takeIf { it.accessToken != null } ?: throw LoginRequiredException()
    }

    private fun currentCustomer(): Customer =
        session?.let { Customer(it.customerId, it.branchId) } ?: throw LoginRequiredException()

    /** The legacy cookies died: recreate them, with a new token if this one is refused. */
    private suspend fun reopen(current: StoredSession) {
        if (oidc.openLegacySession(current.accessToken!!)) {
            generation++
            cookies.flush()
        } else {
            renew(current)
        }
    }

    private suspend fun renew(current: StoredSession) {
        try {
            val tokens = refreshOrSignInSilently(current)
            // Saved before anything else can fail: the old refresh token is spent.
            val renewed = tokens.toSession(
                current.customerId, current.branchId, current.refreshToken,
            )
            update(renewed)
            // Refused right after a renewal: their booking server is at fault, not the
            // login, so keep the tokens and let the next call try again.
            if (!oidc.openLegacySession(tokens.accessToken)) {
                throw IOException("Communauto n'a pas rouvert la session. Réessayez.")
            }
            generation++
            cookies.flush()
        } catch (e: LoginRequiredException) {
            update(current.copy(accessToken = null, refreshToken = null))
            throw e
        }
    }

    private suspend fun refreshOrSignInSilently(current: StoredSession): Tokens {
        current.refreshToken?.let { refreshToken ->
            try {
                return oidc.refresh(refreshToken)
            } catch (_: LoginRequiredException) {
                // Expired or already used; the identity provider may still know us.
            }
        }
        val request = AuthRequest(Branch.fromId(current.branchId))
        return oidc.exchangeCode(request, oidc.authorizeSilently(request))
    }

    private fun Tokens.toSession(customerId: Int, branchId: Int, previousRefreshToken: String?) =
        StoredSession(
            customerId = customerId,
            branchId = branchId,
            accessToken = accessToken,
            refreshToken = refreshToken ?: previousRefreshToken,
            accessTokenExpiresAt = now() + expiresInSeconds * 1000,
            renewedAt = now(),
        )

    private fun update(new: StoredSession) {
        session = new
        store.save(new)
        publish()
    }

    private fun publish() {
        val s = session
        _state.value = when {
            s == null -> AuthState.SignedOut
            s.accessToken == null -> AuthState.Expired(s.customerId, Branch.fromId(s.branchId))
            else -> AuthState.SignedIn(s.customerId, Branch.fromId(s.branchId))
        }
    }

    private fun customerIdFromCookies(): Int? =
        cookies.get(endpoints.legacy.toString())
            ?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.startsWith("uid=") }
            ?.removePrefix("uid=")
            ?.toIntOrNull()

    private companion object {
        const val EXPIRY_MARGIN_MS = 5 * 60_000L
        const val KEEP_ALIVE_MS = 30 * 60_000L
    }
}
