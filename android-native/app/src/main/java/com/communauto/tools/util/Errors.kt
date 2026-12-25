package com.communauto.tools.util

import com.communauto.tools.data.auth.LoginRequiredException
import retrofit2.HttpException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** What to tell the user about a failed request. */
fun Throwable.userMessage(): String = when (this) {
    is LoginRequiredException -> "Session expirée. Reconnectez-vous à Communauto."
    is UnknownHostException, is ConnectException -> "Pas de connexion Internet"
    is SocketTimeoutException -> "Communauto ne répond pas. Réessayez."
    is HttpException -> "Communauto a refusé la demande (${code()})"
    else -> message ?: "Une erreur est survenue"
}
