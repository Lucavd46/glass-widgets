package com.glass.widgets.visual

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.app.WidgetRegistry
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.roundToInt

/**
 * Rendu hors écran de CHAQUE widget dans CHAQUE format supporté, avec le vrai code Glance → RemoteViews,
 * sur un faux fond d'écran coloré, en thème sombre et clair. Les PNG sont écrits dans
 * app/build/outputs/widget-snapshots/ pour inspection visuelle.
 *
 * Limites : rendu Robolectric (moteur graphique natif de l'hôte), pas One UI ; les données sont celles d'une
 * installation vierge (états vides / « à configurer »), aucune donnée fictive n'est injectée.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetRenderSnapshotTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val outDir = File("build/outputs/widget-snapshots").apply { mkdirs() }

    private fun wallpaper(w: Int, h: Int, dark: Boolean): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val colors = if (dark) intArrayOf(Color.rgb(20, 12, 48), Color.rgb(40, 70, 160), Color.rgb(160, 60, 40))
        else intArrayOf(Color.rgb(250, 200, 160), Color.rgb(150, 190, 250), Color.rgb(240, 160, 220))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP) })
        return b
    }

    private fun allTexts(v: View, out: MutableList<String>) {
        if (v is TextView) out += v.text.toString()
        if (v is ViewGroup) for (i in 0 until v.childCount) allTexts(v.getChildAt(i), out)
    }

    private fun render(type: WidgetType, dark: Boolean): List<String> {
        val problems = mutableListOf<String>()
        val density = context.resources.displayMetrics.density
        for (size in type.sizes) {
            val style = (if (dark) StylePresets.Default else StylePresets.Clear).copy(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
            val cfg = WidgetInstanceConfig(-100, type, style, emptyMap(), null)
            val rv = runBlocking { WidgetRegistry.widget(type).renderPreview(context, cfg, size.dpSize) }
            val wPx = (size.dpSize.width.value * density).roundToInt()
            val hPx = (size.dpSize.height.value * density).roundToInt()
            // Attaché à une vraie fenêtre d'activité : TextClock / Chronometer ne s'affichent qu'une fois attachés.
            val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
            val parent = FrameLayout(activity)
            activity.setContentView(parent)
            val view = rv.apply(activity, parent)
            parent.addView(view, FrameLayout.LayoutParams(wPx, hPx))
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            parent.measure(View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY))
            parent.layout(0, 0, wPx, hPx)
            val pad = (12 * density).roundToInt()
            val bmp = wallpaper(wPx + 2 * pad, hPx + 2 * pad, dark)
            val c = Canvas(bmp); c.translate(pad.toFloat(), pad.toFloat()); parent.draw(c)
            File(outDir, "${type.id}_${size.name}_${if (dark) "dark" else "light"}.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val texts = mutableListOf<String>(); allTexts(view, texts)
            if (texts.any { it.contains("Glance", ignoreCase = true) && it.contains("error", ignoreCase = true) }) problems += "${type.id} ${size.label}: erreur Glance"
            if (texts.none { it.isNotBlank() } && type != WidgetType.MEMORIES) problems += "${type.id} ${size.label}: aucun texte rendu"
        }
        return problems
    }

    @Test fun everyWidgetRendersInEverySupportedSize_dark() {
        val problems = WidgetType.entries.flatMap { render(it, dark = true) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun everyWidgetRendersInEverySupportedSize_light() {
        val problems = WidgetType.entries.flatMap { render(it, dark = false) }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
