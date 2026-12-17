package com.glass.widgets.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.BuildConfig
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ThemeMode
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.GlassSwitchRow
import com.glass.widgets.core.ui.components.HueColorPicker
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.common.IconBadge
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.TabHeader
import com.glass.widgets.ui.shell.AppNavigator
import com.glass.widgets.ui.shell.tabContentPadding
import kotlin.math.roundToInt

/** Couleurs d'accent proposées en un geste (en plus du sélecteur de teinte). */
private val accentSwatches = listOf(
    "Violet" to 0xFF8B5CFFL, "Bleu" to 0xFF3D8BFFL, "Turquoise" to 0xFF14B8A6L,
    "Vert" to 0xFF22C55EL, "Orange" to 0xFFFF8A3DL, "Rose" to 0xFFFF4F8BL,
)

/** Intégrations qui demandent une clé d'API ou un compte, avec écran dédié s'il est installé. */
private val apiFeatures = listOf(
    WidgetType.JARVIS to "Assistant : clé d'API du modèle de langage",
    WidgetType.PARCEL_TRACKER to "Suivi de colis : clé du service de suivi",
    WidgetType.SMART_TRANSPORT to "Bus et trams : accès aux horaires en temps réel",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(navigator: AppNavigator) {
    val services = LocalUiServices.current
    val vm: SettingsViewModel = viewModel(factory = viewModelFactory { initializer { SettingsViewModel(services) } })
    val s = vm.settings.collectAsStateWithLifecycle().value ?: return
    val t = Glass.tokens
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val missing = remember(tick) { PermissionCatalog.missingCount(PermissionCatalog.states(context)) }

    LazyColumn(Modifier.fillMaxSize().testTag("settings_list"), contentPadding = tabContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TabHeader("Préférences", "Paramètres") }

        item { SectionHeader("Apparence") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Thème de l'application", style = MaterialTheme.typography.titleSmall, color = t.onGlass)
                Spacer(Modifier.height(10.dp))
                GlassSegmented(
                    options = listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.AUTO), selected = s.themeMode,
                    label = { when (it) { ThemeMode.LIGHT -> "Clair"; ThemeMode.DARK -> "Sombre"; ThemeMode.AUTO -> "Auto" } },
                    onSelect = { vm.setThemeMode(it) }, modifier = Modifier.fillMaxWidth().testTag("theme_selector"),
                )
                Text("« Auto » suit le mode sombre de votre téléphone.", style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Couleur d'accent", style = MaterialTheme.typography.titleSmall, color = t.onGlass)
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    accentSwatches.forEach { (name, argb) ->
                        val sel = (s.accentColor and 0xFFFFFFFFL) == argb
                        GlassIconButton(
                            icon = if (sel) Icons.Filled.Check else Icons.Filled.Circle,
                            contentDescription = "Accent $name", onClick = { vm.setAccent(argb) },
                            selected = sel, filled = Color(argb.toInt()), tint = if (sel) Color.White else Color(argb.toInt()),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                HueColorPicker(s.accentColor, { vm.setAccent(it) })
            }
        }

        item { SectionHeader("Accessibilité") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                GlassSlider(
                    value = s.textScale, onValueChange = { vm.setTextScale((it * 20).roundToInt() / 20f) }, label = "Taille du texte",
                    valueRange = SettingsViewModel.MIN_TEXT..SettingsViewModel.MAX_TEXT, step = 0.05f,
                    valueText = { "${(it * 100).roundToInt()} %" },
                )
                Spacer(Modifier.height(8.dp))
                GlassSwitchRow("Contraste élevé", s.highContrast, vm::setHighContrast, subtitle = "Panneaux plus opaques et textes plus marqués")
                GlassSwitchRow("Réduire les animations", s.reduceMotion, vm::setReduceMotion, subtitle = "Supprime les mouvements de fond et les transitions")
                GlassSwitchRow("Grandes zones tactiles", s.largeTouchTargets, vm::setLargeTouch, subtitle = "Boutons d'au moins 56 dp (sinon 48 dp)")
            }
        }

        item { SectionHeader("Autorisations") }
        item {
            LinkCard(
                Icons.Filled.Lock, "Autorisations",
                if (missing == 0) "Toutes les autorisations utiles sont accordées" else "$missing autorisation(s) utile(s) non accordée(s) — toutes facultatives",
                navigator::permissions,
            )
        }

        item { SectionHeader("Intégrations") }
        item {
            LinkCard(
                Icons.Filled.Cloud, "Météo",
                when {
                    s.useDeviceLocation -> "Position de l'appareil (Open-Meteo)"
                    s.weatherCityName != null -> "${s.weatherCityName} (Open-Meteo)"
                    else -> "Non configurée — choisir une ville"
                },
                navigator::weather,
            )
        }
        val installed = apiFeatures.filter { FeatureRegistry.screens.containsKey(it.first) }
        installed.forEach { (type, desc) ->
            item { LinkCard(Icons.Filled.Key, type.title, desc) { navigator.feature(type) } }
        }

        item { SectionHeader("Confidentialité et application") }
        item { LinkCard(Icons.Filled.Info, "Confidentialité et à propos", "Version ${BuildConfig.VERSION_NAME} · aucun traceur", navigator::privacy) }
    }
}

@Composable
fun LinkCard(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick, onClickLabel = "Ouvrir $title") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = t.onGlassSecondary)
        }
    }
}
