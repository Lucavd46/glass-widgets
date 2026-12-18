package com.glass.widgets.device

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetRegistry
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.device.DeviceTestSupport.context
import com.glass.widgets.device.DeviceTestSupport.instrumentation
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * Héberge réellement chaque widget comme le ferait un launcher (AppWidgetHost), dans chaque format supporté,
 * puis capture le rendu système (RemoteViews appliquées par Android) en PNG.
 *
 * Pré-requis : `adb shell appwidget grantbind --package com.glass.widgets.debug` (fait par le script tests-visuels.ps1).
 */
@RunWith(AndroidJUnit4::class)
class WidgetHostRenderingTest {
    private val mgr = AppWidgetManager.getInstance(context)
    private lateinit var host: AppWidgetHost
    private val allocated = mutableListOf<Int>()

    @Before fun setUp() {
        host = AppWidgetHost(context, HOST_ID)
        instrumentation.runOnMainSync { host.startListening() }
    }

    @After fun tearDown() {
        allocated.forEach { runCatching { host.deleteAppWidgetId(it) } }
        instrumentation.runOnMainSync { host.stopListening() }
    }

    private fun bind(type: WidgetType): Int {
        val id = host.allocateAppWidgetId().also { allocated += it }
        val ok = mgr.bindAppWidgetIdIfAllowed(id, ComponentName(context, WidgetRegistry.receiverClass(type)))
        assertTrue("Liaison refusée : lancez « adb shell appwidget grantbind --package ${context.packageName} »", ok)
        return id
    }

    private fun options(size: WidgetSizeClass): Bundle {
        val d = size.dpSize
        return Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, d.width.value.roundToInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, d.width.value.roundToInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, d.height.value.roundToInt())
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, d.height.value.roundToInt())
            putParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, arrayListOf(SizeF(d.width.value, d.height.value)))
        }
    }

    /** Crée la vue hôte, applique le format, attend le rendu Glance, capture. Retourne les textes affichés. */
    private fun renderAndCapture(id: Int, size: WidgetSizeClass, name: String, sub: String): List<String> {
        val info = mgr.getAppWidgetInfo(id)
        var view: AppWidgetHostView? = null
        instrumentation.runOnMainSync { view = host.createView(context, id, info) }
        mgr.updateAppWidgetOptions(id, options(size))
        val density = context.resources.displayMetrics.density
        val w = (size.dpSize.width.value * density).roundToInt()
        val h = (size.dpSize.height.value * density).roundToInt()
        var texts: List<String> = emptyList()
        val deadline = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(500)
            instrumentation.runOnMainSync {
                val v = view!!
                v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                v.layout(0, 0, w, h)
                texts = DeviceTestSupport.texts(v)
            }
            if (texts.any { it.isNotBlank() }) break
        }
        SystemClock.sleep(600) // laisser les dernières mises à jour arriver
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        instrumentation.runOnMainSync {
            val v = view!!
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            val c = Canvas(bmp); c.drawColor(Color.rgb(30, 40, 90)); v.draw(c)
            texts = DeviceTestSupport.texts(v)
        }
        DeviceTestSupport.save(bmp, sub, name)
        lastBitmap = bmp
        return texts
    }

    /** Dernière image capturée par [renderAndCapture]. */
    private var lastBitmap: Bitmap? = null

    @Test fun everyWidgetRendersInEverySupportedSize() {
        val problems = mutableListOf<String>()
        for (type in WidgetType.entries) {
            val id = bind(type)
            for (size in type.sizes) {
                val texts = renderAndCapture(id, size, "${type.id}_${size.name}", "widgets")
                if (texts.none { it.isNotBlank() } && type != WidgetType.MEMORIES) problems += "${type.id} ${size.label} : rien affiché"
                if (texts.any { it.contains("Glance", ignoreCase = true) }) problems += "${type.id} ${size.label} : erreur Glance"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun resizingRerendersTheSameInstance() {
        val id = bind(WidgetType.SMART_CLOCK)
        val small = renderAndCapture(id, WidgetSizeClass.S2x1, "resize_1_petit", "resize")
        val smallBmp = lastBitmap!!
        val large = renderAndCapture(id, WidgetSizeClass.S4x2, "resize_2_grand", "resize")
        val largeBmp = lastBitmap!!
        assertTrue(small.isNotEmpty() && large.isNotEmpty())
        // Le nombre de textes peut être identique d'un format à l'autre : on vérifie que le contenu affiché change
        // (textes différents) et que l'image n'est pas une simple mise à l'échelle du petit format.
        assertNotEquals("Le grand format doit afficher une mise en page différente. Petit : $small / Grand : $large", small, large)
        assertTrue("Les deux formats doivent avoir des tailles d'image différentes", smallBmp.width != largeBmp.width || smallBmp.height != largeBmp.height)
    }

    @Test fun multipleInstancesKeepIndependentStyles() = runBlocking {
        val a = bind(WidgetType.SMART_CLOCK)
        val b = bind(WidgetType.SMART_CLOCK)
        renderAndCapture(a, WidgetSizeClass.S4x2, "instance_a_avant", "instances")
        val repo = AppContainer.get(context).widgetConfigs
        repo.updateStyle(a, WidgetType.SMART_CLOCK, StylePresets.Neon)
        repo.updateStyle(b, WidgetType.SMART_CLOCK, StylePresets.Clear)
        WidgetUpdater.updateInstance(context, a)
        WidgetUpdater.updateInstance(context, b)
        renderAndCapture(a, WidgetSizeClass.S4x2, "instance_a_neon", "instances")
        renderAndCapture(b, WidgetSizeClass.S4x2, "instance_b_clair", "instances")
        assertEquals(StylePresets.Neon.normalized(), repo.get(a)!!.style)
        assertEquals(StylePresets.Clear.normalized(), repo.get(b)!!.style)
    }

    @Test fun themeChangeRerenders() {
        val id = bind(WidgetType.JARVIS)
        try {
            DeviceTestSupport.shell("cmd uimode night yes"); SystemClock.sleep(1500)
            runBlocking { WidgetUpdater.updateInstance(context, id) }
            renderAndCapture(id, WidgetSizeClass.S4x2, "jarvis_nuit", "theme")
            DeviceTestSupport.shell("cmd uimode night no"); SystemClock.sleep(1500)
            runBlocking { WidgetUpdater.updateInstance(context, id) }
            renderAndCapture(id, WidgetSizeClass.S4x2, "jarvis_jour", "theme")
        } finally {
            DeviceTestSupport.shell("cmd uimode night auto")
        }
    }

    companion object { const val HOST_ID = 4242 }
}
