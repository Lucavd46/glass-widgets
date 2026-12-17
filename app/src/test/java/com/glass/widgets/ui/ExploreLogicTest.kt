package com.glass.widgets.ui

import com.glass.widgets.core.model.WidgetCategory
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.ui.explore.ExploreFilters
import com.glass.widgets.ui.explore.ExploreLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreLogicTest {
    private val catalog = WidgetType.catalog

    @Test fun emptyQueryReturnsWholeCatalogWithoutCustom() {
        val r = ExploreLogic.filter(catalog, ExploreFilters(), emptySet())
        assertEquals(catalog, r)
        assertFalse(WidgetType.CUSTOM in r)
    }

    @Test fun searchMatchesTitleDescriptionAndKeywords() {
        assertEquals(listOf(WidgetType.SMART_TRANSPORT), ExploreLogic.filter(catalog, ExploreFilters(query = "bus"), emptySet()))
        assertTrue(WidgetType.MEMORIES in ExploreLogic.filter(catalog, ExploreFilters(query = "photos"), emptySet()))
        assertTrue(WidgetType.PARCEL_TRACKER in ExploreLogic.filter(catalog, ExploreFilters(query = "Parcel"), emptySet()))
    }

    @Test fun searchIgnoresCaseAndAccents() {
        val r = ExploreLogic.filter(catalog, ExploreFilters(query = "METEO"), emptySet())
        assertTrue(WidgetType.SMART_CLOCK in r)
        val r2 = ExploreLogic.filter(catalog, ExploreFilters(query = "  soiree  "), emptySet())
        assertTrue(WidgetType.CONCERT_RADAR in r2 && WidgetType.NIGHT_MODE in r2)
    }

    @Test fun allWordsMustMatch() {
        assertEquals(listOf(WidgetType.SMART_CLOCK), ExploreLogic.filter(catalog, ExploreFilters(query = "horloge météo"), emptySet()))
        assertTrue(ExploreLogic.filter(catalog, ExploreFilters(query = "horloge colis"), emptySet()).isEmpty())
    }

    @Test fun categoryFilter() {
        val r = ExploreLogic.filter(catalog, ExploreFilters(category = WidgetCategory.STYLE), emptySet())
        assertTrue(r.isNotEmpty())
        assertTrue(r.all { it.category == WidgetCategory.STYLE })
    }

    @Test fun favoritesOnlyAndCombinedWithSearch() {
        val fav = setOf("memories", "focus")
        assertEquals(listOf(WidgetType.MEMORIES, WidgetType.FOCUS), ExploreLogic.filter(catalog, ExploreFilters(favoritesOnly = true), fav))
        assertEquals(listOf(WidgetType.FOCUS), ExploreLogic.filter(catalog, ExploreFilters(favoritesOnly = true, query = "pomodoro"), fav))
        assertTrue(ExploreLogic.filter(catalog, ExploreFilters(favoritesOnly = true), emptySet()).isEmpty())
    }

    @Test fun defaultSizeIsSupported() {
        WidgetType.entries.forEach { assertTrue(ExploreLogic.defaultSize(it) in it.sizes) }
        assertEquals(WidgetSizeClass.S2x2, ExploreLogic.defaultSize(WidgetType.SMART_CLOCK))
        assertEquals(WidgetSizeClass.S4x1, ExploreLogic.defaultSize(WidgetType.DYNAMIC_ACTIVITY))
    }

    @Test fun categoriesNeverLeadToEmptyList() {
        assertFalse(WidgetCategory.PERSO in ExploreLogic.categories)
        ExploreLogic.categories.forEach { c -> assertTrue(catalog.any { it.category == c }) }
    }
}
