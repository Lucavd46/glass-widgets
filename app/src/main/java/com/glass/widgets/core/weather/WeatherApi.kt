package com.glass.widgets.core.weather

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.http.GET
import retrofit2.http.Query

/** API Open-Meteo (gratuite, sans clé, sans compte). https://open-meteo.com */
interface OpenMeteoApi {
    @GET("v1/forecast")
    suspend fun forecast(
        @Query("latitude") lat: Double,
        @Query("longitude") lon: Double,
        @Query("current") current: String = "temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m,relative_humidity_2m",
        @Query("hourly") hourly: String = "temperature_2m,weather_code,precipitation_probability",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset",
        @Query("timezone") timezone: String = "auto",
        @Query("forecast_days") days: Int = 5,
        @Query("timeformat") timeformat: String = "unixtime",
    ): ForecastResponse
}

interface GeocodingApi {
    @GET("v1/search")
    suspend fun search(
        @Query("name") name: String,
        @Query("count") count: Int = 8,
        @Query("language") language: String = "fr",
        @Query("format") format: String = "json",
    ): GeocodingResponse
}

@Serializable
data class ForecastResponse(
    val current: CurrentBlock? = null,
    val hourly: HourlyBlock? = null,
    val daily: DailyBlock? = null,
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int = 0,
)

@Serializable
data class CurrentBlock(
    val time: Long = 0,
    @SerialName("temperature_2m") val temperature: Double = 0.0,
    @SerialName("apparent_temperature") val apparent: Double? = null,
    @SerialName("weather_code") val code: Int = 0,
    @SerialName("is_day") val isDay: Int = 1,
    @SerialName("wind_speed_10m") val wind: Double? = null,
    @SerialName("relative_humidity_2m") val humidity: Double? = null,
)

@Serializable
data class HourlyBlock(
    val time: List<Long> = emptyList(),
    @SerialName("temperature_2m") val temperature: List<Double?> = emptyList(),
    @SerialName("weather_code") val code: List<Int?> = emptyList(),
    @SerialName("precipitation_probability") val precipitation: List<Int?> = emptyList(),
)

@Serializable
data class DailyBlock(
    val time: List<Long> = emptyList(),
    @SerialName("weather_code") val code: List<Int?> = emptyList(),
    @SerialName("temperature_2m_max") val max: List<Double?> = emptyList(),
    @SerialName("temperature_2m_min") val min: List<Double?> = emptyList(),
    @SerialName("precipitation_probability_max") val precipitation: List<Int?> = emptyList(),
    val sunrise: List<Long> = emptyList(),
    val sunset: List<Long> = emptyList(),
)

@Serializable
data class GeocodingResponse(val results: List<GeoPlace> = emptyList())

@Serializable
data class GeoPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val country: String? = null,
    val admin1: String? = null,
) {
    val label: String get() = listOfNotNull(name, admin1, country).distinct().joinToString(", ")
}
