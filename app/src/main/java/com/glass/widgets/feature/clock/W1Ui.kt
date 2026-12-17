package com.glass.widgets.feature.clock

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass

/** Squelette commun des écrans de gestion W1 : fond verre, barre haute avec retour, liste défilante. */
@Composable
fun W1ScreenScaffold(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    val t = Glass.tokens
    GlassBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = t.onGlass, modifier = Modifier.semantics { heading() })
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/** Ligne interrupteur accessible : toute la ligne est la zone tactile (≥ 56 dp). */
@Composable
fun W1ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, supporting: String? = null, enabled: Boolean = true) {
    val t = Glass.tokens
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = t.minTouch)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .semantics { stateDescription = if (checked) "Activé" else "Désactivé" }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = t.onGlass, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) Text(supporting, color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun W1Body(text: String, secondary: Boolean = false) {
    val t = Glass.tokens
    Text(text, color = if (secondary) t.onGlassSecondary else t.onGlass, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun W1Title(text: String) {
    Text(text, color = Glass.tokens.onGlass, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

/**
 * Sélection de l'instance de widget à configurer quand l'écran est ouvert sans appWidgetId (depuis l'Explorer).
 * Retourne l'id choisi (ou null s'il n'y a aucune instance posée).
 */
@Composable
fun rememberInstanceSelection(type: WidgetType, initial: Int?): Pair<List<Int>, androidx.compose.runtime.MutableState<Int?>> {
    val context = LocalContext.current
    val ids = remember(type) { WidgetUpdater.instanceIds(context, type).toList() }
    val selected = remember(type, initial) { mutableStateOf(initial ?: ids.firstOrNull()) }
    return ids to selected
}

@Composable
fun W1InstancePicker(type: WidgetType, ids: List<Int>, selected: Int?, onSelect: (Int) -> Unit, fromWidget: Boolean) {
    val context = LocalContext.current
    if (fromWidget) return
    GlassCard(Modifier.fillMaxWidth()) {
        W1Title("Instance à configurer")
        Spacer(Modifier.padding(4.dp))
        if (ids.isEmpty()) {
            W1Body("Aucun widget ${type.title} n'est posé sur l'écran d'accueil. Les options par widget apparaîtront ici après l'ajout.", secondary = true)
            if (WidgetUpdater.isPinSupported(context)) {
                Spacer(Modifier.padding(6.dp))
                GlassButton("Ajouter le widget", onClick = { WidgetUpdater.requestPin(context, type) })
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ids.forEachIndexed { i, id -> GlassChip("Widget ${i + 1}", selected == id, onClick = { onSelect(id) }) }
            }
        }
    }
}

/** Dialogue d'explication affiché AVANT une demande de permission. */
@Composable
fun W1ExplainDialog(title: String, message: String, confirm: String = "Continuer", onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.heightIn(min = 48.dp)) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Plus tard") } },
    )
}

/** Sélecteur d'application lançable (avec recherche). */
@Composable
fun W1AppPickerDialog(title: String, onPick: (AppEntry) -> Unit, onDismiss: () -> Unit, prioritize: Set<String> = emptySet()) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = InstalledApps.launchable(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, label = { Text("Rechercher") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.padding(4.dp))
                val list = apps
                if (list == null) Text("Chargement des applications…")
                else {
                    val filtered = list.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
                        .sortedByDescending { it.packageName in prioritize }
                    if (filtered.isEmpty()) Text("Aucune application trouvée.")
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            Text(
                                app.label,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .clickable(role = Role.Button, onClickLabel = "Choisir ${app.label}") { onPick(app) }
                                    .padding(vertical = 14.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fermer") } },
    )
}

object W1Intents {
    fun appDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun safeStart(context: Context, vararg intents: Intent): Boolean {
        for (i in intents) {
            val ok = runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return true
        }
        return false
    }
}
