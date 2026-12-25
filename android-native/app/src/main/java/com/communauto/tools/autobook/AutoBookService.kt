package com.communauto.tools.autobook

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.communauto.tools.CommunautoApp
import com.communauto.tools.MainActivity
import com.communauto.tools.R
import com.communauto.tools.data.model.FuelFilter
import com.communauto.tools.util.GeoPoint
import com.communauto.tools.util.formatDistance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/** Keeps [AutoBooker] running while the screen is off or another app is open. */
class AutoBookService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val autoBooker get() = (application as CommunautoApp).autoBooker
    private val notifications get() = getSystemService(NotificationManager::class.java)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val target = intent?.takeIf { it.action == ACTION_START }?.toTarget()
        if (target == null) {
            finish()
            return START_NOT_STICKY
        }
        createChannels()
        ServiceCompat.startForeground(
            this, SEARCH_ID, searchNotification(target),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        acquireWakeLock()

        job?.cancel()
        job = scope.launch {
            try {
                withTimeoutOrNull(MAX_DURATION_MS) { autoBooker.run(target) }
                    ?: autoBooker.giveUp("Aucun véhicule trouvé en ${MAX_DURATION_MS / 3_600_000} h")
            } finally {
                // Also when stopped: a booking may have gone through in the meantime.
                showResult(autoBooker.state.value)
            }
            finish()
        }
        // Not restarted if the system kills it: never book a car behind the user's back.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        autoBooker.stop()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun finish() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "communauto:autobook")
            .apply { acquire(MAX_DURATION_MS) }
    }

    private fun createChannels() {
        notifications.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_SEARCH, "Recherche en cours", NotificationManager.IMPORTANCE_LOW,
                ),
                NotificationChannel(
                    CHANNEL_RESULT, "Résultat de l'auto-réservation",
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        )
    }

    private fun searchNotification(target: AutoBookTarget): Notification =
        baseNotification(CHANNEL_SEARCH)
            .setContentTitle("Auto-réservation active")
            .setContentText(
                "Recherche dans un rayon de ${formatDistance(target.radiusMeters.toDouble())}"
            )
            .setOngoing(true)
            .addAction(
                0, "Arrêter",
                PendingIntent.getService(
                    this, 1, Intent(this, AutoBookService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    private fun showResult(state: AutoBookState) {
        val (title, text) = when (state) {
            is AutoBookState.Booked -> "Véhicule réservé" to
                "#${state.car.vehicle.carNo} ${state.car.vehicle.name}, " +
                "à ${formatDistance(state.car.distanceMeters)}"
            is AutoBookState.Failed -> "Auto-réservation arrêtée" to state.message
            else -> return
        }
        notifications.notify(
            RESULT_ID,
            baseNotification(CHANNEL_RESULT)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun baseNotification(channel: String) = NotificationCompat.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_stat_car)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        )

    companion object {
        private const val ACTION_START = "start"
        private const val ACTION_STOP = "stop"
        private const val CHANNEL_SEARCH = "autobook_search"
        private const val CHANNEL_RESULT = "autobook_result"
        private const val SEARCH_ID = 1
        private const val RESULT_ID = 2
        private val MAX_DURATION_MS = TimeUnit.HOURS.toMillis(3)

        fun start(context: Context, target: AutoBookTarget) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AutoBookService::class.java)
                    .setAction(ACTION_START)
                    .putExtra("lat", target.center.latitude)
                    .putExtra("lng", target.center.longitude)
                    .putExtra("radius", target.radiusMeters)
                    .putExtra("fuel", target.fuel.name)
                    .putExtra("interval", target.intervalSeconds),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AutoBookService::class.java))
        }

        private fun Intent.toTarget() = AutoBookTarget(
            center = GeoPoint(getDoubleExtra("lat", 0.0), getDoubleExtra("lng", 0.0)),
            radiusMeters = getFloatExtra("radius", 0f),
            fuel = FuelFilter.valueOf(getStringExtra("fuel") ?: FuelFilter.ALL.name),
            intervalSeconds = getIntExtra("interval", 15),
        )
    }
}
