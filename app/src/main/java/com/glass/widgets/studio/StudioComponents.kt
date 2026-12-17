package com.glass.widgets.studio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glass.widgets.core.style.FontStyleChoice
import com.glass.widgets.core.style.IconStyle
import com.glass.widgets.core.style.ProgressShape
import com.glass.widgets.core.style.StylePresets
import com.glass.widgets.core.style.TextAlign
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.HueColorPicker
import com.glass.widgets.core.ui.theme.Glass
import java.io.File
import kotlin.math.roundToInt

/** Couleurs rapides proposées sous le sélecteur de teinte. */
val StudioQuickColors: List<Pair<String, Long>> = listOf(
    "Blanc" to 0xFFFFFFFF, "Bleu" to 0xFF5AA9FF, "Violet" to 0xFF8B5CFF, "Rose" to 0xFFFF5F9E, "Orange" to 0xFFFF7A45,
    "Jaune" to 0xFFFFC857, "Vert" to 0xFF4ADE80, "Turquoise" to 0xFF2DD4BF, "Noir" to 0xFF15161C,
)

fun themeLabel(m: ThemeMode) = when (m) { ThemeMode.LIGHT -> "Clair"; ThemeMode.DARK -> "Sombre"; ThemeMode.AUTO -> "Auto" }
fun fontLabel(f: FontStyleChoice) = when (f) {
    FontStyleChoice.SANS -> "Sans"; FontStyleChoice.ROUNDED -> "Arrondie"; FontStyleChoice.MONO -> "Mono"
    FontStyleChoice.SERIF -> "Serif"; FontStyleChoice.CONDENSED -> "Condensée"
}
fun alignLabel(a: TextAlign) = when (a) { TextAlign.START -> "Gauche"; TextAlign.CENTER -> "Centre"; TextAlign.END -> "Droite" }
fun iconStyleLabel(i: IconStyle) = when (i) { IconStyle.FILLED -> "Pleines"; IconStyle.OUTLINED -> "Contour"; IconStyle.NONE -> "Aucune" }
fun progressLabel(p: ProgressShape) = when (p) { ProgressShape.CIRCULAR -> "Anneau"; ProgressShape.HORIZONTAL -> "Barre" }

/** Section repliable (en-tête ≥ 56 dp, état annoncé par TalkBack). */
@Composable
fun StudioSection(
    title: String,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val t = Glass.tokens
    var expanded by rememberSaveable(title) { mutableStateOf(initiallyExpanded) }
    GlassCard(modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = t.minTouch)
                .clickable(role = Role.Button, onClickLabel = if (expanded) "Replier" else "Déplier") { expanded = !expanded }
                .semantics { heading(); stateDescription = if (expanded) "Déplié" else "Replié" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = t.onGlassSecondary)
        }
        AnimatedVisibility(expanded) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }
        }
    }
}

/** Ligne interrupteur accessible (toute la ligne est cliquable). */
@Composable
fun StudioSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val t = Glass.tokens
    Row(
        modifier.fillMaxWidth().defaultMinSize(minHeight = t.minTouch)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = t.onGlass, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun StudioLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Glass.tokens.onGlass)
}

/** Rangée de modèles façon « Default / Dark / Clear / Tinted ». */
@Composable
fun PresetRow(style: WidgetStyle, onApply: (WidgetStyle) -> Unit, modifier: Modifier = Modifier) {
    val t = Glass.tokens
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        StylePresets.all.forEach { (name, preset) ->
            val selected = presetMatches(style, preset)
            Column(
                Modifier
                    .width(84.dp)
                    .selectable(selected, role = Role.RadioButton, onClick = { onApply(preset) })
                    .semantics { contentDescription = "Modèle $name" },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PresetSwatch(preset, selected)
                Spacer(Modifier.height(8.dp))
                Text(
                    name,
                    color = if (selected) t.onGlass else t.onGlassSecondary,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) t.glassFillStrong else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

fun presetMatches(style: WidgetStyle, preset: WidgetStyle): Boolean =
    style.normalized() == preset.copy(backgroundImageUri = style.backgroundImageUri).normalized()

@Composable
private fun PresetSwatch(preset: WidgetStyle, selected: Boolean) {
    val shape = RoundedCornerShape(22.dp)
    val alpha = (1f - preset.transparency).coerceIn(0.12f, 1f)
    val start = Color(preset.gradientStart.toInt()).copy(alpha = alpha)
    val end = Color((if (preset.useGradient) preset.gradientEnd else preset.gradientStart).toInt()).copy(alpha = alpha)
    Box(
        Modifier
            .size(76.dp)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF3B3F55), Color(0xFF1A1C26))))
            .background(Brush.linearGradient(listOf(start, end)))
            .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f + 0.25f * preset.reflection), Color.Transparent)))
            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.3f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Color(preset.primaryColor.toInt())).border(2.dp, Color.White.copy(alpha = 0.6f), CircleShape))
    }
}

