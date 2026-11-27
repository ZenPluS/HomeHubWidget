package com.homehub.widget

import android.app.Application
import com.homehub.widget.system.Scheduler
import com.homehub.widget.system.WidgetUpdater
import kotlinx.coroutines.launch

class HomeHubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Make sure periodic refresh and the minute ticker survive process restarts while a widget exists.
        WidgetUpdater.scope.launch {
            if (WidgetUpdater.hasWidgets(this@HomeHubApp)) Scheduler.start(this@HomeHubApp)
        }
    }
}
