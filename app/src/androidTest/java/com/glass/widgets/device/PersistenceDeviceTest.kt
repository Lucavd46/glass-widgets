package com.glass.widgets.device

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.glass.widgets.app.AppContainer
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.device.DeviceTestSupport.context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Persistance après arrêt de l'application ou redémarrage du téléphone. Le script lance
 * [prepare] → (force-stop ou `adb reboot`) → [verifyAfterRestart].
 */
@RunWith(AndroidJUnit4::class)
class PersistenceDeviceTest {
    private val markerId = 987_654

    @Test fun prepare() = runBlocking {
        val repo = AppContainer.get(context).widgetConfigs
        repo.updateStyle(markerId, WidgetType.FOCUS, StylePresets.Sunset)
        repo.updateSettings(markerId, WidgetType.FOCUS, mapOf("test.marker" to "persistance"))
        assertEquals("persistance", repo.get(markerId)!!.settings["test.marker"])
    }

    @Test fun verifyAfterRestart() = runBlocking {
        val repo = AppContainer.get(context).widgetConfigs
        val cfg = repo.get(markerId)
        assertNotNull("La configuration n'a pas survécu au redémarrage", cfg)
        assertEquals(StylePresets.Sunset.normalized(), cfg!!.style)
        assertEquals("persistance", cfg.settings["test.marker"])
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork("weather_refresh").get()
        assertTrue("La tâche météo périodique doit rester planifiée", work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
        repo.deleteInstances(listOf(markerId))
    }
}
