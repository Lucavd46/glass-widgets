package com.glass.widgets.core

import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassRenderer
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassRendererTest {
    @Test fun bitmapIsCappedForRemoteViewsMemory() {
        val bmp = GlassRenderer.render(3000, 1500, 3f, WidgetStyle.Default, dark = true)
        assertTrue(maxOf(bmp.width, bmp.height) <= GlassRenderer.MAX_SIDE_PX)
    }

    @Test fun transparentCornersAndFilledCenter() {
        val bmp = GlassRenderer.render(400, 400, 2f, WidgetStyle.Default.copy(shadow = 0f), dark = true)
        assertEquals(0, android.graphics.Color.alpha(bmp.getPixel(0, 0)))
        assertTrue(android.graphics.Color.alpha(bmp.getPixel(200, 200)) > 0)
    }

    @Test fun clearStyleOnLightThemeUsesDarkText() {
        val p = GlassPalette.from(StylePresets.Clear, dark = false)
        assertTrue(GlassPalette.luminance(android.graphics.Color.rgb((p.onGlass.red * 255).toInt(), (p.onGlass.green * 255).toInt(), (p.onGlass.blue * 255).toInt())) < 0.3f)
        val d = GlassPalette.from(StylePresets.Dark, dark = true)
        assertEquals(1f, d.onGlass.red)
    }

    @Test fun sizeClassResolution() {
        assertEquals(WidgetSizeClass.S4x2, sizeClassFor(WidgetSizeClass.S4x2.dpSize))
        assertEquals(WidgetSizeClass.S2x2, sizeClassFor(WidgetSizeClass.S2x2.dpSize, setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2)))
        // trop petit : on prend le plus petit supporté
        assertEquals(WidgetSizeClass.S2x2, sizeClassFor(WidgetSizeClass.S1x1.dpSize, setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x4)))
    }
}
