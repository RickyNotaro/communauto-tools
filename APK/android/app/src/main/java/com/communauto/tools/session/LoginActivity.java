package com.communauto.tools.session;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.communauto.tools.R;

/**
 * Communauto's own sign-in page, in a screen that closes itself once the session exists.
 *
 * <p>The credentials are typed on Communauto's site; the app never sees them.
 */
public class LoginActivity extends AppCompatActivity {

    private WebView webView;
    private View errorView;
    private LoginFlow flow;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        View root = findViewById(R.id.login_root);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            Insets area = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime()
            );
            view.setPadding(area.left, area.top, area.right, area.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
        // White icons on the blue toolbar
        WindowInsetsControllerCompat bars = WindowCompat.getInsetsController(getWindow(), root);
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(false);

        Toolbar toolbar = findViewById(R.id.login_toolbar);
        toolbar.setNavigationOnClickListener(v -> cancel());

        webView = findViewById(R.id.login_webview);
        errorView = findViewById(R.id.login_error);
        ProgressBar progress = findViewById(R.id.login_progress);
        findViewById(R.id.login_retry).setOnClickListener(v -> {
            errorView.setVisibility(View.GONE);
            webView.loadUrl(Endpoints.loginUrl());
        });

        webView.setWebChromeClient(
            new WebChromeClient() {
                @Override
                public void onProgressChanged(WebView view, int newProgress) {
                    progress.setProgress(newProgress);
                    progress.setVisibility(newProgress < 100 ? View.VISIBLE : View.INVISIBLE);
                }
            }
        );
        webView.setWebViewClient(new Client());

        getOnBackPressedDispatcher().addCallback(
            this,
            new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    if (webView.canGoBack()) webView.goBack();
                    else cancel();
                }
            }
        );

        flow = new LoginFlow(webView, () -> {
            setResult(RESULT_OK);
            finish();
        });
        flow.start();
    }

    @Override
    protected void onDestroy() {
        flow.destroy();
        super.onDestroy();
    }

    private void cancel() {
        setResult(RESULT_CANCELED);
        finish();
    }

    private class Client extends WebViewClient {

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            Uri uri = request.getUrl();
            if (!request.isForMainFrame() || Endpoints.isTrusted(uri)) return false;
            openExternally(uri);
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            flow.onPageFinished(url);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) errorView.setVisibility(View.VISIBLE);
        }
    }

    private void openExternally(Uri uri) {
        String scheme = uri.getScheme();
        if (!"https".equals(scheme) && !"mailto".equals(scheme) && !"tel".equals(scheme)) return;
        try {
            startActivity(new Intent("tel".equals(scheme) ? Intent.ACTION_DIAL : Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException ignored) {
            // No app for this link: stay on the sign-in page.
        }
    }
}
