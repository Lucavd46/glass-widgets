package com.glass.widgets.feature.dripr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.util.ImageLoading

/** Petits éléments Glance partagés par les widgets W3 (DRIPR, Sneakers, Drops, Concert, Night). */
object W3Glance {

    /** Vignette arrondie d'une photo privée, bornée en taille (mémoire RemoteViews). */
    fun roundedThumb(context: Context, path: String?, sizePx: Int = 144, radiusFraction: Float = 0.22f): Bitmap? {
        val src = ImageLoading.decodeSampled(context, path, sizePx * 2) ?: return null
        val side = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val scaled = Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        val r = sizePx * radiusFraction
        Canvas(out).drawRoundRect(RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()), r, r, paint)
        return out
    }

    /** Pilule cliquable façon verre (zone tactile confortable). */
    @Composable
    fun Pill(text: String, action: Action, palette: GlassPalette, modifier: GlanceModifier = GlanceModifier, strong: Boolean = false, description: String? = null) {
        val bg = if (strong) palette.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = if (palette.dark) 0.16f else 0.30f)
        Box(
            modifier = modifier.cornerRadius(50.dp).background(bg).clickable(action).padding(horizontal = 12.dp, vertical = 8.dp)
                .semantics { contentDescription = description ?: text },
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = palette.text(12f, FontWeight.Bold, color = if (strong) Color.White else palette.onGlass, align = TextAlign.Center), maxLines = 1)
        }
    }

    /** Vignette : photo arrondie si disponible, sinon pastille de couleur avec emoji de catégorie. */
    @Composable
    fun Thumb(bitmap: Bitmap?, fallbackColor: Int, emoji: String, description: String, size: Dp) {
        if (bitmap != null) {
            Image(ImageProvider(bitmap), contentDescription = description, contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(size).cornerRadius(size * 0.22f))
        } else {
            Box(
                GlanceModifier.size(size).cornerRadius(size * 0.22f).background(Color(fallbackColor)).semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Text(emoji, style = androidx.glance.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(size.value * 0.42f, androidx.compose.ui.unit.TextUnitType.Sp)))
            }
        }
    }

    /** Message d'état vide explicite avec action. */
    @Composable
    fun Empty(title: String, message: String, palette: GlassPalette, cta: String? = null, action: Action? = null) {
        val compact = androidx.glance.LocalSize.current.height.value < 160f
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = palette.title(14f).copy(textAlign = TextAlign.Center), maxLines = if (compact) 1 else 2)
            Text(message, style = palette.caption(11f).copy(textAlign = TextAlign.Center), maxLines = if (compact) 2 else 4)
            if (cta != null && action != null) {
                androidx.glance.layout.Spacer(GlanceModifier.size(6.dp))
                Pill(cta, action, palette, strong = true)
            }
        }
    }
}
