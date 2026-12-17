package com.glass.widgets.feature.quickcontrol

import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.model.WidgetSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickControlLogicTest {
    private val torch = Shortcut(ShortcutKind.TORCH)
    private val wifi = Shortcut(ShortcutKind.WIFI)
    private val bt = Shortcut(ShortcutKind.BLUETOOTH)

    @Test fun optionsRoundTrip() {
        val o = QuickOptions(listOf(wifi, Shortcut.app("com.spotify.music", "Spotify"), Shortcut.contact(FavoriteContact("Maman", "+33612345678"))), directCall = true)
        assertEquals(o, QuickOptions.from(o.toSettings()))
    }

    @Test fun invalidSettingsFallBackSafely() {
        assertEquals(QuickControlLogic.DEFAULT_SHORTCUTS, QuickOptions.from(emptyMap()).shortcuts)
        assertEquals(QuickControlLogic.DEFAULT_SHORTCUTS, QuickOptions.from(mapOf(QuickOptions.KEY_SHORTCUTS to "{pas du json")).shortcuts)
        // Raccourcis APP/CONTACT sans cible : retirés (aucun bouton mort).
        val json = """[{"kind":"APP"},{"kind":"TORCH"},{"kind":"CONTACT","value":""}]"""
        assertEquals(listOf(torch), QuickOptions.from(mapOf(QuickOptions.KEY_SHORTCUTS to json)).shortcuts)
        // Liste vide volontaire conservée.
        assertEquals(emptyList<Shortcut>(), QuickOptions.from(mapOf(QuickOptions.KEY_SHORTCUTS to "[]")).shortcuts)
        assertFalse(QuickOptions.from(mapOf(QuickOptions.KEY_DIRECT_CALL to "oui")).directCall)
    }

    @Test fun moveUpAndDown() {
        val l = listOf(torch, wifi, bt)
        assertEquals(listOf(wifi, torch, bt), QuickControlLogic.moveUp(l, 1))
        assertEquals(l, QuickControlLogic.moveUp(l, 0))
        assertEquals(listOf(torch, bt, wifi), QuickControlLogic.moveDown(l, 1))
        assertEquals(l, QuickControlLogic.moveDown(l, 2))
        assertEquals(l, QuickControlLogic.moveDown(l, -1))
        assertEquals(listOf(torch, bt), QuickControlLogic.remove(l, 1))
        assertEquals(l, QuickControlLogic.remove(l, 9))
    }

    @Test fun addRespectsDuplicatesValidityAndLimit() {
        assertEquals(listOf(torch), QuickControlLogic.add(listOf(torch), torch))
        assertEquals(listOf(torch), QuickControlLogic.add(listOf(torch), Shortcut(ShortcutKind.APP)))
        val a = Shortcut.app("a", "A"); val b = Shortcut.app("b", "B")
        assertEquals(listOf(a, b), QuickControlLogic.add(listOf(a), b))
        val full = (1..QuickControlLogic.MAX_SHORTCUTS).map { Shortcut.app("p$it", "P$it") }
        assertEquals(full, QuickControlLogic.add(full, Shortcut(ShortcutKind.TORCH)))
    }

    @Test fun addableKindsHideUsedSystemControls() {
        val k = QuickControlLogic.addableKinds(listOf(torch, Shortcut.app("a", "A")))
        assertFalse(ShortcutKind.TORCH in k)
        assertTrue(ShortcutKind.APP in k)
        assertTrue(ShortcutKind.CONTACT in k)
        assertTrue(ShortcutKind.WIFI in k)
    }

    @Test fun layoutPerSize() {
        assertEquals(QuickLayout.PAIR, QuickLayout.of(WidgetSizeClass.S2x1))
        assertEquals(QuickLayout.ROW, QuickLayout.of(WidgetSizeClass.S4x1))
        assertEquals(QuickLayout.GRID, QuickLayout.of(WidgetSizeClass.S2x2))
        assertEquals(QuickLayout.WIDE_GRID, QuickLayout.of(WidgetSizeClass.S4x2))
        val rows = QuickLayout.GRID.arrange(QuickControlLogic.DEFAULT_SHORTCUTS)
        assertEquals(2, rows.size); assertEquals(2, rows[0].size)
        assertEquals(listOf(listOf(torch)), QuickLayout.WIDE_GRID.arrange(listOf(torch)))
        assertEquals(8, QuickLayout.WIDE_GRID.capacity)
    }

    @Test fun brightnessSteps() {
        assertEquals(10, QuickControlLogic.nextBrightnessPercent(0))
        assertEquals(35, QuickControlLogic.nextBrightnessPercent(10))
        assertEquals(65, QuickControlLogic.nextBrightnessPercent(40))
        assertEquals(100, QuickControlLogic.nextBrightnessPercent(65))
        assertEquals(10, QuickControlLogic.nextBrightnessPercent(100))
        assertEquals(10, QuickControlLogic.nextBrightnessPercent(99)) // 99 ≈ 100 → retour au plus bas
        assertEquals(255, QuickControlLogic.percentToRaw(100))
        assertEquals(3, QuickControlLogic.percentToRaw(0)) // borné à 1 % : jamais un écran noir
        assertEquals(100, QuickControlLogic.rawToPercent(255))
        assertEquals(50, QuickControlLogic.rawToPercent(128))
    }

    @Test fun phoneSanitizingAndCallMode() {
        assertEquals("+33612345678", QuickControlLogic.sanitizePhone("+33 6 12-34-56-78"))
        assertEquals("*121#", QuickControlLogic.sanitizePhone("*121#"))
        assertNull(QuickControlLogic.sanitizePhone("abc"))
        assertNull(QuickControlLogic.sanitizePhone(null))
        assertTrue(QuickControlLogic.useDirectCall(true, true))
        assertFalse(QuickControlLogic.useDirectCall(true, false))
        assertFalse(QuickControlLogic.useDirectCall(false, true))
    }

    @Test fun titles() {
        assertEquals("Lampe torche", torch.title)
        assertEquals("Spotify", Shortcut.app("com.spotify.music", "Spotify").title)
        assertEquals("Éteinte", QuickControlLogic.torchLabel(TorchStatus.OFF))
    }
}
