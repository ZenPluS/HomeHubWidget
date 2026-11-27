package com.homehub.widget.widget

import android.app.AlarmManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import android.appwidget.AppWidgetManager
import com.homehub.widget.data.CalendarEvent
import com.homehub.widget.data.CalendarRepository
import com.homehub.widget.data.Prefs
import com.homehub.widget.data.Settings
import com.homehub.widget.data.WeatherRepository
import com.homehub.widget.data.WeatherState
import com.homehub.widget.system.Scheduler
import com.homehub.widget.system.WidgetUpdater
import com.homehub.widget.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WidgetData(
    val settings: Settings,
    val weather: WeatherState,
    /** null when the calendar permission is missing. */
    val events: List<CalendarEvent>?,
    val alarm: Long?,
    val refreshing: Boolean,
    val now: Long,
) {
    companion object {
        fun load(context: Context): WidgetData {
            val now = System.currentTimeMillis()
            val alarm = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime
            return WidgetData(
                settings = Prefs.read(context),
                weather = WeatherRepository.state(context),
                events = CalendarRepository.upcoming(context, now),
                alarm = alarm?.takeIf { it > now },
                refreshing = Prefs.isRefreshing(context),
                now = now,
            )
        }
    }
}

class HomeHubWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = withContext(Dispatchers.IO) { WidgetData.load(context) }
        provideContent {
            val version = currentState(VERSION) ?: 0L
            val firstVersion = remember { version }
            var data by remember { mutableStateOf(initial) }
            LaunchedEffect(version) {
                if (version != firstVersion) data = withContext(Dispatchers.IO) { WidgetData.load(context) }
            }
            WidgetContent(data)
        }
    }

    companion object {
        val VERSION = longPreferencesKey("version")
    }
}

class HomeHubWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HomeHubWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Scheduler.start(context)
        Scheduler.refreshNow(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        Scheduler.start(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        Scheduler.stop(context)
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Prefs.setRefreshing(context, true)
        Scheduler.refreshNow(context)
        WidgetUpdater.update(context)
    }
}

object Intents {
    /**
     * Glance stamps a unique "glance-action:" data URI on intents that have none, which breaks
     * implicit intents like SHOW_ALARMS; pinning the target component keeps them launchable.
     */
    private fun Intent.explicit(context: Context): Intent = apply {
        if (component == null) resolveActivity(context.packageManager)?.let { component = it }
    }

    fun weather(context: Context): Intent =
        (context.packageManager.getLaunchIntentForPackage("com.google.android.apps.weather")
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=meteo"))).explicit(context)

    fun alarms(context: Context): Intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).explicit(context)

    fun newEvent(context: Context): Intent =
        Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).explicit(context)

    fun event(context: Context, e: CalendarEvent): Intent =
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.rawBegin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.rawEnd)
            .explicit(context)

    fun settings(context: Context): Intent = Intent(context, MainActivity::class.java)
}
