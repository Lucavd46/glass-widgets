package com.glass.widgets.feature.quickcontrol

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
// Application nue : évite les tâches WorkManager planifiées par GlassApp.onCreate, qui fuient entre les tests.
@Config(sdk = [34], application = Application::class)
class QuickControlRobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app get() = context as Application
    private lateinit var db: CoreDatabase
    private lateinit var configs: WidgetConfigRepository
    private val maman = Shortcut.contact(FavoriteContact("Maman", "+33612345678"))

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(db)
    }

    @After fun tearDown() = db.close()

    private fun startIntent(t: TileModel): Intent = (t.action as TileAction.Start).intent

    @Test fun favoritesStoreAndContactSource() = runTest {
        val store = FavoriteContactsStore(context)
        assertTrue(store.add("Maman", "06 12 34 56 78"))
        assertFalse(store.add("Invalide", "pas un numéro"))
        assertTrue(store.add("Maman (mobile)", "0612345678")) // même numéro → mise à jour du nom
        val fav = QuickControlFeature.contacts(context).favorites()
        assertEquals(listOf(FavoriteContact("Maman (mobile)", "0612345678")), fav)
        store.remove("0612345678")
        assertTrue(QuickControlFeature.contacts(context).favorites().isEmpty())
    }

    @Test fun contactUsesDialWhenCallPermissionDenied() = runTest {
        shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        val tiles = QuickTiles.build(context, QuickOptions(listOf(maman), directCall = true))
        assertEquals(Intent.ACTION_DIAL, startIntent(tiles.single()).action)
        assertEquals("tel", startIntent(tiles.single()).data!!.scheme)
        assertEquals("+33612345678", startIntent(tiles.single()).data!!.schemeSpecificPart)
    }

    @Test fun contactUsesCallOnlyWhenEnabledAndGranted() = runTest {
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        assertEquals(Intent.ACTION_CALL, startIntent(QuickTiles.build(context, QuickOptions(listOf(maman), directCall = true)).single()).action)
        assertEquals(Intent.ACTION_DIAL, startIntent(QuickTiles.build(context, QuickOptions(listOf(maman), directCall = false)).single()).action)
    }

    @Test fun uninstalledAppTileIsDropped() = runTest {
        val tiles = QuickTiles.build(context, QuickOptions(listOf(Shortcut.app("com.example.absent", "Absent"), Shortcut(ShortcutKind.VOLUME_UP))))
        assertEquals(listOf(ShortcutKind.VOLUME_UP), tiles.map { it.shortcut.kind })
        assertEquals(TileAction.Run(ShortcutKind.VOLUME_UP), tiles.single().action)
    }

    @Test fun brightnessTileDependsOnWriteSettingsPermission() = runTest {
        val tile = QuickTiles.build(context, QuickOptions(listOf(Shortcut(ShortcutKind.BRIGHTNESS)))).single()
        if (SystemControls.canWriteSettings(context)) {
            assertEquals(TileAction.Run(ShortcutKind.BRIGHTNESS), tile.action)
        } else {
            assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, startIntent(tile).action)
            assertEquals("Autoriser", tile.state)
        }
    }

    @Test fun torchWithoutFlashOpensExplanationInsteadOfDeadButton() = runTest {
        val tile = QuickTiles.build(context, QuickOptions(listOf(Shortcut(ShortcutKind.TORCH)))).single()
        // Robolectric n'expose aucune caméra : pas de flash.
        assertEquals(TorchStatus.NO_FLASH, TorchController.current(context))
        assertEquals(TileAction.OpenScreen, tile.action)
        assertEquals("Pas de flash", tile.state)
        assertEquals(null, TorchController.toggle(context))
    }

    @Test fun instancesKeepDistinctShortcuts() = runTest {
        configs.getOrCreate(61, WidgetType.QUICK_CONTROL)
        configs.getOrCreate(62, WidgetType.QUICK_CONTROL)
        configs.updateSettings(61, WidgetType.QUICK_CONTROL, QuickOptions(listOf(Shortcut(ShortcutKind.VOLUME_DOWN), Shortcut(ShortcutKind.VOLUME_UP))).toSettings())
        configs.updateSettings(62, WidgetType.QUICK_CONTROL, QuickOptions(listOf(Shortcut(ShortcutKind.VOLUME_UP), maman)).toSettings())
        val w = QuickControlWidget()
        val a = w.loadData(context, configs.get(61)!!)
        val b = w.loadData(context, configs.get(62)!!)
        assertEquals(listOf(ShortcutKind.VOLUME_DOWN, ShortcutKind.VOLUME_UP), a.tiles.map { it.shortcut.kind })
        assertEquals(listOf(ShortcutKind.VOLUME_UP, ShortcutKind.CONTACT), b.tiles.map { it.shortcut.kind })
    }

    @Test fun volumeAdjustsMusicStream() {
        val am = context.getSystemService(android.media.AudioManager::class.java)
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 5, 0)
        assertTrue(SystemControls.adjustVolume(context, up = true))
        assertEquals(6, am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
        SystemControls.adjustVolume(context, up = false)
        assertEquals(5, am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC))
    }
}
