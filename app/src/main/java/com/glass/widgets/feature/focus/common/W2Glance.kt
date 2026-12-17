package com.glass.widgets.feature.focus.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import com.glass.widgets.core.glance.GlassPalette

/** Bouton rond « verre » pour les widgets (icône vectorielle teintée). */
@Composable
fun W2RoundButton(
    iconRes: Int,
    description: String,
    action: Action,
    palette: GlassPalette,
    size: Dp = 40.dp,
    filled: Boolean = false,
) {
    val bg = if (filled) palette.accent else palette.onGlass.copy(alpha = 0.16f)
    val fg = if (filled) Color.White else palette.onGlass
    Box(
        modifier = GlanceModifier.size(size).cornerRadius(size / 2).background(ColorProvider(bg)).clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = description,
            colorFilter = ColorFilter.tint(ColorProvider(fg)),
            modifier = GlanceModifier.size(size * 0.5f),
        )
    }
}
