package com.glass.widgets.feature.activity

import android.content.Context
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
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
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.unit.sp
import com.glass.widgets.R
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.clock.InstalledApps
import com.glass.widgets.feature.music.MediaCommand
import com.glass.widgets.feature.music.MediaControlCallback
import com.glass.widgets.feature.music.MediaSessionRepository
import com.glass.widgets.feature.music.MediaStatus
import com.glass.widgets.feature.music.W1GlanceButton

data class ActivityData(
    val content: CapsuleContent,
    val options: ActivityOptions,
    val nowWall: Long,
    val nowElapsed: Long,
    val hasNotificationAccess: Boolean,
)

/** Dynamic Activity : capsule « île » flottante montrant l'activité prioritaire. */
class DynamicActivityWidget : GlassAppWidget<ActivityData>(WidgetType.DYNAMIC_ACTIVITY) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): ActivityData {
        val options = ActivityOptions.from(config.settings)
        val media = runCatching { MediaSessionRepository.refresh(context) }.getOrDefault(MediaStatus.Idle)
        val store = ActivityStore.get(context)
        val now = System.currentTimeMillis()
        val content = ActivityLogic.choose(store.timer, media, NotificationFeed.latest.value, options, now)
        return ActivityData(content, options, now, SystemClock.elapsedRealtime(), media != MediaStatus.NoAccess)
    }

    @Composable
    override fun Content(data: ActivityData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val layout = CapsuleLayout.of(sizeClassFor(LocalSize.current, type.sizes))
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Capsule(data, palette, compactIdleActions = layout == CapsuleLayout.PILL)
            if (layout == CapsuleLayout.PILL_WITH_ACTIONS) {
                Spacer(GlanceModifier.height(10.dp))
                ActionsRow(data, palette)
            }
        }
    }
}

private val ISLAND = Color(0xF20B0B10)
private val ON_ISLAND = Color.White
private val ON_ISLAND_2 = Color.White.copy(alpha = 0.7f)

private fun islandText(size: Float, weight: FontWeight = FontWeight.Normal, color: Color = ON_ISLAND, align: TextAlign = TextAlign.Start) =
    TextStyle(color = ColorProvider(color), fontSize = size.sp, fontWeight = weight, textAlign = align)

@Composable
private fun Capsule(data: ActivityData, palette: GlassPalette, compactIdleActions: Boolean) {
    val context = LocalContext.current
    val content = data.content
    val openApp: Action? = when (content) {
        is CapsuleContent.Music -> InstalledApps.launchIntent(context, content.info.packageName)?.let { actionStartActivity(it) }
        is CapsuleContent.Notification -> InstalledApps.launchIntent(context, content.item.packageName)?.let { actionStartActivity(it) }
        else -> null
    }
    var m = GlanceModifier.fillMaxWidth().height(minOf(56f, androidx.glance.LocalSize.current.height.value - 14f).coerceAtLeast(36f).dp).cornerRadius(28.dp).background(ColorProvider(ISLAND)).padding(horizontal = 8.dp)
    if (openApp != null) m = m.clickable(openApp)
    Row(m, verticalAlignment = Alignment.CenterVertically) {
        when (content) {
            is CapsuleContent.Timer -> {
                Bubble("⏱", palette.accent)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text("Minuteur", style = islandText(14f, FontWeight.Bold), maxLines = 1)
                    Text("${content.timer.durationMs / 60_000} min", style = islandText(12f, color = ON_ISLAND_2), maxLines = 1)
                }
                AndroidRemoteViews(chronometerViews(context, content.timer, data, palette.accent))
                Spacer(GlanceModifier.width(8.dp))
                W1GlanceButton(R.drawable.w1_ic_close, "Annuler le minuteur", actionRunCallback<CancelTimerCallback>(), 40.dp, islandPalette(palette), filled = false)
            }
            is CapsuleContent.Music -> {
                val info = content.info
                val art = info.art
                if (art != null) Image(ImageProvider(art), "Pochette", GlanceModifier.size(40.dp).cornerRadius(20.dp), contentScale = ContentScale.Crop)
                else Bubble("🎵", info.colors?.accent?.let { Color(it.toInt()) } ?: palette.accent)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(info.displayTitle, style = islandText(14f, FontWeight.Bold), maxLines = 1)
                    Text(info.displaySubtitle, style = islandText(12f, color = ON_ISLAND_2), maxLines = 1)
                }
                val ip = islandPalette(palette, info.colors?.accent?.let { Color(it.toInt()) })
                W1GlanceButton(if (info.isPlaying) R.drawable.w1_ic_pause else R.drawable.w1_ic_play, if (info.isPlaying) "Pause" else "Lecture",
                    actionRunCallback<MediaControlCallback>(actionParametersOf(MediaControlCallback.KEY to MediaCommand.PLAY_PAUSE.name)), 40.dp, ip, filled = true)
                Spacer(GlanceModifier.width(4.dp))
                W1GlanceButton(R.drawable.w1_ic_next, "Suivant",
                    actionRunCallback<MediaControlCallback>(actionParametersOf(MediaControlCallback.KEY to MediaCommand.NEXT.name)), 40.dp, ip, filled = false)
            }
            is CapsuleContent.Notification -> {
                Bubble("💬", palette.accent)
                Spacer(GlanceModifier.width(10.dp))
                Column(GlanceModifier.defaultWeight()) {
                    Text(content.item.title, style = islandText(14f, FontWeight.Bold), maxLines = 1)
                    Text(listOfNotNull(content.item.appLabel, content.item.text).joinToString(" · "), style = islandText(12f, color = ON_ISLAND_2), maxLines = 1)
                }
            }
            CapsuleContent.Idle -> {
                Bubble("✨", palette.accent)
                Spacer(GlanceModifier.width(10.dp))
                if (compactIdleActions) {
                    Text("Minuteur", style = islandText(13f, FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
                    val presets = if (androidx.glance.LocalSize.current.width.value < 320f) listOf(5, 15, 25) else ActivityLogic.TIMER_PRESETS
                    presets.forEach { min ->
                        TimerChip(min, compact = true, palette)
                        Spacer(GlanceModifier.width(4.dp))
                    }
                } else Column(GlanceModifier.defaultWeight()) {
                    Text("Rien en cours", style = islandText(14f, FontWeight.Bold), maxLines = 1)
                    Text(if (data.hasNotificationAccess) "Musique, minuteur et notifications choisies s'afficheront ici"
                        else "Autorisez l'accès aux notifications pour la musique", style = islandText(11f, color = ON_ISLAND_2), maxLines = 1)
                }
            }
        }
    }
}