/** Pastilles de couleur sélectionnables. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorSwatches(colors: List<Pair<String, Long>>, selected: Long?, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        colors.forEach { (name, c) ->
            val isSel = selected != null && (selected and 0xFFFFFFFFL) == (c and 0xFFFFFFFFL)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(c.toInt()))
                    .border(if (isSel) 3.dp else 1.dp, if (isSel) Color.White else Color.White.copy(alpha = 0.4f), CircleShape)
                    .selectable(isSel, role = Role.RadioButton, onClick = { onPick(c) })
                    .semantics { contentDescription = "Couleur $name" },
                contentAlignment = Alignment.Center,
            ) {
                if (isSel) Icon(Icons.Filled.Check, null, tint = if (com.glass.widgets.core.glance.GlassPalette.luminance(c.toInt()) > 0.6f) Color.Black else Color.White)
            }
        }
    }
}

/**
 * Tous les réglages de [WidgetStyle], regroupés en sections repliables. Partagé par le Widget Studio et le Widget Builder.
 * Chaque curseur dispose de boutons −/+ (aucun glisser obligatoire).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleEditorSections(
    style: WidgetStyle,
    onUpdate: (key: String, transform: (WidgetStyle) -> WidgetStyle) -> Unit,
    onApplyPreset: (WidgetStyle) -> Unit,
    paletteColors: List<Long>,
    onPickBackground: () -> Unit,
    onRemoveBackground: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val t = Glass.tokens
    fun pct(v: Float) = "${(v * 100).roundToInt()} %"
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StudioSection("Modèles", initiallyExpanded = true) {
            PresetRow(style, onApplyPreset)
        }
        StudioSection("Couleur et thème", initiallyExpanded = true) {
            HueColorPicker(style.primaryColor, { c -> onUpdate("primary") { it.copy(primaryColor = c) } })
            ColorSwatches(StudioQuickColors, style.primaryColor, { c -> onUpdate("primaryQuick") { it.copy(primaryColor = c) } })
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (style.backgroundImageUri == null) {
                    GlassIconButton(Icons.Filled.Colorize, "Pipette : choisir une image de fond pour en extraire les couleurs", onPickBackground, filled = t.accent)
                    Spacer(Modifier.width(12.dp))
                    Text("Pipette : couleurs depuis une image de fond", color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
                } else if (paletteColors.isNotEmpty()) {
                    GlassIconButton(Icons.Filled.Colorize, "Pipette : appliquer la couleur dominante de l'image de fond",
                        { onUpdate("primaryPipette") { it.copy(primaryColor = paletteColors.first()) } }, filled = t.accent)
                    Spacer(Modifier.width(12.dp))
                    Text("Couleurs de l'image de fond", color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (style.backgroundImageUri != null && paletteColors.isNotEmpty()) {
                ColorSwatches(paletteColors.mapIndexed { i, c -> "de l'image ${i + 1}" to c }, style.primaryColor,
                    { c -> onUpdate("primaryPipette") { it.copy(primaryColor = c) } })
            }
            StudioLabel("Mode")
            GlassSegmented(ThemeMode.entries, style.themeMode, ::themeLabel, { m -> onUpdate("theme") { it.copy(themeMode = m) } }, Modifier.fillMaxWidth())
        }
        StudioSection("Dégradé") {
            StudioSwitchRow("Activer le dégradé", style.useGradient, { v -> onUpdate("gradientOn") { it.copy(useGradient = v) } })
            if (style.useGradient) {
                StudioLabel("Couleur de début")
                HueColorPicker(style.gradientStart, { c -> onUpdate("gradStart") { it.copy(gradientStart = c) } })
                StudioLabel("Couleur de fin")
                HueColorPicker(style.gradientEnd, { c -> onUpdate("gradEnd") { it.copy(gradientEnd = c) } })
                GlassButton("Inverser le dégradé", { onUpdate("gradSwap") { it.copy(gradientStart = it.gradientEnd, gradientEnd = it.gradientStart) } },
                    icon = Icons.Filled.SwapHoriz, primary = false)
            } else {
                StudioLabel("Couleur du verre")
                HueColorPicker(style.gradientStart, { c -> onUpdate("gradStart") { it.copy(gradientStart = c) } })
            }
        }
        StudioSection("Verre") {
            GlassSlider(style.transparency, { v -> onUpdate("transparency") { it.copy(transparency = v) } }, "Transparence", valueText = ::pct)
            GlassSlider(style.glassIntensity, { v -> onUpdate("glass") { it.copy(glassIntensity = v) } }, "Intensité de l'effet verre", valueText = ::pct)
            GlassSlider(style.reflection, { v -> onUpdate("reflection") { it.copy(reflection = v) } }, "Reflets", valueText = ::pct)
            GlassSlider(style.shadow, { v -> onUpdate("shadow") { it.copy(shadow = v) } }, "Ombre", valueText = ::pct)
        }
        StudioSection("Bordures et angles") {
            GlassSlider(style.borderWidthDp, { v -> onUpdate("borderW") { it.copy(borderWidthDp = v) } }, "Épaisseur de la bordure",
                valueRange = 0f..4f, step = 0.5f, valueText = { "${"%.1f".format(it)} dp" })
            GlassSlider(style.borderOpacity, { v -> onUpdate("borderO") { it.copy(borderOpacity = v) } }, "Opacité de la bordure", valueText = ::pct)
            GlassSlider(style.cornerRadiusDp, { v -> onUpdate("corner") { it.copy(cornerRadiusDp = v) } }, "Arrondi des angles",
                valueRange = 0f..48f, step = 2f, valueText = { "${it.roundToInt()} dp" })
        }
        StudioSection("Texte et contenu") {
            GlassSlider(style.opacity, { v -> onUpdate("opacity") { it.copy(opacity = v) } }, "Opacité du contenu",
                valueRange = 0.3f..1f, step = 0.05f, valueText = ::pct)
            GlassSlider(style.textScale, { v -> onUpdate("textScale") { it.copy(textScale = v) } }, "Taille du texte",
                valueRange = 0.7f..1.6f, step = 0.05f, valueText = ::pct)
            GlassSlider(style.spacingDp, { v -> onUpdate("spacing") { it.copy(spacingDp = v) } }, "Espacement",
                valueRange = 0f..32f, step = 1f, valueText = { "${it.roundToInt()} dp" })
            StudioLabel("Police")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FontStyleChoice.entries.forEach { f ->
                    GlassChip(fontLabel(f), style.font == f, { onUpdate("font") { it.copy(font = f) } })
                }
            }
            StudioLabel("Alignement")
            GlassSegmented(TextAlign.entries, style.align, ::alignLabel, { a -> onUpdate("align") { it.copy(align = a) } }, Modifier.fillMaxWidth())
        }
        StudioSection("Icônes et indicateurs") {
            StudioLabel("Style d'icônes")
            GlassSegmented(IconStyle.entries, style.iconStyle, ::iconStyleLabel, { i -> onUpdate("icons") { it.copy(iconStyle = i) } }, Modifier.fillMaxWidth())
            StudioLabel("Forme des progressions")
            GlassSegmented(ProgressShape.entries, style.progressShape, ::progressLabel, { p -> onUpdate("progress") { it.copy(progressShape = p) } }, Modifier.fillMaxWidth())
        }
        StudioSection("Image de fond") {
            val bg = style.backgroundImageUri
            if (bg != null) {
                AsyncImage(
                    model = if (bg.contains("://")) bg else File(bg), contentDescription = "Image de fond actuelle",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(140.dp).clip(RoundedCornerShape(t.radiusMedium)),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("Changer", onPickBackground, icon = Icons.Filled.Image, primary = false)
                    GlassButton("Retirer", onRemoveBackground, icon = Icons.Filled.Delete, primary = false)
                }
            } else {
                Text("Aucune image : le verre laisse voir un dégradé de couleur.", color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
                GlassButton("Choisir une photo", onPickBackground, icon = Icons.Filled.Image)
            }
        }
    }
}
