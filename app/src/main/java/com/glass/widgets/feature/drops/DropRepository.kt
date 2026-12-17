package com.glass.widgets.feature.drops

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.TimeFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

data class IcsImportReport(val added: Int, val updated: Int, val ignoredPast: Int)

class DropRepository(
    private val context: Context,
    private val db: DropDatabase,
    private val prefs: SharedPreferences,
    private val http: () -> OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Planification des rappels (remplaçable dans les tests). */
    private val scheduler: (DropEntity) -> Unit = { d -> scheduleReminder(context, d, clock()) },
    private val canceller: (Long) -> Unit = { id -> W3Reminders.cancel(context, W3Reminders.dropCode(id)) },
) {
    private val dao get() = db.dao()

    fun observeDrops(): Flow<List<DropEntity>> = dao.observeAll()
    fun observeBrands(): Flow<List<BrandEntity>> = dao.observeBrands()

    var favoritesOnly: Boolean
        get() = prefs.getBoolean("favorites_only", false)
        set(v) { prefs.edit().putBoolean("favorites_only", v).apply() }

    var lastIcsUrl: String?
        get() = prefs.getString("ics_url", null)
        set(v) { prefs.edit().putString("ics_url", v).apply() }

    suspend fun brands(): List<String> = dao.brands().map { it.name }
    suspend fun addBrand(name: String) { name.trim().takeIf { it.isNotEmpty() }?.let { dao.upsertBrand(BrandEntity(it.take(40))) } }
    suspend fun removeBrand(name: String) = dao.deleteBrand(name)

    /** Sorties à venir, filtrées par marques favorites si demandé. */
    suspend fun upcoming(limit: Int, favoritesOnly: Boolean = this.favoritesOnly): List<DropEntity> {
        val all = dao.allUpcoming(clock() - 30 * 60_000L)
        val filtered = if (!favoritesOnly) all else {
            val brands = brands().map { it.lowercase() }
            if (brands.isEmpty()) all else all.filter { d -> brands.any { b -> d.brand.lowercase() == b || d.name.lowercase().contains(b) } }
        }
        return filtered.take(limit)
    }

    suspend fun save(d: DropEntity): Long {
        val clean = d.copy(name = d.name.trim(), brand = d.brand.trim(), url = d.url?.trim()?.ifBlank { null })
        require(clean.name.isNotEmpty()) { "Nom obligatoire" }
        val old = if (d.id != 0L) dao.get(d.id) else null
        if (old != null && old.imagePath != clean.imagePath) ImageLoading.deletePrivate(old.imagePath)
        val id = dao.upsert(clean).let { if (d.id != 0L) d.id else it }
        scheduler(clean.copy(id = id))
        return id
    }

    suspend fun delete(id: Long) {
        dao.get(id)?.imagePath?.let { ImageLoading.deletePrivate(it) }
        canceller(id)
        dao.delete(id)
    }

    suspend fun importImage(uri: Uri): String? = withContext(Dispatchers.IO) { ImageLoading.importToPrivateStorage(context, uri, "w3_drop_images", 720) }

    /** Importe le texte d'un calendrier ICS (fichier ou URL). Les événements passés sont ignorés, les UID existants mis à jour. */
    suspend fun importIcs(text: String, sourceUrl: String? = null): IcsImportReport {
        val events = IcsParser.parse(text)
        val brands = brands()
        var added = 0; var updated = 0; var past = 0
        for (e in events) {
            if (e.start < clock()) { past++; continue }
            val mapped = DropMapping.fromIcs(e, brands, sourceUrl)
            val existing = mapped.externalUid?.let { dao.byUid(it) }
            if (existing != null) {
                save(existing.copy(name = mapped.name, releaseAt = mapped.releaseAt, url = mapped.url ?: existing.url,
                    priceCents = mapped.priceCents ?: existing.priceCents, brand = existing.brand.ifBlank { mapped.brand }))
                updated++
            } else { save(mapped); added++ }
        }
        return IcsImportReport(added, updated, past)
    }

    suspend fun importIcsUri(uri: Uri): IcsImportReport {
        val text = withContext(Dispatchers.IO) {
            context.contentResolver.openInputStream(uri)?.use { s -> s.readBytes().also { require(it.size < 4_000_000) { "Fichier trop volumineux" } }.toString(Charsets.UTF_8) }
        } ?: throw IllegalArgumentException("Impossible de lire le fichier")
        return importIcs(text)
    }

    /** Télécharge un calendrier ICS depuis une URL fournie par l'utilisateur (https, ou webcal converti en https). */
    suspend fun importIcsUrl(rawUrl: String): IcsImportReport {
        val url = normalizeUrl(rawUrl) ?: throw IllegalArgumentException("Adresse invalide : utilisez une URL https:// ou webcal://")
        val text = withContext(Dispatchers.IO) {
            http().newCall(Request.Builder().url(url).header("Accept", "text/calendar, text/plain, */*").build()).execute().use { r ->
                if (!r.isSuccessful) throw IllegalStateException("Le serveur a répondu ${r.code}")
                val body = r.body ?: throw IllegalStateException("Réponse vide")
                if (body.contentLength() > 4_000_000) throw IllegalStateException("Calendrier trop volumineux")
                body.string()
            }
        }
        val report = importIcs(text, url)
        lastIcsUrl = rawUrl.trim()
        return report
    }

    suspend fun rescheduleAll() { dao.allUpcoming(clock()).forEach { scheduler(it) } }

    companion object {
        fun normalizeUrl(raw: String): String? {
            val t = raw.trim()
            val u = when {
                t.startsWith("webcal://", true) -> "https://" + t.substring(9)
                t.startsWith("https://", true) || t.startsWith("http://", true) -> t
                else -> return null
            }
            return u.toHttpUrlOrNull()?.toString()
        }

        fun scheduleReminder(context: Context, d: DropEntity, now: Long) {
            val code = W3Reminders.dropCode(d.id)
            if (d.notifyMinutesBefore <= 0) { W3Reminders.cancel(context, code); return }
            W3Reminders.schedule(
                context, code, d.releaseAt - d.notifyMinutesBefore * 60_000L, WidgetType.DROP_RADAR, W3Reminders.CHANNEL_DROPS,
                "Sortie bientôt : ${d.name}",
                listOfNotNull(d.brand.ifBlank { null }, "${TimeFormat.dayDate(d.releaseAt)} à ${TimeFormat.hm(d.releaseAt)}", d.priceLabel).joinToString(" · "),
                now,
            )
        }

        @Volatile private var instance: DropRepository? = null
        fun get(context: Context): DropRepository = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                DropRepository(app, DropDatabase.get(app), app.getSharedPreferences("w3_drops", Context.MODE_PRIVATE), { AppContainer.get(app).httpClient })
                    .also { instance = it }
            }
        }
    }
}
