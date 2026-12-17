package com.glass.widgets.app

import android.app.Application
import android.util.Log
import androidx.work.Configuration
import com.glass.widgets.core.weather.WeatherWorker

class GlassApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(Log.WARN).build()

    override fun onCreate() {
        super.onCreate()
        AppContainer.get(this)
        FeatureWiring.wire(this)
        runCatching { WeatherWorker.schedule(this) }
    }
}
