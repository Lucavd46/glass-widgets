package com.glass.widgets.feature.parcel

import com.glass.widgets.core.util.AppJson
import kotlinx.serialization.Serializable
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

/** API officielle La Poste « Suivi v2 » : https://api.laposte.fr/suivi/v2/idships/{id}?lang=fr_FR (clé X-Okapi-Key). */
interface LaPosteApi {
    @GET("suivi/v2/idships/{id}")
    suspend fun track(
        @Path("id") id: String,
        @Header("X-Okapi-Key") key: String,
        @Query("lang") lang: String = "fr_FR",
        @Header("Accept") accept: String = "application/json",
    ): Response<ResponseBody>

    companion object { const val BASE_URL = "https://api.laposte.fr/" }
}

@Serializable
data class LaPosteResponse(
    val lang: String? = null,
    val returnCode: Int? = null,
    val returnMessage: String? = null,
    val idShip: String? = null,
    val shipment: LaPosteShipment? = null,
    // format d'erreur de la passerelle (clé invalide…)
    val code: String? = null,
    val message: String? = null,
)

@Serializable
data class LaPosteShipment(
    val idShip: String? = null,
    val product: String? = null,
    val isFinal: Boolean = false,
    val entryDate: String? = null,
    val deliveryDate: String? = null,
    val estimDate: String? = null,
    val event: List<LaPosteEvent> = emptyList(),
    val url: String? = null,
)

@Serializable
data class LaPosteEvent(val code: String? = null, val label: String? = null, val date: String? = null)

data class TrackingEvent(val millis: Long, val label: String, val code: String?, val status: ParcelStatus)
data class TrackingResult(val events: List<TrackingEvent>, val status: ParcelStatus, val estimatedDelivery: Long?, val isFinal: Boolean)

sealed interface TrackingOutcome {
    data class Success(val result: TrackingResult) : TrackingOutcome
    data object NoKey : TrackingOutcome
    data object InvalidKey : TrackingOutcome
    data object Offline : TrackingOutcome
    data object Unsupported : TrackingOutcome
    data class NotFound(val message: String) : TrackingOutcome
    data class Error(val message: String) : TrackingOutcome
}

fun TrackingOutcome.userMessage(): String? = when (this) {
    is TrackingOutcome.Success -> null
    TrackingOutcome.NoKey -> "Clé API La Poste non configurée : suivi manuel uniquement."
    TrackingOutcome.InvalidKey -> "Clé API La Poste refusée (401/403). Vérifiez-la dans les réglages."
    TrackingOutcome.Offline -> "Hors ligne : dernier statut connu affiché."
    TrackingOutcome.Unsupported -> "Pas d'API pour ce transporteur : utilisez la page de suivi ou ajoutez les statuts à la main."
    is TrackingOutcome.NotFound -> message
    is TrackingOutcome.Error -> message
}

/** Conversion réponse HTTP La Poste → résultat métier. Fonction pure (testée avec MockWebServer). */
object LaPosteMapper {
    fun map(httpCode: Int, body: String?): TrackingOutcome {
        val parsed = body?.takeIf { it.isNotBlank() }?.let { runCatching { AppJson.decodeFromString(LaPosteResponse.serializer(), it) }.getOrNull() }
        val msg = parsed?.returnMessage ?: parsed?.message
        return when {
            httpCode == 401 || httpCode == 403 -> TrackingOutcome.InvalidKey
            httpCode == 404 -> TrackingOutcome.NotFound(msg ?: "Numéro inconnu de La Poste (pas encore pris en charge ?).")
            httpCode == 400 -> TrackingOutcome.NotFound(msg ?: "Numéro de suivi invalide.")
            httpCode == 429 -> TrackingOutcome.Error("Trop de requêtes vers La Poste, réessayez plus tard.")
            httpCode >= 500 -> TrackingOutcome.Error("Service La Poste indisponible ($httpCode).")
            httpCode !in 200..299 -> TrackingOutcome.Error(msg ?: "Réponse inattendue ($httpCode).")
            parsed?.shipment == null -> TrackingOutcome.Error(msg ?: "Réponse La Poste illisible.")
            else -> TrackingOutcome.Success(mapShipment(parsed.shipment))
        }
    }

    fun mapShipment(s: LaPosteShipment): TrackingResult {
        val events = s.event.mapNotNull { e ->
            val millis = parseDate(e.date) ?: return@mapNotNull null
            TrackingEvent(millis, e.label?.trim().orEmpty().ifEmpty { e.code ?: "Événement" }, e.code, ParcelStatus.fromLaPosteCode(e.code))
        }.sortedByDescending { it.millis }
        val status = events.firstOrNull()?.status ?: ParcelStatus.UNKNOWN
        val finalStatus = if (s.isFinal && status == ParcelStatus.UNKNOWN) ParcelStatus.DELIVERED else status
        return TrackingResult(events, finalStatus, parseDate(s.estimDate), s.isFinal)
    }

    fun parseDate(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { LocalDate.parse(s.take(10)).atStartOfDay(ZoneId.of("Europe/Paris")).toInstant().toEpochMilli() }.getOrNull()
    }
}
