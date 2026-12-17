package com.glass.widgets.feature.builder

import android.Manifest
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.CalendarReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Point d'entrée de la fonctionnalité « Widget personnalisé » :
 * - [screen] : choix de la composition affichée par une instance (ou gestion des compositions si aucune instance) ;
 * - [repository] : accès partagé aux compositions.
 */
object BuilderFeature {
    @Volatile private var repo: BuilderRepository? = null

    fun repository(context: Context): BuilderRepository = repo ?: synchronized(this) {
        repo ?: AppContainer.get(context).let { BuilderRepository(it.coreDb, it.widgetConfigs) }.also { repo = it }
    }

    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> CompositionPickerScreen(appWidgetId, onBack) }
}

class CompositionPickerViewModel(
    private val appWidgetId: Int?,
    private val repo: BuilderRepository,
    private val context: Context,
) : ViewModel() {
    val layouts: StateFlow<List<SavedLayout>?> = repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    private val _current = MutableStateFlow<Long?>(null)
    val current: StateFlow<Long?> = _current
    val message = MutableStateFlow<String?>(null)

    init {
        if (appWidgetId != null) viewModelScope.launch {
            _current.value = AppContainer.get(context).widgetConfigs.get(appWidgetId)?.builderLayoutId
        }
    }

    fun assign(layoutId: Long) {
        val id = appWidgetId ?: return
        viewModelScope.launch {
            repo.assignToInstance(id, layoutId)
            _current.value = layoutId
            WidgetUpdater.updateInstance(context, id)
            BuilderRefresh.sync(context)
            message.value = "Composition affichée sur le widget"
        }
    }

    fun delete(layoutId: Long) {
        viewModelScope.launch {
            val users = repo.instancesUsing(layoutId)
            repo.delete(layoutId)
            users.forEach { WidgetUpdater.updateInstance(context, it) }
            BuilderRefresh.sync(context)
            if (_current.value == layoutId) _current.value = null
        }
    }

    fun pin(layoutId: Long) {
        val ok = runCatching { WidgetUpdater.requestPin(context, WidgetType.CUSTOM, builderLayoutId = layoutId) }.getOrDefault(false)
        message.value = if (ok) "Choisissez l'emplacement sur l'écran d'accueil"
        else "Votre écran d'accueil ne permet pas l'ajout automatique : ajoutez « Widget personnalisé » manuellement."
    }

    fun refreshAll() {
        viewModelScope.launch { WidgetUpdater.updateType(context, WidgetType.CUSTOM) }
    }
}

/** Choix de la composition d'une instance du widget personnalisé, et gestion des compositions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompositionPickerScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vm: CompositionPickerViewModel = viewModel(
        key = "builder-picker:$appWidgetId",
        factory = viewModelFactory { initializer { CompositionPickerViewModel(appWidgetId, BuilderFeature.repository(context), context) } },
    )
    val layouts by vm.layouts.collectAsState()
    val current by vm.current.collectAsState()
    val message by vm.message.collectAsState()
    val t = Glass.tokens
    // null = liste ; 0 = nouvelle composition ; > 0 = modification
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<SavedLayout?>(null) }
    var calendarGranted by remember { mutableStateOf(CalendarReader.hasPermission(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        calendarGranted = granted
        if (granted) vm.refreshAll()
    }
    val pinSupported = remember { runCatching { WidgetUpdater.isPinSupported(context) }.getOrDefault(false) }

    editing?.let { id ->
        BackHandler { editing = null }
        WidgetBuilderScreen(layoutId = id.takeIf { it > 0 }, onBack = { editing = null })
        return
    }

    GlassBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(if (appWidgetId != null) "Composition du widget" else "Mes compositions", style = MaterialTheme.typography.titleLarge, color = t.onGlass)
                    Text(
                        if (appWidgetId != null) "Choisissez ce que ce widget affiche" else "Widgets créés avec le Widget Builder",
                        style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary,
                    )
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                message?.let {
                    Text(it, color = t.onGlass, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                val list = layouts
                val needsCalendar = list.orEmpty().any { l -> l.layout.elements.any { it.kind == ElementKind.EVENT && it.eventSource == EventSourceKind.CALENDAR } }
                if (needsCalendar && !calendarGranted) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text("Accès à l'agenda", style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                        Spacer(Modifier.height(4.dp))
                        Text("Une composition affiche votre prochain événement : autorisez la lecture de l'agenda.", color = t.onGlassSecondary)
                        Spacer(Modifier.height(10.dp))
                        GlassButton("Autoriser l'agenda", { permission.launch(Manifest.permission.READ_CALENDAR) }, icon = Icons.Filled.Event)
                    }
                }
                GlassButton("Créer une composition", { editing = 0L }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
                when {
                    list == null -> Text("Chargement…", color = t.onGlassSecondary)
                    list.isEmpty() -> EmptyState(
                        "Aucune composition",
                        "Assemblez horloge, météo, raccourcis, compteurs… avec le Widget Builder, puis affichez-les sur vos widgets personnalisés.",
                        actionLabel = "Créer ma première composition", onAction = { editing = 0L },
                    )
                    else -> list.forEach { l ->
                        val isCurrent = appWidgetId != null && current == l.id
                        GlassCard(Modifier.fillMaxWidth(), strong = isCurrent) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(l.name, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                                    Text("${l.layout.sizeClass.label} · ${l.layout.elements.size} élément(s)", color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium)
                                }
                                if (isCurrent) Text("Affichée", color = t.success, style = MaterialTheme.typography.labelLarge)
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                                LiveWidgetPreview(WidgetType.CUSTOM, l.style, l.layout.sizeClass, builderLayoutId = l.id, refreshKey = l.updatedAt)
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (appWidgetId != null && !isCurrent) GlassButton("Afficher sur ce widget", { vm.assign(l.id) }, icon = Icons.Filled.CheckCircle)
                                GlassButton("Modifier", { editing = l.id }, icon = Icons.Filled.Edit, primary = false)
                                if (appWidgetId == null && pinSupported) GlassButton("Ajouter à l'écran d'accueil", { vm.pin(l.id) }, icon = Icons.Filled.AddToHomeScreen, primary = false)
                                GlassButton("Supprimer", { confirmDelete = l }, icon = Icons.Filled.Delete, primary = false)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    confirmDelete?.let { l ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Supprimer « ${l.name} » ?") },
            text = { Text("Les widgets qui l'affichent inviteront à choisir une autre composition. Cette action est définitive.") },
            confirmButton = { TextButton({ vm.delete(l.id); confirmDelete = null }) { Text("Supprimer") } },
            dismissButton = { TextButton({ confirmDelete = null }) { Text("Annuler") } },
        )
    }
}
