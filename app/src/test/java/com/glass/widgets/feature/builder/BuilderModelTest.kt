package com.glass.widgets.feature.builder

import com.glass.widgets.core.model.WidgetSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests JVM purs : sérialisation, opérations de l'éditeur, géométrie. */
class BuilderModelTest {

    private fun layout(size: WidgetSizeClass = WidgetSizeClass.S4x2, vararg els: BuilderElement) =
        BuilderLayout(sizeClass = size, elements = els.toList())

    private fun inside(e: BuilderElement, g: GridSpec) =
        e.x >= 0 && e.y >= 0 && e.w >= 1 && e.h >= 1 && e.x + e.w <= g.columns && e.y + e.h <= g.rows

    // ---------- Sérialisation ----------

    @Test fun roundTripPreservesEverything() {
        val l = layout(
            WidgetSizeClass.S4x4,
            BuilderElement(id = "a", kind = ElementKind.TEXT, x = 1, y = 2, w = 3, h = 2, text = "Salut", color = 0xFFFF0000, bold = true),
            BuilderElement(id = "b", kind = ElementKind.COUNTER, counterMode = CounterMode.MANUAL, counterStep = 5),
            BuilderElement(id = "c", kind = ElementKind.SHORTCUT, shortcutKind = ShortcutKind.URL, url = "https://example.org"),
        )
        val decoded = BuilderCodec.decode(BuilderCodec.encode(l))
        assertEquals(l, decoded)
    }

    @Test fun unknownFieldsAndEnumValuesAreTolerated() {
        val json = """
            {"version":7,"sizeClass":"S2x2","futureField":{"x":1},
             "elements":[
               {"id":"t","kind":"TEXT","x":1,"y":1,"w":3,"h":2,"text":"ok","nouveau":42,"align":"JUSTIFY"},
               {"id":"z","kind":"HOLOGRAM","x":0,"y":0}
             ]}
        """.trimIndent()
        val l = BuilderCodec.decode(json)
        assertNotNull(l)
        l!!
        assertEquals(WidgetSizeClass.S2x2, l.sizeClass)
        assertEquals(BuilderCodec.CURRENT_VERSION, l.version)
        // L'élément d'un type inconnu est retiré, l'alignement inconnu retombe sur la valeur par défaut.
        assertEquals(listOf("t"), l.elements.map { it.id })
        assertEquals(ElementAlign.START, l.elements[0].align)
        assertEquals("ok", l.elements[0].text)
    }

    @Test fun invalidJsonGivesNull() {
        assertNull(BuilderCodec.decode(null))
        assertNull(BuilderCodec.decode(""))
        assertNull(BuilderCodec.decode("pas du json"))
    }

    @Test fun decodeClampsOutOfGridElements() {
        val json = """{"sizeClass":"S1x1","elements":[{"id":"a","kind":"ICON","x":40,"y":-3,"w":99,"h":2}]}"""
        val l = BuilderCodec.decode(json)!!
        val e = l.elements.single()
        assertTrue(inside(e, l.grid))
        assertEquals(4, e.w)
        assertEquals(0, e.x)
        assertEquals(0, e.y)
    }

    @Test fun duplicateIdsAreRemovedOnDecode() {
        val json = """{"elements":[{"id":"a","kind":"TEXT"},{"id":"a","kind":"ICON"}]}"""
        assertEquals(1, BuilderCodec.decode(json)!!.elements.size)
    }

    // ---------- Éditeur borné à la grille ----------

    @Test fun moveIsBoundedToGridForEverySize() {
        WidgetSizeClass.entries.forEach { size ->
            val g = BuilderGrid.gridFor(size)
            var l = layout(size, BuilderElement(id = "a", kind = ElementKind.TEXT, w = 2, h = 1))
            l = BuilderEditor.move(l, "a", 1000, 1000)
            val e = l.element("a")!!
            assertEquals("$size x", g.columns - e.w, e.x)
            assertEquals("$size y", g.rows - e.h, e.y)
            l = BuilderEditor.move(l, "a", -1000, -1000)
            assertEquals(0, l.element("a")!!.x)
            assertEquals(0, l.element("a")!!.y)
        }
    }

    @Test fun resizeIsBoundedByRemainingSpaceAndMinimumOne() {
        val g = BuilderGrid.gridFor(WidgetSizeClass.S4x2)
        var l = layout(WidgetSizeClass.S4x2, BuilderElement(id = "a", kind = ElementKind.TEXT, x = 10, y = 4, w = 1, h = 1))
        l = BuilderEditor.resize(l, "a", 50, 50)
        val e = l.element("a")!!
        assertEquals(g.columns - 10, e.w)
        assertEquals(g.rows - 4, e.h)
        l = BuilderEditor.resize(l, "a", -50, -50)
        assertEquals(1, l.element("a")!!.w)
        assertEquals(1, l.element("a")!!.h)
        assertTrue(inside(l.element("a")!!, g))
    }

