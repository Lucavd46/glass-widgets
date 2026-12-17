package com.glass.widgets.feature.quickcontrol

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.ContactSource
import com.glass.widgets.core.contracts.FavoriteContact
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.feature.clock.W1AppPickerDialog
import com.glass.widgets.feature.clock.W1Body
import com.glass.widgets.feature.clock.W1ExplainDialog
import com.glass.widgets.feature.clock.W1InstancePicker
import com.glass.widgets.feature.clock.W1Intents
import com.glass.widgets.feature.clock.W1ScreenScaffold
import com.glass.widgets.feature.clock.W1Title
import com.glass.widgets.feature.clock.W1ToggleRow
import com.glass.widgets.feature.clock.rememberInstanceSelection
import kotlinx.coroutines.launch

object QuickControlFeature {
    val screen: FeatureScreen = FeatureScreen { appWidgetId, onBack -> QuickControlScreen(appWidgetId, onBack) }

    /** Contacts favoris choisis dans Quick Control (contrat partagé `ContactSource`). */
    fun contacts(context: Context): ContactSource = FavoriteContactsStore(context)
}

/** Lit nom + numéro du contact choisi (accès ponctuel accordé par ACTION_PICK, sans READ_CONTACTS). */
internal fun readPickedContact(context: Context, data: Intent?): FavoriteContact? {
    val uri = data?.data ?: return null
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null,
        )?.use { c ->
            if (!c.moveToFirst()) null
            else {
                val name = c.getString(0) ?: ""
                val phone = QuickControlLogic.sanitizePhone(c.getString(1)) ?: return@use null
                FavoriteContact(name.ifBlank { phone }, phone)
            }
        }
    }.getOrNull()
}

