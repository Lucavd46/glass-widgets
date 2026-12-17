package com.glass.widgets.feature.builder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.style.WidgetStyle
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.text.style.TextAlign as ComposeTextAlign

/** Description accessible d'un élément (TalkBack). */
fun describeElement(e: BuilderElement): String {
    val what = when (e.kind) {
        ElementKind.TEXT -> "Texte « ${e.text.take(30)} »"
        ElementKind.ICON -> "Icône ${e.emoji}"
        ElementKind.SHORTCUT -> "Raccourci" + (e.text.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
        else -> e.kind.label
    }
    return "$what, colonne ${e.x + 1}, ligne ${e.y + 1}, ${e.w} × ${e.h} cellules"
}

/**
 * Toile d'édition : la zone de contenu du widget avec sa grille. Toucher sélectionne, glisser déplace,
 * la poignée ronde redimensionne. Toutes ces actions existent aussi sous forme de boutons.
 */
@Composable
fun BuilderCanvas(
    layout: BuilderLayout,
    style: WidgetStyle,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    onMoveTo: (String, Int, Int) -> Unit,
    onResizeTo: (String, Int, Int) -> Unit,
    onGestureEnd: () -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 340.dp,
) {
    val grid = layout.grid
    val ds = layout.sizeClass.dpSize
    val ratio = ds.width.value / ds.height.value
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val w0 = maxWidth
        val h0 = w0 / ratio
        val h = min(h0, maxHeight)
        val w = h * ratio
        val cellW = w / grid.columns
        val cellH = h / grid.rows
        val density = LocalDensity.current
        val cellWpx = with(density) { cellW.toPx() }
        val cellHpx = with(density) { cellH.toPx() }
        val shape = RoundedCornerShape(style.cornerRadiusDp.coerceAtMost(28f).dp)
        val start = Color(style.gradientStart.toInt())
        val end = Color((if (style.useGradient) style.gradientEnd else style.gradientStart).toInt())
        Box(
            Modifier.size(w, h).clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF2A2D3E), Color(0xFF13141C))))
                .background(Brush.linearGradient(listOf(start.copy(alpha = 1f - style.transparency * 0.8f), end.copy(alpha = 1f - style.transparency * 0.8f))))
                .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                .clickable(onClickLabel = "Désélectionner") { onSelect(null) }
                .semantics { contentDescription = "Toile du widget ${layout.sizeClass.label}, grille ${grid.columns} × ${grid.rows}" },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val line = Color.White.copy(alpha = 0.12f)
                for (c in 1 until grid.columns) drawLine(line, Offset(c * cellWpx, 0f), Offset(c * cellWpx, size.height), 1f)
                for (r in 1 until grid.rows) drawLine(line, Offset(0f, r * cellHpx), Offset(size.width, r * cellHpx), 1f)
            }
            layout.elements.forEach { e ->
                ElementOnCanvas(e, e.id == selectedId, cellW, cellH, cellWpx, cellHpx, onSelect, onMoveTo, onResizeTo, onGestureEnd)
            }
        }
    }
}

@Composable
private fun ElementOnCanvas(
    e: BuilderElement,
    selected: Boolean,
    cellW: Dp, cellH: Dp, cellWpx: Float, cellHpx: Float,
    onSelect: (String?) -> Unit,
    onMoveTo: (String, Int, Int) -> Unit,
    onResizeTo: (String, Int, Int) -> Unit,
    onGestureEnd: () -> Unit,
) {
    val current by rememberUpdatedState(e)
    val accent = Color(0xFF5AA9FF)
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .offset(x = cellW * e.x, y = cellH * e.y)
            .size(cellW * e.w, cellH * e.h)
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else Color.White.copy(alpha = 0.25f), shape)
            .pointerInput(e.id, cellWpx, cellHpx) {
                var startX = 0; var startY = 0; var acc = Offset.Zero
                detectDragGestures(
                    onDragStart = { startX = current.x; startY = current.y; acc = Offset.Zero; onSelect(current.id) },
                    onDragEnd = onGestureEnd,
                    onDragCancel = onGestureEnd,
                ) { change, drag ->
                    change.consume()
                    acc += drag
                    onMoveTo(current.id, startX + BuilderGeometry.cellsFor(acc.x, cellWpx), startY + BuilderGeometry.cellsFor(acc.y, cellHpx))
                }
            }
            .clickable(role = Role.Button, onClickLabel = "Sélectionner") { onSelect(e.id) }
            .semantics { contentDescription = describeElement(e); this.selected = selected },
        contentAlignment = when (e.align) { ElementAlign.START -> Alignment.CenterStart; ElementAlign.CENTER -> Alignment.Center; ElementAlign.END -> Alignment.CenterEnd },
    ) {
        ElementSketch(e, Modifier.padding(horizontal = 3.dp))
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(3.dp, accent, CircleShape)
                    .pointerInput(e.id, cellWpx, cellHpx) {
                        var sw = 0; var sh = 0; var acc = Offset.Zero
                        detectDragGestures(
                            onDragStart = { sw = current.w; sh = current.h; acc = Offset.Zero },
                            onDragEnd = onGestureEnd,
                            onDragCancel = onGestureEnd,
                        ) { change, drag ->
                            change.consume()
                            acc += drag
                            onResizeTo(current.id, sw + BuilderGeometry.cellsFor(acc.x, cellWpx), sh + BuilderGeometry.cellsFor(acc.y, cellHpx))
                        }
                    }
                    .semantics { contentDescription = "Poignée de redimensionnement (utilisez aussi les boutons Plus grand / Plus petit)" },
            )
        }
    }
}

/** Esquisse d'un élément sur la toile (l'« Aperçu réel » montre le vrai rendu avec les vraies données). */
@Composable
fun ElementSketch(e: BuilderElement, modifier: Modifier = Modifier) {
    val color = e.color?.let { Color(it.toInt()) } ?: Color.White
    val align = when (e.align) { ElementAlign.START -> ComposeTextAlign.Start; ElementAlign.CENTER -> ComposeTextAlign.Center; ElementAlign.END -> ComposeTextAlign.End }
    val clockText = remember(e.clockFormat) {
        runCatching { LocalDateTime.now().format(DateTimeFormatter.ofPattern(e.clockFormat.pattern, Locale.FRENCH)) }.getOrDefault("--:--")
    }
    val text = when (e.kind) {
        ElementKind.TEXT -> e.text.ifBlank { "Texte" }
        ElementKind.CLOCK -> clockText
        ElementKind.ICON -> e.emoji
        ElementKind.SHORTCUT -> e.emoji + if (e.text.isNotBlank()) " " + e.text else ""
        ElementKind.COUNTER -> if (e.counterMode == CounterMode.MANUAL) "− 0 +" else "⏳ " + (e.text.ifBlank { "Compte à rebours" })
        ElementKind.PROGRESS -> "📊 " + e.text.ifBlank { e.progressKind.label }
        else -> e.kind.emoji + " " + e.kind.label
    }
    val sp = when (e.kind) {
        ElementKind.TEXT, ElementKind.CLOCK, ElementKind.ICON -> (e.textSizeSp * 0.75f).coerceIn(9f, 40f)
        else -> 11f
    }
    Text(
        text, color = color, fontSize = sp.sp, textAlign = align, maxLines = 2, overflow = TextOverflow.Ellipsis,
        fontWeight = if (e.bold) FontWeight.Bold else FontWeight.Normal, lineHeight = (sp * 1.1f).sp,
        modifier = modifier.fillMaxWidth(),
    )
}
