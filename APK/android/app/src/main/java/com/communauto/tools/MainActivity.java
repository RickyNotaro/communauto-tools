package com.communauto.tools;

import android.os.Bundle;
import android.webkit.WebView;
import androidx.activity.OnBackPressedCallback;
import com.communauto.tools.autobook.AutoBookPlugin;
import com.communauto.tools.session.CommunautoSessionPlugin;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        registerPlugin(CommunautoSessionPlugin.class);
        registerPlugin(AutoBookPlugin.class);
        super.onCreate(savedInstanceState);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                WebView webView = getBridge().getWebView();
                if (webView.canGoBack()) {
                    webView.goBack();
                } else {
                    // Leave without destroying the activity, so coming back is instant.
                    moveTaskToBack(true);
                }
            }
        });
    }
}
