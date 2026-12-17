package com.glass.widgets.feature.campus

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.glass.widgets.core.glance.GlassPalette

/** État vide explicite (aucune donnée fictive) : icône, titre, invitation à configurer. */
@Composable
fun W4EmptyWidget(palette: GlassPalette, emoji: String, title: String, message: String, compact: Boolean = false) {
    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.Start) {
        Text("$emoji  $title", style = palette.title(if (compact) 13f else 15f), maxLines = 1)
        Spacer(GlanceModifier.height(4.dp))
        Text(message, style = palette.caption(11.5f), maxLines = if (androidx.glance.LocalSize.current.height.value < 100f) 1 else if (compact) 2 else 3)
    }
}

/** Pastille ronde cliquable (bouton micro, actualiser…), ≥ 40 dp, avec description TalkBack. */
@Composable
fun W4RoundButton(palette: GlassPalette, emoji: String, description: String, action: Action, sizeDp: Int = 44) {
    Box(
        GlanceModifier.size(sizeDp.dp).cornerRadius((sizeDp / 2).dp)
            .background(palette.accent.copy(alpha = 0.85f))
            .clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(emoji, style = palette.text((sizeDp * 0.42f), FontWeight.Bold, Color.White)) }
}

/** Badge de ligne / étiquette colorée. */
@Composable
fun W4Badge(palette: GlassPalette, text: String, color: Color, textColor: Color = Color.White) {
    Box(GlanceModifier.cornerRadius(8.dp).background(color).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text(text, style = palette.text(11.5f, FontWeight.Bold, textColor), maxLines = 1)
    }
}
