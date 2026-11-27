package com.homehub.widget.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.ViewModelProvider
import androidx.core.content.FileProvider
import com.homehub.widget.R
import com.homehub.widget.data.CalendarInfo
import com.homehub.widget.data.CalendarRepository
import com.homehub.widget.data.City
import com.homehub.widget.data.LocationHelper
import com.homehub.widget.data.Prefs
import com.homehub.widget.data.WeatherData
import com.homehub.widget.data.WeatherRepository
import com.homehub.widget.system.Scheduler
import com.homehub.widget.system.WidgetUpdater
import com.homehub.widget.updates.AppUpdateState
import com.homehub.widget.updates.UpdateFailure
import com.homehub.widget.widget.HomeHubWidgetReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** UI state of the settings screen, backed by [Prefs]. */
class SettingsState(private val app: Context, private val scope: CoroutineScope) {
    var settings by mutableStateOf(Prefs.read(app))
        private set
    var weather by mutableStateOf<WeatherData?>(null)
        private set
    var locGranted by mutableStateOf(false)
        private set
    var bgGranted by mutableStateOf(false)
        private set
    var calGranted by mutableStateOf(false)
        private set
    var calendars by mutableStateOf(emptyList<CalendarInfo>())
        private set
    var refreshing by mutableStateOf(false)
        private set

    fun reload() {
        settings = Prefs.read(app)
        weather = WeatherRepository.cached(app)
        locGranted = LocationHelper.hasPermission(app)
        bgGranted = LocationHelper.hasBackgroundPermission(app)
        calGranted = CalendarRepository.hasPermission(app)
        calendars = if (calGranted) CalendarRepository.calendars(app) else emptyList()
    }

    private fun changed(refetch: Boolean = false) {
        reload()
        if (refetch) refreshWeather() else WidgetUpdater.updateAsync(app)
    }

    fun refreshWeather() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            withContext(Dispatchers.IO) { WeatherRepository.refresh(app, allowLocationRequest = true) }
            refreshing = false
            reload()
            WidgetUpdater.update(app)
        }
    }

    /** Refreshes when the cached forecast is missing, stale or for a different location mode. */
    fun refreshIfNeeded() {
        val w = weather
        val stale = w == null || System.currentTimeMillis() - w.fetchedAt > 10 * 60_000 || w.fromGps != settings.useGps
        if (stale) refreshWeather() else WidgetUpdater.updateAsync(app)
    }

    fun setFahrenheit(v: Boolean) { Prefs.setFahrenheit(app, v); changed() }
    fun setUseGps(v: Boolean) { Prefs.setUseGps(app, v); changed(refetch = true) }
    fun pickCity(c: City) { Prefs.setCity(app, c); Prefs.setUseGps(app, false); changed(refetch = true) }
    fun setShowAllDay(v: Boolean) { Prefs.setShowAllDay(app, v); changed() }
    fun setCalendarVisible(id: Long, v: Boolean) { Prefs.setCalendarVisible(app, id, v); changed() }

    fun move(id: String, dir: Int) {
        val order = settings.order.toMutableList()
        val i = order.indexOf(id)
        val j = i + dir
        if (i < 0 || j !in order.indices) return
        order[i] = order[j].also { order[j] = order[i] }
        Prefs.setOrder(app, order)
        changed()
    }

    suspend fun search(query: String): List<City> = withContext(Dispatchers.IO) {
        WeatherRepository.searchCity(query, app.resources.configuration.locales[0].language)
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var state: SettingsState
    private val updates by lazy { ViewModelProvider(this)[AppUpdateState::class.java] }
    private var requestedAt = 0L

    private val installPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (packageManager.canRequestPackageInstalls()) {
            installUpdate()
        } else {
            updates.report(UpdateFailure.INSTALL_PERMISSION, SecurityException("APK installation permission not granted"))
        }
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // An instant denial means the system no longer shows the dialog: send the user to the app settings.
        if (result.values.any { !it } && SystemClock.elapsedRealtime() - requestedAt < 400) openAppSettings()
        state.reload()
        if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            state.refreshWeather()
        } else {
            WidgetUpdater.updateAsync(this)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        // Opened by the launcher as the widget configuration screen: accept right away (configuration is optional).
        val widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        }

        state = SettingsState(applicationContext, lifecycleScope)
        state.reload()
        setContent {
            HomeHubTheme {
                SettingsScreen(
                    state = state,
                    onAddWidget = ::pinWidget,
                    onRequestLocation = {
                        request(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    onRequestBackgroundLocation = { request(Manifest.permission.ACCESS_BACKGROUND_LOCATION) },
                    onRequestCalendar = { request(Manifest.permission.READ_CALENDAR) },
                    version = packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0",
                    updates = updates,
                    onInstallUpdate = ::requestInstallUpdate,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        state.reload()
        state.refreshIfNeeded()
        updates.checkIfNeeded()
        lifecycleScope.launch {
            if (WidgetUpdater.hasWidgets(this@MainActivity)) Scheduler.start(this@MainActivity)
        }
    }

    private fun request(vararg permissions: String) {
        requestedAt = SystemClock.elapsedRealtime()
        permissionLauncher.launch(arrayOf(*permissions))
    }

    private fun openAppSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun pinWidget() {
        val awm = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, HomeHubWidgetReceiver::class.java)
        val pinned = awm.isRequestPinAppWidgetSupported && awm.requestPinAppWidget(provider, null, null)
        if (!pinned) Toast.makeText(this, R.string.add_widget_manual, Toast.LENGTH_LONG).show()
    }

    private fun requestInstallUpdate() {
        try {
            if (packageManager.canRequestPackageInstalls()) {
                installUpdate()
            } else {
                installPermissionLauncher.launch(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null)),
                )
            }
        } catch (e: ActivityNotFoundException) {
            updates.report(UpdateFailure.INSTALLER, e)
        } catch (e: SecurityException) {
            updates.report(UpdateFailure.INSTALL_PERMISSION, e)
        }
    }

    private fun installUpdate() {
        if (updates.readyApk == null) {
            updates.report(UpdateFailure.INSTALLER, IllegalStateException("Download the APK again before installing"))
            return
        }
        updates.install { apk ->
            try {
                val uri = FileProvider.getUriForFile(this, "$packageName.updates", apk)
                startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                )
            } catch (e: ActivityNotFoundException) {
                updates.report(UpdateFailure.INSTALLER, e)
            } catch (e: SecurityException) {
                updates.report(UpdateFailure.INSTALLER, e)
            } catch (e: IllegalArgumentException) {
                updates.report(UpdateFailure.INSTALLER, e)
            }
        }
    }
}
