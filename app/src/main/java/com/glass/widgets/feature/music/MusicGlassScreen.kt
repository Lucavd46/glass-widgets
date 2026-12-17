package com.glass.widgets.feature.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.feature.clock.InstalledApps
import com.glass.widgets.feature.clock.W1AppPickerDialog
import com.glass.widgets.feature.clock.W1Body
import com.glass.widgets.feature.clock.W1InstancePicker
import com.glass.widgets.feature.clock.W1Intents
import com.glass.widgets.feature.clock.W1ScreenScaffold
import com.glass.widgets.feature.clock.W1Title
import com.glass.widgets.feature.clock.W1ToggleRow
import com.glass.widgets.feature.clock.rememberInstanceSelection
import kotlinx.coroutines.launch

object MusicGlassFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> MusicGlassScreen(appWidgetId, onBack) }

    /** Ouvre l'écran système d'accès aux notifications (page de détail du service si possible, sinon la liste). */
    fun openNotificationAccess(context: Context): Boolean {
        val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, MusicListenerService::class.java).flattenToString())
        return W1Intents.safeStart(context, detail, notificationAccessIntent())
    }
}

/** Bloc réutilisable : état de l'accès aux notifications + aide « paramètres restreints » (applis installées hors Play Store). */
@Composable
fun NotificationAccessCard(hasAccess: Boolean, purpose: String) {
    val context = LocalContext.current
    GlassCard(Modifier.fillMaxWidth()) {
        W1Title("Accès aux notifications")
        W1Body(if (hasAccess) "Autorisé ✓" else "Non autorisé", secondary = !hasAccess)
        Spacer(Modifier.padding(2.dp))
        W1Body(purpose, secondary = true)
        if (!hasAccess) {
            Spacer(Modifier.padding(6.dp))
            GlassButton("Autoriser l'accès aux notifications", onClick = { MusicGlassFeature.openNotificationAccess(context) })
            Spacer(Modifier.padding(6.dp))
            W1Body("Option grisée (« Paramètre restreint ») ? Android bloque cet accès pour les applis installées hors Play Store : " +
                "ouvrez Infos de l'appli → menu ⋮ → « Autoriser les paramètres restreints », puis revenez ici.", secondary = true)
            Spacer(Modifier.padding(4.dp))
            GlassButton("Ouvrir les infos de l'appli", onClick = { W1Intents.safeStart(context, W1Intents.appDetails(context)) }, primary = false)
        }
    }
}

@Composable
fun MusicGlassScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val t = Glass.tokens
    val scope = rememberCoroutineScope()
    val status by MediaSessionRepository.status.collectAsState()
    var access by remember { mutableStateOf(MediaSessionRepository.hasAccess(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = MediaSessionRepository.hasAccess(context)
        MediaSessionRepository.refresh(context)
    }
    val (ids, selected) = rememberInstanceSelection(WidgetType.MUSIC_GLASS, appWidgetId)
    var options by remember { mutableStateOf(MusicOptions()) }
    var picker by remember { mutableStateOf(false) }
    val configs = AppContainer.get(context).widgetConfigs
    LaunchedEffect(selected.value) {
        options = selected.value?.let { MusicOptions.from(configs.getOrCreate(it, WidgetType.MUSIC_GLASS).settings) } ?: MusicOptions()
    }
    fun save(o: MusicOptions) {
        options = o
        val id = selected.value ?: return
        scope.launch {
            configs.updateSettings(id, WidgetType.MUSIC_GLASS, o.toSettings())
            WidgetUpdater.updateInstance(context.applicationContext, id)
        }
    }
    if (picker) W1AppPickerDialog("Appli musicale", onPick = { save(options.copy(musicApp = it.packageName)); picker = false }, onDismiss = { picker = false })

    W1ScreenScaffold("Music Glass", onBack) {
        item { NotificationAccessCard(access, "Music Glass lit uniquement le lecteur multimédia actif (titre, artiste, pochette) pour l'afficher et le contrôler.") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Lecture en cours")
                Spacer(Modifier.padding(4.dp))
                when (val s = status) {
                    MediaStatus.NoAccess -> W1Body("Autorisez l'accès aux notifications pour voir le lecteur.", secondary = true)
                    MediaStatus.Idle -> W1Body("Aucune lecture en cours. Lancez de la musique dans votre appli préférée.", secondary = true)
                    is MediaStatus.Active -> {
                        val i = s.info
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            i.art?.let {
                                Image(it.asImageBitmap(), "Pochette", Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                                Spacer(Modifier.width(12.dp))
                            }
                            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                                Text(i.displayTitle, style = MaterialTheme.typography.titleMedium, color = t.onGlass, maxLines = 2)
                                W1Body(i.displaySubtitle, secondary = true)
                                W1Body(i.appLabel, secondary = true)
                            }
                        }
                        Spacer(Modifier.padding(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            GlassIconButton(Icons.Filled.SkipPrevious, "Précédent", { MediaSessionRepository.command(context, MediaCommand.PREVIOUS) })
                            GlassIconButton(if (i.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (i.isPlaying) "Pause" else "Lecture",
                                { MediaSessionRepository.command(context, MediaCommand.PLAY_PAUSE) }, filled = t.accent)
                            GlassIconButton(Icons.Filled.SkipNext, "Suivant", { MediaSessionRepository.command(context, MediaCommand.NEXT) })
                        }
                    }
                }
                Spacer(Modifier.padding(4.dp))
                W1Body("La barre de progression du widget est recalculée à chaque changement (lecture, pause, piste) : " +
                    "elle n'avance pas en continu, pour ne pas réveiller le téléphone chaque seconde.", secondary = true)
            }
        }
        item { W1InstancePicker(WidgetType.MUSIC_GLASS, ids, selected.value, { selected.value = it }, fromWidget = appWidgetId != null) }
        if (selected.value != null) item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Options de ce widget")
                Spacer(Modifier.padding(4.dp))
                W1Body("Appli ouverte quand rien ne joue : " + (options.musicApp?.let { InstalledApps.label(context, it) ?: it } ?: "aucune"), secondary = true)
                Spacer(Modifier.padding(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassButton("Choisir l'appli", onClick = { picker = true })
                    if (options.musicApp != null) GlassButton("Retirer", onClick = { save(options.copy(musicApp = null)) }, primary = false)
                }
                W1ToggleRow("Couleurs de la pochette", options.adaptiveColors, { save(options.copy(adaptiveColors = it)) },
                    supporting = "Teinte le verre avec les couleurs extraites de la pochette")
            }
        }
    }
}
