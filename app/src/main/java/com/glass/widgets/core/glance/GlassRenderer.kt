package com.glass.widgets.core.glance

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.style.WidgetStyle
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Rendu « Liquid Glass » approximé pour les widgets.
 *
 * Les widgets Android (RemoteViews) ne peuvent pas flouter dynamiquement le fond d'écran situé derrière eux.
 * On pré-calcule donc un bitmap qui simule le verre : dégradé translucide, voile dépoli, reflet spéculaire
 * en haut à gauche, liseré lumineux sur les bordures et ombre douce. Si une image de fond est choisie,
 * elle est floutée une seule fois (réduction/agrandissement bilinéaire) puis teintée.
 */
object GlassRenderer {
    /** Taille max d'un côté du bitmap : limite la mémoire RemoteViews (et la batterie). */
    const val MAX_SIDE_PX = 720

    fun isDark(context: Context, style: WidgetStyle): Boolean = when (style.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    /** Facteur d'échelle pour rester sous [MAX_SIDE_PX]. */
    fun scaleFor(widthPx: Int, heightPx: Int): Float {
        val m = max(widthPx, heightPx)
        return if (m <= MAX_SIDE_PX) 1f else MAX_SIDE_PX.toFloat() / m
    }

    fun render(
        widthPx: Int,
        heightPx: Int,
        density: Float,
        style: WidgetStyle,
        dark: Boolean,
        backgroundImage: Bitmap? = null,
    ): Bitmap {
        val s = style.normalized()
        val scale = scaleFor(widthPx, heightPx)
        val w = max(8, (widthPx * scale).roundToInt())
        val h = max(8, (heightPx * scale).roundToInt())
        val d = density * scale
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        val shadowPad = (s.shadow * 6f * d)
        val rect = RectF(shadowPad, shadowPad * 0.6f, w - shadowPad, h - shadowPad * 1.4f)
        val radius = min(s.cornerRadiusDp * d, min(rect.width(), rect.height()) / 2f)
        val path = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        // 1. Ombre douce
        if (s.shadow > 0.01f) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.TRANSPARENT
                setShadowLayer(shadowPad * 1.2f + 1f, 0f, shadowPad * 0.5f, Color.argb((s.shadow * 110).roundToInt(), 0, 0, 0))
            }
            // Couleur de remplissage quasi transparente pour que seule l'ombre soit visible
            shadowPaint.color = Color.argb(1, 0, 0, 0)
            c.drawPath(path, shadowPaint)
        }

        c.save()
        c.clipPath(path)

        // 2. Fond : image floutée ou dégradé translucide
        val baseAlpha = ((1f - s.transparency) * 255).roundToInt().coerceIn(0, 255)
        if (backgroundImage != null) {
            val blurred = frostedCopy(backgroundImage, w, h, s.glassIntensity)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            c.drawBitmap(blurred, null, rect, p)
            if (blurred !== backgroundImage) blurred.recycle()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        if (s.useGradient) {
            fill.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                withAlpha(s.gradientStart, baseAlpha), withAlpha(s.gradientEnd, baseAlpha), Shader.TileMode.CLAMP)
        } else {
            fill.color = withAlpha(s.gradientStart, baseAlpha)
        }
        c.drawRect(rect, fill)

        // 3. Voile dépoli (verre givré) : blanc en clair, noir fumé en sombre
        val frost = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            val a = (s.glassIntensity * if (dark) 70 else 90).roundToInt()
            color = if (dark) Color.argb(a, 18, 20, 28) else Color.argb(a, 255, 255, 255)
        }
        c.drawRect(rect, frost)

        // 4. Halo lumineux interne (lumière diffuse depuis le haut)
        if (s.glassIntensity > 0.05f) {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(rect.left + rect.width() * 0.25f, rect.top, max(rect.width(), rect.height()) * 0.9f,
                    Color.argb((s.glassIntensity * 55).roundToInt(), 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            }
            c.drawRect(rect, glow)
        }

        // 5. Reflet spéculaire en diagonale
        if (s.reflection > 0.01f) {
            val refl = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(rect.left, rect.top, rect.left + rect.width() * 0.6f, rect.top + rect.height() * 0.55f,
                    intArrayOf(Color.argb((s.reflection * 70).roundToInt(), 255, 255, 255), Color.argb((s.reflection * 18).roundToInt(), 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            }
            c.drawRect(rect, refl)
        }
        c.restore()

        // 6. Liseré : bordure lumineuse plus intense en haut à gauche (effet de réfraction)
        if (s.borderWidthDp > 0.01f && s.borderOpacity > 0.01f) {
            val bw = s.borderWidthDp * d
            val inset = RectF(rect.left + bw / 2, rect.top + bw / 2, rect.right - bw / 2, rect.bottom - bw / 2)
            val a1 = (s.borderOpacity * 255).roundToInt().coerceIn(0, 255)
            val a2 = (s.borderOpacity * 70).roundToInt().coerceIn(0, 255)
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = bw
                shader = LinearGradient(inset.left, inset.top, inset.right, inset.bottom,
                    intArrayOf(Color.argb(a1, 255, 255, 255), Color.argb(a2, 255, 255, 255), Color.argb((a1 * 0.6f).roundToInt(), 255, 255, 255)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            }
            val r2 = max(0f, radius - bw / 2)
            c.drawRoundRect(inset, r2, r2, border)
        }
        return bmp
    }

    /** Flou approximatif peu coûteux : réduction forte puis agrandissement filtré, recadrage centré. */
    fun frostedCopy(src: Bitmap, targetW: Int, targetH: Int, intensity: Float): Bitmap {
        val factor = (4 + intensity * 20).roundToInt()
        val smallW = max(2, targetW / factor)
        val smallH = max(2, targetH / factor)
        // recadrage centré (center-crop)
        val srcRatio = src.width.toFloat() / src.height
        val dstRatio = targetW.toFloat() / targetH
        val (cw, ch) = if (srcRatio > dstRatio) (src.height * dstRatio).roundToInt() to src.height else src.width to (src.width / dstRatio).roundToInt()
        val cx = (src.width - cw) / 2
        val cy = (src.height - ch) / 2
        val cropped = Bitmap.createBitmap(src, cx.coerceAtLeast(0), cy.coerceAtLeast(0), cw.coerceAtMost(src.width), ch.coerceAtMost(src.height))
        if (intensity < 0.05f) return Bitmap.createScaledBitmap(cropped, targetW, targetH, true)
        val small = Bitmap.createScaledBitmap(cropped, smallW, smallH, true)
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.shader = BitmapShader(small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(targetW.toFloat() / smallW, targetH.toFloat() / smallH) })
        }
        Canvas(out).drawRect(0f, 0f, targetW.toFloat(), targetH.toFloat(), p)
        if (cropped !== src) cropped.recycle()
        small.recycle()
        return out
    }

    fun withAlpha(argb: Long, alpha: Int): Int {
        val c = argb.toInt()
        return Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
    }
}
