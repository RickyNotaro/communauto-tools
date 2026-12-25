package com.communauto.tools.autobook;

import android.Manifest;
import android.os.Build;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

/** JS access to {@link AutoBookService}. Emits {@code stateChange} on every scan. */
@CapacitorPlugin(
    name = "AutoBook",
    permissions = @Permission(alias = "notifications", strings = { Manifest.permission.POST_NOTIFICATIONS })
)
public class AutoBookPlugin extends Plugin {

    private final AutoBookService.Listener listener = state -> notifyListeners("stateChange", toJs(state));

    @Override
    public void load() {
        AutoBookService.setListener(listener);
    }

    @Override
    protected void handleOnDestroy() {
        AutoBookService.removeListener(listener);
    }

    /** Params: latitude, longitude, radius (m), interval (s), fuel (all, electric or gas). */
    @PluginMethod
    public void start(PluginCall call) {
        if (call.getDouble("latitude") == null || call.getDouble("longitude") == null || call.getInt("radius") == null) {
            call.reject("latitude, longitude and radius are required");
            return;
        }
        // The search also works without notifications, so a refusal does not block it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && getPermissionState("notifications") != PermissionState.GRANTED) {
            requestPermissionForAlias("notifications", call, "onNotificationPermission");
        } else {
            onNotificationPermission(call);
        }
    }

    @PermissionCallback
    private void onNotificationPermission(PluginCall call) {
        SearchArea area = new SearchArea(
            call.getDouble("latitude"),
            call.getDouble("longitude"),
            call.getInt("radius"),
            SearchArea.Fuel.parse(call.getString("fuel"))
        );
        AutoBookService.start(getContext(), area, call.getInt("interval", AutoBookService.MIN_INTERVAL_SECONDS));
        call.resolve(toJs(AutoBookService.state()));
    }

    @PluginMethod
    public void stop(PluginCall call) {
        AutoBookService.stop(getContext());
        call.resolve();
    }

    @PluginMethod
    public void getState(PluginCall call) {
        call.resolve(toJs(AutoBookService.state()));
    }

    private static JSObject toJs(AutoBookService.State state) {
        JSObject result = new JSObject();
        result.put("active", state.active());
        result.put("scans", state.scans());
        result.put("status", state.status() == null ? JSObject.NULL : state.status().name());
        result.put("message", state.message() == null ? JSObject.NULL : state.message());
        return result;
    }
}
