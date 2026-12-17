package com.glass.widgets.feature.activity

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.feature.clock.InstalledApps
import com.glass.widgets.feature.clock.W1AppPickerDialog
import com.glass.widgets.feature.clock.W1Body
import com.glass.widgets.feature.clock.W1ExplainDialog
import com.glass.widgets.feature.clock.W1InstancePicker
import com.glass.widgets.feature.clock.W1Intents
import com.glass.widgets.feature.clock.W1ScreenScaffold
import com.glass.widgets.feature.clock.W1Title
import com.glass.widgets.feature.clock.W1ToggleRow
import com.glass.widgets.feature.clock.rememberInstanceSelection
import com.glass.widgets.feature.music.MediaSessionRepository
import com.glass.widgets.feature.music.MusicGlassFeature
import com.glass.widgets.feature.music.MediaLogic
import com.glass.widgets.feature.music.NotificationAccessCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object DynamicActivityFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> DynamicActivityScreen(appWidgetId, onBack) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DynamicActivityScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val t = Glass.tokens
    val scope = rememberCoroutineScope()
    val store = remember { ActivityStore.get(context) }
    val timer by ActivityStore.timerFlow.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timer) {
        while (timer?.isRunning(System.currentTimeMillis()) == true) { now = System.currentTimeMillis(); delay(1000) }
        now = System.currentTimeMillis()
    }
    var access by remember { mutableStateOf(MediaSessionRepository.hasAccess(context)) }
    var notifGranted by remember { mutableStateOf(hasPostNotifications(context)) }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var bubble by remember { mutableStateOf(store.bubbleEnabled) }
    var position by remember { mutableStateOf(store.bubblePosition) }
    var apps by remember { mutableStateOf(store.allowedApps) }
    var pickApp by remember { mutableStateOf(false) }
    var explainNotif by remember { mutableStateOf<Int?>(null) }
    var pendingTimer by remember { mutableStateOf<Int?>(null) }
    var explainOverlay by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = MediaSessionRepository.hasAccess(context)
        notifGranted = hasPostNotifications(context)
        overlay = Settings.canDrawOverlays(context)
        // Retour de l'écran « Superposition » : active la bulle si l'utilisateur vient de l'autoriser.
        if (overlay && bubble) BubbleService.start(context)
        if (!overlay && bubble) { bubble = false; store.bubbleEnabled = false }
    }

    fun refreshWidgets() = scope.launch { WidgetUpdater.updateType(context.applicationContext, WidgetType.DYNAMIC_ACTIVITY) }
    fun startTimer(min: Int) { TimerManager.start(context, min); refreshWidgets() }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted
        val pending = pendingTimer
        pendingTimer = null
        if (!granted) info = "Notifications refusées : le minuteur fonctionne, mais sa fin ne sera signalée que sur le widget."
        if (pending != null) startTimer(pending)
    }

    if (explainNotif != null) W1ExplainDialog(
        "Prévenir à la fin du minuteur ?",
        "Pour vous avertir quand le minuteur se termine, GLASS Widgets doit pouvoir afficher une notification.",
        confirm = "Autoriser",
        onConfirm = { pendingTimer = explainNotif; explainNotif = null; notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        onDismiss = { val m = explainNotif; explainNotif = null; if (m != null) startTimer(m) },
    )
    if (explainOverlay) W1ExplainDialog(
        "Afficher par-dessus les autres applis",
        "La bulle flottante reste visible dans toutes les applis. Android demande pour cela l'autorisation « Superposition » " +
            "et affiche une notification permanente (avec un bouton Arrêter) tant que la bulle est active.",
        confirm = "Ouvrir le réglage",
        onConfirm = {
            explainOverlay = false
            store.bubbleEnabled = true; bubble = true
            W1Intents.safeStart(context, Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
        },
        onDismiss = { explainOverlay = false },
    )
    if (pickApp) W1AppPickerDialog("Notifications à afficher", onPick = {
        pickApp = false
        apps = apps + it.packageName
        store.allowedApps = apps
        info = "Les prochaines notifications de ${it.label} apparaîtront dans la capsule."
    }, onDismiss = { pickApp = false })

    val (ids, selected) = rememberInstanceSelection(WidgetType.DYNAMIC_ACTIVITY, appWidgetId)
    val configs = AppContainer.get(context).widgetConfigs
    var options by remember { mutableStateOf(ActivityOptions()) }
    LaunchedEffect(selected.value) {
        options = selected.value?.let { ActivityOptions.from(configs.getOrCreate(it, WidgetType.DYNAMIC_ACTIVITY).settings) } ?: ActivityOptions()
    }
    fun save(o: ActivityOptions) {
        options = o
        val id = selected.value ?: return
        scope.launch { configs.updateSettings(id, WidgetType.DYNAMIC_ACTIVITY, o.toSettings()); WidgetUpdater.updateInstance(context.applicationContext, id) }
    }

    W1ScreenScaffold("Dynamic Activity", onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Minuteur")
                Spacer(Modifier.padding(4.dp))
                val running = timer?.takeIf { it.isRunning(now) }
                if (running != null) {
                    Text(MediaLogic.formatTime(running.remaining(now)), style = MaterialTheme.typography.displaySmall, color = t.onGlass,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    W1Body("Minuteur de ${running.durationMs / 60_000} min", secondary = true)
                    Spacer(Modifier.padding(4.dp))
                    GlassButton("Annuler le minuteur", onClick = { TimerManager.cancel(context); refreshWidgets() }, primary = false)
                } else {
                    W1Body("Aucun minuteur en cours.", secondary = true)
                    Spacer(Modifier.padding(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActivityLogic.TIMER_PRESETS.forEach { m ->
                            GlassButton("$m min", onClick = { if (notifGranted) startTimer(m) else explainNotif = m })
                        }
                    }
                }
                Spacer(Modifier.padding(4.dp))
                W1Body("Sans autorisation d'alarme exacte, Android peut retarder l'alerte de fin de quelques minutes (jusqu'à 10 min) " +
                    "en mode économie d'énergie. Le décompte affiché reste exact.", secondary = true)
                info?.let { Spacer(Modifier.padding(4.dp)); W1Body(it, secondary = true) }
            }
        }
        item {
            NotificationAccessCard(access, "Dynamic Activity lit le lecteur multimédia actif et, uniquement pour les applis choisies ci-dessous, " +
                "la dernière notification (gardée en mémoire, jamais enregistrée ni envoyée).")
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Notifications affichées")
                W1Body("Seules les applis de cette liste peuvent apparaître dans la capsule.", secondary = true)
                Spacer(Modifier.padding(4.dp))
                if (apps.isEmpty()) W1Body("Aucune appli choisie.", secondary = true)
                apps.sortedBy { InstalledApps.label(context, it)?.lowercase() ?: it }.forEach { pkg ->
                    val label = InstalledApps.label(context, pkg) ?: pkg
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { W1Body(label) }
                        GlassIconButton(Icons.Filled.Delete, "Retirer $label", {
                            apps = apps - pkg
                            store.allowedApps = apps
                            NotificationFeed.retainAllowed(context, apps)
                        })
                    }
                }
                Spacer(Modifier.padding(4.dp))
                GlassButton("Ajouter une appli", onClick = { pickApp = true }, icon = Icons.Filled.Add, primary = false)
                if (!access && apps.isNotEmpty()) {
                    Spacer(Modifier.padding(4.dp))
                    GlassButton("Autoriser l'accès aux notifications", onClick = { MusicGlassFeature.openNotificationAccess(context) })
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Bulle flottante")
                W1ToggleRow(
                    "Afficher la bulle", bubble && overlay,
                    { on ->
                        if (!on) { bubble = false; store.bubbleEnabled = false; BubbleService.stop(context) }
                        else if (!overlay) explainOverlay = true
                        else { bubble = true; store.bubbleEnabled = true; if (!BubbleService.start(context)) info = "Impossible de démarrer la bulle." }
                    },
                    supporting = if (overlay) "Visible par-dessus les autres applis quand une activité est en cours"
                    else "Nécessite l'autorisation « Superposition »",
                )
                Spacer(Modifier.padding(4.dp))
                W1Body("Position", secondary = true)
                GlassSegmented(BubblePosition.entries, position, { it.label }, { p ->
                    position = p; store.bubblePosition = p
                    if (bubble && overlay) BubbleService.start(context)
                }, Modifier.fillMaxWidth())
                Spacer(Modifier.padding(4.dp))
                W1Body("Une notification discrète reste affichée tant que la bulle est active ; son bouton « Arrêter » la ferme.", secondary = true)
            }
        }
        item { W1InstancePicker(WidgetType.DYNAMIC_ACTIVITY, ids, selected.value, { selected.value = it }, fromWidget = appWidgetId != null) }
        if (selected.value != null) item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Options de ce widget")
                W1ToggleRow("Musique", options.showMusic, { save(options.copy(showMusic = it)) })
                W1ToggleRow("Notifications choisies", options.showNotifications, { save(options.copy(showNotifications = it)) })
                Spacer(Modifier.padding(2.dp))
                W1Body("Priorité : minuteur › musique en lecture › notification récente (< 2 h) › musique en pause.", secondary = true)
            }
        }
        item { Spacer(Modifier.width(1.dp)) }
    }
}

private fun hasPostNotifications(context: android.content.Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
