package com.glass.widgets.feature.jarvis

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.glass.widgets.core.util.CalendarReader
import com.glass.widgets.feature.campus.W4Notify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Permissions refusées : fonctionnalités dégradées, jamais de plantage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class W4PermissionsTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val nm get() = shadowOf(app.getSystemService(NotificationManager::class.java))

    @Test fun notificationRefusedPostsNothing() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(W4Notify.canNotify(app))
        assertFalse(W4Notify.notify(app, W4Notify.CHANNEL_JARVIS, 1, "Titre", "Texte", null))
        assertEquals(0, nm.allNotifications.size)
    }

    @Test fun notificationGrantedPostsOnDedicatedChannel() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(W4Notify.notify(app, W4Notify.CHANNEL_JARVIS_REMINDERS, 2, "🔔 Rappel", "Appeler maman", null))
        assertEquals(1, nm.allNotifications.size)
        assertNotNull(app.getSystemService(NotificationManager::class.java).getNotificationChannel(W4Notify.CHANNEL_JARVIS_REMINDERS))
    }

    @Test fun reminderStillSavedAndScheduledWithoutNotificationPermission() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val due = System.currentTimeMillis() + 3_600_000L
        val r = JarvisReminders.add(app, "Sortir le linge", due)
        assertTrue(r.id > 0)
        val am = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertEquals(due, am.scheduledAlarms.maxOf { it.triggerAtTime })
        // déclenchement : pas de notification, mais rappel marqué comme traité, sans plantage
        JarvisAlarms.notifyReminder(app, r)
        assertEquals(0, nm.allNotifications.size)
        assertTrue(JarvisDatabase.get(app).dao().reminder(r.id)!!.notified)
        JarvisReminders.delete(app, r.id)
    }

    @Test fun calendarRefusedGivesEmptyAgendaAndFlag() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.READ_CALENDAR)
        assertFalse(CalendarReader.hasPermission(app))
        assertTrue(CalendarReader.events(app, 0, Long.MAX_VALUE).isEmpty())
        val b = BriefingFormatter.format(BriefingCollector.collect(app as Context))
        assertTrue(b.sections.any { it.title == "Agenda" && it.lines.single().contains("non autorisé") })
    }

    @Test fun briefingAlarmFollowsSetting() {
        val s = JarvisSettings(app)
        val am = shadowOf(app.getSystemService(AlarmManager::class.java))
        s.briefingEnabled = true; s.briefingHour = 6; s.briefingMinute = 45
        JarvisAlarms.scheduleBriefing(app)
        val alarm = am.scheduledAlarms.single()
        val local = java.time.Instant.ofEpochMilli(alarm.triggerAtTime).atZone(java.time.ZoneId.systemDefault())
        assertEquals(6, local.hour); assertEquals(45, local.minute)
        s.briefingEnabled = false
        JarvisAlarms.scheduleBriefing(app)
        assertTrue(am.scheduledAlarms.isEmpty())
    }
}
