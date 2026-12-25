package com.communauto.tools.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.communauto.tools.CommunautoApp
import com.communauto.tools.data.auth.LoginRequiredException
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Renews the Communauto session while the app is closed, so it is ready when opened. */
class KeepSessionAliveWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        (applicationContext as CommunautoApp).session.keepAlive()
        Result.success()
    } catch (_: IOException) {
        Result.retry()
    } catch (_: LoginRequiredException) {
        Result.success() // The app shows that the session has expired; retrying cannot help.
    }

    companion object {
        private const val NAME = "keep-session-alive"

        fun schedule(context: Context) {
            // Hourly, because refresh tokens die after two idle hours.
            val request = PeriodicWorkRequestBuilder<KeepSessionAliveWorker>(1, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(NAME)
        }
    }
}
