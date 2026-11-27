package com.homehub.widget.system

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.homehub.widget.data.LocationHelper
import com.homehub.widget.data.Prefs
import com.homehub.widget.data.WeatherRepository
import com.homehub.widget.widget.HomeHubWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object WidgetUpdater {
    private const val TAG = "HomeHubUpdater"
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    suspend fun hasWidgets(context: Context): Boolean =
        GlanceAppWidgetManager(context).getGlanceIds(HomeHubWidget::class.java).isNotEmpty()

    /** Re-reads all data sources and redraws every placed widget. */
    suspend fun update(context: Context) {
        try {
            val ids = GlanceAppWidgetManager(context).getGlanceIds(HomeHubWidget::class.java)
            val widget = HomeHubWidget()
            ids.forEach { id ->
                updateAppWidgetState(context, id) { it[HomeHubWidget.VERSION] = (it[HomeHubWidget.VERSION] ?: 0L) + 1 }
                widget.update(context, id)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Widget update failed", e)
        }
    }

    fun updateAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { update(app) }
    }

    /** Runs [block] off the main thread while keeping a broadcast receiver alive. */
    fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }
}

object Scheduler {
    private const val PERIODIC = "weather-periodic"
    private const val NOW = "weather-now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun start(context: Context) {
        val request = PeriodicWorkRequestBuilder<WeatherWorker>(30, TimeUnit.MINUTES)
            .setConstraints(network)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
        Ticker.schedule(context)
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
        Ticker.cancel(context)
    }

    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<WeatherWorker>()
            .setConstraints(network)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }
}

class WeatherWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        // Without background location the request would just time out: reuse the last saved position instead.
        val ok = WeatherRepository.refresh(ctx, allowLocationRequest = LocationHelper.hasBackgroundPermission(ctx))
        Prefs.setRefreshing(ctx, false)
        WidgetUpdater.update(ctx)
        return if (ok || runAttemptCount >= 2) Result.success() else Result.retry()
    }
}

/** Redraws the widget once per minute (only while the device is awake) for relative times. */
object Ticker {
    private fun intent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, TickReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val now = System.currentTimeMillis()
        val next = (now / 60_000 + 1) * 60_000 + 500
        am.set(AlarmManager.RTC, next, intent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent(context))
    }
}

class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        with(WidgetUpdater) {
            runAsync {
                if (hasWidgets(context)) {
                    Ticker.schedule(context)
                    update(context)
                }
            }
        }
    }
}

class SystemEventsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        with(WidgetUpdater) {
            runAsync {
                if (!hasWidgets(context)) return@runAsync
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        Scheduler.start(context)
                        Scheduler.refreshNow(context)
                    }
                    Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_LOCALE_CHANGED -> Scheduler.refreshNow(context)
                    Intent.ACTION_TIME_CHANGED -> Ticker.schedule(context)
                }
                update(context)
            }
        }
    }
}
