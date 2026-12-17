package com.glass.widgets.core

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.WidgetStyle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WidgetConfigRepositoryTest {
    private lateinit var db: CoreDatabase
    private lateinit var repo: WidgetConfigRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), CoreDatabase::class.java).allowMainThreadQueries().build()
        repo = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun eachInstanceHasItsOwnConfiguration() = runTest {
        repo.getOrCreate(1, WidgetType.SMART_CLOCK)
        repo.getOrCreate(2, WidgetType.SMART_CLOCK)
        repo.updateStyle(1, WidgetType.SMART_CLOCK, StylePresets.Neon)
        assertEquals(StylePresets.Neon.normalized(), repo.get(1)!!.style)
        assertEquals(WidgetStyle.Default, repo.get(2)!!.style)
    }

    @Test fun settingsAreMergedPerInstance() = runTest {
        repo.updateSettings(5, WidgetType.MEMORIES, mapOf("album" to "a"))
        repo.updateSettings(5, WidgetType.MEMORIES, mapOf("interval" to "30"))
        assertEquals(mapOf("album" to "a", "interval" to "30"), repo.get(5)!!.settings)
    }

    @Test fun deleteRemovesOnlyTargetedInstances() = runTest {
        repo.getOrCreate(1, WidgetType.FOCUS); repo.getOrCreate(2, WidgetType.FOCUS)
        repo.deleteInstances(listOf(1))
        assertNull(repo.get(1)); assertTrue(repo.get(2) != null)
    }

    @Test fun styleValuesAreClamped() = runTest {
        repo.updateStyle(3, WidgetType.JARVIS, WidgetStyle(cornerRadiusDp = 500f, opacity = 0f, textScale = 9f))
        val s = repo.get(3)!!.style
        assertEquals(48f, s.cornerRadiusDp); assertEquals(0.3f, s.opacity); assertEquals(1.6f, s.textScale)
    }

    @Test fun duplicateAndExportImportThemes() = runTest {
        val id = repo.saveConfig("Mon thème", WidgetType.SMART_CLOCK, StylePresets.Sunset)
        val copy = repo.duplicateSaved(id)!!
        assertNotEquals(id, copy)
        val all = repo.observeSaved().first()
        assertEquals(2, all.size)
        val json = repo.exportThemes(all)
        assertEquals(2, repo.importThemes(json))
        assertEquals(4, repo.observeSaved().first().size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun importRejectsInvalidFile() = runTest { repo.importThemes("{\"pas\":\"un thème\"}") }

    @Test fun corruptedStyleFallsBackToDefault() {
        assertEquals(WidgetStyle.Default, repo.decodeStyle("{corrompu"))
    }
}
