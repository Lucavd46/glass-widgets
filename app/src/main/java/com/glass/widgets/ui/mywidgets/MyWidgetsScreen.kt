package com.glass.widgets.ui.mywidgets

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassConfirmDialog
import com.glass.widgets.core.ui.components.GlassDialog
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassTextField
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.common.ButtonFlow
import com.glass.widgets.ui.common.InlineNote
import com.glass.widgets.ui.common.LocalSnackbar
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.TabHeader
import com.glass.widgets.ui.common.WidgetPreview
import com.glass.widgets.ui.common.rememberPinController
import com.glass.widgets.ui.shell.AppNavigator
import com.glass.widgets.ui.shell.Tab
import com.glass.widgets.ui.shell.tabContentPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private const val MAX_IMPORT_BYTES = 1_000_000

@Composable
fun MyWidgetsScreen(navigator: AppNavigator) {
    val services = LocalUiServices.current
    val vm: MyWidgetsViewModel = viewModel(factory = viewModelFactory { initializer { MyWidgetsViewModel(services) } })
    val state by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pin = rememberPinController()
    val t = Glass.tokens

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }

    var pendingExport by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = pendingExport
        pendingExport = null
        if (uri == null || json == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: error("emplacement inaccessible") }
            }
            vm.exportDone(result.isSuccess, result.exceptionOrNull()?.message)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > MAX_IMPORT_BYTES) error("trop volumineux")
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }
            }
            text.fold(
                onSuccess = { vm.import(it) },
                onFailure = { vm.postMessage(if (it.message == "trop volumineux") "Fichier trop volumineux (1 Mo maximum)." else "Lecture du fichier impossible.") },
            )
        }
    }

    var renaming by remember { mutableStateOf<SavedItem?>(null) }
    var deleting by remember { mutableStateOf<SavedItem?>(null) }

    LazyColumn(Modifier.fillMaxSize().testTag("mine_list"), contentPadding = tabContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TabHeader("Collection", "Mes widgets") }

        item { SectionHeader("Sur l'écran d'accueil (${state.instances.size})") }
        if (state.loaded && state.instances.isEmpty()) {
            item {
                EmptyState("Aucun widget posé", "Les widgets ajoutés à votre écran d'accueil apparaissent ici ; chacun se personnalise séparément.",
                    actionLabel = "Explorer le catalogue", onAction = { navigator.tab(Tab.EXPLORE) })
            }
        }
        items(state.instances, key = { "i${it.appWidgetId}" }) { cfg ->
            InstanceCard(cfg, onEdit = { navigator.studioInstance(cfg.appWidgetId) },
                onManage = if (FeatureRegistry.screens.containsKey(cfg.type)) ({ navigator.feature(cfg.type, cfg.appWidgetId) }) else null)
        }

        item { SectionHeader("Configurations enregistrées (${state.saved.size})") }
        if (state.loaded && state.saved.isEmpty()) {
            item { InlineNote("Enregistrez un style depuis le Widget Studio ou la galerie de modèles de l'Explorer pour le réutiliser ici.") }
        }
        items(state.saved, key = { "s${it.id}" }) { item ->
            SavedCard(
                item,
                onFavorite = { vm.toggleFavorite(item) },
                onPin = { pin.pin(item.type, savedConfigId = item.id, builderLayoutId = item.entity.builderLayoutId, label = item.name) },
                onEdit = { navigator.studioSaved(item.id) },
                onRename = { renaming = item },
                onDuplicate = { vm.duplicate(item) },
                onDelete = { deleting = item },
            )
        }

        item { SectionHeader("Partager mes thèmes") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Exportez vos configurations dans un fichier JSON (sauvegarde, autre téléphone), ou importez un fichier de thèmes.",
                    style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
                Spacer(Modifier.height(12.dp))
                ButtonFlow {
                    GlassButton("Exporter", {
                        scope.launch {
                            vm.exportJson()?.let { json ->
                                pendingExport = json
                                exportLauncher.launch("glass-widgets-themes-${LocalDate.now()}.json")
                            }
                        }
                    }, icon = Icons.Filled.FileUpload, primary = false)
                    GlassButton("Importer", {
                        importLauncher.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                    }, icon = Icons.Filled.FileDownload, primary = false)
                }
            }
        }
    }

    renaming?.let { item ->
        var name by remember(item.id) { mutableStateOf(item.name) }
        GlassDialog({ renaming = null }, "Renommer", content = {
            GlassTextField(name, { name = it.take(MyWidgetsViewModel.MAX_NAME) }, "Nom de la configuration", Modifier.fillMaxWidth())
        }) {
            GlassButton("Annuler", { renaming = null }, primary = false)
            GlassButton("Enregistrer", { if (vm.rename(item, name)) renaming = null }, enabled = name.isNotBlank())
        }
    }
    deleting?.let { item ->
        GlassConfirmDialog(
            "Supprimer « ${item.name} » ?",
            "Cette configuration enregistrée sera définitivement supprimée. Les widgets déjà posés gardent leur apparence actuelle.",
            "Supprimer", onConfirm = { vm.delete(item) }, onDismiss = { deleting = null },
        )
    }
}

