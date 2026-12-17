package com.glass.widgets.feature.social

import com.glass.widgets.core.model.WidgetSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SocialLogicTest {
    private fun e(pkg: String) = SocialEntry(pkg, pkg.substringAfterLast('.'))

    @Test fun detectsOnlyInstalledKnownAppsInCatalogOrder() {
        val installed = setOf("com.whatsapp", "com.ss.android.ugc.trill", "com.instagram.android", "com.example.notes")
        val d = SocialLogic.detect(installed)
        assertEquals(listOf("Instagram", "TikTok", "WhatsApp"), d.map { it.label })
        assertEquals("com.ss.android.ugc.trill", d[1].pkg) // variante régionale de TikTok reconnue
        assertEquals(emptyList<SocialEntry>(), SocialLogic.detect(emptySet()))
    }

    @Test fun bothTikTokPackagesDoNotDuplicate() {
        val d = SocialLogic.detect(setOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill"))
        assertEquals(listOf("com.zhiliaoapp.musically"), d.map { it.pkg })
    }

    @Test fun moveUpDownWithBounds() {
        val list = listOf(e("a.a"), e("b.b"), e("c.c"))
        assertEquals(listOf("b.b", "a.a", "c.c"), SocialLogic.move(list, "b.b", -1).map { it.pkg })
        assertEquals(listOf("a.a", "c.c", "b.b"), SocialLogic.move(list, "b.b", 1).map { it.pkg })
        assertSame(list, SocialLogic.move(list, "a.a", -1))
        assertSame(list, SocialLogic.move(list, "c.c", 5).let { if (it == list) list else it })
        assertSame(list, SocialLogic.move(list, "absent", 1))
    }

    @Test fun addIgnoresDuplicates() {
        val list = listOf(e("a.a"))
        assertEquals(1, SocialLogic.add(list, SocialEntry("a.a", "A bis")).size)
        assertEquals(2, SocialLogic.add(list, e("b.b")).size)
    }

    @Test fun pruneSeparatesUninstalledApps() {
        val (kept, gone) = SocialLogic.prune(listOf(e("a.a"), e("b.b"), e("c.c"))) { it != "b.b" }
        assertEquals(listOf("a.a", "c.c"), kept.map { it.pkg })
        assertEquals(listOf("b.b"), gone.map { it.pkg })
    }

    @Test fun columnsDependOnFormat() {
        assertEquals(SocialGrid(4, 1), SocialLogic.grid(WidgetSizeClass.S2x1, false))
        assertEquals(SocialGrid(6, 1), SocialLogic.grid(WidgetSizeClass.S4x1, false))
        assertEquals(SocialGrid(3, 3), SocialLogic.grid(WidgetSizeClass.S2x2, false))
        assertEquals(SocialGrid(3, 2), SocialLogic.grid(WidgetSizeClass.S2x2, true))
        assertEquals(SocialGrid(6, 2), SocialLogic.grid(WidgetSizeClass.S4x2, false))
    }

    @Test fun overflowKeepsLastCellForMore() {
        val list = (1..10).map { e("p.$it") }
        val (shown, more) = SocialLogic.visible(list, SocialGrid(4, 1))
        assertEquals(3, shown.size)
        assertEquals(7, more)
        val (all, none) = SocialLogic.visible(list.take(4), SocialGrid(4, 1))
        assertEquals(4, all.size); assertEquals(0, none)
    }

    @Test fun settingsRoundTripAndCorruptedJson() {
        val s = SocialSettings(listOf(SocialEntry("com.discord", "Discord", "/x.jpg")), SocialIconMode.GLASS, true, listOf("Snapchat"))
        assertEquals(s, SocialSettings.from(s.toMap()))
        val bad = SocialSettings.from(mapOf(SocialSettings.KEY_ENTRIES to "{oops", SocialSettings.KEY_ICON_MODE to "NEON"))
        assertNull(bad.entries)
        assertEquals(SocialIconMode.REAL, bad.iconMode)
    }

    @Test fun initialForGlassIcon() {
        assertEquals("X", SocialLogic.initial("x"))
        assertEquals("B", SocialLogic.initial("  BeReal"))
        assertEquals("?", SocialLogic.initial("  "))
    }
}
