package com.glass.widgets.feature.quickcontrol

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.clock.InstalledApps

/** Ce que fait une tuile au toucher. */
sealed interface TileAction {
    data class Start(val intent: Intent) : TileAction
    data class Run(val kind: ShortcutKind) : TileAction
    /** Ouvre l'écran Quick Control (ex. torche absente : explication). */
    data object OpenScreen : TileAction
}

data class TileModel(
    val shortcut: Shortcut,
    val emoji: String,
    val icon: Bitmap?,
    val title: String,
    val state: String?,
    val active: Boolean,
    val action: TileAction,
    /** Description TalkBack complète (« Lampe torche, allumée. Toucher pour éteindre »). */
    val description: String,
)

data class QuickData(val tiles: List<TileModel>, val options: QuickOptions)

object QuickTiles {
    /** Construit le modèle de chaque raccourci valide à partir de l'état réel du système. */
    suspend fun build(context: Context, options: QuickOptions, limit: Int = QuickControlLogic.MAX_SHORTCUTS): List<TileModel> {
        val directCall = QuickControlLogic.useDirectCall(options.directCall, SystemControls.hasCallPermission(context))
        return options.shortcuts.filter { it.isValid }.take(limit).mapNotNull { s -> runCatching { tile(context, s, directCall) }.getOrNull() }
    }

    private suspend fun tile(context: Context, s: Shortcut, directCall: Boolean): TileModel? = when (s.kind) {
        ShortcutKind.TORCH -> {
            val st = TorchController.current(context)
            val usable = st == TorchStatus.ON || st == TorchStatus.OFF
            TileModel(s, "🔦", null, "Lampe", QuickControlLogic.torchLabel(st), st == TorchStatus.ON,
                if (usable) TileAction.Run(ShortcutKind.TORCH) else TileAction.OpenScreen,
                "Lampe torche, ${QuickControlLogic.torchLabel(st).lowercase()}." +
                    if (usable) " Toucher pour ${if (st == TorchStatus.ON) "éteindre" else "allumer"}" else "")
        }
        ShortcutKind.WIFI -> QuickIntents.firstResolvable(context, QuickIntents.wifiCandidates())?.let {
            TileModel(s, "📶", null, "Wi-Fi", null, false, TileAction.Start(it), "Wi-Fi : ouvrir le panneau Internet")
        }
        ShortcutKind.BLUETOOTH -> QuickIntents.firstResolvable(context, listOf(QuickIntents.bluetooth()))?.let {
            TileModel(s, "🔵", null, "Bluetooth", null, false, TileAction.Start(it), "Bluetooth : ouvrir les réglages")
        }
        ShortcutKind.VOLUME_DOWN -> TileModel(s, "🔉", null, "Vol −", null, false, TileAction.Run(ShortcutKind.VOLUME_DOWN), "Baisser le volume")
        ShortcutKind.VOLUME_UP -> TileModel(s, "🔊", null, "Vol +", null, false, TileAction.Run(ShortcutKind.VOLUME_UP), "Monter le volume")
        ShortcutKind.BRIGHTNESS -> if (SystemControls.canWriteSettings(context)) {
            val pct = SystemControls.brightnessPercent(context)
            val auto = SystemControls.isAutoBrightness(context)
            val state = if (auto) "Auto" else pct?.let { "$it %" }
            TileModel(s, "🔆", null, "Lumière", state, false, TileAction.Run(ShortcutKind.BRIGHTNESS),
                "Luminosité${state?.let { " $it" } ?: ""}. Toucher pour passer au palier suivant")
        } else {
            TileModel(s, "🔆", null, "Lumière", "Autoriser", false, TileAction.Start(QuickIntents.manageWriteSettings(context)),
                "Luminosité : autoriser la modification des paramètres système")
        }
        ShortcutKind.APP -> InstalledApps.launchIntent(context, s.value)?.let { intent ->
            val label = InstalledApps.label(context, s.value!!) ?: s.title
            TileModel(s, "📱", AppIcons.bitmap(context, s.value), label, null, false, TileAction.Start(intent), "Ouvrir $label")
        } // appli désinstallée : la tuile disparaît (pas de bouton mort)
        ShortcutKind.CONTACT -> {
            val phone = QuickControlLogic.sanitizePhone(s.value) ?: return null
            val intent = if (directCall) QuickIntents.call(phone) else QuickIntents.dial(phone)
            TileModel(s, "📞", null, s.title, if (directCall) "Appeler" else "Composer", false, TileAction.Start(intent),
                if (directCall) "Appeler ${s.title}" else "Composer le numéro de ${s.title}")
        }
    }
}

