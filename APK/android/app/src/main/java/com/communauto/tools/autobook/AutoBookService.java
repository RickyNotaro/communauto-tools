package com.communauto.tools.autobook;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.text.format.DateFormat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import com.communauto.tools.MainActivity;
import com.communauto.tools.R;
import com.communauto.tools.autobook.AutoBooker.Outcome;
import com.communauto.tools.autobook.AutoBooker.Status;
import com.communauto.tools.session.CommunautoSession;
import com.communauto.tools.session.Endpoints;
import com.communauto.tools.session.SilentLogin;
import java.util.Date;

/**
 * Scans and books in the background.
 *
 * <p>A foreground service, because Android freezes the WebView (and its timers) shortly after the
 * app leaves the screen.
 */
public class AutoBookService extends Service {

    /** Snapshot shown in the app. */
    public record State(boolean active, int scans, Status status, String message) {}

    interface Listener {
        void onStateChanged(State state);
    }

    static final String EXTRA_LATITUDE = "latitude";
    static final String EXTRA_LONGITUDE = "longitude";
    static final String EXTRA_RADIUS = "radius";
    static final String EXTRA_INTERVAL = "interval";
    static final String EXTRA_FUEL = "fuel";
    private static final String EXTRA_DEADLINE = "deadline";
    private static final String ACTION_STOP = "com.communauto.tools.STOP_AUTOBOOK";

    static final int MIN_INTERVAL_SECONDS = 15;
    private static final long MAX_DURATION_MS = 3 * 60 * 60_000L;

    private static final String CHANNEL_SCAN = "autobook_scan";
    private static final String CHANNEL_RESULT = "autobook_result";
    private static final int NOTIFICATION_SCAN = 9001;
    private static final int NOTIFICATION_RESULT = 9002;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile State state = new State(false, 0, null, null);
    private static volatile Listener listener;

    private Thread worker;
    private PowerManager.WakeLock wakeLock;

    static State state() {
        return state;
    }

    static void setListener(Listener newListener) {
        listener = newListener;
    }

    /** No-op when another listener took over, e.g. if the app was reopened before the old activity died. */
    static void removeListener(Listener oldListener) {
        if (listener == oldListener) listener = null;
    }

