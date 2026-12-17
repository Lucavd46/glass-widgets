package com.glass.widgets.ui

import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.weather.GeoPlace
import com.glass.widgets.ui.settings.SettingsViewModel
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun themeAndAccessibilityAreSaved() = runTest {
        val s = FakeUiServices()
        val vm = SettingsViewModel(s)
        vm.setThemeMode(ThemeMode.LIGHT)
        vm.setHighContrast(true)
        vm.setTextScale(5f) // borné
        assertEquals(ThemeMode.LIGHT, vm.settings.value?.themeMode)
        assertTrue(vm.settings.value!!.highContrast)
        assertEquals(SettingsViewModel.MAX_TEXT, vm.settings.value!!.textScale)
    }

    @Test fun citySearchResultsAndChoice() = runTest {
        val s = FakeUiServices().apply { cityResults = listOf(GeoPlace("Nancy", 48.69, 6.18, "France", "Grand Est")) }
        val vm = SettingsViewModel(s)
        vm.setQuery("Nan")
        advanceTimeBy(1_000)
        assertEquals(1, vm.search.value.results.size)
        vm.chooseCity(vm.search.value.results.first())
        assertEquals("Nancy", s.settings.value.weatherCityName)
        assertFalse(s.settings.value.useDeviceLocation)
        assertTrue(vm.search.value.info!!.contains("Nancy"))
    }

    @Test fun citySearchEmptyAndOffline() = runTest {
        val s = FakeUiServices()
        val vm = SettingsViewModel(s)
        vm.setQuery("Zzzz"); vm.searchNow()
        assertEquals("Aucune ville trouvée pour « Zzzz ».", vm.search.value.info)
        s.cityFailure = java.io.IOException("offline")
        vm.searchNow()
        assertTrue(vm.search.value.info!!.contains("connexion"))
        vm.setQuery("a") // trop court : pas de recherche
        assertTrue(vm.search.value.results.isEmpty())
        assertNull(vm.search.value.info)
    }
}
