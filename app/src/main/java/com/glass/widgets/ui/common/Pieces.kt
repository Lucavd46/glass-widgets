package com.glass.widgets.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.theme.Glass

/** En-tête d'onglet : sur-titre en capitales espacées + grand titre. */
@Composable
fun TabHeader(overline: String, title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    val t = Glass.tokens
    Column(modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp)) {
        Text(overline.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 3.sp), color = if (t.dark) t.accent else t.onGlassSecondary, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(title, style = MaterialTheme.typography.headlineLarge, color = t.onGlass, modifier = Modifier.semantics { heading() })
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = t.onGlassSecondary)
        }
    }
}

/** Pastille ronde « verre » portant une icône (en-tête de carte). */
@Composable
fun IconBadge(icon: ImageVector, modifier: Modifier = Modifier, tint: Color = Glass.tokens.accent) {
    val t = Glass.tokens
    Box(
        modifier.size(44.dp).clip(CircleShape).background(tint.copy(alpha = if (t.dark) 0.22f else 0.16f))
            .border(1.dp, tint.copy(alpha = 0.35f), CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp)) }
}

/** Sélecteur de format (pilules) parmi les formats pris en charge. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SizeSelector(sizes: Set<WidgetSizeClass>, selected: WidgetSizeClass, onSelect: (WidgetSizeClass) -> Unit, modifier: Modifier = Modifier) {
    if (sizes.size <= 1) return
    FlowRow(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        sizes.sortedBy { it.ordinal }.forEach { s ->
            GlassChip(s.label, s == selected, { onSelect(s) })
        }
    }
}

/**
 * Rangée de modèles de style façon « Default / Dark / Clear / Tinted » : vignettes carrées arrondies
 * montrant le dégradé du modèle, libellé dessous, sélection en pilule.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PresetRow(presets: List<Pair<String, WidgetStyle>>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val t = Glass.tokens
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        presets.forEachIndexed { i, (name, style) ->
            val sel = i == selectedIndex
            Column(
                Modifier
                    .width(76.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .selectable(selected = sel, role = Role.RadioButton, onClick = { onSelect(i) })
                    .defaultMinSize(minHeight = t.minTouch)
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val shape = RoundedCornerShape(18.dp)
                val fill = if (style.useGradient) Brush.linearGradient(listOf(Color(style.gradientStart.toInt()), Color(style.gradientEnd.toInt())))
                else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.35f), Color.White.copy(alpha = 0.12f)))
                Box(
                    Modifier.size(60.dp).clip(shape).background(Color.Black.copy(alpha = 0.15f))
                        .background(fill, alpha = (1f - style.transparency * 0.6f).coerceIn(0.25f, 1f))
                        .border(if (sel) 3.dp else 1.dp, if (sel) t.accent else t.rimLight, shape),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(Color(style.primaryColor.toInt())))
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (sel) t.glassFillStrong else Color.Transparent).padding(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(name, style = MaterialTheme.typography.labelMedium, color = if (sel) t.onGlass else t.onGlassSecondary,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Rangée de boutons qui passe à la ligne si l'espace manque (grand texte). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ButtonFlow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
}

/** Ligne titre + valeur discrète. */
@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier) {
    val t = Glass.tokens
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = t.onGlass, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
    }
}
