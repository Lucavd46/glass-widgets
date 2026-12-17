package com.glass.widgets.app

import android.app.Application
import com.glass.widgets.core.weather.WeatherWorker

class GlassApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.get(this)
        FeatureWiring.wire(this)
        WeatherWorker.schedule(this)
    }
}
