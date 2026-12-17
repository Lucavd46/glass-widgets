package com.glass.widgets.feature.battery

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.ProgressShape
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.ProgressRing
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.feature.clock.W1Body
import com.glass.widgets.feature.clock.W1ExplainDialog
import com.glass.widgets.feature.clock.W1InstancePicker
import com.glass.widgets.feature.clock.W1Intents
import com.glass.widgets.feature.clock.W1ScreenScaffold
import com.glass.widgets.feature.clock.W1Title
import com.glass.widgets.feature.clock.W1ToggleRow
import com.glass.widgets.feature.clock.rememberInstanceSelection
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

object BatteryHubFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> BatteryHubScreen(appWidgetId, onBack) }
}

private enum class ShapeChoice(val label: String, val shape: ProgressShape?) {
    STYLE("Style", null), CIRCULAR("Cercle", ProgressShape.CIRCULAR), HORIZONTAL("Barre", ProgressShape.HORIZONTAL)
}

@Composable
fun BatteryHubScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val t = Glass.tokens
    val scope = rememberCoroutineScope()
    var phone by remember { mutableStateOf(BatteryReader.phone(context)) }
    var accessories by remember { mutableStateOf<AccessoriesState?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var explain by remember { mutableStateOf(false) }
    var denied by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { phone = BatteryReader.phone(context); refreshKey++ }
    LaunchedEffect(refreshKey) { accessories = BatteryReader.accessories(context) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        refreshKey++
        if (granted) scope.launch { WidgetUpdater.updateType(context.applicationContext, WidgetType.BATTERY_HUB) }
    }
    if (explain) W1ExplainDialog(
        "Appareils Bluetooth",
        "Battery Hub a besoin de l'autorisation « Appareils à proximité » pour lister vos accessoires connectés (écouteurs, montre…) et lire leur batterie. " +
            "Aucune recherche d'appareils n'est lancée et rien ne quitte votre téléphone.",
        confirm = "Autoriser",
        onConfirm = { explain = false; launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
        onDismiss = { explain = false },
    )

    val (ids, selected) = rememberInstanceSelection(WidgetType.BATTERY_HUB, appWidgetId)
    val configs = AppContainer.get(context).widgetConfigs
    var options by remember { mutableStateOf(BatteryOptions()) }
    LaunchedEffect(selected.value) {
        options = selected.value?.let { BatteryOptions.from(configs.getOrCreate(it, WidgetType.BATTERY_HUB).settings) } ?: BatteryOptions()
    }
    fun save(o: BatteryOptions) {
        options = o
        val id = selected.value ?: return
        scope.launch {
            configs.updateSettings(id, WidgetType.BATTERY_HUB, o.toSettings())
            WidgetUpdater.updateInstance(context.applicationContext, id)
        }
    }

    W1ScreenScaffold("Battery Hub", onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Téléphone")
                Spacer(Modifier.padding(4.dp))
                val p = phone
                if (p == null) W1Body("État de la batterie illisible.", secondary = true)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(p.level / 100f, Modifier.size(72.dp),
                        color = if (p.charging) t.success else if (BatteryLogic.isLow(p.level, options.lowThreshold, false)) t.danger else t.accent)
                    Spacer(Modifier.width(16.dp))
                    androidx.compose.foundation.layout.Column {
                        Text("${p.level} %", style = MaterialTheme.typography.headlineMedium, color = t.onGlass)
                        W1Body(BatteryLogic.statusLabel(p))
                        BatteryLogic.temperatureLabel(p.temperatureC)?.let { W1Body("Température : $it", secondary = true) }
                        if (p.charging) p.wattage?.let { W1Body("Puissance max annoncée : ${it.roundToInt()} W", secondary = true) }
                    }
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Accessoires Bluetooth")
                Spacer(Modifier.padding(4.dp))
                when (val a = accessories) {
                    null -> W1Body("Recherche des accessoires connectés…", secondary = true)
                    AccessoriesState.NoPermission -> {
                        W1Body(if (denied) "Autorisation refusée : seuls les niveaux du téléphone sont affichés." else "Autorisation nécessaire pour voir vos accessoires.", secondary = true)
                        Spacer(Modifier.padding(4.dp))
                        GlassButton("Autoriser les appareils à proximité", onClick = { explain = true })
                        if (denied) {
                            Spacer(Modifier.padding(4.dp))
                            GlassButton("Ouvrir les réglages de l'appli", onClick = { W1Intents.safeStart(context, W1Intents.appDetails(context)) }, primary = false)
                        }
                    }
                    AccessoriesState.BluetoothOff -> W1Body("Le Bluetooth est désactivé.", secondary = true)
                    AccessoriesState.Unsupported -> W1Body("Bluetooth indisponible sur cet appareil.", secondary = true)
                    is AccessoriesState.Ready -> if (a.devices.isEmpty()) W1Body("Aucun accessoire connecté.", secondary = true)
                    else a.devices.forEach { d ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(BatteryLogic.accessoryIcon(d.name), style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(12.dp))
                            W1Body(d.name)
                            Spacer(Modifier.weight(1f))
                            W1Body(BatteryLogic.accessoryLevelLabel(d), secondary = d.level == null)
                        }
                    }
                }
                Spacer(Modifier.padding(4.dp))
                W1Body("Le niveau des accessoires est lu via une API Android non publique : certains appareils (notamment des Galaxy Buds, " +
                    "qui passent par Galaxy Wearable) ne l'exposent pas et apparaissent comme « niveau non exposé ».", secondary = true)
                Spacer(Modifier.padding(4.dp))
                GlassButton("Actualiser", onClick = { phone = BatteryReader.phone(context); refreshKey++ }, primary = false)
            }
        }
        item { W1InstancePicker(WidgetType.BATTERY_HUB, ids, selected.value, { selected.value = it }, fromWidget = appWidgetId != null) }
        if (selected.value != null) item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Options de ce widget")
                Spacer(Modifier.padding(4.dp))
                W1Body("Affichage", secondary = true)
                val choice = ShapeChoice.entries.first { it.shape == options.shapeOverride }
                GlassSegmented(ShapeChoice.entries, choice, { it.label }, { save(options.copy(shapeOverride = it.shape)) }, Modifier.fillMaxWidth())
                Spacer(Modifier.padding(6.dp))
                GlassSlider(
                    value = options.lowThreshold.toFloat(),
                    onValueChange = { v -> val r = (v / 5f).roundToInt() * 5; if (r != options.lowThreshold) save(options.copy(lowThreshold = r)) },
                    label = "Seuil de batterie faible",
                    valueRange = BatteryOptions.MIN_THRESHOLD.toFloat()..BatteryOptions.MAX_THRESHOLD.toFloat(),
                    step = 5f,
                    valueText = { "${it.roundToInt()} %" },
                )
                W1ToggleRow("Accessoires Bluetooth", options.showAccessories, { save(options.copy(showAccessories = it)) })
            }
        }
    }
}
