package com.glass.widgets.ui

import com.glass.widgets.core.model.WidgetCategory
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.ui.explore.ExploreViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExploreViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    @Test fun searchAndCategoryUpdateResults() = runTest {
        val vm = ExploreViewModel(FakeUiServices())
        assertEquals(WidgetType.catalog.size, vm.state.value.results.size)
        vm.setQuery("tram")
        assertEquals(listOf(WidgetType.SMART_TRANSPORT), vm.state.value.results)
        vm.setQuery("")
        vm.setCategory(WidgetCategory.MEDIA)
        assertTrue(vm.state.value.results.all { it.category == WidgetCategory.MEDIA })
        vm.clearFilters()
        assertEquals(WidgetType.catalog.size, vm.state.value.results.size)
    }

    @Test fun toggleFavoriteIsPersistedAndFiltered() = runTest {
        val services = FakeUiServices()
        val vm = ExploreViewModel(services)
        vm.toggleFavorite(WidgetType.JARVIS)
        assertEquals(setOf("jarvis"), services.settings.value.favoriteTypes)
        assertTrue(vm.state.value.isFavorite(WidgetType.JARVIS))
        vm.setFavoritesOnly(true)
        assertEquals(listOf(WidgetType.JARVIS), vm.state.value.results)
        vm.toggleFavorite(WidgetType.JARVIS)
        assertTrue(vm.state.value.results.isEmpty())
    }

    @Test fun sizeSelectionOnlyAcceptsSupportedFormats() = runTest {
        val vm = ExploreViewModel(FakeUiServices())
        vm.setSize(WidgetType.SMART_CLOCK, WidgetSizeClass.S4x4)
        assertEquals(WidgetSizeClass.S4x4, vm.state.value.sizeFor(WidgetType.SMART_CLOCK))
        vm.setSize(WidgetType.SMART_CLOCK, WidgetSizeClass.S1x1) // non pris en charge : ignoré
        assertEquals(WidgetSizeClass.S4x4, vm.state.value.sizeFor(WidgetType.SMART_CLOCK))
    }

    @Test fun presetIsAppliedAndSavedAsConfiguration() = runTest {
        val services = FakeUiServices()
        val vm = ExploreViewModel(services)
        vm.setPreset(99) // hors bornes : ignoré
        assertEquals(0, vm.state.value.filters.presetIndex)
        vm.setPreset(4)
        assertEquals(StylePresets.all[4].second, vm.state.value.presetStyle)
        var saved: Pair<Long, String>? = null
        vm.saveCurrentStyle(WidgetType.FOCUS) { id, name -> saved = id to name }
        assertEquals("Focus · ${StylePresets.all[4].first}", saved?.second)
        assertEquals(1, services.savedConfigs.value.size)
        assertEquals("focus", services.savedConfigs.value.single().typeId)
    }
}
