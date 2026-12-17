package com.glass.widgets.feature.social

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.data.CoreDatabase
import com.glass.widgets.core.data.WidgetConfigRepository
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.test.runTest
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowPackageManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SocialRepositoryTest {
    private lateinit var context: Context
    private lateinit var spm: ShadowPackageManager
    private lateinit var core: CoreDatabase
    private lateinit var configs: WidgetConfigRepository
    private lateinit var repo: SocialRepository
    private val deleted = mutableListOf<String>()
    private val changed = mutableListOf<Int>()

    private fun install(pkg: String, label: String) {
        val ai = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = label; flags = ApplicationInfo.FLAG_INSTALLED; enabled = true }
        spm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = ai })
        val cn = ComponentName(pkg, "$pkg.MainActivity")
        spm.addActivityIfNotPresent(cn)
        spm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        spm = shadowOf(context.packageManager)
        core = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        configs = WidgetConfigRepository(core)
        repo = SocialRepository(configs, PackageManagerResolver(context), deleteFile = { deleted += it }, onChanged = { changed += it })
        install("com.instagram.android", "Instagram")
        install("com.zhiliaoapp.musically", "TikTok")
        install("com.discord", "Discord")
        install("com.example.notes", "Mes notes")
    }

    @After fun tearDown() = core.close()

    @Test fun resolverSeesInstalledLaunchableApps() {
        val r = PackageManagerResolver(context)
        val pkgs = r.launchableApps().map { it.pkg }
        assertTrue(pkgs.containsAll(listOf("com.instagram.android", "com.zhiliaoapp.musically", "com.discord", "com.example.notes")))
        assertFalse("com.snapchat.android" in pkgs)
        val launch = r.launchIntent("com.discord")
        assertNotNull(launch)
        assertEquals("com.discord", launch!!.component?.packageName)
        assertTrue(launch.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull(r.launchIntent("com.snapchat.android")) // appli absente
    }

    @Test fun firstLoadDetectsInstalledNetworksOnly() = runTest {
        val s = repo.state(1)
        assertEquals(listOf("Instagram", "TikTok", "Discord"), s.entries.map { it.label })
        assertTrue(s.removed.isEmpty())
        // La détection est figée dans la config de l'instance.
        assertEquals(s.entries, SocialSettings.from(configs.get(1)!!.settings).entries)
    }

    @Test fun absentAppCannotBeAdded() = runTest {
        assertFalse(repo.add(1, "com.snapchat.android"))
        assertTrue(repo.add(1, "com.example.notes"))
        assertEquals("com.example.notes", repo.state(1).entries.last().pkg)
        assertTrue(repo.state(1).entries.last().label.isNotBlank())
    }

    @Test fun uninstalledAppIsRemovedAndReported() = runTest {
        repo.state(1)
        repo.setCustomIcon(1, "com.zhiliaoapp.musically", "/private/w2_social/tt.jpg")
        spm.removePackage("com.zhiliaoapp.musically")
        val s = repo.state(1)
        assertEquals(listOf("Instagram", "Discord"), s.entries.map { it.label })
        assertEquals(listOf("TikTok"), s.removed)
        assertEquals(listOf("/private/w2_social/tt.jpg"), deleted) // image perso nettoyée
        // Le signalement persiste jusqu'à ce que l'utilisateur le referme.
        assertEquals(listOf("TikTok"), repo.state(1).removed)
        repo.clearRemoved(1)
        assertTrue(repo.state(1).removed.isEmpty())
    }

    @Test fun orderIsPerInstance() = runTest {
        repo.state(1); repo.state(2)
        repo.move(1, "com.discord", -1)
        repo.move(1, "com.discord", -1)
        repo.remove(2, "com.instagram.android")
        repo.setIconMode(2, SocialIconMode.GLASS)
        assertEquals(listOf("com.discord", "com.instagram.android", "com.zhiliaoapp.musically"), repo.state(1).entries.map { it.pkg })
        assertEquals(listOf("com.zhiliaoapp.musically", "com.discord"), repo.state(2).entries.map { it.pkg })
        assertEquals(SocialIconMode.REAL, repo.state(1).settings.iconMode)
        assertEquals(SocialIconMode.GLASS, repo.state(2).settings.iconMode)
        assertTrue(changed.containsAll(listOf(1, 2)))
    }

    @Test fun replacingCustomIconDeletesPreviousCopy() = runTest {
        repo.state(3)
        repo.setCustomIcon(3, "com.discord", "/a.jpg")
        repo.setCustomIcon(3, "com.discord", "/b.jpg")
        repo.setCustomIcon(3, "com.discord", null)
        assertEquals(listOf("/a.jpg", "/b.jpg"), deleted)
        assertNull(repo.state(3).entries.first { it.pkg == "com.discord" }.customIcon)
    }

    @Test fun removingEntryDeletesItsCustomIcon() = runTest {
        repo.state(4)
        repo.setCustomIcon(4, "com.instagram.android", "/ig.jpg")
        repo.remove(4, "com.instagram.android")
        assertEquals(listOf("/ig.jpg"), deleted)
    }

    @Test fun previewResolutionNeverWrites() = runTest {
        val s = repo.resolve(SocialSettings(entries = null))
        assertEquals(3, s.entries.size)
        assertNull(configs.get(-1))
    }

    @Test fun noKnownNetworkInstalledGivesEmptyState() = runTest {
        listOf("com.instagram.android", "com.zhiliaoapp.musically", "com.discord").forEach { spm.removePackage(it) }
        val s = repo.state(5)
        assertTrue(s.entries.isEmpty())
        assertTrue(s.removed.isEmpty())
    }

    @Test fun iconsRenderAtBoundedSize() {
        val glass = SocialIcons.glass(null, "Discord", 0xFF5865F2.toInt())
        assertEquals(SocialIcons.SIZE_PX, glass.width)
        val icon = PackageManagerResolver(context).icon("com.discord")
        assertNotNull(icon)
        assertEquals(SocialIcons.SIZE_PX, SocialIcons.real(icon!!).height)
    }

    @Test fun storedSettingsTypeIsSocialHub() = runTest {
        repo.state(9)
        assertEquals(WidgetType.SOCIAL_HUB, configs.get(9)!!.type)
    }
}
