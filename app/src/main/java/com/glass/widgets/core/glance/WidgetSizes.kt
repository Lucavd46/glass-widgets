package com.glass.widgets.core.glance

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.model.WidgetSizeClass

/**
 * Dimensions minimales (dp) associées à chaque format. Basées sur la grille One UI 4×5 / 5×5
 * (une cellule ≈ 70–80 dp de large) : on vise le bas de la fourchette pour que le contenu tienne toujours.
 */
val WidgetSizeClass.dpSize: DpSize
    get() = when (this) {
        WidgetSizeClass.S1x1 -> DpSize(60.dp, 60.dp)
        WidgetSizeClass.S2x1 -> DpSize(130.dp, 60.dp)
        WidgetSizeClass.S2x2 -> DpSize(130.dp, 130.dp)
        WidgetSizeClass.S4x1 -> DpSize(270.dp, 60.dp)
        WidgetSizeClass.S4x2 -> DpSize(270.dp, 130.dp)
        WidgetSizeClass.S4x4 -> DpSize(270.dp, 270.dp)
    }

/** Retrouve le format le plus proche (le plus grand qui tient) pour une taille donnée. */
fun sizeClassFor(size: DpSize, supported: Set<WidgetSizeClass> = WidgetSizeClass.entries.toSet()): WidgetSizeClass {
    val fitting = supported.filter { it.dpSize.width <= size.width + 1.dp && it.dpSize.height <= size.height + 1.dp }
    return fitting.maxByOrNull { it.dpSize.width.value * it.dpSize.height.value }
        ?: supported.minByOrNull { it.dpSize.width.value * it.dpSize.height.value }
        ?: WidgetSizeClass.S2x2
}
