package com.glass.widgets.feature.dripr

import android.content.Context
import android.net.Uri
import com.glass.widgets.core.util.AppJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.util.Base64

/*
 * Format d'échange « dripr-wardrobe » version 1 (JSON) — prépare la future connexion avec l'application DRIPR.
 *
 * {
 *   "format": "dripr-wardrobe", "version": 1, "exportedAt": 1734400000000, "generator": "GLASS Widgets",
 *   "items": [ { "localId": 12, "name": "Hoodie noir", "category": "PULL", "primaryColor": "#111111",
 *               "secondaryColors": ["#FFFFFF"], "styles": ["STREETWEAR"], "warmth": 4, "waterproof": false,
 *               "sensitivities": [], "occasions": ["COURS"], "status": "PROPRE", "wearCount": 3,
 *               "lastWornAt": 1734300000000, "favorite": false, "brand": "…", "photoJpegBase64": "…" } ],
 *   "favorites": [ { "name": "…", "pieces": [12, 4, 9], "occasion": "TECHNO", "score": 8.4 } ]
 * }
 * - Les références de « favorites.pieces » pointent vers « items.localId » du même fichier.
 * - Les champs inconnus sont ignorés (compatibilité ascendante) ; une version > 1 est refusée explicitement.
 */

@Serializable
data class WardrobeExport(
    val format: String = DriprExchange.FORMAT,
    val version: Int = DriprExchange.VERSION,
    val exportedAt: Long = 0,
    val generator: String = "GLASS Widgets",
    val items: List<ExportedGarment> = emptyList(),
    val favorites: List<ExportedFavorite> = emptyList(),
)

@Serializable
data class ExportedGarment(
    val localId: Long,
    val name: String,
    val category: String,
    val primaryColor: String,
    val secondaryColors: List<String> = emptyList(),
    val styles: List<String> = emptyList(),
    val warmth: Int = 3,
    val waterproof: Boolean = false,
    val sensitivities: List<String> = emptyList(),
    val occasions: List<String> = emptyList(),
    val status: String = GarmentStatus.PROPRE.name,
    val wearCount: Int = 0,
    val lastWornAt: Long? = null,
    val favorite: Boolean = false,
    val brand: String? = null,
    val photoJpegBase64: String? = null,
)

@Serializable
data class ExportedFavorite(val name: String, val pieces: List<Long>, val occasion: String, val score: Double = 0.0)

data class ImportReport(val added: Int, val skipped: Int, val favoritesAdded: Int, val photos: Int)

/** Conversion pure entre le dressing et le format d'échange (testable sans Android). */
object DriprExchange {
    const val FORMAT = "dripr-wardrobe"
    const val VERSION = 1

    fun build(
        garments: List<Garment>,
        favorites: List<FavoriteOutfitEntity>,
        now: Long,
        photo: (Garment) -> ByteArray? = { null },
    ): WardrobeExport = WardrobeExport(
        exportedAt = now,
        items = garments.map { g ->
            ExportedGarment(
                localId = g.id, name = g.name, category = g.category.name, primaryColor = ColorHarmony.toHex(g.primaryColor),
                secondaryColors = g.secondaryColors.map { ColorHarmony.toHex(it) }, styles = g.styles.map { it.name },
                warmth = g.warmth, waterproof = g.waterproof, sensitivities = g.sensitivities.map { it.name },
                occasions = g.occasions.map { it.name }, status = g.status.name, wearCount = g.wearCount,
                lastWornAt = g.lastWornAt, favorite = g.favorite, brand = g.brand,
                photoJpegBase64 = photo(g)?.let { Base64.getEncoder().encodeToString(it) },
            )
        },
        favorites = favorites.map { f ->
            ExportedFavorite(f.name, f.pieceIds.split(',').mapNotNull { it.trim().toLongOrNull() }.filter { it > 0 }, f.occasion, f.score)
        },
    )

    fun encode(export: WardrobeExport): String = AppJson.encodeToString(export)

    /** Décode et valide un fichier. Lève [IllegalArgumentException] avec un message lisible si invalide. */
    fun decode(json: String): WardrobeExport {
        val e = runCatching { AppJson.decodeFromString<WardrobeExport>(json) }
            .getOrElse { throw IllegalArgumentException("Fichier illisible : ce n'est pas un export DRIPR valide.", it) }
        require(e.format == FORMAT) { "Format non reconnu (« ${e.format} »), attendu « $FORMAT »." }
        require(e.version in 1..VERSION) { "Version ${e.version} non prise en charge (version maximale : $VERSION). Mettez l'application à jour." }
        return e
    }

    /** Pièce du fichier → domaine (id = 0, attribué à l'insertion). Null si la pièce est invalide. */
    fun toGarment(e: ExportedGarment, photoPath: String?): Garment? {
        val category = runCatching { GarmentCategory.valueOf(e.category) }.getOrNull() ?: return null
        val color = ColorHarmony.parseHex(e.primaryColor) ?: return null
        if (e.name.isBlank()) return null
        return Garment(
            id = 0, name = e.name.trim().take(80), category = category, primaryColor = color,
            secondaryColors = e.secondaryColors.mapNotNull { ColorHarmony.parseHex(it) }.take(4),
            styles = e.styles.mapNotNull { runCatching { StyleTag.valueOf(it) }.getOrNull() }.toSet(),
            warmth = e.warmth.coerceIn(1, 5), waterproof = e.waterproof,
            sensitivities = e.sensitivities.mapNotNull { runCatching { Sensitivity.valueOf(it) }.getOrNull() }.toSet(),
            occasions = e.occasions.mapNotNull { runCatching { Occasion.valueOf(it) }.getOrNull() }.toSet(),
            photoPath = photoPath,
            status = runCatching { GarmentStatus.valueOf(e.status) }.getOrDefault(GarmentStatus.PROPRE),
            wearCount = e.wearCount.coerceAtLeast(0), lastWornAt = e.lastWornAt, favorite = e.favorite, brand = e.brand,
        )
    }

    /** Clé de déduplication à l'import (même nom, catégorie et couleur = même pièce). */
    fun identity(g: Garment): String = "${g.name.trim().lowercase()}|${g.category}|${ColorHarmony.toHex(g.primaryColor)}"

    fun decodePhoto(b64: String?): ByteArray? = b64?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
}

/**
 * Port de synchronisation du dressing avec une source externe.
 * Implémentation actuelle : fichier choisi par l'utilisateur (SAF). Une future implémentation pourra parler
 * directement à l'application DRIPR (ContentProvider exporté protégé par permission de signature, ou API HTTPS
 * authentifiée) en réutilisant le même format « dripr-wardrobe v1 ».
 */
interface DriprSyncPort {
    val label: String
    suspend fun push(export: WardrobeExport)
    suspend fun pull(): WardrobeExport
}

/** Échange par fichier JSON via le Storage Access Framework (document créé / ouvert par l'utilisateur). */
class FileDriprSyncPort(private val context: Context, private val uri: Uri) : DriprSyncPort {
    override val label: String = "Fichier"

    override suspend fun push(export: WardrobeExport) = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("Impossible d'écrire dans le fichier choisi.")
        out.use { it.write(DriprExchange.encode(export).toByteArray(Charsets.UTF_8)) }
    }

    override suspend fun pull(): WardrobeExport = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error("Impossible de lire le fichier choisi.")
        val bytes = input.use { s -> s.readBytes() }
        require(bytes.size < 40 * 1024 * 1024) { "Fichier trop volumineux." }
        DriprExchange.decode(bytes.toString(Charsets.UTF_8))
    }
}
