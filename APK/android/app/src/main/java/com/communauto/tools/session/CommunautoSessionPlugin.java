package com.communauto.tools.session;

import android.app.Activity;
import android.content.Intent;
import androidx.activity.result.ActivityResult;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;

/** JS access to the session. Only the customer ID crosses the bridge, never the cookies. */
@CapacitorPlugin(name = "CommunautoSession")
public class CommunautoSessionPlugin extends Plugin {

    /** Resolves with {@code { uid: number | null }}. */
    @PluginMethod
    public void getSession(PluginCall call) {
        resolve(call);
    }

    /** Opens the sign-in screen. Resolves with a null uid when the user backs out. */
    @PluginMethod
    public void login(PluginCall call) {
        startActivityForResult(call, new Intent(getContext(), LoginActivity.class), "onLoginResult");
    }

    @ActivityCallback
    private void onLoginResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() == Activity.RESULT_OK) resolve(call);
        else resolve(call, null);
    }

    /** Tries to renew the session without the user. Resolves with a null uid when that fails. */
    @PluginMethod
    public void renew(PluginCall call) {
        getActivity().runOnUiThread(() ->
            SilentLogin.renew(getContext(), renewed -> {
                if (renewed) resolve(call);
                else resolve(call, null);
            })
        );
    }

    @PluginMethod
    public void logout(PluginCall call) {
        getActivity().runOnUiThread(() -> CommunautoSession.signOut(call::resolve));
    }

    private void resolve(PluginCall call) {
        resolve(call, CommunautoSession.uid());
    }

    private void resolve(PluginCall call, Integer uid) {
        JSObject result = new JSObject();
        result.put("uid", uid == null ? JSObject.NULL : uid);
        call.resolve(result);
    }
}
