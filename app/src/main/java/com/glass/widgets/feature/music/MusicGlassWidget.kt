package com.glass.widgets.feature.music

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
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
import androidx.glance.unit.ColorProvider
import com.glass.widgets.R
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.feature.clock.InstalledApps
import com.glass.widgets.feature.clock.StyledGlassWidget

data class MusicData(
    val status: MediaStatus,
    val options: MusicOptions,
    val musicAppLabel: String?,
    val musicAppIntent: Intent?,
    val playerIntent: Intent?,
    val nowElapsed: Long,
)

/** Music Glass : pochette, titre, artiste, progression et contrôles de la session multimédia active. */
class MusicGlassWidget : StyledGlassWidget<MusicData>(WidgetType.MUSIC_GLASS) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): MusicData {
        val status = runCatching { MediaSessionRepository.refresh(context) }.getOrDefault(MediaStatus.Idle)
        val opts = MusicOptions.from(config.settings)
        val player = (status as? MediaStatus.Active)?.info?.packageName
        return MusicData(
            status = status,
            options = opts,
            musicAppLabel = opts.musicApp?.let { InstalledApps.label(context, it) },
            musicAppIntent = InstalledApps.launchIntent(context, opts.musicApp),
            playerIntent = InstalledApps.launchIntent(context, player),
            nowElapsed = SystemClock.elapsedRealtime(),
        )
    }

    override fun adjustStyle(context: Context, config: WidgetInstanceConfig, data: MusicData): WidgetStyle {
        val colors = (data.status as? MediaStatus.Active)?.info?.colors
        return if (data.options.adaptiveColors) MediaLogic.adaptiveStyle(config.style, colors) else config.style
    }

    @Composable
    override fun Content(data: MusicData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val layout = MusicLayout.of(sizeClassFor(LocalSize.current, type.sizes))
        when (val s = data.status) {
            MediaStatus.NoAccess -> NoAccessContent(layout, palette)
            MediaStatus.Idle -> IdleContent(layout, data, palette, config)
            is MediaStatus.Active -> ActiveContent(layout, s.info, data, palette)
        }
    }
}

/** Intent vers la liste « Accès aux notifications » (écran système garanti sur toutes les versions). */
fun notificationAccessIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

@Composable
private fun NoAccessContent(layout: MusicLayout, palette: GlassPalette) {
    val action = actionStartActivity(notificationAccessIntent())
    if (layout == MusicLayout.BAR) {
        Row(GlanceModifier.fillMaxSize().clickable(action), verticalAlignment = Alignment.CenterVertically) {
            Text("🎧", style = palette.text(22f))
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Autoriser l'accès aux notifications", style = palette.text(13f, FontWeight.Bold), maxLines = 1)
                Text("Nécessaire pour lire le lecteur en cours", style = palette.caption(11f), maxLines = 1)
            }
        }
    } else {
        val compact = androidx.glance.LocalSize.current.width.value < 200f
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Text("🎧 Music Glass", style = palette.title(if (compact) 13f else 15f), maxLines = 1)
            Spacer(GlanceModifier.height(if (compact) 3.dp else 6.dp))
            Text(if (compact) "Autorisez l'accès aux notifications pour voir la musique." else "Pour afficher et contrôler la musique en cours, autorisez l'accès aux notifications.",
                style = palette.caption(11f), maxLines = if (compact) 2 else 3)
            Spacer(GlanceModifier.height(if (compact) 4.dp else 8.dp))
            PillButton(if (compact) "Autoriser" else "Autoriser l'accès aux notifications", action, palette)
        }
    }
}

@Composable
private fun IdleContent(layout: MusicLayout, data: MusicData, palette: GlassPalette, config: WidgetInstanceConfig) {
    val context = androidx.glance.LocalContext.current
    val (label, action) = if (data.musicAppIntent != null) {
        "Ouvrir ${data.musicAppLabel ?: "l'appli musicale"}" to actionStartActivity(data.musicAppIntent)
    } else {
        "Choisir une appli musicale" to WidgetIntents.openFeatureAction(context, WidgetType.MUSIC_GLASS, config.appWidgetId.takeIf { it > 0 })
    }
    if (layout == MusicLayout.BAR) {
        Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ArtBox(null, 40.dp, palette)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Aucune lecture en cours", style = palette.text(13f, FontWeight.Bold), maxLines = 1)
                Text(label, style = palette.text(12f, color = palette.accent), maxLines = 1, modifier = GlanceModifier.clickable(action))
            }
        }
    } else {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ArtBox(null, 44.dp, palette)
                Spacer(GlanceModifier.width(10.dp))
                Text("Aucune lecture en cours", style = palette.text(14f, FontWeight.Bold), maxLines = 2)
            }
            Spacer(GlanceModifier.height(10.dp))
            PillButton(label, action, palette)
        }
    }
}

