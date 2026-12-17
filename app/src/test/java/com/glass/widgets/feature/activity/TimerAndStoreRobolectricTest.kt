package com.glass.widgets.feature.activity

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
class TimerAndStoreRobolectricTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val app get() = context as Application
    private lateinit var db: CoreDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CoreDatabase::class.java).allowMainThreadQueries().build()
        ActivityStore.get(context).timer = null
    }

    @After fun tearDown() { db.close(); ActivityStore.get(context).timer = null; NotificationFeed.putForTest(null) }

    @Test fun startPersistsTimerAndSchedulesInexactAlarm() {
        val now = 1_000_000L
        val t = TimerManager.start(context, 5, now)
        assertEquals(now + 5 * 60_000L, t.endAtMillis)
        assertEquals(t, ActivityStore(context).timer) // relu depuis le stockage
        assertEquals(t, ActivityStore.timerFlow.value)
        val alarm = shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()
        assertNotNull(alarm)
        assertEquals(t.endAtMillis, alarm!!.triggerAtTime)
    }

    @Test fun cancelClearsTimerAndAlarm() {
        TimerManager.start(context, 10, System.currentTimeMillis())
        TimerManager.cancel(context)
        assertNull(ActivityStore(context).timer)
        assertNull(shadowOf(context.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
    }

    @Test fun finishWithoutNotificationPermissionIsSilent() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        TimerManager.start(context, 5, 0L)
        TimerManager.finish(context)
        assertNull(ActivityStore(context).timer)
        assertTrue(shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications.isEmpty())
    }

    @Test fun finishWithPermissionNotifies() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        TimerManager.start(context, 15, 0L)
        TimerManager.finish(context)
        val n = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(1, n.size)
        assertEquals("Minuteur terminé", shadowOf(n[0]).contentTitle)
    }

    @Test fun restoreAfterBootFinishesElapsedTimer() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        ActivityStore.get(context).timer = TimerState(endAtMillis = 500L, durationMs = 300_000L)
        TimerManager.restore(context, now = 1_000L)
        assertNull(ActivityStore(context).timer)
    }

    @Test fun storeDefaults() {
        val s = ActivityStore(context)
        assertFalse(s.bubbleEnabled)
        assertEquals(BubblePosition.TOP, s.bubblePosition)
        s.allowedApps = setOf("com.whatsapp")
        s.bubblePosition = BubblePosition.BOTTOM
        assertEquals(setOf("com.whatsapp"), ActivityStore(context).allowedApps)
        assertEquals(BubblePosition.BOTTOM, ActivityStore(context).bubblePosition)
    }

    @Test fun widgetShowsTimerAndRespectsPerInstanceOptions() = runTest {
        val configs = WidgetConfigRepository(db)
        configs.getOrCreate(51, WidgetType.DYNAMIC_ACTIVITY)
        configs.getOrCreate(52, WidgetType.DYNAMIC_ACTIVITY)
        configs.updateSettings(52, WidgetType.DYNAMIC_ACTIVITY, ActivityOptions(showMusic = false, showNotifications = false).toSettings())
        val w = DynamicActivityWidget()
        // Sans accès aux notifications : état dégradé explicite, pas de plantage.
        val idle = w.loadData(context, configs.get(51)!!)
        assertFalse(idle.hasNotificationAccess)
        assertEquals(CapsuleContent.Idle, idle.content)

        NotificationFeed.putForTest(NotificationItem("k", "com.whatsapp", "WhatsApp", "Léa", "Salut", System.currentTimeMillis()))
        assertTrue(w.loadData(context, configs.get(51)!!).content is CapsuleContent.Notification)
        assertEquals(CapsuleContent.Idle, w.loadData(context, configs.get(52)!!).content)

        TimerManager.start(context, 25)
        assertTrue(w.loadData(context, configs.get(52)!!).content is CapsuleContent.Timer)
    }
}
