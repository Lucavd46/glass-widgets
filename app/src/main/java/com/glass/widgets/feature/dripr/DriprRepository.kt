package com.glass.widgets.feature.dripr

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import androidx.palette.graphics.Palette
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.weather.WeatherCodes
import com.glass.widgets.core.weather.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.time.ZoneId

/** Tenues du jour calculées pour une occasion et une météo. */
data class DailyOutfits(
    val occasion: Occasion,
    val weather: WeatherInput,
    val result: GenerationResult,
    val seed: Long,
    val regenerations: Int,
) {
    val outfits: List<ScoredOutfit> get() = (result as? GenerationResult.Success)?.outfits.orEmpty()
}

/** Réglages DRIPR (SharedPreferences propres au domaine). */
class DriprSettings(private val prefs: SharedPreferences, private val clock: () -> Long) {
    var occasion: Occasion
        get() = prefs.getString("occasion", null)?.let { runCatching { Occasion.valueOf(it) }.getOrNull() } ?: Occasion.QUOTIDIEN
        set(v) { prefs.edit().putString("occasion", v.name).apply() }

    /** Météo manuelle : utilisée si forcée, ou en repli si la météo automatique n'est pas configurée. */
    var manualWeather: WeatherInput?
        get() = if (!prefs.contains("manual_temp")) null else WeatherInput(
            temperatureC = prefs.getFloat("manual_temp", 15f).toDouble(), rainy = prefs.getBoolean("manual_rain", false), manual = true,
            description = if (prefs.getBoolean("manual_rain", false)) "Pluie (saisie manuelle)" else "Saisie manuelle",
        )
        set(v) {
            prefs.edit().apply {
                if (v == null) { remove("manual_temp"); remove("manual_rain") }
                else { putFloat("manual_temp", v.temperatureC.toFloat()); putBoolean("manual_rain", v.rainy) }
            }.apply()
        }

    var forceManualWeather: Boolean
        get() = prefs.getBoolean("force_manual", false)
        set(v) { prefs.edit().putBoolean("force_manual", v).apply() }

