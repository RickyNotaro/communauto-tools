package com.communauto.tools.session;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Renews an expired session in a WebView that is never shown.
 *
 * <p>Works as long as Communauto still recognises the user. If it asks for credentials (or for a
 * Cloudflare check), this gives up and the user has to go through {@link LoginActivity}.
 */
public final class SilentLogin {

    public interface Callback {
        void onResult(boolean renewed);
    }

    private static final long TIMEOUT_MS = 30_000;
    /** Time the identity provider gets to redirect back by itself before we call it a prompt. */
    private static final long PROMPT_GRACE_MS = 5_000;

    // Only touched on the main thread. Concurrent callers share a single attempt.
    @SuppressLint("StaticFieldLeak") // Built with the application context, and always released.
    private static SilentLogin running;

    private final List<Callback> callbacks = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = () -> finish(false);
    private final LoginFlow flow;

    private SilentLogin(Context context) {
        WebView webView = new WebView(context);
        flow = new LoginFlow(webView, () -> finish(true));
        webView.setWebViewClient(new Client());
    }

    /** Must be called on the main thread. */
    public static void renew(Context context, Callback callback) {
        if (running == null) {
            running = new SilentLogin(context.getApplicationContext());
            running.callbacks.add(callback);
            running.handler.postDelayed(running.giveUp, TIMEOUT_MS);
            running.flow.start();
        } else {
            running.callbacks.add(callback);
        }
    }

    /** Same as {@link #renew}, for background threads. */
    public static boolean renewBlocking(Context context) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean result = new AtomicBoolean();
        new Handler(Looper.getMainLooper()).post(() ->
            renew(context, renewed -> {
                result.set(renewed);
                done.countDown();
            })
        );
        return done.await(TIMEOUT_MS + 5_000, TimeUnit.MILLISECONDS) && result.get();
    }

    private void finish(boolean renewed) {
        if (running != this) return;
        running = null;
        handler.removeCallbacksAndMessages(null);
        // Not from inside a WebView callback: destroying it there is not allowed.
        handler.post(flow::destroy);
        for (Callback callback : callbacks) callback.onResult(renewed);
    }

    private class Client extends WebViewClient {

        private final Runnable prompted = () -> finish(false);

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return request.isForMainFrame() && !Endpoints.isTrusted(request.getUrl());
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            flow.onPageFinished(url);
            handler.removeCallbacks(prompted);
            if (url != null && Endpoints.isIdentityProvider(Uri.parse(url))) handler.postDelayed(prompted, PROMPT_GRACE_MS);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) finish(false);
        }
    }
}
