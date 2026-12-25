package com.communauto.tools.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.communauto.tools.CommunautoApp
import com.communauto.tools.data.auth.AuthCallback
import com.communauto.tools.data.auth.AuthRequest
import com.communauto.tools.data.auth.Branch
import com.communauto.tools.data.auth.Endpoints
import com.communauto.tools.data.auth.LoginRequiredException
import com.communauto.tools.util.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/** A login in progress. The WebView is rebuilt whenever [request] changes. */
data class LoginAttempt(
    val request: AuthRequest,
    val finishing: Boolean = false,
    val error: String? = null,
) {
    val url: String get() = request.url(Endpoints()).toString()
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    private val session = (application as CommunautoApp).session

    val state = session.state

    private val _login = MutableStateFlow<LoginAttempt?>(null)
    val login = _login.asStateFlow()

    private val _signingOut = MutableStateFlow(false)
    val signingOut = _signingOut.asStateFlow()

    private var restarts = 0

    fun startLogin() {
        restarts = 0
        _login.value = LoginAttempt(AuthRequest(session.branch))
    }

    fun cancelLogin() {
        _login.value = null
    }

    fun onWebError(message: String) {
        _login.value = _login.value?.takeIf { !it.finishing }?.copy(error = message) ?: return
    }

    /** Returns true if [url] is the end of the login and must not be loaded. */
    fun onNavigation(url: String?): Boolean {
        val callback = AuthCallback.parse(url) ?: return false
        val attempt = _login.value ?: return true
        if (attempt.finishing) return true

        when {
            // Changing region or resetting the password makes their site start a login
            // of its own. By now the user is signed in there, so ours goes straight through.
            callback.state != attempt.request.state -> restart(callback.branch)
            callback.code != null -> finish(attempt, callback.code)
            else -> onWebError("Communauto a refusé la connexion (${callback.error})")
        }
        return true
    }

    private fun restart(branch: Branch) {
        if (++restarts > 2) onWebError("La connexion n'a pas abouti. Réessayez.")
        else _login.value = LoginAttempt(AuthRequest(branch))
    }

    private fun finish(attempt: LoginAttempt, code: String) {
        _login.value = attempt.copy(finishing = true, error = null)
        viewModelScope.launch {
            _login.value = try {
                session.completeLogin(attempt.request, code)
                null
            } catch (e: CancellationException) {
                throw e
            } catch (_: LoginRequiredException) {
                attempt.copy(error = "La connexion n'a pas abouti. Réessayez.")
            } catch (e: Exception) {
                attempt.copy(error = e.userMessage())
            }
        }
    }

    /** Renews the session in the background when the app comes back on screen. */
    fun onForeground() {
        viewModelScope.launch {
            // Offline or expired: `state` tells the user what matters.
            runCatching { session.keepAlive() }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            _signingOut.value = true
            session.signOut()
            _signingOut.value = false
        }
    }
}
