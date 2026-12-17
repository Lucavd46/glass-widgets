package com.glass.widgets.core.weather

import kotlinx.serialization.Serializable

enum class WeatherKind { CLEAR, PARTLY_CLOUDY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

@Serializable
data class HourForecast(val epochMillis: Long, val temperature: Double, val code: Int, val precipitationProbability: Int?)

@Serializable
data class DayForecast(val epochMillis: Long, val code: Int, val min: Double, val max: Double, val precipitationProbability: Int?)

/** Instantané météo mis en cache (dernière réponse réseau valide). */
@Serializable
data class WeatherSnapshot(
    val city: String,
    val lat: Double,
    val lon: Double,
    val temperature: Double,
    val apparent: Double?,
    val code: Int,
    val isDay: Boolean,
    val wind: Double?,
    val humidity: Double?,
    val hourly: List<HourForecast>,
    val daily: List<DayForecast>,
    val sunrise: Long?,
    val sunset: Long?,
    val fetchedAt: Long,
) {
    val kind: WeatherKind get() = WeatherCodes.kind(code)
    val description: String get() = WeatherCodes.description(code)
    val isRainy: Boolean get() = kind in setOf(WeatherKind.DRIZZLE, WeatherKind.RAIN, WeatherKind.STORM)
    val isCold: Boolean get() = (apparent ?: temperature) < 10.0
    val isHot: Boolean get() = (apparent ?: temperature) > 24.0
}

/** Codes météo WMO utilisés par Open-Meteo. */
object WeatherCodes {
    fun kind(code: Int): WeatherKind = when (code) {
        0, 1 -> WeatherKind.CLEAR
        2 -> WeatherKind.PARTLY_CLOUDY
        3 -> WeatherKind.CLOUDY
        45, 48 -> WeatherKind.FOG
        51, 53, 55, 56, 57 -> WeatherKind.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> WeatherKind.RAIN
        71, 73, 75, 77, 85, 86 -> WeatherKind.SNOW
        95, 96, 99 -> WeatherKind.STORM
        else -> WeatherKind.CLOUDY
    }

    fun description(code: Int): String = when (code) {
        0 -> "Ciel dégagé"
        1 -> "Plutôt dégagé"
        2 -> "Partiellement nuageux"
        3 -> "Couvert"
        45, 48 -> "Brouillard"
        51, 53, 55 -> "Bruine"
        56, 57 -> "Bruine verglaçante"
        61 -> "Pluie faible"
        63 -> "Pluie"
        65 -> "Forte pluie"
        66, 67 -> "Pluie verglaçante"
        71, 73, 75, 77 -> "Neige"
        80, 81, 82 -> "Averses"
        85, 86 -> "Averses de neige"
        95 -> "Orage"
        96, 99 -> "Orage et grêle"
        else -> "Conditions inconnues"
    }

    /** Emoji compact utilisable dans les widgets (aucune ressource graphique nécessaire). */
    fun emoji(code: Int, isDay: Boolean = true): String = when (kind(code)) {
        WeatherKind.CLEAR -> if (isDay) "☀️" else "🌙"
        WeatherKind.PARTLY_CLOUDY -> if (isDay) "⛅" else "☁️"
        WeatherKind.CLOUDY -> "☁️"
        WeatherKind.FOG -> "🌫️"
        WeatherKind.DRIZZLE -> "🌦️"
        WeatherKind.RAIN -> "🌧️"
        WeatherKind.SNOW -> "❄️"
        WeatherKind.STORM -> "⛈️"
    }
}
