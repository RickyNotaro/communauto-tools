package com.communauto.tools.ui.screen

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.communauto.tools.ui.component.openExternally
import com.communauto.tools.viewmodel.LoginAttempt

/** Communauto's own sign-in page. The password never passes through this app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    attempt: LoginAttempt,
    onNavigation: (String?) -> Boolean,
    onWebError: (String) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Connexion à Communauto") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Fermer")
                    }
                },
            )
        },
    ) { padding ->
        val content = Modifier.fillMaxSize().padding(padding)
        when {
            attempt.error != null -> Centered(content) {
                BackHandler(onBack = onClose)
                Text(attempt.error, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onRetry) { Text("Réessayer") }
            }
            attempt.finishing -> Centered(content) {
                // Too late to go back: the code is being exchanged.
                BackHandler {}
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Ouverture de votre session…", style = MaterialTheme.typography.bodyLarge)
            }
            else -> key(attempt.request.state) {
                LoginWebView(attempt.url, onNavigation, onWebError, onClose, content)
            }
        }
    }
}

@Composable
private fun Centered(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
private fun LoginWebView(
    url: String,
    onNavigation: (String?) -> Boolean,
    onWebError: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    BackHandler {
        webView?.takeIf { it.canGoBack() }?.goBack() ?: onClose()
    }

    Column(modifier.imePadding()) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        AndroidView(
            factory = { context ->
                createWebView(context, onNavigation, onWebError) { loading = it }
                    .also { webView = it; it.loadUrl(url) }
            },
            onRelease = {
                it.stopLoading()
                it.destroy()
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createWebView(
    context: Context,
    onNavigation: (String?) -> Boolean,
    onWebError: (String) -> Unit,
    onLoading: (Boolean) -> Unit,
) = WebView(context).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    // Their identity check and CAPTCHA run in frames from other domains.
    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (!request.isForMainFrame) return false
            if (onNavigation(request.url.toString())) return true
            if (isLoginPage(request.url)) return false
            // Never show an unrelated site where the user expects to type a password.
            if (request.url.scheme == "https") context.openExternally(request.url)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            // Some WebViews do not report the redirect that follows a form submission.
            if (onNavigation(url)) view.stopLoading() else onLoading(true)
        }

        override fun onPageFinished(view: WebView, url: String?) = onLoading(false)

        override fun onReceivedError(
            view: WebView, request: WebResourceRequest, error: WebResourceError,
        ) {
            if (request.isForMainFrame && error.errorCode in NETWORK_ERRORS) {
                onWebError("Impossible de joindre Communauto. Vérifiez votre connexion Internet.")
            }
        }

        // Android may kill the page's process to free memory, for example while the user
        // fetches a code from their email. Unhandled, that would close the whole app.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onWebError("La page de connexion s'est fermée. Réessayez.")
            return true
        }
    }
}

private val NETWORK_ERRORS = setOf(
    WebViewClient.ERROR_HOST_LOOKUP,
    WebViewClient.ERROR_CONNECT,
    WebViewClient.ERROR_TIMEOUT,
    WebViewClient.ERROR_IO,
)

private val LOGIN_DOMAINS = listOf("reservauto.net", "communauto.com", "authsignal.com")

internal fun isLoginPage(uri: Uri): Boolean {
    val host = uri.host ?: return false
    return uri.scheme == "https" && LOGIN_DOMAINS.any { host == it || host.endsWith(".$it") }
}
