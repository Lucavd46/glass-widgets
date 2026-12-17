package com.glass.widgets.core.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.glass.widgets.BuildConfig
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit

object Network {
    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Client HTTP partagé : cache disque 10 Mo, délais courts, User-Agent générique (aucune donnée personnelle). */
    fun client(context: Context): OkHttpClient = OkHttpClient.Builder()
        .cache(Cache(File(context.cacheDir, "http"), 10L * 1024 * 1024))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "GlassWidgets/${BuildConfig.VERSION_NAME} (Android)").build())
        }
        .build()

    fun retrofit(client: OkHttpClient, baseUrl: String, json: Json = AppJson): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}

/** Résultat d'une opération pouvant venir du cache. */
sealed interface Loadable<out T> {
    data object NotConfigured : Loadable<Nothing>
    data class Ready<T>(val value: T, val fetchedAt: Long, val stale: Boolean) : Loadable<T>
    data class Error(val message: String) : Loadable<Nothing>
}