    @Test fun resizeToAndMoveToStayInside() {
        val l0 = layout(WidgetSizeClass.S2x1, BuilderElement(id = "a", kind = ElementKind.TEXT))
        val l1 = BuilderEditor.moveTo(l0, "a", 7, 3)
        val l2 = BuilderEditor.resizeTo(l1, "a", 20, 20)
        assertTrue(inside(l2.element("a")!!, l2.grid))
    }

    @Test fun addPlacesInFreeSpotAndNeverOutside() {
        var l = layout(WidgetSizeClass.S2x2)
        repeat(12) { l = BuilderEditor.add(l, BuilderEditor.defaultElement(ElementKind.ICON, l.grid)) }
        assertEquals(12, l.elements.size)
        assertTrue(l.elements.all { inside(it, l.grid) })
        // Les premiers éléments occupent des places libres distinctes.
        val first = l.elements.take(4).map { it.x to it.y }
        assertEquals(first.size, first.toSet().size)
    }

    @Test fun defaultElementsFitEveryGrid() {
        WidgetSizeClass.entries.forEach { size ->
            val g = BuilderGrid.gridFor(size)
            ElementKind.addable.forEach { k -> assertTrue("$k/$size", inside(BuilderEditor.defaultElement(k, g), g)) }
        }
    }

    @Test fun changeSizeConvertsProportionallyAndClamps() {
        val l = layout(WidgetSizeClass.S4x2, BuilderElement(id = "a", kind = ElementKind.TEXT, x = 6, y = 3, w = 6, h = 3))
        val small = BuilderEditor.changeSize(l, WidgetSizeClass.S2x1)
        val e = small.element("a")!!
        assertEquals(WidgetSizeClass.S2x1, small.sizeClass)
        assertEquals(4, e.x); assertEquals(2, e.y); assertEquals(4, e.w); assertEquals(2, e.h)
        WidgetSizeClass.entries.forEach { s ->
            val c = BuilderEditor.changeSize(l, s)
            assertTrue(c.elements.all { inside(it, c.grid) })
        }
    }

    // ---------- Dupliquer / calques / supprimer ----------

    @Test fun duplicateCreatesNewIdAboveOriginalAndOffset() {
        val l = layout(
            WidgetSizeClass.S4x2,
            BuilderElement(id = "a", kind = ElementKind.TEXT, x = 0, y = 0, text = "A"),
            BuilderElement(id = "b", kind = ElementKind.ICON, x = 5, y = 0),
        )
        val (d, newId) = BuilderEditor.duplicate(l, "a")
        assertNotNull(newId)
        assertNotEquals("a", newId)
        assertEquals(listOf("a", newId, "b"), d.elements.map { it.id })
        val copy = d.element(newId)!!
        assertEquals("A", copy.text)
        assertEquals(1, copy.x); assertEquals(1, copy.y)
        assertEquals(l, BuilderEditor.duplicate(l, "absent").first)
    }

    @Test fun duplicateAtCornerStaysInGrid() {
        val g = BuilderGrid.gridFor(WidgetSizeClass.S1x1)
        val l = layout(WidgetSizeClass.S1x1, BuilderElement(id = "a", kind = ElementKind.ICON, x = 2, y = 2, w = 2, h = 2))
        val (d, id) = BuilderEditor.duplicate(l, "a")
        assertTrue(inside(d.element(id)!!, g))
    }

    @Test fun layersMoveUpAndDownWithinBounds() {
        val l = layout(
            WidgetSizeClass.S4x2,
            BuilderElement(id = "a", kind = ElementKind.TEXT),
            BuilderElement(id = "b", kind = ElementKind.TEXT),
            BuilderElement(id = "c", kind = ElementKind.TEXT),
        )
        assertEquals(listOf("b", "a", "c"), BuilderEditor.moveLayer(l, "a", up = true).elements.map { it.id })
        assertEquals(listOf("a", "c", "b"), BuilderEditor.moveLayer(l, "c", up = false).elements.map { it.id })
        // Déjà au premier plan / à l'arrière-plan : inchangé.
        assertEquals(l, BuilderEditor.moveLayer(l, "c", up = true))
        assertEquals(l, BuilderEditor.moveLayer(l, "a", up = false))
        assertEquals(listOf("a", "c"), BuilderEditor.remove(l, "b").elements.map { it.id })
    }

