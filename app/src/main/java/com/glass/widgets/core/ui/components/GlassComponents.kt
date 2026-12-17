package com.glass.widgets.core.ui.components

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.ui.theme.Glass

/**
 * Fond d'application : halos colorés flous (lueurs violettes / bleues / orangées) sur un fond profond,
 * qui donnent de la matière aux panneaux de verre posés par-dessus.
 * Flou réel via RenderEffect (Android 12+) ; animation désactivée si « réduire les animations ».
 */
@Composable
fun GlassBackdrop(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = Glass.tokens
    val phase = if (t.reduceMotion) 0f else {
        val transition = rememberInfiniteTransition(label = "backdrop")
        val p by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse), label = "phase")
        p
    }
    Box(modifier.fillMaxSize().background(t.background)) {
        Canvas(Modifier.fillMaxSize().let { if (Build.VERSION.SDK_INT >= 31) it.blur(90.dp) else it }) {
            val w = size.width; val h = size.height
            val a = if (t.dark) 0.55f else 0.35f
            drawCircle(Color(0xFF7B3FF2).copy(alpha = a), radius = w * 0.55f, center = Offset(w * (0.15f + 0.2f * phase), h * 0.12f))
            drawCircle(Color(0xFF2E7BFF).copy(alpha = a), radius = w * 0.5f, center = Offset(w * (0.95f - 0.25f * phase), h * (0.38f + 0.1f * phase)))
            drawCircle(Color(0xFFFF7A45).copy(alpha = a * 0.7f), radius = w * 0.42f, center = Offset(w * (0.2f + 0.3f * phase), h * 0.85f))
        }
        content()
    }
}

/** Modificateur « verre » : remplissage translucide, reflet diagonal, liseré lumineux, ombre douce. */
fun Modifier.glass(shape: Shape, fill: Color, rimLight: Color, rimDark: Color, elevation: Dp = 10.dp): Modifier = this
    .shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.35f), spotColor = Color.Black.copy(alpha = 0.35f))
    .clip(shape)
    .background(fill)
    .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Transparent), start = Offset.Zero, end = Offset(600f, 600f)))
    .border(1.dp, Brush.linearGradient(listOf(rimLight, rimDark, rimLight.copy(alpha = rimLight.alpha * 0.5f))), shape)

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    radius: Dp = Glass.tokens.radiusLarge,
    strong: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = Glass.tokens
    val shape = RoundedCornerShape(radius)
    var m = modifier.glass(shape, if (strong) t.glassFillStrong else t.glassFill, t.rimLight, t.rimDark)
    if (onClick != null) m = m.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
    Column(m.padding(contentPadding), content = content)
}

/** Bouton principal : pilule pleine, zone tactile ≥ 56 dp. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    primary: Boolean = true,
    color: Color? = null,
) {
    val t = Glass.tokens
    val shape = RoundedCornerShape(50)
    val bg = when { !enabled -> t.glassFill; primary -> color ?: t.accent; else -> t.glassFillStrong }
    val fg = if (primary && enabled) Color.White else t.onGlass
    Row(
        modifier
            .defaultMinSize(minHeight = t.minTouch, minWidth = t.minTouch)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (primary) Color.White.copy(alpha = 0.25f) else t.rimLight, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { Icon(icon, null, tint = fg, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(10.dp)) }
        Text(text, color = fg.copy(alpha = if (enabled) 1f else 0.5f), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Bouton rond à icône (style du panneau « Customize »). [contentDescription] obligatoire pour TalkBack. */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tint: Color? = null,
    filled: Color? = null,
    size: Dp = Glass.tokens.minTouch,
) {
    val t = Glass.tokens
    val bg = filled ?: if (selected) t.glassFillStrong else t.glassFill
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else t.rimLight.copy(alpha = 0.5f), CircleShape)
            .clickable(role = Role.Button, onClickLabel = contentDescription, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = tint ?: if (filled != null) Color.White else t.onGlass, modifier = Modifier.size(size * 0.45f))
    }
}

/** Sélecteur segmenté en pilules (ex. Clair / Sombre / Auto). Accessible : groupe sélectionnable. */
@Composable
fun <T> GlassSegmented(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = Glass.tokens
    Row(
        modifier.clip(RoundedCornerShape(50)).background(t.glassFill).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { opt ->
            val isSel = opt == selected
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = t.minTouch - 8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSel) t.glassFillStrong else Color.Transparent)
                    .selectable(selected = isSel, role = Role.RadioButton, onClick = { onSelect(opt) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label(opt), color = if (isSel) t.onGlass else t.onGlassSecondary,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

/** Puce de filtre. */
@Composable
fun GlassChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val t = Glass.tokens
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(if (selected) t.accent else t.glassFill)
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.3f) else t.rimLight.copy(alpha = 0.4f), shape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = if (selected) Color.White else t.onGlass, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = if (selected) Color.White else t.onGlass, style = MaterialTheme.typography.labelLarge)
    }
}

/** En-tête de section en petites capitales espacées (style de la référence « GLASS WIDGETS »). */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: (@Composable RowScope.() -> Unit)? = null) {
    val t = Glass.tokens
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), color = t.onGlassSecondary, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f).semantics { })
        action?.invoke(this)
    }
}

/** Écran vide / état d'erreur explicite (jamais de données fictives). */
@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val t = Glass.tokens
    GlassCard(modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
        Spacer(Modifier.height(6.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            GlassButton(actionLabel, onAction)
        }
    }
}
