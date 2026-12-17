package com.glass.widgets.ui

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.SavedConfigEntity
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.ui.mywidgets.MyWidgetsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MyWidgetsViewModelTest {
    @get:Rule val main = MainDispatcherRule()
    private lateinit var db: CoreDatabase
    private lateinit var repo: WidgetConfigRepository
    private lateinit var services: FakeUiServices

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        repo = WidgetConfigRepository(db)
        // L'import passe par le vrai dépôt (format, validation) ; le reste par le faux service.
        services = FakeUiServices().apply { importImpl = { repo.importThemes(it) } }
    }

    @After fun tearDown() = db.close()

    @Test fun invalidImportGivesClearErrorAndAddsNothing() = runTest {
        val vm = MyWidgetsViewModel(services)
        assertTrue(vm.importMessage("ceci n'est pas du json").startsWith("Fichier de thèmes invalide"))
        assertTrue(vm.importMessage("""{"format":"autre-chose","version":1,"themes":[]}""").contains("pas un fichier de thèmes GLASS Widgets"))
        assertEquals("Le fichier est vide ou illisible.", vm.importMessage("   "))
        assertEquals("Le fichier est vide ou illisible.", vm.importMessage(null))
        assertTrue(repo.observeSaved().first().isEmpty())
    }

    @Test fun validImportReportsCount() = runTest {
        repo.saveConfig("A", WidgetType.SMART_CLOCK, StylePresets.Neon)
        repo.saveConfig("B", WidgetType.FOCUS, StylePresets.Dark)
        val json = repo.exportThemes(repo.observeSaved().first())
        val vm = MyWidgetsViewModel(services)
        assertEquals("2 thèmes importés dans vos configurations.", vm.importMessage(json))
        assertEquals(4, repo.observeSaved().first().size)
        val empty = """{"format":"glass-widgets-theme","version":1,"themes":[]}"""
        assertEquals("Le fichier ne contient aucun thème.", vm.importMessage(empty))
    }

    @Test fun renameValidatesName() = runTest {
        services.savedConfigs.value = listOf(SavedConfigEntity(id = 1, typeId = "focus", name = "Ancien", styleJson = "{}"))
        val vm = MyWidgetsViewModel(services)
        val item = vm.state.value.saved.single()
        assertFalse(vm.rename(item, "   "))
        assertEquals("Le nom ne peut pas être vide.", vm.message.value)
        assertFalse(vm.rename(item, "x".repeat(MyWidgetsViewModel.MAX_NAME + 1)))
        assertTrue(vm.rename(item, "  Nouveau  "))
        assertEquals("Nouveau", services.savedConfigs.value.single().name)
    }

    @Test fun favoriteDuplicateDelete() = runTest {
        services.savedConfigs.value = listOf(SavedConfigEntity(id = 1, typeId = "memories", name = "Photos", styleJson = "{}"))
        val vm = MyWidgetsViewModel(services)
        vm.toggleFavorite(vm.state.value.saved.single())
        assertTrue(services.savedConfigs.value.single().favorite)
        vm.duplicate(vm.state.value.saved.single())
        assertEquals(listOf("Photos", "Photos (copie)"), vm.state.value.saved.map { it.name })
        vm.delete(vm.state.value.saved.first())
        assertEquals(listOf("Photos (copie)"), vm.state.value.saved.map { it.name })
        assertEquals(WidgetType.MEMORIES, vm.state.value.saved.single().type)
    }

    @Test fun exportWithNothingSavedIsRefused() = runTest {
        val vm = MyWidgetsViewModel(services)
        assertNull(vm.exportJson())
        assertEquals("Aucune configuration enregistrée à exporter.", vm.message.value)
    }
}