private fun islandPalette(base: GlassPalette, accent: Color? = null) =
    base.copy(onGlass = ON_ISLAND, secondary = ON_ISLAND_2, accent = accent ?: base.accent)

@Composable
private fun Bubble(emoji: String, color: Color) {
    Box(GlanceModifier.size(40.dp).cornerRadius(20.dp).background(ColorProvider(color.copy(alpha = 0.35f))), contentAlignment = Alignment.Center) {
        Text(emoji, style = islandText(18f, align = TextAlign.Center))
    }
}

@Composable
private fun TimerChip(minutes: Int, compact: Boolean, palette: GlassPalette) {
    val action = actionRunCallback<StartTimerCallback>(actionParametersOf(StartTimerCallback.KEY to minutes))
    val label = if (compact) "$minutes" else "$minutes min"
    Box(
        GlanceModifier.height(if (compact) 40.dp else 48.dp).width(if (compact) 40.dp else 64.dp)
            .cornerRadius(if (compact) 20.dp else 24.dp)
            .background(ColorProvider(if (compact) Color.White.copy(alpha = 0.16f) else palette.onGlass.copy(alpha = 0.14f)))
            .clickable(action).semantics { contentDescription = "Lancer un minuteur de $minutes minutes" },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = if (compact) islandText(13f, FontWeight.Bold, align = TextAlign.Center) else palette.text(13f, FontWeight.Bold, align = TextAlign.Center))
    }
}

@Composable
private fun ActionsRow(data: ActivityData, palette: GlassPalette) {
    if (data.content is CapsuleContent.Timer) {
        Box(
            GlanceModifier.fillMaxWidth().height(48.dp).cornerRadius(24.dp).background(ColorProvider(palette.onGlass.copy(alpha = 0.14f)))
                .clickable(actionRunCallback<CancelTimerCallback>()),
            contentAlignment = Alignment.Center,
        ) { Text("Annuler le minuteur", style = palette.text(13f, FontWeight.Bold, align = TextAlign.Center)) }
        return
    }
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("⏱", style = palette.text(16f), modifier = GlanceModifier.padding(end = 6.dp))
        ActivityLogic.TIMER_PRESETS.forEachIndexed { i, min ->
            Box(GlanceModifier.defaultWeight()) { TimerChip(min, compact = false, palette) }
            if (i < ActivityLogic.TIMER_PRESETS.lastIndex) Spacer(GlanceModifier.width(6.dp))
        }
    }
}

/** RemoteViews du Chronometer en compte à rebours (base = elapsedRealtime + temps restant). */
fun chronometerViews(context: Context, timer: TimerState, data: ActivityData, color: Color): RemoteViews {
    val rv = RemoteViews(context.packageName, R.layout.w1_activity_chrono)
    val base = ActivityLogic.chronometerBase(timer, data.nowWall, data.nowElapsed)
    rv.setChronometer(R.id.w1_activity_chrono, base, null, true)
    rv.setChronometerCountDown(R.id.w1_activity_chrono, true)
    rv.setTextColor(R.id.w1_activity_chrono, Color.White.toArgb())
    rv.setTextViewTextSize(R.id.w1_activity_chrono, TypedValue.COMPLEX_UNIT_SP, 20f)
    @Suppress("UNUSED_VARIABLE") val unused = color
    return rv
}

class StartTimerCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val minutes = parameters[KEY] ?: return
        TimerManager.start(context, minutes)
        com.glass.widgets.core.glance.GlassRefresh.refresh(context, DynamicActivityWidget(), glanceId)
        com.glass.widgets.app.WidgetUpdater.updateType(context, WidgetType.DYNAMIC_ACTIVITY)
    }

    companion object { val KEY = ActionParameters.Key<Int>("w1_timer_minutes") }
}

class CancelTimerCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        TimerManager.cancel(context)
        com.glass.widgets.app.WidgetUpdater.updateType(context, WidgetType.DYNAMIC_ACTIVITY)
    }
}

class DynamicActivityWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = DynamicActivityWidget()
}
