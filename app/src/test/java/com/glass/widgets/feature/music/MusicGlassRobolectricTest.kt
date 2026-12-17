package com.glass.widgets.feature.music

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Application nue : évite les tâches WorkManager planifiées par GlassApp.onCreate, qui fuient entre les tests.
@Config(sdk = [34], application = Application::class)
class MusicGlassRobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: CoreDatabase
    private lateinit var configs: WidgetConfigRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    @Test fun withoutNotificationAccessStatusIsNoAccess() {
        assertFalse(MediaSessionRepository.hasAccess(context))
        assertEquals(MediaStatus.NoAccess, MediaSessionRepository.refresh(context))
        assertEquals(MediaStatus.NoAccess, MediaSessionRepository.status.value)
        // Aucune session : la commande ne fait rien et ne plante pas.
        assertFalse(MediaSessionRepository.command(context, MediaCommand.PLAY_PAUSE))
    }

    @Test fun widgetDegradesWithoutAccessAndKeepsPerInstanceOptions() = runTest {
        configs.getOrCreate(21, WidgetType.MUSIC_GLASS)
        configs.getOrCreate(22, WidgetType.MUSIC_GLASS)
        configs.updateSettings(21, WidgetType.MUSIC_GLASS, MusicOptions("com.example.absent", adaptiveColors = false).toSettings())
        val w = MusicGlassWidget()
        val a = w.loadData(context, configs.get(21)!!)
        val b = w.loadData(context, configs.get(22)!!)
        assertEquals(MediaStatus.NoAccess, a.status)
        assertEquals("com.example.absent", a.options.musicApp)
        assertFalse(a.options.adaptiveColors)
        assertNull("appli non installée : aucun bouton vers elle", a.musicAppIntent)
        assertNull(b.options.musicApp)
        assertTrue(b.options.adaptiveColors)
        // Sans pochette, le style reste celui du Studio.
        assertEquals(configs.get(22)!!.style, w.adjustStyle(context, configs.get(22)!!, b))
    }
}
