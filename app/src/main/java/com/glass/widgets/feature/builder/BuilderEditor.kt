package com.glass.widgets.feature.builder

import com.glass.widgets.core.model.WidgetSizeClass
import kotlin.math.roundToInt

/**
 * Opérations pures de l'éditeur (testables sans Android).
 * Les chevauchements sont autorisés (calques), mais chaque élément reste entièrement dans la grille.
 */
object BuilderEditor {

    fun clamp(e: BuilderElement, grid: GridSpec): BuilderElement {
        val w = e.w.coerceIn(1, grid.columns)
        val h = e.h.coerceIn(1, grid.rows)
        val x = e.x.coerceIn(0, grid.columns - w)
        val y = e.y.coerceIn(0, grid.rows - h)
        return if (w == e.w && h == e.h && x == e.x && y == e.y) e else e.copy(x = x, y = y, w = w, h = h)
    }

    fun clampAll(layout: BuilderLayout): BuilderLayout = layout.copy(elements = layout.elements.map { clamp(it, layout.grid) })

    private inline fun BuilderLayout.mapElement(id: String, f: (BuilderElement) -> BuilderElement): BuilderLayout =
        copy(elements = elements.map { if (it.id == id) clamp(f(it), grid) else it })

    fun move(layout: BuilderLayout, id: String, dx: Int, dy: Int): BuilderLayout =
        layout.mapElement(id) { it.copy(x = it.x + dx, y = it.y + dy) }

    fun moveTo(layout: BuilderLayout, id: String, x: Int, y: Int): BuilderLayout =
        layout.mapElement(id) { it.copy(x = x, y = y) }

    /** Redimensionne depuis le coin haut-gauche ; la taille est bornée par la place restante dans la grille. */
    fun resize(layout: BuilderLayout, id: String, dw: Int, dh: Int): BuilderLayout =
        layout.mapElement(id) { e ->
            val w = (e.w + dw).coerceIn(1, layout.grid.columns - e.x)
            val h = (e.h + dh).coerceIn(1, layout.grid.rows - e.y)
            e.copy(w = w, h = h)
        }

    fun resizeTo(layout: BuilderLayout, id: String, w: Int, h: Int): BuilderLayout {
        val e = layout.element(id) ?: return layout
        return resize(layout, id, w - e.w, h - e.h)
    }

    fun update(layout: BuilderLayout, id: String, f: (BuilderElement) -> BuilderElement): BuilderLayout =
        layout.mapElement(id) { f(it).copy(id = it.id) }

    /** Ajoute un élément (au-dessus des autres), à la première place libre si possible. */
    fun add(layout: BuilderLayout, element: BuilderElement): BuilderLayout {
        val sized = clamp(element, layout.grid)
        val spot = freeSpot(layout, sized.w, sized.h) ?: (sized.x to sized.y)
        return layout.copy(elements = layout.elements + clamp(sized.copy(x = spot.first, y = spot.second), layout.grid))
    }

    fun remove(layout: BuilderLayout, id: String): BuilderLayout = layout.copy(elements = layout.elements.filterNot { it.id == id })

    /** Duplique l'élément (nouvel id), décalé d'une cellule si possible, placé juste au-dessus de l'original. */
    fun duplicate(layout: BuilderLayout, id: String): Pair<BuilderLayout, String?> {
        val index = layout.elements.indexOfFirst { it.id == id }
        if (index < 0) return layout to null
        val src = layout.elements[index]
        val copy = clamp(src.copy(id = BuilderElement.newId(), x = src.x + 1, y = src.y + 1), layout.grid)
        val list = layout.elements.toMutableList().apply { add(index + 1, copy) }
        return layout.copy(elements = list) to copy.id
    }

    /** Monte (vers le premier plan) ou descend un élément d'un calque. */
    fun moveLayer(layout: BuilderLayout, id: String, up: Boolean): BuilderLayout {
        val i = layout.elements.indexOfFirst { it.id == id }
        if (i < 0) return layout
        val j = if (up) i + 1 else i - 1
        if (j !in layout.elements.indices) return layout
        val list = layout.elements.toMutableList()
        val tmp = list[i]; list[i] = list[j]; list[j] = tmp
        return layout.copy(elements = list)
    }