    @Test fun updateKeepsIdAndClamps() {
        val l = layout(WidgetSizeClass.S4x1, BuilderElement(id = "a", kind = ElementKind.TEXT))
        val u = BuilderEditor.update(l, "a") { it.copy(id = "pirate", text = "x", h = 50) }
        val e = u.elements.single()
        assertEquals("a", e.id); assertEquals("x", e.text); assertEquals(u.grid.rows, e.h)
    }

    // ---------- Grille → dp ----------

    @Test fun gridToDpForEachFormat() {
        // Zone de contenu approximative de chaque format (≈ 73 dp par cellule launcher, sans marges).
        WidgetSizeClass.entries.forEach { size ->
            val g = BuilderGrid.gridFor(size)
            val wDp = size.cols * 73f
            val hDp = size.rows * 73f
            val full = BuilderElement(kind = ElementKind.TEXT, x = 0, y = 0, w = g.columns, h = g.rows)
            val r = BuilderGeometry.place(full, g, wDp, hDp)
            assertEquals(0f, r.left, 0.001f); assertEquals(0f, r.top, 0.001f)
            assertEquals("$size largeur", wDp, r.width, 0.01f)
            assertEquals("$size hauteur", hDp, r.height, 0.01f)

            val one = BuilderElement(kind = ElementKind.ICON, x = g.columns - 1, y = g.rows - 1, w = 1, h = 1)
            val r1 = BuilderGeometry.place(one, g, wDp, hDp)
            assertEquals(wDp / g.columns, r1.width, 0.01f)
            assertEquals(hDp / g.rows, r1.height, 0.01f)
            assertEquals(wDp, r1.left + r1.width, 0.01f)
            assertEquals(hDp, r1.top + r1.height, 0.01f)
            // Cellules à peu près carrées (15–25 dp) pour que le placement soit précis.
            val (cw, ch) = BuilderGeometry.cellSize(g, wDp, hDp)
            assertTrue("$size cellule $cw×$ch", cw in 10f..25f && ch in 10f..25f)
        }
    }

    @Test fun placeClampsOutOfGridElements() {
        val g = BuilderGrid.gridFor(WidgetSizeClass.S2x2)
        val r = BuilderGeometry.place(BuilderElement(kind = ElementKind.TEXT, x = 100, y = 100, w = 3, h = 3), g, 160f, 160f)
        assertEquals(160f, r.left + r.width, 0.01f)
        assertEquals(160f, r.top + r.height, 0.01f)
    }

    @Test fun cellsForConvertsDragDelta() {
        assertEquals(2, BuilderGeometry.cellsFor(41f, 20f))
        assertEquals(-1, BuilderGeometry.cellsFor(-12f, 20f))
        assertEquals(0, BuilderGeometry.cellsFor(50f, 0f))
    }

    // ---------- Contenu dynamique (rafraîchissement) ----------

    @Test fun dynamicContentDetection() {
        assertFalse(layout(WidgetSizeClass.S4x2, BuilderElement(kind = ElementKind.CLOCK), BuilderElement(kind = ElementKind.TEXT)).hasDynamicContent)
        assertFalse(layout(WidgetSizeClass.S4x2, BuilderElement(kind = ElementKind.COUNTER, counterMode = CounterMode.MANUAL)).hasDynamicContent)
        assertTrue(layout(WidgetSizeClass.S4x2, BuilderElement(kind = ElementKind.COUNTER, counterMode = CounterMode.COUNTDOWN)).hasDynamicContent)
        listOf(ElementKind.WEATHER, ElementKind.BATTERY, ElementKind.EVENT, ElementKind.PROGRESS).forEach {
            assertTrue(it.name, layout(WidgetSizeClass.S4x2, BuilderElement(kind = it)).hasDynamicContent)
        }
    }

    @Test fun templatesAreValid() {
        assertTrue(BuilderTemplates.all.isNotEmpty())
        BuilderTemplates.all.forEach { t ->
            assertTrue(t.name, t.layout.elements.isNotEmpty())
            assertTrue(t.name, t.layout.elements.all { inside(it, t.layout.grid) })
            assertEquals(t.layout, BuilderCodec.decode(BuilderCodec.encode(t.layout)))
        }
    }

    @Test fun countersAreBounded() {
        assertEquals(BuilderCounters.MAX, BuilderCounters.apply(BuilderCounters.MAX, 10))
        assertEquals(BuilderCounters.MIN, BuilderCounters.apply(BuilderCounters.MIN, -10))
        assertEquals(3, BuilderCounters.apply(2, 1))
    }
}
