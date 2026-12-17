package com.glass.widgets.feature.builder

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.WidgetStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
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
import java.time.LocalDateTime
import java.time.ZoneId

private class FakeBuilderEnv : BuilderEnvironment {
    val saved = mutableListOf<Pair<Long, WidgetStyle>>()
    var pinResult = true
    val pinned = mutableListOf<Long>()
    override suspend fun installedApps() = listOf(AppEntry("Agenda", "com.example.agenda"))
    override suspend fun importImage(uri: Uri): String? = null
    override suspend fun paletteColors(path: String): List<Long> = emptyList()
    override suspend fun afterSave(layoutId: Long, style: WidgetStyle) { saved += layoutId to style }
    override fun isPinSupported() = true
    override fun requestPin(layoutId: Long): Boolean { pinned += layoutId; return pinResult }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BuilderViewModelTest {
    private lateinit var db: CoreDatabase
    private lateinit var configs: WidgetConfigRepository
    private lateinit var repo: BuilderRepository
    private lateinit var env: FakeBuilderEnv

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(db)
        repo = BuilderRepository(db, configs)
        env = FakeBuilderEnv()
    }

    @After fun tearDown() { db.close(); Dispatchers.resetMain() }

    /** Attend (en temps réel : Room travaille sur ses propres threads) qu'une condition soit vraie. */
    private suspend fun awaitState(vm: BuilderViewModel, cond: (BuilderUiState) -> Boolean) =
        withContext(Dispatchers.Default) { withTimeout(5_000) { vm.state.first { cond(it) } } }

    private suspend fun vm(id: Long? = null) = BuilderViewModel(id, repo, env, autoLoad = false).also { it.load() }

    @Test fun newCompositionShowsTemplatesAndAddsElements() = runTest {
        val vm = vm()
        assertTrue(vm.state.value.showTemplates)
        vm.addElement(ElementKind.CLOCK)
        val s = vm.state.value
        assertFalse(s.showTemplates)
        assertEquals(1, s.layout.elements.size)
        assertEquals(s.layout.elements[0].id, s.selectedId)
        assertTrue(s.dirty)
    }

    @Test fun arrowButtonsMoveResizeAndStayInGrid() = runTest {
        val vm = vm()
        vm.addElement(ElementKind.ICON)
        repeat(30) { vm.move(1, 0) }
        repeat(30) { vm.move(0, 1) }
        val g = vm.state.value.layout.grid
        var e = vm.state.value.selected!!
        assertEquals(g.columns - e.w, e.x); assertEquals(g.rows - e.h, e.y)
        repeat(10) { vm.resize(-1, -1) }
        e = vm.state.value.selected!!
        assertEquals(1, e.w); assertEquals(1, e.h)
    }

    @Test fun duplicateLayersDeleteAndUndo() = runTest {
        val vm = vm()
        vm.addElement(ElementKind.TEXT)
        val first = vm.state.value.selectedId!!
        vm.duplicateSelected()
        val second = vm.state.value.selectedId!!
        assertTrue(first != second)
        assertEquals(listOf(first, second), vm.state.value.layout.elements.map { it.id })
        vm.layer(up = false)
        assertEquals(listOf(second, first), vm.state.value.layout.elements.map { it.id })
        vm.deleteSelected()
        assertEquals(listOf(first), vm.state.value.layout.elements.map { it.id })
        assertNull(vm.state.value.selectedId)
        vm.undo()
        assertEquals(listOf(second, first), vm.state.value.layout.elements.map { it.id })
    }

    @Test fun dragSequenceIsOneUndoStep() = runTest {
        val vm = vm()
        vm.addElement(ElementKind.ICON)
        val id = vm.state.value.selectedId!!
        val start = vm.state.value.selected!!
        vm.moveTo(id, 1, 0); vm.moveTo(id, 2, 0); vm.moveTo(id, 3, 1)
        vm.endGesture()
        assertEquals(3, vm.state.value.selected!!.x)
        vm.undo()
        assertEquals(start.x, vm.state.value.selected!!.x)
        assertEquals(start.y, vm.state.value.selected!!.y)
    }

