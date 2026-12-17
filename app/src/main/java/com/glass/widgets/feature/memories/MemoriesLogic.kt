package com.glass.widgets.feature.memories

import kotlin.math.floor
import kotlin.math.roundToInt

enum class RotationInterval(val label: String, val millis: Long) {
    MIN15("15 min", 15 * 60_000L),
    HOUR1("1 h", 60 * 60_000L),
    HOUR6("6 h", 6 * 60 * 60_000L),
    DAILY("Quotidien", 24 * 60 * 60_000L),
}

enum class PhotoFormat(val label: String) {
    FULL("Plein cadre"), POLAROID("Polaroïd"), ROUNDED("Arrondi"), MOSAIC("Mosaïque"),
}

/** Réglages d'une instance Memories. */
data class MemoriesSettings(
    /** null = toutes les photos. */
    val albumId: Long? = null,
    val interval: RotationInterval = RotationInterval.HOUR1,
    val format: PhotoFormat = PhotoFormat.FULL,
    val index: Int = 0,
    val lastRotate: Long = 0,
) {
    fun toMap(): Map<String, String> = mapOf(
        KEY_ALBUM to (albumId?.toString() ?: ""),
        KEY_INTERVAL to interval.name,
        KEY_FORMAT to format.name,
        KEY_INDEX to index.toString(),
        KEY_LAST to lastRotate.toString(),
    )

    companion object {
        const val KEY_ALBUM = "memories.albumId"
        const val KEY_INTERVAL = "memories.interval"
        const val KEY_FORMAT = "memories.format"
        const val KEY_INDEX = "memories.index"
        const val KEY_LAST = "memories.lastRotate"

        fun from(map: Map<String, String>) = MemoriesSettings(
            albumId = map[KEY_ALBUM]?.toLongOrNull(),
            interval = map[KEY_INTERVAL]?.let { v -> RotationInterval.entries.firstOrNull { it.name == v } } ?: RotationInterval.HOUR1,
            format = map[KEY_FORMAT]?.let { v -> PhotoFormat.entries.firstOrNull { it.name == v } } ?: PhotoFormat.FULL,
            index = map[KEY_INDEX]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
            lastRotate = map[KEY_LAST]?.toLongOrNull() ?: 0,
        )
    }
}

/** Rotation des photos — fonctions pures. */
object MemoriesRotation {
    /** Tolérance : WorkManager peut exécuter un travail périodique un peu avant l'échéance exacte. */
    const val TOLERANCE = 0.1

    /** Indice normalisé dans [0, count) — null si l'album est vide. */
    fun normalize(index: Int, count: Int): Int? = if (count <= 0) null else ((index % count) + count) % count

    fun step(index: Int, count: Int, delta: Int): Int = normalize(index + delta, count) ?: 0

    /** La photo doit-elle changer ? (première exécution : on initialise sans avancer). */
    fun isDue(lastRotate: Long, now: Long, intervalMs: Long): Boolean {
        if (lastRotate <= 0L) return false
        if (now < lastRotate) return true // horloge reculée : on repart de maintenant
        return (now - lastRotate) >= intervalMs * (1 - TOLERANCE)
    }

    /** Nouveaux réglages après un passage du travail périodique. */
    fun tick(s: MemoriesSettings, count: Int, now: Long): MemoriesSettings = when {
        count <= 0 -> s
        s.lastRotate <= 0L -> s.copy(lastRotate = now, index = normalize(s.index, count) ?: 0)
        isDue(s.lastRotate, now, s.interval.millis) -> s.copy(index = step(s.index, count, 1), lastRotate = now)
        else -> s
    }

    /** Indices des photos d'une mosaïque de [tiles] cases à partir de [index] (sans doublon si assez de photos). */
    fun mosaicIndices(index: Int, count: Int, tiles: Int): List<Int> {
        if (count <= 0 || tiles <= 0) return emptyList()
        val start = normalize(index, count) ?: 0
        return (0 until minOf(tiles, count)).map { (start + it) % count }
    }
}

data class CropRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
}

/**
 * Recadrage : plus grand rectangle au ratio de la cible, réduit par le [zoom], centré sur le point focal
 * (fractions 0..1 de l'image) puis contraint à rester dans l'image.
 */
object CropMath {
    const val MIN_ZOOM = 1f
    const val MAX_ZOOM = 4f

    fun cropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int, focusX: Float, focusY: Float, zoom: Float): CropRect {
        if (srcW <= 0 || srcH <= 0) return CropRect(0, 0, 0, 0)
        val aspect = if (dstW > 0 && dstH > 0) dstW.toFloat() / dstH else 1f
        var w = srcW.toFloat()
        var h = w / aspect
        if (h > srcH) { h = srcH.toFloat(); w = h * aspect }
        val z = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        w /= z; h /= z
        val cx = focusX.coerceIn(0f, 1f) * srcW
        val cy = focusY.coerceIn(0f, 1f) * srcH
        val left = (cx - w / 2).coerceIn(0f, srcW - w)
        val top = (cy - h / 2).coerceIn(0f, srcH - h)
        val l = floor(left).toInt()
        val t = floor(top).toInt()
        return CropRect(l, t, (l + w.roundToInt()).coerceAtMost(srcW), (t + h.roundToInt()).coerceAtMost(srcH))
    }

    /** Taille de sortie bornée à [maxSide] en respectant le ratio de la cible. */
    fun outputSize(dstW: Int, dstH: Int, maxSide: Int): Pair<Int, Int> {
        val w = dstW.coerceAtLeast(1); val h = dstH.coerceAtLeast(1)
        val scale = minOf(1f, maxSide.toFloat() / maxOf(w, h))
        return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
    }
}