    fun today(zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate().toEpochDay()

    /** Nombre de régénérations demandées aujourd'hui (remis à zéro chaque jour). */
    val regenerations: Int get() = if (prefs.getLong("regen_day", -1) == today()) prefs.getInt("regen_count", 0) else 0

    fun regenerate(): Int {
        val n = regenerations + 1
        prefs.edit().putLong("regen_day", today()).putInt("regen_count", n).apply()
        return n
    }
}

class DriprRepository(
    private val context: Context,
    private val db: DriprDatabase,
    val settings: DriprSettings,
    private val autoWeather: suspend () -> WeatherInput? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val dao get() = db.dao()

    fun observeWardrobe(): Flow<List<Garment>> = dao.observeGarments().map { l -> l.map { it.toDomain() } }
    fun observeFavorites(): Flow<List<FavoriteOutfitEntity>> = dao.observeFavorites()
    fun observeWears(category: GarmentCategory, limit: Int = 60): Flow<List<WearEntity>> = dao.observeWearsByCategory(category.name, limit)
    suspend fun wardrobe(): List<Garment> = dao.allGarments().map { it.toDomain() }
    suspend fun garment(id: Long): Garment? = dao.garment(id)?.toDomain()

    suspend fun save(g: Garment): Long {
        val existing = if (g.id != 0L) dao.garment(g.id) else null
        if (existing != null && existing.photoPath != g.photoPath) ImageLoading.deletePrivate(existing.photoPath)
        val id = dao.upsertGarment(g.toEntity(existing?.createdAt ?: clock()))
        return if (g.id != 0L) g.id else id
    }

    suspend fun delete(id: Long) {
        dao.garment(id)?.photoPath?.let { ImageLoading.deletePrivate(it) }
        dao.deleteWearsOf(id)
        dao.deleteGarment(id)
    }

    suspend fun setStatus(ids: List<Long>, status: GarmentStatus) = dao.setStatus(ids, status.name, clock())
    /** « Tout le panier au lavage » : toutes les pièces sales redeviennent propres. Retourne le nombre de pièces. */
    suspend fun washAllDirty(): Int = dao.washAllDirty(clock())
    suspend fun setFavorite(id: Long, fav: Boolean) = dao.setFavorite(id, fav, clock())

    /** « Je porte cette tenue » : incrémente les compteurs et historise les ports. */
    suspend fun wear(outfit: Outfit, markDirty: Boolean = false) {
        dao.recordWear(outfit.ids, clock(), outfit.key)
        // Les sneakers et vestes ne passent pas au panier automatiquement.
        if (markDirty) setStatus(outfit.pieces.filter { it.category == GarmentCategory.TSHIRT }.map { it.id }, GarmentStatus.SALE)
    }

    suspend fun wearSingle(garmentId: Long) = dao.recordWear(listOf(garmentId), clock(), null)

    suspend fun saveFavorite(o: ScoredOutfit, occasion: Occasion, name: String? = null): Long =
        dao.insertFavorite(
            FavoriteOutfitEntity(
                name = name?.takeIf { it.isNotBlank() } ?: o.outfit.pieces.joinToString(" · ") { it.name }.take(80),
                pieceIds = listOf(o.outfit.jacket?.id ?: 0, o.outfit.sweater?.id ?: 0, o.outfit.top.id, o.outfit.bottom.id, o.outfit.shoes.id).joinToString(","),
                occasion = occasion.name, score = o.score.total, createdAt = clock(),
            )
        )

    suspend fun deleteFavorite(id: Long) = dao.deleteFavorite(id)

    /** Reconstitue une tenue favorite (null si une pièce a été supprimée). */
    suspend fun favoriteOutfit(f: FavoriteOutfitEntity): Outfit? {
        val ids = f.pieceIds.split(',').map { it.trim().toLongOrNull() ?: 0L }
        if (ids.size != 5) return null
        val map = dao.garments(ids.filter { it > 0 }).associate { it.id to it.toDomain() }
        fun g(i: Int) = ids[i].takeIf { it > 0 }?.let { map[it] }
        return Outfit(top = g(2) ?: return null, bottom = g(3) ?: return null, shoes = g(4) ?: return null, sweater = g(1), jacket = g(0))
    }

    // ---------------------------------------------------------------- Météo & génération

    suspend fun resolveWeather(): WeatherInput {
        val manual = settings.manualWeather
        if (settings.forceManualWeather && manual != null) return manual
        return runCatching { autoWeather() }.getOrNull() ?: manual ?: WeatherInput.unknown()
    }

    suspend fun daily(occasion: Occasion = settings.occasion, weather: WeatherInput? = null): DailyOutfits = withContext(Dispatchers.Default) {
        val w = weather ?: resolveWeather()
        val regen = settings.regenerations
        val seed = OutfitEngine.seedFor(settings.today(), regen)
        DailyOutfits(occasion, w, OutfitEngine(clock()).generate(wardrobe(), occasion, w, seed), seed, regen)
    }

    suspend fun replace(outfit: Outfit, slot: OutfitSlot, occasion: Occasion, weather: WeatherInput): ScoredOutfit? =
        withContext(Dispatchers.Default) { OutfitEngine(clock()).replacePiece(outfit, slot, wardrobe(), occasion, weather) }

    fun score(outfit: Outfit, occasion: Occasion, weather: WeatherInput) = OutfitEngine(clock()).score(outfit, occasion, weather)

    // ---------------------------------------------------------------- Photos & couleurs

    data class ImportedPhoto(val path: String, val primary: Int?, val secondary: List<Int>)

    /** Copie la photo choisie en privé et extrait la couleur principale + secondaires (Palette). */
    suspend fun importPhoto(uri: Uri): ImportedPhoto? = withContext(Dispatchers.IO) {
        val path = ImageLoading.importToPrivateStorage(context, uri, PHOTO_DIR, 1080) ?: return@withContext null
        val bmp = ImageLoading.decodeSampled(context, path, 200)
        val (p, s) = bmp?.let { extractColors(it) } ?: (null to emptyList())
        ImportedPhoto(path, p, s)
    }

    fun extractColors(bmp: Bitmap): Pair<Int?, List<Int>> {
        // On ignore les bords (souvent le fond de la photo) en analysant la zone centrale.
        val w = bmp.width; val h = bmp.height
        val palette = Palette.from(bmp).setRegion(w / 6, h / 6, w - w / 6, h - h / 6).maximumColorCount(12).generate()
        val swatches = palette.swatches.sortedByDescending { it.population }
        val primary = swatches.firstOrNull()?.rgb
        val secondary = swatches.drop(1)
            .filter { sw -> primary == null || ColorHarmony.family(sw.rgb) != ColorHarmony.family(primary) }
            .distinctBy { ColorHarmony.family(it.rgb) }
            .take(3).map { it.rgb }
        return primary to secondary
    }

    // ---------------------------------------------------------------- Export / import (dripr-wardrobe v1)

    suspend fun buildExport(includePhotos: Boolean): WardrobeExport = withContext(Dispatchers.IO) {
        DriprExchange.build(wardrobe(), dao.favorites(), clock()) { g ->
            if (!includePhotos) null else ImageLoading.decodeSampled(context, g.photoPath, 512)?.let { b ->
                ByteArrayOutputStream().use { out -> b.compress(Bitmap.CompressFormat.JPEG, 80, out); out.toByteArray() }
            }
        }
    }

    suspend fun exportTo(port: DriprSyncPort, includePhotos: Boolean) = port.push(buildExport(includePhotos))

    suspend fun importFrom(port: DriprSyncPort): ImportReport = applyImport(port.pull())

    /** Fusionne un export : ajoute les pièces absentes (même nom + catégorie + couleur = doublon ignoré). */
    suspend fun applyImport(export: WardrobeExport): ImportReport = withContext(Dispatchers.IO) {
        val existing = wardrobe()
        val known = existing.associateBy { DriprExchange.identity(it) }
        val idMap = mutableMapOf<Long, Long>()
        var added = 0; var skipped = 0; var photos = 0
        for (item in export.items) {
            val probe = DriprExchange.toGarment(item, null)
            if (probe == null) { skipped++; continue }
            val dup = known[DriprExchange.identity(probe)]
            if (dup != null) { idMap[item.localId] = dup.id; skipped++; continue }
            val photoPath = DriprExchange.decodePhoto(item.photoJpegBase64)?.let { bytes ->
                runCatching {
                    val dir = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }
                    File(dir, java.util.UUID.randomUUID().toString() + ".jpg").apply { writeBytes(bytes) }.absolutePath
                }.getOrNull()
            }
            if (photoPath != null) photos++
            val newId = dao.upsertGarment(probe.copy(photoPath = photoPath).toEntity(clock()))
            idMap[item.localId] = newId
            added++
        }
        var favs = 0
        for (f in export.favorites) {
            val mapped = f.pieces.mapNotNull { idMap[it] }
            if (mapped.size != f.pieces.size || mapped.isEmpty()) continue
            val gs = dao.garments(mapped).map { it.toDomain() }
            fun first(c: (GarmentCategory) -> Boolean) = gs.firstOrNull { c(it.category) }
            val top = first { it == GarmentCategory.TSHIRT } ?: continue
            val bottom = first { it.isBottom } ?: continue
            val shoes = first { it == GarmentCategory.SNEAKERS } ?: continue
            val o = Outfit(top, bottom, shoes, first { it == GarmentCategory.PULL }, first { it == GarmentCategory.VESTE })
            val occ = runCatching { Occasion.valueOf(f.occasion) }.getOrDefault(Occasion.QUOTIDIEN)
            dao.insertFavorite(
                FavoriteOutfitEntity(name = f.name.take(80), pieceIds = listOf(o.jacket?.id ?: 0, o.sweater?.id ?: 0, top.id, bottom.id, shoes.id).joinToString(","),
                    occasion = occ.name, score = f.score.coerceIn(0.0, 10.0), createdAt = clock())
            )
            favs++
        }
        ImportReport(added, skipped, favs, photos)
    }