    /** Change le format : positions et tailles converties proportionnellement puis bornées. */
    fun changeSize(layout: BuilderLayout, size: WidgetSizeClass): BuilderLayout {
        if (size == layout.sizeClass) return layout
        val from = layout.grid
        val to = BuilderGrid.gridFor(size)
        fun sx(v: Int) = (v * to.columns.toFloat() / from.columns).roundToInt()
        fun sy(v: Int) = (v * to.rows.toFloat() / from.rows).roundToInt()
        val converted = layout.elements.map { e ->
            e.copy(x = sx(e.x), y = sy(e.y), w = sx(e.w).coerceAtLeast(1), h = sy(e.h).coerceAtLeast(1))
        }
        return clampAll(layout.copy(sizeClass = size, elements = converted))
    }

    /** Première position (balayage ligne par ligne) où un rectangle w×h ne chevauche rien ; null si aucune. */
    fun freeSpot(layout: BuilderLayout, w: Int, h: Int): Pair<Int, Int>? {
        val g = layout.grid
        for (y in 0..(g.rows - h)) for (x in 0..(g.columns - w)) {
            val overlaps = layout.elements.any { o -> x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h }
            if (!overlaps) return x to y
        }
        return null
    }

    /** Taille par défaut d'un nouvel élément selon son type et la grille. */
    fun defaultElement(kind: ElementKind, grid: GridSpec): BuilderElement {
        val small = grid.columns <= 4
        fun cw(v: Int) = v.coerceAtMost(grid.columns)
        fun ch(v: Int) = v.coerceAtMost(grid.rows)
        return when (kind) {
            ElementKind.TEXT -> BuilderElement(kind = kind, w = cw(6), h = ch(2), text = "Mon texte")
            ElementKind.CLOCK -> BuilderElement(kind = kind, w = cw(if (small) 4 else 6), h = ch(3), textSizeSp = 32f, bold = true)
            ElementKind.IMAGE -> BuilderElement(kind = kind, w = cw(4), h = ch(4))
            ElementKind.WEATHER -> BuilderElement(kind = kind, w = cw(5), h = ch(3), textSizeSp = 22f)
            ElementKind.BATTERY -> BuilderElement(kind = kind, w = cw(4), h = ch(2))
            ElementKind.EVENT -> BuilderElement(kind = kind, w = cw(8), h = ch(2))
            ElementKind.SHORTCUT -> BuilderElement(kind = kind, w = cw(2), h = ch(2), emoji = "🚀")
            ElementKind.PROGRESS -> BuilderElement(kind = kind, w = cw(3), h = ch(3))
            ElementKind.COUNTER -> BuilderElement(kind = kind, w = cw(5), h = ch(2), text = "Compteur")
            ElementKind.ICON -> BuilderElement(kind = kind, w = cw(2), h = ch(2), emoji = "⭐", textSizeSp = 24f, align = ElementAlign.CENTER)
            ElementKind.UNKNOWN -> BuilderElement(kind = kind)
        }
    }
}

/** Rectangle en dp (coin haut-gauche + taille). */
data class DpRect(val left: Float, val top: Float, val width: Float, val height: Float)

/** Conversion grille → positions en dp dans la zone de contenu du widget. */
object BuilderGeometry {
    fun cellSize(grid: GridSpec, contentWidthDp: Float, contentHeightDp: Float): Pair<Float, Float> =
        (contentWidthDp.coerceAtLeast(1f) / grid.columns) to (contentHeightDp.coerceAtLeast(1f) / grid.rows)

    fun place(e: BuilderElement, grid: GridSpec, contentWidthDp: Float, contentHeightDp: Float): DpRect {
        val (cw, ch) = cellSize(grid, contentWidthDp, contentHeightDp)
        val c = BuilderEditor.clamp(e, grid)
        return DpRect(c.x * cw, c.y * ch, c.w * cw, c.h * ch)
    }

    /** Conversion inverse (glisser-déposer dans l'éditeur) : décalage en px → cellules entières. */
    fun cellsFor(deltaPx: Float, cellPx: Float): Int = if (cellPx <= 0f) 0 else (deltaPx / cellPx).roundToInt()
}
