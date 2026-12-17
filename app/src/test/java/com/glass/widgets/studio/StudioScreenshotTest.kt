package com.glass.widgets.studio

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.ui.theme.GlassTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Captures d'écran réelles du Studio (rendu natif Robolectric), écrites dans `app/build/outputs/studio-screenshots/`.
 * Vérifie que l'image n'est pas uniforme (l'écran a réellement été dessiné).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var db: CoreDatabase
    private lateinit var repo: WidgetConfigRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        repo = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun capture(name: String, appTheme: ThemeMode, scrollTo: String? = null, prepare: (StudioViewModel) -> Unit = {}) {
        val vm = StudioViewModel(StudioTarget.New(WidgetType.SMART_CLOCK), repo, FakeStudioEnv(), autoLoad = false)
        runBlocking { vm.load() }
        prepare(vm)
        compose.setContent { GlassTheme(themeMode = appTheme, reduceMotion = true) { StudioContent(vm, {}, showLivePreview = false) } }
        compose.waitForIdle()
        scrollTo?.let { compose.onNodeWithText(it).performScrollTo(); compose.waitForIdle() }
        // Dessin direct de la vue racine (PixelCopy n'est pas disponible sous Robolectric).
        val root = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { root.draw(Canvas(bmp)) }
        val dir = File("build/outputs/studio-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (x in 0 until bmp.width step 17) for (y in 0 until bmp.height step 17) colors += bmp.getPixel(x, y)
        assertTrue("capture $name uniforme (${colors.size} couleurs)", colors.size > 20)
    }

    @Test fun studioDark() = capture("studio_dark", ThemeMode.DARK)
    @Test fun studioLight() = capture("studio_light", ThemeMode.LIGHT)
    @Test fun studioTintedPreset() = capture("studio_tinted_couleurs", ThemeMode.DARK, scrollTo = "Mode") { it.applyPreset(StylePresets.Tinted) }
}
