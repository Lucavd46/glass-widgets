package com.glass.widgets.app

import android.content.Context
import com.glass.widgets.core.data.AppPreferences
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.security.SecretStore
import com.glass.widgets.core.util.Network
import com.glass.widgets.core.weather.GeocodingApi
import com.glass.widgets.core.weather.OpenMeteoApi
import com.glass.widgets.core.weather.WeatherRepository
import okhttp3.OkHttpClient

/**
 * Injection de dépendances manuelle (pas de Hilt : démarrage plus rapide, moins de génération de code).
 * Accessible aussi depuis les widgets et workers via [AppContainer.get].
 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val coreDb: CoreDatabase by lazy { CoreDatabase.get(appContext) }
    val widgetConfigs: WidgetConfigRepository by lazy { WidgetConfigRepository(coreDb) }
    val preferences: AppPreferences by lazy { AppPreferences(appContext) }
    val secrets: SecretStore by lazy { SecretStore(appContext) }
    val httpClient: OkHttpClient by lazy { Network.client(appContext) }
    val weather: WeatherRepository by lazy {
        WeatherRepository(
            appContext, preferences,
            Network.retrofit(httpClient, "https://api.open-meteo.com/").create(OpenMeteoApi::class.java),
            Network.retrofit(httpClient, "https://geocoding-api.open-meteo.com/").create(GeocodingApi::class.java),
        )
    }

    companion object {
        @Volatile private var instance: AppContainer? = null
        fun get(context: Context): AppContainer = instance ?: synchronized(this) {
            instance ?: AppContainer(context.applicationContext).also { instance = it }
        }
    }
}
