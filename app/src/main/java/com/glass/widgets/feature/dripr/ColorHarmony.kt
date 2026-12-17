package com.glass.widgets.feature.dripr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Analyse de couleurs en Kotlin pur (HSL), pour la note d'harmonie et les noms de couleurs affichés. */
object ColorHarmony {

    data class Hsl(val h: Float, val s: Float, val l: Float)

    fun hsl(argb: Int): Hsl {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val l = (mx + mn) / 2f
        val d = mx - mn
        if (d < 1e-6f) return Hsl(0f, 0f, l)
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f))
            g -> ((b - r) / d + 2f)
            else -> ((r - g) / d + 4f)
        } * 60f
        return Hsl(h, s, l)
    }

    /** Neutres : noir, blanc, gris, marine très sombre, beige/écru peu saturé. */
    fun isNeutral(argb: Int): Boolean {
        val c = hsl(argb)
        if (c.s < 0.15f || c.l < 0.13f || c.l > 0.93f) return true
        val beige = c.h in 20f..55f && c.s < 0.40f && c.l > 0.55f
        val navy = c.h in 200f..250f && c.l < 0.25f
        val darkKhaki = c.h in 40f..90f && c.s < 0.30f && c.l < 0.45f
        return beige || navy || darkKhaki
    }

    fun hueDistance(a: Float, b: Float): Float { val d = abs(a - b) % 360f; return if (d > 180f) 360f - d else d }

    /** Famille de couleur (utilisée pour compter les couleurs dominantes). */
    fun family(argb: Int): String {
        val c = hsl(argb)
        if (isNeutral(argb)) return when {
            c.l < 0.25f -> "sombre"
            c.l > 0.80f -> "clair"
            c.h in 20f..55f && c.s >= 0.12f -> "beige"
            else -> "gris"
        }
        return "teinte-" + (((c.h + 15f) % 360f) / 30f).toInt()
    }

    /** Harmonie de deux teintes non neutres (0..1) et sa nature. */
    fun pairHarmony(a: Int, b: Int): Pair<Double, String> {
        val d = hueDistance(hsl(a).h, hsl(b).h)
        return when {
            d <= 20f -> 1.0 to "camaïeu"
            d <= 45f -> 0.95 to "analogues"
            d in 150f..210f -> 0.9 to "complémentaires"
            d in 105f..135f -> 0.7 to "triade"
            d < 75f -> 0.6 to "proches"
            else -> 0.35 to "contraste risqué"
        }
    }

    private val named = listOf(
        "Noir" to 0xFF111111.toInt(), "Blanc" to 0xFFF5F5F5.toInt(), "Gris" to 0xFF8A8A8A.toInt(), "Gris clair" to 0xFFC8C8C8.toInt(),
        "Anthracite" to 0xFF3A3A3A.toInt(), "Beige" to 0xFFD8C3A5.toInt(), "Écru" to 0xFFEDE3CF.toInt(), "Marron" to 0xFF6B4226.toInt(),
        "Camel" to 0xFFB5834F.toInt(), "Kaki" to 0xFF6B6B3A.toInt(), "Vert" to 0xFF2E8B3E.toInt(), "Vert d'eau" to 0xFF7FD1B9.toInt(),
        "Bleu" to 0xFF2A62D4.toInt(), "Bleu ciel" to 0xFF8EC5FF.toInt(), "Marine" to 0xFF1B2440.toInt(), "Denim" to 0xFF4A6A93.toInt(),
        "Violet" to 0xFF7A3FC2.toInt(), "Lilas" to 0xFFC3A6E8.toInt(), "Rose" to 0xFFF29AC0.toInt(), "Fuchsia" to 0xFFE0218A.toInt(),
        "Rouge" to 0xFFD32F2F.toInt(), "Bordeaux" to 0xFF6D1A2A.toInt(), "Orange" to 0xFFF57C1F.toInt(), "Jaune" to 0xFFF4D03F.toInt(),
    )

    /** Nom français approché d'une couleur (affichage, TalkBack). */
    fun name(argb: Int): String = named.minBy { (_, c) -> distance(argb, c) }.first

    private fun distance(a: Int, b: Int): Double {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return sqrt((2.0 * dr * dr) + 4.0 * dg * dg + 3.0 * db * db)
    }

    fun toHex(argb: Int): String = "#%06X".format(argb and 0xFFFFFF)
    fun parseHex(hex: String): Int? = hex.trim().removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)?.let { (0xFF000000 or it).toInt() }

    /**
     * Note d'harmonie (0..1) d'un ensemble de couleurs principales + raisons lisibles.
     * Règles : base neutre sûre, une couleur d'accent idéale, analogues/complémentaires bonus, > 3 couleurs dominantes pénalisé.
     */
    fun score(colors: List<Int>): Pair<Double, List<String>> {
        if (colors.isEmpty()) return 0.5 to emptyList()
        val reasons = mutableListOf<String>()
        val accents = colors.filterNot { isNeutral(it) }
        val families = colors.map { family(it) }.toSet()
        var s: Double = when {
            accents.isEmpty() -> { reasons += "Base 100 % neutre : toujours juste"; 0.88 }
            accents.map { family(it) }.toSet().size == 1 -> { reasons += "Une seule couleur d'accent (${name(accents.first())}) sur base neutre"; 1.0 }
            else -> {
                val pairs = accents.indices.flatMap { i -> (i + 1 until accents.size).map { j -> pairHarmony(accents[i], accents[j]) } }
                val avg = pairs.map { it.first }.average()
                val kinds = pairs.map { it.second }.distinct()
                reasons += "Couleurs " + kinds.joinToString(", ")
                avg
            }
        }
        if (families.size > 3) {
            val over = families.size - 3
            s -= 0.22 * over
            reasons += "${families.size} couleurs dominantes (max conseillé : 3)"
        } else {
            reasons += "${families.size} couleur${if (families.size > 1) "s" else ""} dominante${if (families.size > 1) "s" else ""}"
        }
        return s.coerceIn(0.0, 1.0) to reasons
    }
}