    companion object {
        const val PHOTO_DIR = "w3_dripr_photos"
        private const val PREFS = "w3_dripr"

        @Volatile private var instance: DriprRepository? = null

        fun get(context: Context): DriprRepository = instance ?: synchronized(this) {
            instance ?: run {
                val app = context.applicationContext
                DriprRepository(
                    app, DriprDatabase.get(app),
                    DriprSettings(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE), System::currentTimeMillis),
                    autoWeather = { autoWeather(app) },
                ).also { instance = it }
            }
        }

        private suspend fun autoWeather(context: Context): WeatherInput? =
            when (val l = AppContainer.get(context).weather.get()) {
                is Loadable.Ready -> fromSnapshot(l.value, System.currentTimeMillis(), l.stale)
                else -> null
            }

        /** Météo automatique → entrée du moteur : température ressentie, pluie actuelle ou probable dans les 12 h. */
        fun fromSnapshot(s: WeatherSnapshot, now: Long, stale: Boolean = false): WeatherInput {
            val next12 = s.hourly.filter { it.epochMillis in (now - 3_600_000)..(now + 12 * 3_600_000) }
            val rainSoon = next12.any { (it.precipitationProbability ?: 0) >= 60 || WeatherCodes.kind(it.code).let { k -> k.name in setOf("RAIN", "DRIZZLE", "STORM") } }
            val temp = s.apparent ?: s.temperature
            val minSoon = next12.minOfOrNull { it.temperature }
            // On s'habille pour la partie la plus fraîche de la journée active (pondérée).
            val effective = if (minSoon != null && minSoon < temp) (temp * 0.6 + minSoon * 0.4) else temp
            return WeatherInput(
                temperatureC = effective, rainy = s.isRainy || rainSoon, manual = false,
                emoji = WeatherCodes.emoji(s.code, s.isDay),
                description = s.description + (if (rainSoon && !s.isRainy) " · pluie prévue" else "") + (if (stale) " · hors ligne" else "") + " · ${s.city}",
            )
        }

        fun epochDay(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Long = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()
    }
}
