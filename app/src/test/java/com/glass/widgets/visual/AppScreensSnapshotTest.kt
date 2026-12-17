package com.glass.widgets.visual

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.ui.FakeUiServices
import com.glass.widgets.ui.common.PlaceholderWidgetPreview
import com.glass.widgets.ui.shell.GlassAppRoot
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Captures des 5 onglets de l'application (clair et sombre), format Galaxy A56, écrites dans
 * app/build/outputs/app-screenshots/. Rendu Robolectric natif : le flou RenderEffect n'y est pas appliqué.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppScreensSnapshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shoot(name: String) {
        compose.waitForIdle()
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { root.draw(Canvas(bmp)) }
        val dir = File("build/outputs/app-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (x in 0 until bmp.width step 17) for (y in 0 until bmp.height step 17) colors += bmp.getPixel(x, y)
        assertTrue("capture $name uniforme", colors.size > 20)
    }

    private fun tour(theme: ThemeMode) {
        val s = FakeUiServices(AppSettings(onboardingDone = true, reduceMotion = true, themeMode = theme))
        compose.setContent { GlassAppRoot(s, null, onDeepLinkConsumed = {}, preview = PlaceholderWidgetPreview) }
        val t = theme.name.lowercase()
        shoot("1_accueil_$t")
        compose.onNodeWithTag("tab_explore").performClick(); shoot("2_explorer_$t")
        compose.onNodeWithTag("tab_create").performClick(); shoot("3_creer_$t")
        compose.onNodeWithTag("tab_mine").performClick(); shoot("4_mes_widgets_$t")
        compose.onNodeWithTag("tab_settings").performClick(); shoot("5_parametres_$t")
    }

    @Test fun darkTour() = tour(ThemeMode.DARK)
    @Test fun lightTour() = tour(ThemeMode.LIGHT)
}