/** Carte d'une instance posée : aperçu réel + type + actions. Réutilisée par l'accueil. */
@Composable
fun InstanceCard(cfg: WidgetInstanceConfig, onEdit: () -> Unit, onManage: (() -> Unit)? = null) {
    val t = Glass.tokens
    val size = if (WidgetSizeClass.S2x2 in cfg.type.sizes) WidgetSizeClass.S2x2 else cfg.type.sizes.minBy { it.ordinal }
    GlassCard(Modifier.fillMaxWidth().testTag("instance_${cfg.appWidgetId}")) {
        Text(cfg.type.title, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.semantics { heading() })
        Text("Widget posé n° ${cfg.appWidgetId}", style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
        Spacer(Modifier.height(12.dp))
        WidgetPreview(cfg.type, cfg.style, size, Modifier.fillMaxWidth(), builderLayoutId = cfg.builderLayoutId, settings = cfg.settings)
        Spacer(Modifier.height(12.dp))
        ButtonFlow {
            GlassButton("Modifier", onEdit, icon = Icons.Filled.Edit)
            if (onManage != null) GlassButton("Gérer", onManage, icon = Icons.Filled.Tune, primary = false)
        }
    }
}

@Composable
private fun SavedCard(
    item: SavedItem,
    onFavorite: () -> Unit,
    onPin: () -> Unit,
    onEdit: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    val t = Glass.tokens
    val size = if (WidgetSizeClass.S2x2 in item.type.sizes) WidgetSizeClass.S2x2 else item.type.sizes.minBy { it.ordinal }
    GlassCard(Modifier.fillMaxWidth().testTag("saved_${item.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.semantics { heading() })
                Text(item.type.title, style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
            }
            GlassIconButton(
                if (item.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                if (item.favorite) "Retirer « ${item.name} » des favoris" else "Marquer « ${item.name} » comme favori",
                onFavorite, selected = item.favorite, tint = if (item.favorite) Color(0xFFFFC857) else null,
            )
        }
        Spacer(Modifier.height(12.dp))
        WidgetPreview(item.type, item.style, size, Modifier.fillMaxWidth(), builderLayoutId = item.entity.builderLayoutId)
        Spacer(Modifier.height(12.dp))
        ButtonFlow {
            GlassButton("Poser", onPin, icon = Icons.Filled.AddToHomeScreen)
            GlassButton("Modifier", onEdit, icon = Icons.Filled.Edit, primary = false)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassIconButton(Icons.Filled.DriveFileRenameOutline, "Renommer « ${item.name} »", onRename)
            GlassIconButton(Icons.Filled.ContentCopy, "Dupliquer « ${item.name} »", onDuplicate)
            Spacer(Modifier.width(0.dp).weight(1f))
            GlassIconButton(Icons.Filled.Delete, "Supprimer « ${item.name} »", onDelete, tint = t.danger)
        }
    }
}

