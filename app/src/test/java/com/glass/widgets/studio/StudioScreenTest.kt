package com.glass.widgets.studio

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.ui.theme.GlassTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests d'interface du Widget Studio (Robolectric + Compose UI test). L'aperçu RemoteViews est remplacé par un texte. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StudioScreenTest {
    @get:Rule val compose = createComposeRule()

    private lateinit var db: CoreDatabase
    private lateinit var repo: WidgetConfigRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        repo = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun show(target: StudioTarget, appTheme: ThemeMode = ThemeMode.DARK, onBack: () -> Unit = {}): StudioViewModel {
        val vm = StudioViewModel(target, repo, FakeStudioEnv(), autoLoad = false)
        runBlocking { vm.load() }
        compose.setContent {
            GlassTheme(themeMode = appTheme, reduceMotion = true) { StudioContent(vm, onBack, showLivePreview = false) }
        }
        compose.waitForIdle()
        return vm
    }

    @Test fun plusAndMinusButtonsChangeTheValue() {
        val vm = show(StudioTarget.New(WidgetType.SMART_CLOCK))
        compose.onNodeWithText("Verre").performScrollTo().performClick()
        compose.waitForIdle()
        val before = vm.state.value.style.transparency
        compose.onNodeWithContentDescription("Augmenter Transparence").performScrollTo().performClick()
        compose.waitForIdle()
        val up = vm.state.value.style.transparency
        assertTrue("$before -> $up", up > before)
        compose.onNodeWithContentDescription("Transparence")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "${kotlin.math.round(up * 100).toInt()} %"))
        compose.onNodeWithContentDescription("Diminuer Transparence").performClick()
        compose.onNodeWithContentDescription("Diminuer Transparence").performClick()
        compose.waitForIdle()
        assertTrue(vm.state.value.style.transparency < before)
        // Bouton Annuler (barre haute) disponible après une modification.
        compose.onNodeWithContentDescription("Annuler la dernière modification").assertIsDisplayed()
    }

    @Test fun selectingAPresetAppliesIt() {
        val vm = show(StudioTarget.New(WidgetType.SMART_CLOCK))
        // Action de clic sémantique (chemin TalkBack / Switch Access), indépendante du défilement de la rangée.
        compose.onNode(hasContentDescription("Modèle Néon")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue("style=${vm.state.value.style}", presetMatches(vm.state.value.style, StylePresets.Neon))
        compose.onNode(hasContentDescription("Modèle Teinté")).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitForIdle()
        assertTrue(presetMatches(vm.state.value.style, StylePresets.Tinted))
    }

    @Test fun themeModeSegmentChangesWidgetTheme() {
        val vm = show(StudioTarget.New(WidgetType.SMART_CLOCK), appTheme = ThemeMode.LIGHT)
        compose.onNodeWithText("Mode").performScrollTo()
        // « Sombre » apparaît aussi dans le fond d'aperçu et les modèles : le segment « Mode » est le dernier.
        compose.onAllNodesWithText("Sombre").let { nodes ->
            val n = nodes.fetchSemanticsNodes().size
            nodes[n - 1].performScrollTo().performClick()
        }
        compose.waitForIdle()
        assertEquals(ThemeMode.DARK, vm.state.value.style.themeMode)
        compose.onNodeWithText("Auto").performClick()
        compose.waitForIdle()
        assertEquals(ThemeMode.AUTO, vm.state.value.style.themeMode)
    }

    @Test fun appThemeSwitchKeepsStudioUsable() {
        val vm = StudioViewModel(StudioTarget.New(WidgetType.FOCUS), repo, FakeStudioEnv(), autoLoad = false)
        runBlocking { vm.load() }
        var mode by mutableStateOf(ThemeMode.LIGHT)
        compose.setContent { GlassTheme(themeMode = mode, reduceMotion = true) { StudioContent(vm, {}, showLivePreview = false) } }
        listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AUTO, ThemeMode.LIGHT).forEach { m ->
            mode = m
            compose.waitForIdle()
            compose.onNodeWithText("Widget Studio").assertIsDisplayed()
            compose.onNodeWithText("Enregistrer").assertIsDisplayed()
        }
        // L'état d'édition survit au changement de thème de l'application.
        vm.update("corner") { it.copy(cornerRadiusDp = 8f) }
        mode = ThemeMode.DARK
        compose.waitForIdle()
        assertEquals(8f, vm.state.value.style.cornerRadiusDp)
        compose.onNodeWithContentDescription("Annuler la dernière modification").assertIsDisplayed()
    }

    @Test fun savingNewConfigClosesScreen() {
        var closed = false
        val vm = show(StudioTarget.New(WidgetType.FOCUS), onBack = { closed = true })
        compose.onNodeWithText("Enregistrer").performClick()
        // Room écrit sur ses propres threads puis reprend sur le thread principal (Looper Robolectric) : on le fait tourner.
        repeat(500) { if (!closed) { shadowOf(Looper.getMainLooper()).idle(); compose.waitForIdle(); Thread.sleep(10) } }
        assertEquals("état : ${vm.state.value}", true, closed)
        assertTrue(closed)
        assertTrue(vm.state.value.savedConfigId != null)
    }

    @Test fun backWithUnsavedChangesAsksConfirmation() {
        var closed = false
        val vm = show(StudioTarget.New(WidgetType.FOCUS), onBack = { closed = true })
        vm.update("corner") { it.copy(cornerRadiusDp = 2f) }
        compose.onNodeWithContentDescription("Retour").performClick()
        compose.onNodeWithText("Modifications non enregistrées").assertIsDisplayed()
        compose.onNodeWithText("Quitter sans enregistrer").performClick()
        compose.waitForIdle()
        assertTrue(closed)
        assertEquals(WidgetStyle.Default, vm.state.value.style)
    }
}