@Composable
private fun ActiveContent(layout: MusicLayout, info: MediaInfo, data: MusicData, palette: GlassPalette) {
    val openPlayer: Action? = data.playerIntent?.let { actionStartActivity(it) }
    val progress = MediaLogic.progress(info, data.nowElapsed)
    when (layout) {
        MusicLayout.BAR -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ArtBox(info, 44.dp, palette, openPlayer)
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(info.displayTitle, style = palette.text(14f, FontWeight.Bold), maxLines = 1)
                Text(info.displaySubtitle, style = palette.caption(12f), maxLines = 1)
            }
            Controls(info, palette, small = true)
        }
        MusicLayout.SQUARE -> Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                ArtBox(info, 52.dp, palette, openPlayer)
                Spacer(GlanceModifier.width(8.dp))
                Text(info.appLabel, style = palette.caption(11f), maxLines = 1, modifier = GlanceModifier.defaultWeight())
            }
            Spacer(GlanceModifier.defaultWeight())
            Text(info.displayTitle, style = palette.text(14f, FontWeight.Bold), maxLines = 1)
            Text(info.displaySubtitle, style = palette.caption(11f), maxLines = 1)
            Spacer(GlanceModifier.height(4.dp))
            Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Controls(info, palette, small = true) }
        }
        MusicLayout.FULL -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            ArtBox(info, 96.dp, palette, openPlayer)
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight().fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Text(info.displayTitle, style = palette.text(16f, FontWeight.Bold), maxLines = 1)
                Text(info.displaySubtitle, style = palette.caption(12f), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = progress,
                        modifier = GlanceModifier.fillMaxWidth().height(4.dp).cornerRadius(2.dp),
                        color = ColorProvider(palette.accent),
                        backgroundColor = ColorProvider(palette.onGlass.copy(alpha = 0.2f)),
                    )
                    Row(GlanceModifier.fillMaxWidth()) {
                        Text(MediaLogic.formatTime(MediaLogic.currentPosition(info, data.nowElapsed)), style = palette.caption(11f), modifier = GlanceModifier.defaultWeight())
                        Text(MediaLogic.formatTime(info.durationMs), style = palette.caption(11f).copy(textAlign = TextAlign.End))
                    }
                }
                Spacer(GlanceModifier.height(2.dp))
                Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { Controls(info, palette, small = false) }
            }
        }
    }
}

@Composable
private fun ArtBox(info: MediaInfo?, size: Dp, palette: GlassPalette, onClick: Action? = null) {
    var m = GlanceModifier.size(size).cornerRadius(14.dp)
    if (onClick != null) m = m.clickable(onClick)
    val art = info?.art
    if (art != null) {
        Image(ImageProvider(art), contentDescription = "Pochette de ${info.displayTitle}", modifier = m, contentScale = ContentScale.Crop)
    } else {
        Box(m.background(ColorProvider(palette.onGlass.copy(alpha = 0.14f))), contentAlignment = Alignment.Center) {
            Text("🎵", style = palette.text(if (size > 60.dp) 34f else 18f, align = TextAlign.Center))
        }
    }
}

@Composable
private fun Controls(info: MediaInfo, palette: GlassPalette, small: Boolean) {
    val s = if (small) 40.dp else 48.dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (info.canSkipPrevious) ControlButton(R.drawable.w1_ic_prev, "Précédent", MediaCommand.PREVIOUS, s, palette, filled = false)
        ControlButton(
            if (info.isPlaying) R.drawable.w1_ic_pause else R.drawable.w1_ic_play,
            if (info.isPlaying) "Pause" else "Lecture", MediaCommand.PLAY_PAUSE, s, palette, filled = true,
        )
        if (info.canSkipNext) ControlButton(R.drawable.w1_ic_next, "Suivant", MediaCommand.NEXT, s, palette, filled = false)
    }
}

@Composable
private fun ControlButton(icon: Int, description: String, command: MediaCommand, size: Dp, palette: GlassPalette, filled: Boolean) {
    W1GlanceButton(icon, description, actionRunCallback<MediaControlCallback>(actionParametersOf(MediaControlCallback.KEY to command.name)), size, palette, filled)
}

/** Bouton rond à icône pour widgets (tinté avec la palette ; zone tactile = [size]). */
@Composable
fun W1GlanceButton(icon: Int, description: String, action: Action, size: Dp, palette: GlassPalette, filled: Boolean) {
    val bg = if (filled) palette.accent else palette.onGlass.copy(alpha = 0.12f)
    val tint = if (filled) (if (palette.accent.luminance() > 0.6f) Color.Black else Color.White) else palette.onGlass
    Box(
        GlanceModifier.size(size).cornerRadius(size / 2).background(ColorProvider(bg)).clickable(action)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(icon), contentDescription = description, modifier = GlanceModifier.size(size * 0.5f), colorFilter = ColorFilter.tint(ColorProvider(tint)))
    }
}

@Composable
fun PillButton(label: String, action: Action, palette: GlassPalette) {
    Box(
        GlanceModifier.fillMaxWidth().height(44.dp).cornerRadius(22.dp).background(ColorProvider(palette.accent)).clickable(action)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = palette.text(13f, FontWeight.Bold, color = if (palette.accent.luminance() > 0.6f) Color.Black else Color.White, align = TextAlign.Center), maxLines = 1)
    }
}

/** Contrôle de lecture depuis le widget → `MediaController.TransportControls`. */
class MediaControlCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val cmd = parameters[KEY]?.let { v -> MediaCommand.entries.firstOrNull { it.name == v } } ?: return
        MediaSessionRepository.command(context, cmd)
    }

    companion object { val KEY = ActionParameters.Key<String>("w1_media_cmd") }
}

class MusicGlassWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = MusicGlassWidget()
}
