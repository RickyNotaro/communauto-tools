package com.communauto.tools.data.auth

import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.Response
import kotlin.coroutines.resume

/** The cookie jar shared by the login WebView and the API client. */
interface WebCookies {
    /** `Cookie` header value for [url], or null. */
    fun get(url: String): String?

    /** Stores a raw `Set-Cookie` header received from [url]. */
    fun set(url: String, setCookie: String)

    /** Writes cookies to disk now rather than at the system's convenience. */
    fun flush()

    suspend fun clear()
}

class AndroidWebCookies : WebCookies {
    private val manager by lazy { CookieManager.getInstance() }

    override fun get(url: String): String? = manager.getCookie(url)
    override fun set(url: String, setCookie: String) = manager.setCookie(url, setCookie)
    override fun flush() = manager.flush()

    override suspend fun clear() = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { done ->
            manager.removeAllCookies { done.resume(Unit) }
        }
        manager.flush()
        WebStorage.getInstance().deleteAllData()
    }
}

/**
 * Bridges OkHttp to [WebCookies]. Works on raw headers, unlike a `CookieJar`,
 * so attributes OkHttp does not model (`SameSite`) survive the round trip.
 * Must be a *network* interceptor to see every redirect hop.
 */
class WebCookieInterceptor(private val cookies: WebCookies) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val url = chain.request().url.toString()
        val header = cookies.get(url)
        val request = if (header.isNullOrEmpty()) chain.request() else
            chain.request().newBuilder().header("Cookie", header).build()
        val response = chain.proceed(request)
        response.headers("Set-Cookie").forEach { cookies.set(url, it) }
        return response
    }
}
