package com.glass.widgets.feature.parcel

import android.content.Context
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.security.SecretStore
import com.glass.widgets.core.util.Network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Résultat d'une actualisation : [changed] = le statut a changé (→ notification). */
data class RefreshReport(val outcome: TrackingOutcome, val changed: Boolean, val parcel: ParcelEntity?)

class ParcelRepository(
    val dao: ParcelDao,
    private val api: LaPosteApi,
    private val apiKey: () -> String?,
    private val isOnline: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun add(number: String, carrier: Carrier, label: String): Long {
        val n = Carrier.normalize(number)
        require(n.length >= 5) { "Numéro de suivi trop court" }
        return dao.upsert(ParcelEntity(trackingNumber = n, carrier = carrier.name, label = label.trim().ifEmpty { n }, createdAt = clock()))
    }

    suspend fun activeCount(): Int = dao.all().count { it.active }
    suspend fun hasActiveApiParcels(): Boolean = dao.all().any { it.active && it.carrierEnum.laPosteApi }

    /** Ajout manuel d'un statut (transporteurs sans API ou sans clé). */
    suspend fun addManualStatus(parcelId: Long, status: ParcelStatus, label: String, millis: Long = clock()): Boolean {
        val p = dao.get(parcelId) ?: return false
        dao.insertEvents(listOf(ParcelEventEntity(parcelId = parcelId, millis = millis, label = label.ifBlank { status.label }, status = status.name, source = SOURCE_MANUAL)))
        val latest = dao.events(parcelId).first()
        val changed = latest.status != p.status
        dao.upsert(p.copy(status = latest.status, statusLabel = latest.label, statusMillis = latest.millis))
        return changed
    }

    suspend fun setArchived(id: Long, archived: Boolean) { dao.get(id)?.let { dao.upsert(it.copy(archived = archived)) } }
    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun refresh(id: Long): RefreshReport = withContext(Dispatchers.IO) {
        val p = dao.get(id) ?: return@withContext RefreshReport(TrackingOutcome.Error("Colis introuvable"), false, null)
        if (!p.carrierEnum.laPosteApi) return@withContext RefreshReport(TrackingOutcome.Unsupported, false, p)
        val key = apiKey()?.trim().takeUnless { it.isNullOrEmpty() } ?: return@withContext RefreshReport(TrackingOutcome.NoKey, false, p)
        if (!isOnline()) return@withContext RefreshReport(TrackingOutcome.Offline, false, p)
        val outcome = try {
            val r = api.track(p.trackingNumber, key)
            LaPosteMapper.map(r.code(), (if (r.isSuccessful) r.body() else r.errorBody())?.use { it.string() })
        } catch (e: IOException) {
            TrackingOutcome.Offline
        } catch (e: Exception) {
            TrackingOutcome.Error(e.message ?: "Erreur inconnue")
        }
        val now = clock()
        if (outcome !is TrackingOutcome.Success) {
            val updated = p.copy(lastCheckMillis = now, lastError = outcome.userMessage())
            dao.upsert(updated)
            return@withContext RefreshReport(outcome, false, updated)
        }
        val res = outcome.result
        dao.insertEvents(res.events.map {
            ParcelEventEntity(parcelId = id, millis = it.millis, label = it.label, code = it.code, status = it.status.name, source = SOURCE_API)
        })
        val latest = dao.events(id).firstOrNull()
        val newStatus = if (res.events.isEmpty()) res.status.name else latest?.status ?: res.status.name
        val updated = p.copy(
            status = newStatus,
            statusLabel = latest?.label ?: p.statusLabel,
            statusMillis = latest?.millis ?: p.statusMillis,
            estimatedDelivery = res.estimatedDelivery ?: p.estimatedDelivery,
            lastCheckMillis = now,
            lastError = null,
        )
        dao.upsert(updated)
        RefreshReport(outcome, changed = newStatus != p.status || updated.statusLabel != p.statusLabel, parcel = updated)
    }

    companion object {
        const val SOURCE_API = "API"
        const val SOURCE_MANUAL = "MANUEL"

        @Volatile private var instance: ParcelRepository? = null
        fun get(context: Context): ParcelRepository = instance ?: synchronized(this) {
            instance ?: run {
                val c = AppContainer.get(context)
                ParcelRepository(
                    ParcelDatabase.get(context).dao(),
                    Network.retrofit(c.httpClient, LaPosteApi.BASE_URL).create(LaPosteApi::class.java),
                    apiKey = { c.secrets.get(SecretStore.PARCEL_API_KEY) },
                    isOnline = { Network.isOnline(context.applicationContext) },
                ).also { instance = it }
            }
        }
    }
}