    @Test fun templateThenSaveAndReload() = runTest {
        val vm = vm()
        vm.applyTemplate(BuilderTemplates.clockWeather)
        vm.updateStyle("preset") { StylePresets.Dark }
        val id = vm.saveNow()
        assertNotNull(id)
        assertFalse(vm.state.value.dirty)
        assertEquals(listOf(id!! to StylePresets.Dark.normalized()), env.saved)

        val reloaded = vm(id)
        assertEquals(vm.state.value.layout, reloaded.state.value.layout)
        assertEquals(StylePresets.Dark.normalized(), reloaded.state.value.style)
        assertEquals(BuilderTemplates.clockWeather.name, reloaded.state.value.name)
        // Les identifiants du modèle sont régénérés (pas de collision entre deux compositions issues du même modèle).
        val ids = reloaded.state.value.layout.elements.map { it.id }.toSet()
        assertTrue(BuilderTemplates.clockWeather.layout.elements.none { it.id in ids })
    }

    @Test fun saveUpdatesExistingCompositionInsteadOfCreating() = runTest {
        val vm = vm()
        vm.addElement(ElementKind.TEXT)
        val id = vm.saveNow()!!
        vm.updateSelected("text") { it.copy(text = "Modifié") }
        assertEquals(id, vm.saveNow())
        assertEquals("Modifié", repo.get(id)!!.layout.elements.single().text)
    }

    @Test fun missingCompositionFallsBackToNew() = runTest {
        val vm = vm(9999)
        assertNull(vm.state.value.layoutId)
        assertNotNull(vm.state.value.error)
        assertTrue(vm.state.value.showTemplates)
    }

    @Test fun changeFormatConvertsLayout() = runTest {
        val vm = vm()
        vm.applyTemplate(BuilderTemplates.clockWeather)
        vm.changeSize(WidgetSizeClass.S2x2)
        val l = vm.state.value.layout
        assertEquals(WidgetSizeClass.S2x2, l.sizeClass)
        assertTrue(l.elements.all { it.x + it.w <= l.grid.columns && it.y + it.h <= l.grid.rows })
    }

    @Test fun saveAndPinRequestsLauncher() = runTest {
        val vm = vm()
        vm.addElement(ElementKind.TEXT)
        vm.saveAndPin()
        awaitState(vm) { env.pinned.size == 1 && it.message != null && !it.saving }
        assertTrue(vm.state.value.message!!.contains("emplacement"))
        env.pinResult = false
        vm.clearMessages()
        vm.saveAndPin()
        awaitState(vm) { it.message?.contains("manuellement") == true }
        assertEquals(2, env.pinned.size)
    }

    // ---------- Repository : instances indépendantes ----------

    @Test fun assignAndPropagateOnlyTouchesInstancesUsingLayout() = runTest {
        val a = repo.save(null, "A", BuilderTemplates.clockWeather.layout, StylePresets.Neon)
        val b = repo.save(null, "B", BuilderTemplates.countdown.layout, StylePresets.Default)
        repo.assignToInstance(1, a)
        repo.assignToInstance(2, a)
        repo.assignToInstance(3, b)
        assertEquals(StylePresets.Neon.normalized(), configs.get(1)!!.style)
        assertEquals(listOf(1, 2), repo.instancesUsing(a).sorted())
        val touched = repo.propagateStyle(a, StylePresets.Sunset)
        assertEquals(listOf(1, 2), touched.sorted())
        assertEquals(StylePresets.Sunset.normalized(), configs.get(2)!!.style)
        assertEquals(StylePresets.Default.normalized(), configs.get(3)!!.style)
        assertEquals(WidgetType.CUSTOM, configs.get(3)!!.type)
    }

    // ---------- Progressions ----------

    @Test fun progressFractions() {
        val zone = ZoneId.of("Europe/Paris")
        val noon = LocalDateTime.of(2026, 12, 17, 12, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(0.5f, BuilderProgress.fraction(BuilderElement(kind = ElementKind.PROGRESS, progressKind = ProgressKind.DAY), noon, zone)!!, 0.001f)
        assertNull(BuilderProgress.fraction(BuilderElement(kind = ElementKind.PROGRESS, progressKind = ProgressKind.COUNTDOWN), noon, zone))
        val cd = BuilderElement(kind = ElementKind.PROGRESS, progressKind = ProgressKind.COUNTDOWN, startMillis = noon - 1000, targetMillis = noon + 3000)
        assertEquals(0.25f, BuilderProgress.fraction(cd, noon, zone)!!, 0.001f)
    }
}
