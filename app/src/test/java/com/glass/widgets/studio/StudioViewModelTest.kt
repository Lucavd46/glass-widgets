package com.glass.widgets.studio

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.style.WidgetStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioViewModelTest {
    private lateinit var db: CoreDatabase
    private lateinit var repo: WidgetConfigRepository
    private var now = 0L

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        repo = WidgetConfigRepository(db)
    }

    @After fun tearDown() { db.close(); Dispatchers.resetMain() }

    private suspend fun vm(target: StudioTarget, env: FakeStudioEnv = FakeStudioEnv()) =
        StudioViewModel(target, repo, env, clock = { now }, autoLoad = false).also { it.load() }

    // ---------- Modifier / annuler ----------

    @Test fun editMarksDirtyAndUndoRestores() = runTest {
        val vm = vm(StudioTarget.New(WidgetType.SMART_CLOCK))
        assertFalse(vm.state.value.dirty)
        vm.update("corner") { it.copy(cornerRadiusDp = 10f) }
        assertTrue(vm.state.value.dirty)
        assertTrue(vm.state.value.canUndo)
        vm.undo()
        assertEquals(WidgetStyle.Default, vm.state.value.style)
        assertFalse(vm.state.value.canUndo)
        assertFalse(vm.state.value.dirty)
    }

    @Test fun rapidChangesOfSameSettingAreOneUndoStep() = runTest {
        val vm = vm(StudioTarget.New(WidgetType.SMART_CLOCK))
        now = 1_000; vm.update("transparency") { it.copy(transparency = 0.6f) }
        now = 1_100; vm.update("transparency") { it.copy(transparency = 0.7f) }
        now = 1_200; vm.update("transparency") { it.copy(transparency = 0.8f) }
        now = 5_000; vm.update("transparency") { it.copy(transparency = 0.9f) }
        vm.undo()
        assertEquals(0.8f, vm.state.value.style.transparency, 0.0001f)
        vm.undo()
        assertEquals(WidgetStyle.Default.transparency, vm.state.value.style.transparency, 0.0001f)
    }

    @Test fun valuesAreClampedAndNoOpIsIgnored() = runTest {
        val vm = vm(StudioTarget.New(WidgetType.SMART_CLOCK))
        vm.update("corner") { it.copy(cornerRadiusDp = 999f) }
        assertEquals(48f, vm.state.value.style.cornerRadiusDp)
        vm.undo()
        vm.update("noop") { it }
        assertFalse(vm.state.value.canUndo)
    }

    @Test fun presetKeepsBackgroundAndResetIsUndoable() = runTest {
        val env = FakeStudioEnv()
        val vm = vm(StudioTarget.New(WidgetType.SMART_CLOCK), env)
        vm.importBackground(Uri.parse("content://media/1"))
        assertEquals(env.importResult, vm.state.value.style.backgroundImageUri)
        assertEquals(env.palette, vm.state.value.paletteColors)
        vm.applyPreset(StylePresets.Neon)
        assertEquals(StylePresets.Neon.primaryColor, vm.state.value.style.primaryColor)
        assertEquals(env.importResult, vm.state.value.style.backgroundImageUri)
        assertTrue(presetMatches(vm.state.value.style, StylePresets.Neon))
        vm.resetToDefault()
        assertEquals(WidgetStyle.Default, vm.state.value.style)
        vm.undo()
        assertEquals(StylePresets.Neon.primaryColor, vm.state.value.style.primaryColor)
    }

    @Test fun themeModeChange() = runTest {
        val vm = vm(StudioTarget.New(WidgetType.SMART_CLOCK))
        ThemeMode.entries.forEach { m ->
            vm.update("theme") { it.copy(themeMode = m) }
            assertEquals(m, vm.state.value.style.themeMode)
        }
    }

    // ---------- Cible Instance ----------

    @Test fun instanceTargetSavesStyleOnlyAndUpdatesWidget() = runTest {
        repo.updateSettings(7, WidgetType.SMART_CLOCK, mapOf("clock.city" to "Paris"))
        val env = FakeStudioEnv()
        val vm = vm(StudioTarget.Instance(7), env)
        assertEquals(WidgetType.SMART_CLOCK, vm.state.value.type)
        assertFalse(vm.state.value.hasName)
        vm.update("primary") { it.copy(primaryColor = 0xFF00FF00) }
        val out = vm.saveNow()
        assertTrue(out is SaveOutcome.Saved)
        assertEquals(listOf(7), env.updatedInstances)
        val cfg = repo.get(7)!!
        assertEquals(0xFF00FF00, cfg.style.primaryColor)
        assertEquals("Paris", cfg.settings["clock.city"])
        assertFalse(vm.state.value.dirty)
    }

    @Test fun instanceWithoutConfigUsesLauncherType() = runTest {
        val vm = vm(StudioTarget.Instance(12), FakeStudioEnv(placed = mapOf(12 to WidgetType.FOCUS)))
        assertEquals(WidgetType.FOCUS, vm.state.value.type)
        assertNotNull(repo.get(12))
    }

    @Test fun unknownInstanceShowsError() = runTest {
        val vm = vm(StudioTarget.Instance(404))
        assertNull(vm.state.value.type)
        assertNotNull(vm.state.value.error)
        assertTrue(vm.saveNow() is SaveOutcome.Failed)
    }

    @Test fun instancesAreIndependent() = runTest {
        repo.getOrCreate(1, WidgetType.SMART_CLOCK)
        repo.getOrCreate(2, WidgetType.SMART_CLOCK)
        val a = vm(StudioTarget.Instance(1))
        val b = vm(StudioTarget.Instance(2))
        a.applyPreset(StylePresets.Dark)
        b.applyPreset(StylePresets.Sunset)
        a.saveNow(); b.saveNow()
        assertEquals(StylePresets.Dark.normalized(), repo.get(1)!!.style)
        assertEquals(StylePresets.Sunset.normalized(), repo.get(2)!!.style)
        // Modifier puis annuler l'une ne change pas l'autre.
        val a2 = vm(StudioTarget.Instance(1))
        a2.update("corner") { it.copy(cornerRadiusDp = 4f) }
        a2.revert()
        assertEquals(StylePresets.Dark.normalized(), a2.state.value.style)
        assertEquals(StylePresets.Sunset.normalized(), repo.get(2)!!.style)
    }

    // ---------- Cible New ----------

    @Test fun newTargetCreatesSavedConfigWithDefaultNameAndOptionalPin() = runTest {
        val env = FakeStudioEnv()
        val vm = vm(StudioTarget.New(WidgetType.JARVIS), env)
        assertTrue(vm.state.value.isNew)
        assertTrue(vm.state.value.hasName)
        vm.update("theme") { it.copy(themeMode = ThemeMode.DARK) }
        vm.setPinAfterSave(true)
        val out = vm.saveNow() as SaveOutcome.Saved
        val id = out.savedConfigId!!
        assertEquals(true, out.pinRequested)
        assertEquals(listOf(WidgetType.JARVIS to id), env.pinRequests)
        val e = repo.getSaved(id)!!
        assertEquals(StudioViewModel.defaultName(WidgetType.JARVIS), e.name)
        assertEquals(ThemeMode.DARK, repo.decodeStyle(e.styleJson).themeMode)
        // Second enregistrement : mise à jour, pas de doublon.
        vm.setName("Mon Jarvis")
        vm.setPinAfterSave(false)
        val out2 = vm.saveNow() as SaveOutcome.Saved
        assertEquals(id, out2.savedConfigId)
        assertNull(out2.pinRequested)
        assertEquals("Mon Jarvis", repo.getSaved(id)!!.name)
    }

    @Test fun newTargetWithoutPinSupportNeverPins() = runTest {
        val env = FakeStudioEnv(pinSupported = false)
        val vm = vm(StudioTarget.New(WidgetType.FOCUS), env)
        vm.setPinAfterSave(true)
        val out = vm.saveNow() as SaveOutcome.Saved
        assertNull(out.pinRequested)
        assertTrue(env.pinRequests.isEmpty())
    }

    // ---------- Cible Saved ----------

    @Test fun savedTargetLoadsAndUpdates() = runTest {
        val id = repo.saveConfig("Clair", WidgetType.FOCUS, StylePresets.Clear, mapOf("focus.minutes" to "25"))
        val vm = vm(StudioTarget.Saved(id))
        assertEquals("Clair", vm.state.value.name)
        assertEquals(StylePresets.Clear.normalized(), vm.state.value.style)
        vm.setName("Clair v2")
        assertTrue(vm.state.value.dirty)
        vm.update("corner") { it.copy(cornerRadiusDp = 6f) }
        vm.saveNow()
        val e = repo.getSaved(id)!!
        assertEquals("Clair v2", e.name)
        assertEquals(6f, repo.decodeStyle(e.styleJson).cornerRadiusDp)
        assertEquals(mapOf("focus.minutes" to "25"), repo.decodeSettings(e.settingsJson))
        assertFalse(vm.state.value.dirty)
    }

    @Test fun deletedSavedConfigShowsError() = runTest {
        val vm = vm(StudioTarget.Saved(777))
        assertNull(vm.state.value.type)
        assertNotNull(vm.state.value.error)
    }

    // ---------- Images ----------

    @Test fun discardDeletesUnusedImportedImages() = runTest {
        val env = FakeStudioEnv()
        val vm = vm(StudioTarget.New(WidgetType.MEMORIES), env)
        vm.importBackground(Uri.parse("content://media/1"))
        assertTrue(vm.state.value.dirty)
        vm.discard()
        assertEquals(listOf(env.importResult), env.deleted)
        assertNull(vm.state.value.style.backgroundImageUri)
        assertFalse(vm.state.value.dirty)
    }

    @Test fun failedImportShowsError() = runTest {
        val env = FakeStudioEnv().apply { importResult = null }
        val vm = vm(StudioTarget.New(WidgetType.MEMORIES), env)
        vm.importBackground(Uri.parse("content://media/1"))
        assertNotNull(vm.state.value.error)
        assertNull(vm.state.value.style.backgroundImageUri)
    }
}