/** Quick Control : grandes zones tactiles pour les commandes du quotidien (accessibilité, mobilité réduite). */
class QuickControlWidget : GlassAppWidget<QuickData>(WidgetType.QUICK_CONTROL) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): QuickData {
        val options = QuickOptions.from(config.settings)
        return QuickData(runCatching { QuickTiles.build(context, options) }.getOrDefault(emptyList()), options)
    }

    @Composable
    override fun Content(data: QuickData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val context = LocalContext.current
        val layout = QuickLayout.of(sizeClassFor(LocalSize.current, type.sizes))
        val tiles = data.tiles.take(layout.capacity)
        if (tiles.isEmpty()) {
            Box(
                GlanceModifier.fillMaxSize().clickable(WidgetIntents.openFeatureAction(context, type, config.appWidgetId)),
                contentAlignment = Alignment.Center,
            ) {
                Text("⚙ Configurer les raccourcis", style = palette.text(14f, FontWeight.Bold, align = TextAlign.Center))
            }
            return
        }
        val rows = tiles.chunked(layout.cols)
        Column(GlanceModifier.fillMaxSize()) {
            rows.forEachIndexed { r, row ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    row.forEachIndexed { i, t ->
                        Box(GlanceModifier.defaultWeight().fillMaxHeight()) {
                            Tile(t, palette, actionFor(context, t, config.appWidgetId), compact = layout.rows == 1 && layout.cols == 4)
                        }
                        if (i < row.lastIndex) Spacer(GlanceModifier.width(6.dp))
                    }
                }
                if (r < rows.lastIndex) Spacer(GlanceModifier.height(6.dp))
            }
        }
    }

    private fun actionFor(context: Context, t: TileModel, appWidgetId: Int): Action = when (val a = t.action) {
        is TileAction.Start -> actionStartActivity(QuickIntents.newTask(Intent(a.intent)))
        is TileAction.Run -> actionRunCallback<QuickActionCallback>(actionParametersOf(QuickActionCallback.KEY to a.kind.name))
        TileAction.OpenScreen -> WidgetIntents.openFeatureAction(context, type, appWidgetId)
    }
}

@Composable
private fun Tile(t: TileModel, palette: GlassPalette, action: Action, compact: Boolean) {
    val bg = if (t.active) palette.accent else palette.onGlass.copy(alpha = 0.13f)
    val fg = if (t.active) (if (palette.accent.luminance() > 0.6f) Color.Black else Color.White) else palette.onGlass
    Column(
        GlanceModifier.fillMaxSize().cornerRadius(18.dp).background(ColorProvider(bg)).clickable(action)
            .padding(horizontal = 4.dp, vertical = 4.dp)
            .semantics { contentDescription = t.description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val tiny = androidx.glance.LocalSize.current.height.value < 150f && compact
        if (t.icon != null) Image(ImageProvider(t.icon), contentDescription = null, modifier = GlanceModifier.size(if (compact) 20.dp else 28.dp))
        else Text(t.emoji, style = palette.text(if (compact) 16f else 22f, color = fg, align = TextAlign.Center))
        if (!tiny) Text(t.title, style = palette.text(11f, FontWeight.Medium, color = fg, align = TextAlign.Center), maxLines = 1)
        if (!compact && t.state != null) Text(t.state, style = palette.text(11f, color = fg.copy(alpha = 0.75f), align = TextAlign.Center), maxLines = 1)
    }
}

/** Commandes exécutées sans quitter l'écran d'accueil : lampe, volume, luminosité. */
class QuickActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val kind = parameters[KEY]?.let { v -> ShortcutKind.entries.firstOrNull { it.name == v } } ?: return
        when (kind) {
            ShortcutKind.TORCH -> TorchController.toggle(context)
            ShortcutKind.VOLUME_UP -> SystemControls.adjustVolume(context, up = true)
            ShortcutKind.VOLUME_DOWN -> SystemControls.adjustVolume(context, up = false)
            ShortcutKind.BRIGHTNESS -> SystemControls.cycleBrightness(context)
            else -> Unit
        }
        if (kind == ShortcutKind.TORCH || kind == ShortcutKind.BRIGHTNESS) {
            WidgetUpdater.updateType(context, WidgetType.QUICK_CONTROL)
        }
    }

    companion object { val KEY = ActionParameters.Key<String>("w1_quick_kind") }
}

class QuickControlWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = QuickControlWidget()
}