    static void start(Context context, SearchArea area, int intervalSeconds) {
        Intent intent = new Intent(context, AutoBookService.class)
            .putExtra(EXTRA_LATITUDE, area.latitude())
            .putExtra(EXTRA_LONGITUDE, area.longitude())
            .putExtra(EXTRA_RADIUS, area.radius())
            .putExtra(EXTRA_FUEL, area.fuel().name())
            .putExtra(EXTRA_INTERVAL, Math.max(MIN_INTERVAL_SECONDS, intervalSeconds))
            .putExtra(EXTRA_DEADLINE, System.currentTimeMillis() + MAX_DURATION_MS);
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_RESULT);
        publish(new State(true, 0, Status.SEARCHING, "Démarrage…"));
        ContextCompat.startForegroundService(context, intent);
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, AutoBookService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        createChannels();
        wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "communauto:autobook");
        wakeLock.setReferenceCounted(false);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
        long deadline = intent.getLongExtra(EXTRA_DEADLINE, 0);
        ServiceCompat.startForeground(this, NOTIFICATION_SCAN, scanNotification("Démarrage…", deadline), type);
        wakeLock.acquire(MAX_DURATION_MS);

        SearchArea area = new SearchArea(
            intent.getDoubleExtra(EXTRA_LATITUDE, 0),
            intent.getDoubleExtra(EXTRA_LONGITUDE, 0),
            intent.getIntExtra(EXTRA_RADIUS, 0),
            SearchArea.Fuel.valueOf(intent.getStringExtra(EXTRA_FUEL))
        );
        long intervalMs = intent.getIntExtra(EXTRA_INTERVAL, MIN_INTERVAL_SECONDS) * 1000L;

        if (worker != null) worker.interrupt();
        worker = new Thread(() -> run(area, intervalMs, deadline), "autobook");
        worker.start();
        // If Android kills the process, carry on with the same request (and the same deadline).
        return START_REDELIVER_INTENT;
    }

    private void run(SearchArea area, long intervalMs, long deadline) {
        CommunautoApi api = new CommunautoApi(Endpoints.apiBase(), CommunautoSession::cookieHeader);
        AutoBooker booker = new AutoBooker(api, new ServiceSession(), area);
        Outcome outcome;
        try {
            while (true) {
                outcome = booker.scan(System.currentTimeMillis());
                if (Thread.currentThread().isInterrupted()) return;
                if (outcome.isFinal()) break;
                if (System.currentTimeMillis() + intervalMs > deadline) {
                    outcome = new Outcome(Status.FAILED, "Aucun véhicule trouvé après 3 heures de recherche.", null);
                    break;
                }
                publish(new State(true, booker.scans(), outcome.status(), outcome.message()));
                getSystemService(NotificationManager.class).notify(NOTIFICATION_SCAN, scanNotification(outcome.message(), deadline));
                Thread.sleep(intervalMs);
            }
        } catch (InterruptedException e) {
            return; // Stopped or replaced by a newer request.
        }
        publish(new State(false, booker.scans(), outcome.status(), outcome.message()));
        getSystemService(NotificationManager.class).notify(NOTIFICATION_RESULT, resultNotification(outcome));
        stopSelf();
    }

    private class ServiceSession implements AutoBooker.Session {

        @Override
        public Integer uid() {
            return CommunautoSession.uid();
        }

        @Override
        public boolean renew() throws InterruptedException {
            return SilentLogin.renewBlocking(AutoBookService.this);
        }
    }

    @Override
    public void onDestroy() {
        if (worker != null) worker.interrupt();
        wakeLock.release();
        State last = state;
        if (last.active()) publish(new State(false, last.scans(), null, null));
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private static void publish(State newState) {
        state = newState;
        MAIN.post(() -> {
            Listener current = listener;
            if (current != null) current.onStateChanged(newState);
        });
    }

    // --- Notifications ---

    private void createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(
            new NotificationChannel(CHANNEL_SCAN, getString(R.string.channel_scan), NotificationManager.IMPORTANCE_LOW)
        );
        manager.createNotificationChannel(
            new NotificationChannel(CHANNEL_RESULT, getString(R.string.channel_result), NotificationManager.IMPORTANCE_HIGH)
        );
    }

    private Notification scanNotification(String text, long deadline) {
        PendingIntent stop = PendingIntent.getService(
            this,
            0,
            new Intent(this, AutoBookService.class).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        );
        return new NotificationCompat.Builder(this, CHANNEL_SCAN)
            .setSmallIcon(R.drawable.ic_stat_directions_car)
            .setContentTitle(getString(R.string.autobook_scanning))
            .setContentText(text)
            .setSubText(getString(R.string.autobook_until, DateFormat.getTimeFormat(this).format(new Date(deadline))))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp())
            .addAction(0, getString(R.string.autobook_stop), stop)
            .build();
    }

    private Notification resultNotification(Outcome outcome) {
        boolean booked = outcome.status() == Status.BOOKED;
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_RESULT)
            .setSmallIcon(R.drawable.ic_stat_directions_car)
            .setContentTitle(getString(booked ? R.string.autobook_booked : R.string.autobook_stopped))
            .setContentText(outcome.message())
            .setStyle(new NotificationCompat.BigTextStyle().bigText(outcome.message()))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp());
        if (booked) {
            Vehicle vehicle = outcome.vehicle();
            String point = vehicle.latitude() + "," + vehicle.longitude();
            Intent map = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + point + "?q=" + point)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            builder.addAction(0, getString(R.string.autobook_directions), PendingIntent.getActivity(this, 1, map, PendingIntent.FLAG_IMMUTABLE));
        }
        return builder.build();
    }

    private PendingIntent openApp() {
        Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }
}
