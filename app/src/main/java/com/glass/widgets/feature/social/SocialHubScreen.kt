package com.glass.widgets.feature.social

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.feature.focus.common.W2InstancePicker
import com.glass.widgets.feature.focus.common.W2Label
import com.glass.widgets.feature.focus.common.W2Screen
import com.glass.widgets.feature.focus.common.W2TextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object SocialHubFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> SocialHubScreen(appWidgetId, onBack) }
}

@Composable
fun SocialHubScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val repo = remember { SocialRepository.get(context) }
    val resolver = remember { PackageManagerResolver(context) }
    var selected by remember { mutableStateOf(appWidgetId) }
    var version by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<SocialState?>(null) }
    var installed by remember { mutableStateOf<List<InstalledApp>?>(null) }
    var query by remember { mutableStateOf("") }
    var iconTarget by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(version) { installed = withContext(Dispatchers.IO) { resolver.launchableApps() } }
    LaunchedEffect(selected, version) {
        state = selected?.let { id -> withContext(Dispatchers.IO) { repo.state(id) } }
    }

    fun act(block: suspend (Int) -> Unit) {
        val id = selected ?: return
        scope.launch { block(id); version++ }
    }

    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val pkg = iconTarget
        iconTarget = null
        if (uri != null && pkg != null) act { id ->
            val path = withContext(Dispatchers.IO) { SocialRepository.importIcon(context, uri) }
            if (path != null) repo.setCustomIcon(id, pkg, path)
        }
    }

    val st = state
    val entries = st?.entries ?: emptyList()
    val apps = installed ?: emptyList()
    val detected = SocialLogic.detect(apps.map { it.pkg }.toSet()).filter { d -> entries.none { it.pkg == d.pkg } }
    val t = Glass.tokens

    W2Screen("Social Hub", onBack, actions = {
        GlassIconButton(Icons.Filled.Refresh, "Actualiser la liste des applis", { version++ })
    }) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W2InstancePicker(WidgetType.SOCIAL_HUB, appWidgetId) { selected = it }
                if (selected == null) {
                    Text("Aucun widget Social Hub posé. Ajoutez-le depuis l'écran d'accueil : vos raccourcis se règlent ici, pour chaque widget.",
                        color = t.onGlassSecondary)
                } else if (st != null) {
                    Spacer(Modifier.height(8.dp))
                    val style = previewStyle(context, selected)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(WidgetSizeClass.S2x1, WidgetSizeClass.S4x1, WidgetSizeClass.S2x2, WidgetSizeClass.S4x2).forEach { sc ->
                            LiveWidgetPreview(WidgetType.SOCIAL_HUB, style, sc, settings = st.settings.toMap(), refreshKey = version)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    W2Label("Icônes")
                    GlassSegmented(SocialIconMode.entries.toList(), st.settings.iconMode, { it.label }, { m -> act { repo.setIconMode(it, m) } })
                    Spacer(Modifier.height(8.dp))
                    GlassSegmented(listOf(false, true), st.settings.showLabels, { if (it) "Avec noms" else "Sans noms" }, { v -> act { repo.setShowLabels(it, v) } })
                    Spacer(Modifier.height(6.dp))
                    Text("Une image perso (bouton image d'un raccourci) remplace l'icône de ce raccourci, quel que soit le style.",
                        color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (st != null && st.removed.isNotEmpty()) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Text("Applis désinstallées, retirées du widget : ${st.removed.joinToString(", ")}", color = t.warning)
                    Spacer(Modifier.height(8.dp))
                    GlassButton("J'ai compris", { act { repo.clearRemoved(it) } }, primary = false)
                }
            }
        }

        if (selected != null && st != null) {
            item { SectionHeader("Vos raccourcis (${entries.size})") }
            if (entries.isEmpty()) {
                item { Text("Aucun raccourci. Ajoutez un réseau détecté ou n'importe quelle appli installée ci-dessous.", color = t.onGlassSecondary) }
            }
            items(entries, key = { "e_" + it.pkg }) { e ->
                val index = entries.indexOf(e)
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(context, resolver, e.pkg, e.label)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.label, color = t.onGlass, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Position ${index + 1}" + if (e.customIcon != null) " · image perso" else "", color = t.onGlassSecondary,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (index > 0) GlassIconButton(Icons.Filled.KeyboardArrowUp, "Monter ${e.label}", { act { repo.move(it, e.pkg, -1) } })
                        if (index < entries.lastIndex) GlassIconButton(Icons.Filled.KeyboardArrowDown, "Descendre ${e.label}", { act { repo.move(it, e.pkg, 1) } })
                        GlassIconButton(Icons.Filled.Image, "Choisir une image perso pour ${e.label}", {
                            iconTarget = e.pkg
                            iconPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        })
                        if (e.customIcon != null) GlassButton("Icône d'origine", { act { repo.setCustomIcon(it, e.pkg, null) } }, primary = false)
                        GlassIconButton(Icons.Filled.Delete, "Retirer ${e.label}", { act { repo.remove(it, e.pkg) } })
                    }
                }
            }

            item { SectionHeader("Réseaux détectés sur ce téléphone") }
            if (installed == null) item { Text("Recherche des applis installées…", color = t.onGlassSecondary) }
            else if (detected.isEmpty()) item {
                Text("Aucun autre réseau connu n'est installé (Instagram, Snapchat, TikTok, X, WhatsApp, Telegram, Discord…).", color = t.onGlassSecondary)
            }
            items(detected, key = { "d_" + it.pkg }) { d ->
                AddRow(context, resolver, d.pkg, d.label) { act { repo.add(it, d.pkg, d.label) } }
            }

            item { SectionHeader("Toutes les applis installées") }
            item { W2TextField(query, { query = it }, "Rechercher une appli") }
            val others = apps.filter { a -> entries.none { it.pkg == a.pkg } }
                .filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) || it.pkg.contains(query.trim(), ignoreCase = true) }
            if (installed != null && others.isEmpty()) item { Text("Aucune appli trouvée.", color = t.onGlassSecondary) }
            items(others, key = { "a_" + it.pkg }) { a ->
                AddRow(context, resolver, a.pkg, a.label) { act { repo.add(it, a.pkg, SocialCatalog.byPackage(a.pkg)?.name ?: a.label) } }
            }
        }
    }
}

/** Style de l'instance sélectionnée pour l'aperçu. */
@Composable
private fun previewStyle(context: Context, id: Int?): com.glass.widgets.core.style.WidgetStyle {
    var style by remember(id) { mutableStateOf(com.glass.widgets.core.style.WidgetStyle.Default) }
    LaunchedEffect(id) { if (id != null) style = AppContainer.get(context).widgetConfigs.getOrCreate(id, WidgetType.SOCIAL_HUB).style }
    return style
}

@Composable
private fun AppIcon(context: Context, resolver: AppResolver, pkg: String, label: String) {
    val bmp = remember(pkg) { runCatching { resolver.icon(pkg)?.toBitmap(96, 96) }.getOrNull() }
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.size(44.dp))
        else Text(SocialLogic.initial(label), color = Glass.tokens.onGlass, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun AddRow(context: Context, resolver: AppResolver, pkg: String, label: String, onAdd: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(context, resolver, pkg, label)
            Spacer(Modifier.width(12.dp))
            Text(label, color = Glass.tokens.onGlass, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            GlassIconButton(Icons.Filled.Add, "Ajouter $label", onAdd)
        }
    }
}
