package com.glass.widgets.ui

import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.ui.home.HomeInputs
import com.glass.widgets.ui.home.HomeLogic
import com.glass.widgets.ui.home.RecAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLogicTest {
    @Test fun greetingDependsOnHour() {
        assertEquals("Bonjour", HomeLogic.greeting(8))
        assertEquals("Bon après-midi", HomeLogic.greeting(14))
        assertEquals("Bonsoir", HomeLogic.greeting(20))
        assertEquals("Bonne nuit", HomeLogic.greeting(2))
    }

    @Test fun freshInstallRecommendsCityPermissionsAndFirstWidget() {
        val r = HomeLogic.recommendations(HomeInputs(9, weatherConfigured = false, missingPermissions = 2, favorites = emptySet(), placedTypes = emptySet()))
        val actions = r.map { it.action }
        assertTrue(RecAction.WeatherSetup in actions)
        assertTrue(RecAction.Permissions in actions)
        assertTrue(RecAction.Explore in actions)
        assertTrue(r.any { it.title.startsWith("2 autorisations") })
        assertTrue(RecAction.Pin(WidgetType.DAY_PROGRESS) in actions) // suggestion du matin
    }

    @Test fun favoritesNotPlacedAreSuggestedOnce() {
        val r = HomeLogic.recommendations(HomeInputs(20, true, 0, setOf("night_mode", "memories"), setOf(WidgetType.MEMORIES)))
        val pins = r.mapNotNull { (it.action as? RecAction.Pin)?.type }
        assertEquals(listOf(WidgetType.NIGHT_MODE), pins) // favori non posé ; pas de doublon avec la suggestion du soir
        assertFalse(r.any { it.action == RecAction.WeatherSetup || it.action == RecAction.Permissions || it.action == RecAction.Explore })
    }

    @Test fun nothingToSayWhenEverythingIsSetUp() {
        val r = HomeLogic.recommendations(HomeInputs(14, true, 0, emptySet(), setOf(WidgetType.FOCUS)))
        assertTrue(r.isEmpty())
    }
}
