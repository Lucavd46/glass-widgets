package com.glass.widgets.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassTopBar
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.common.ButtonFlow
import com.glass.widgets.ui.shell.screenContentPadding

/** Écran des autorisations : explication, statut réel, bouton d'action. Un refus n'empêche jamais d'utiliser l'app. */
@Composable
fun PermissionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    val states = remember(tick) { PermissionCatalog.states(context) }
    /** Autorisations refusées définitivement (« Ne plus demander ») : il faut passer par les réglages. */
    var blocked by rememberSaveable { mutableStateOf(setOf<String>()) }
    var requesting by remember { mutableStateOf<PermissionItem?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val item = requesting ?: return@rememberLauncherForActivityResult
        val perm = (item.kind as PermissionKind.Runtime).permission
        if (!granted) {
            val activity = context.findActivity()
            if (activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)) blocked = blocked + item.id
        }
        requesting = null
        tick++
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { GlassTopBar("Autorisations", onBack) }
        item {
            Text(
                "Toutes les autorisations sont facultatives : sans elles, l'application continue de fonctionner et les widgets concernés passent en mode réduit.",
                style = MaterialTheme.typography.bodyLarge, color = Glass.tokens.onGlassSecondary,
            )
        }
        items(PermissionCatalog.items, key = { it.id }) { item ->
            PermissionCard(
                item, states[item.id] ?: PermissionState.DENIED, item.id in blocked,
                onRequest = {
                    when (val k = item.kind) {
                        is PermissionKind.Runtime -> { requesting = item; launcher.launch(k.permission) }
                        is PermissionKind.Special -> context.openSafely(PermissionCatalog.settingsIntent(context, k))
                    }
                },
                onAppSettings = { context.openSafely(PermissionCatalog.appDetailsIntent(context)) },
            )
        }
    }
}

@Composable
private fun PermissionCard(item: PermissionItem, state: PermissionState, blocked: Boolean, onRequest: () -> Unit, onAppSettings: () -> Unit) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.weight(1f).semantics { heading() })
            StatusPill(state)
        }
        Spacer(Modifier.height(6.dp))
        Text(item.why, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
        Spacer(Modifier.height(4.dp))
        Text("Utilisée par : ${item.usedBy}", style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
        if (state == PermissionState.DENIED) {
            Spacer(Modifier.height(6.dp))
            Text("Sans elle : ${item.ifDenied}", style = MaterialTheme.typography.bodySmall, color = t.onGlass)
        }
        if (state == PermissionState.NOT_USED) {
            Spacer(Modifier.height(6.dp))
            Text("Aucune fonctionnalité de cette version n'en a besoin : rien à faire.", style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
        }
        if (state != PermissionState.NOT_USED) {
            Spacer(Modifier.height(12.dp))
            ButtonFlow {
                when {
                    state == PermissionState.GRANTED && item.kind is PermissionKind.Runtime ->
                        GlassButton("Gérer dans Android", onAppSettings, icon = Icons.Filled.Settings, primary = false)
                    state == PermissionState.GRANTED ->
                        GlassButton("Ouvrir les réglages", onRequest, icon = Icons.Filled.Settings, primary = false)
                    item.kind is PermissionKind.Runtime && blocked -> {
                        Text("Refusée définitivement : activez-la dans les réglages de l'application, rubrique Autorisations.",
                            style = MaterialTheme.typography.bodySmall, color = t.warning)
                        GlassButton("Ouvrir les réglages de l'app", onAppSettings, icon = Icons.Filled.Settings)
                    }
                    item.kind is PermissionKind.Runtime -> GlassButton("Autoriser", onRequest, icon = Icons.Filled.VerifiedUser)
                    else -> GlassButton("Ouvrir les réglages", onRequest, icon = Icons.Filled.Settings)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(state: PermissionState) {
    val t = Glass.tokens
    val (label, color) = when (state) {
        PermissionState.GRANTED -> "Accordée" to t.success
        PermissionState.DENIED -> "Non accordée" to t.warning
        PermissionState.NOT_USED -> "Non utilisée" to t.onGlassSecondary
    }
    Box(Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (t.highContrast) t.onGlass else color)
    }
}

internal fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

internal fun Context.openSafely(intent: android.content.Intent) {
    runCatching { startActivity(intent) }.onFailure {
        runCatching { startActivity(PermissionCatalog.appDetailsIntent(this)) }
    }
}
