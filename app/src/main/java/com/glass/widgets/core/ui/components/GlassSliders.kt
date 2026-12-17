package com.glass.widgets.core.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.ui.theme.Glass
import kotlin.math.roundToInt

/**
 * Curseur « verre » épais à pastille ronde (inspiré du panneau Customize).
 * Accessible sans glisser : boutons −/+ et actions de réglage TalkBack / Switch Access (setProgress).
 */
@Composable
fun GlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    step: Float = (valueRange.endInclusive - valueRange.start) / 20f,
    track: Brush? = null,
    thumbColor: Color? = null,
    valueText: (Float) -> String = { "${(((it - valueRange.start) / (valueRange.endInclusive - valueRange.start)) * 100).roundToInt()} %" },
) {
    val t = Glass.tokens
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    fun clamp(v: Float) = v.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = t.onGlass, modifier = Modifier.weight(1f))
            Text(valueText(value), style = MaterialTheme.typography.labelMedium, color = t.onGlassSecondary)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Icons.Filled.Remove, "Diminuer $label", { change(clamp(current - step)) }, size = 44.dp)
            Spacer(Modifier.width(8.dp))
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .height(44.dp)
                    .semantics {
                        contentDescription = label
                        stateDescription = valueText(value)
                        progressBarRangeInfo = ProgressBarRangeInfo(value, valueRange)
                        setProgress { v -> change(clamp(v)); true }
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                val widthPx = constraints.maxWidth.toFloat()
                val thumb = 40.dp
                val density = LocalDensity.current
                val thumbPx = with(density) { thumb.toPx() }
                fun fromX(x: Float) = clamp(valueRange.start + ((x - thumbPx / 2) / (widthPx - thumbPx)).coerceIn(0f, 1f) * (valueRange.endInclusive - valueRange.start))
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(widthPx) { detectTapGestures { change(fromX(it.x)) } }
                        .pointerInput(widthPx) { detectDragGestures { c, _ -> change(fromX(c.position.x)) } },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(50))
                            .background(track ?: Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.9f), (thumbColor ?: t.accent))))
                            .border(1.dp, t.rimLight, RoundedCornerShape(50))
                    )
                    Box(
                        Modifier
                            .offset(x = with(density) { ((widthPx - thumbPx) * fraction).toDp() })
                            .size(thumb)
                            .shadow(6.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(thumbColor ?: t.accent)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(Icons.Filled.Add, "Augmenter $label", { change(clamp(current + step)) }, size = 44.dp)
        }
    }
}

/** Dégradé arc-en-ciel pour choisir une teinte (0..360). */
val HueBrush: Brush = Brush.horizontalGradient(
    listOf(0f, 40f, 60f, 120f, 180f, 220f, 280f, 330f, 360f).map { Color.hsv(it % 360f, 0.75f, 1f) }
)

/** Sélecteur de teinte + saturation façon « Customize ». Retourne une couleur ARGB. */
@Composable
fun HueColorPicker(color: Long, onColorChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color.toInt(), hsv)
    val hueColor = Color.hsv(hsv[0], 1f, 1f)
    Column(modifier) {
        GlassSlider(
            value = hsv[0], onValueChange = { h -> onColorChange(Color.hsv(h, hsv[1].coerceAtLeast(0.05f), hsv[2].coerceAtLeast(0.2f)).toArgb().toLong() and 0xFFFFFFFFL) },
            label = "Teinte", valueRange = 0f..359f, step = 10f, track = HueBrush, thumbColor = Color(color.toInt()),
            valueText = { "${it.roundToInt()}°" },
        )
        Spacer(Modifier.height(10.dp))
        GlassSlider(
            value = hsv[1], onValueChange = { s -> onColorChange(Color.hsv(hsv[0], s, hsv[2].coerceAtLeast(0.2f)).toArgb().toLong() and 0xFFFFFFFFL) },
            label = "Intensité de la couleur", track = Brush.horizontalGradient(listOf(Color.White, hueColor)), thumbColor = Color(color.toInt()),
        )
    }
}

/** Anneau de progression (aperçus, Day Progress dans l'app…). */
@Composable
fun ProgressRing(progress: Float, modifier: Modifier = Modifier, stroke: Dp = 8.dp, color: Color = Glass.tokens.accent, track: Color = Glass.tokens.glassFillStrong) {
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }) {
        val s = stroke.toPx()
        val d = size.minDimension - s
        val tl = androidx.compose.ui.geometry.Offset((size.width - d) / 2, (size.height - d) / 2)
        val sz = androidx.compose.ui.geometry.Size(d, d)
        drawArc(track, 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(s))
        drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(s, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