@Composable
fun QuickControlScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val t = Glass.tokens
    val scope = rememberCoroutineScope()
    val configs = AppContainer.get(context).widgetConfigs
    val store = remember { FavoriteContactsStore(context) }
    var favorites by remember { mutableStateOf(store.all()) }
    var torch by remember { mutableStateOf<TorchStatus?>(null) }
    var canWrite by remember { mutableStateOf(SystemControls.canWriteSettings(context)) }
    var callGranted by remember { mutableStateOf(SystemControls.hasCallPermission(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canWrite = SystemControls.canWriteSettings(context)
        callGranted = SystemControls.hasCallPermission(context)
        scope.launch { torch = TorchController.current(context) }
    }

    val (ids, selected) = rememberInstanceSelection(WidgetType.QUICK_CONTROL, appWidgetId)
    var options by remember { mutableStateOf(QuickOptions()) }
    LaunchedEffect(selected.value) {
        options = selected.value?.let { QuickOptions.from(configs.getOrCreate(it, WidgetType.QUICK_CONTROL).settings) } ?: QuickOptions()
    }
    fun save(o: QuickOptions) {
        options = o
        val id = selected.value ?: return
        scope.launch {
            configs.updateSettings(id, WidgetType.QUICK_CONTROL, o.toSettings())
            WidgetUpdater.updateInstance(context.applicationContext, id)
        }
    }

    var addKind by remember { mutableStateOf(false) }
    var pickApp by remember { mutableStateOf(false) }
    var pickFavorite by remember { mutableStateOf(false) }
    var explainCall by remember { mutableStateOf(false) }
    /** Si vrai, le contact choisi est aussi ajouté comme raccourci de l'instance. */
    var addPickedAsShortcut by remember { mutableStateOf(false) }

    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val c = readPickedContact(context, res.data)
        if (c == null) { message = "Ce contact n'a pas de numéro utilisable."; return@rememberLauncherForActivityResult }
        store.add(c.name, c.phone)
        favorites = store.all()
        if (addPickedAsShortcut) save(options.copy(shortcuts = QuickControlLogic.add(options.shortcuts, Shortcut.contact(c))))
        addPickedAsShortcut = false
        message = "${c.name} ajouté aux favoris."
    }
    fun launchContactPicker(asShortcut: Boolean) {
        addPickedAsShortcut = asShortcut
        runCatching { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }
            .onFailure { message = "Aucune application Contacts disponible." }
    }
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        callGranted = granted
        if (granted) save(options.copy(directCall = true))
        else message = "Autorisation refusée : les favoris ouvriront le clavier téléphonique (aucun appel automatique)."
    }

    if (addKind) AddShortcutDialog(
        kinds = QuickControlLogic.addableKinds(options.shortcuts),
        onPick = { k ->
            addKind = false
            when (k) {
                ShortcutKind.APP -> pickApp = true
                ShortcutKind.CONTACT -> if (favorites.isEmpty()) launchContactPicker(asShortcut = true) else pickFavorite = true
                else -> save(options.copy(shortcuts = QuickControlLogic.add(options.shortcuts, Shortcut(k))))
            }
        },
        onDismiss = { addKind = false },
    )
    if (pickApp) W1AppPickerDialog("Application à ouvrir", onPick = {
        pickApp = false
        save(options.copy(shortcuts = QuickControlLogic.add(options.shortcuts, Shortcut.app(it.packageName, it.label))))
    }, onDismiss = { pickApp = false })
    if (pickFavorite) FavoritePickerDialog(favorites,
        onPick = { c -> pickFavorite = false; save(options.copy(shortcuts = QuickControlLogic.add(options.shortcuts, Shortcut.contact(c)))) },
        onNew = { pickFavorite = false; launchContactPicker(asShortcut = true) },
        onDismiss = { pickFavorite = false })
    if (explainCall) W1ExplainDialog(
        "Appel direct",
        "Avec l'autorisation « Téléphone », toucher un favori lance l'appel immédiatement. Sans elle, le numéro est simplement " +
            "affiché dans le clavier et vous confirmez l'appel vous-même.",
        confirm = "Autoriser",
        onConfirm = { explainCall = false; callPermission.launch(Manifest.permission.CALL_PHONE) },
        onDismiss = { explainCall = false },
    )

    W1ScreenScaffold("Quick Control", onBack) {
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Commandes")
                Spacer(Modifier.padding(4.dp))
                W1Body("Lampe torche : " + (torch?.let { QuickControlLogic.torchLabel(it).lowercase() } ?: "…"), secondary = true)
                if (torch == TorchStatus.NO_FLASH) W1Body("Cet appareil n'a pas de flash utilisable comme lampe.", secondary = true)
                if (torch == TorchStatus.ON || torch == TorchStatus.OFF) {
                    Spacer(Modifier.padding(4.dp))
                    GlassButton(if (torch == TorchStatus.ON) "Éteindre la lampe" else "Allumer la lampe",
                        onClick = { scope.launch { torch = TorchController.toggle(context) ?: TorchController.current(context) } })
                }
                Spacer(Modifier.padding(6.dp))
                W1Body("Luminosité : " + if (canWrite) "modifiable par paliers (${QuickControlLogic.BRIGHTNESS_STEPS.joinToString(" / ") { "$it %" }})"
                    else "autorisation « Modifier les paramètres système » nécessaire", secondary = true)
                if (!canWrite) {
                    Spacer(Modifier.padding(4.dp))
                    GlassButton("Autoriser la luminosité", onClick = { W1Intents.safeStart(context, QuickIntents.manageWriteSettings(context)) }, primary = false)
                }
                Spacer(Modifier.padding(4.dp))
                W1Body("Wi-Fi et Bluetooth : Android ne permet plus aux applis de les activer directement ; " +
                    "la tuile ouvre le panneau système correspondant.", secondary = true)
            }
        }
        item { W1InstancePicker(WidgetType.QUICK_CONTROL, ids, selected.value, { selected.value = it }, fromWidget = appWidgetId != null) }
        if (selected.value != null) {
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    W1Title("Raccourcis de ce widget (${options.shortcuts.size}/${QuickControlLogic.MAX_SHORTCUTS})")
                    W1Body("Les premiers s'affichent selon la taille : 2 (2×1), 4 (4×1 et 2×2), 8 (4×2).", secondary = true)
                    Spacer(Modifier.padding(4.dp))
                    if (options.shortcuts.isEmpty()) W1Body("Aucun raccourci : le widget invite à en ajouter.", secondary = true)
                    options.shortcuts.forEachIndexed { i, s ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.kind.emoji, style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                W1Body(s.title)
                                if (s.kind == ShortcutKind.CONTACT) W1Body(s.value ?: "", secondary = true)
                            }
                            GlassIconButton(Icons.Filled.KeyboardArrowUp, "Monter ${s.title}", { save(options.copy(shortcuts = QuickControlLogic.moveUp(options.shortcuts, i))) })
                            Spacer(Modifier.width(4.dp))
                            GlassIconButton(Icons.Filled.KeyboardArrowDown, "Descendre ${s.title}", { save(options.copy(shortcuts = QuickControlLogic.moveDown(options.shortcuts, i))) })
                            Spacer(Modifier.width(4.dp))
                            GlassIconButton(Icons.Filled.Delete, "Retirer ${s.title}", { save(options.copy(shortcuts = QuickControlLogic.remove(options.shortcuts, i))) })
                        }
                    }
                    Spacer(Modifier.padding(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassButton("Ajouter", onClick = { addKind = true }, icon = Icons.Filled.Add,
                            enabled = options.shortcuts.size < QuickControlLogic.MAX_SHORTCUTS)
                        GlassButton("Par défaut", onClick = { save(options.copy(shortcuts = QuickControlLogic.DEFAULT_SHORTCUTS)) }, primary = false)
                    }
                }
            }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    W1Title("Appels")
                    W1ToggleRow(
                        "Appel direct", options.directCall && callGranted,
                        { on ->
                            if (!on) save(options.copy(directCall = false))
                            else if (callGranted) save(options.copy(directCall = true))
                            else explainCall = true
                        },
                        supporting = if (callGranted) "Toucher un favori lance l'appel" else "Désactivé : le numéro s'ouvre dans le clavier téléphonique",
                    )
                }
            }
        }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W1Title("Contacts favoris")
                W1Body("Choisis dans vos contacts, un par un : l'appli ne lit pas votre carnet d'adresses.", secondary = true)
                Spacer(Modifier.padding(4.dp))
                if (favorites.isEmpty()) W1Body("Aucun favori.", secondary = true)
                favorites.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { W1Body(c.name); W1Body(c.phone, secondary = true) }
                        GlassIconButton(Icons.Filled.Delete, "Retirer ${c.name} des favoris", { store.remove(c.phone); favorites = store.all() })
                    }
                }
                Spacer(Modifier.padding(4.dp))
                GlassButton("Ajouter un contact", onClick = { launchContactPicker(asShortcut = false) }, icon = Icons.Filled.Add, primary = false)
                message?.let { Spacer(Modifier.padding(4.dp)); Text(it, color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

@Composable
private fun AddShortcutDialog(kinds: List<ShortcutKind>, onPick: (ShortcutKind) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter un raccourci") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(kinds) { k ->
                    Text("${k.emoji}  ${k.label}", modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClickLabel = "Ajouter ${k.label}") { onPick(k) }.padding(vertical = 16.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fermer") } },
    )
}

@Composable
private fun FavoritePickerDialog(favorites: List<FavoriteContact>, onPick: (FavoriteContact) -> Unit, onNew: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Contact à appeler") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(favorites, key = { it.phone }) { c ->
                    Text("${c.name} · ${c.phone}", modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClickLabel = "Choisir ${c.name}") { onPick(c) }.padding(vertical = 16.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onNew, modifier = Modifier.heightIn(min = 48.dp)) { Text("Autre contact…") } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Fermer") } },
    )
}
