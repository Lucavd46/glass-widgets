package com.glass.widgets.feature.builder

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ZoomInMap
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.studio.ColorSwatches
import com.glass.widgets.studio.StudioLabel
import com.glass.widgets.studio.StudioQuickColors
import com.glass.widgets.studio.StudioSection
import com.glass.widgets.studio.StudioSwitchRow
import com.glass.widgets.studio.StyleEditorSections
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt

private enum class BuilderView(val label: String) { EDIT("Édition"), LIVE("Aperçu réel") }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BuilderContent(vm: BuilderViewModel, onBack: () -> Unit, showLivePreview: Boolean = true) {
    val state by vm.state.collectAsState()
    val t = Glass.tokens
    var view by rememberSaveable { mutableStateOf(BuilderView.EDIT) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    val bgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.importBackground(uri) }
    val pickBg = { bgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    fun exit() { if (state.dirty) confirmExit = true else onBack() }
    BackHandler(enabled = state.dirty) { confirmExit = true }

    GlassBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", { exit() })
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Widget Builder", style = MaterialTheme.typography.titleLarge, color = t.onGlass)
                    Text(state.name.ifBlank { "Nouvelle composition" }, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary, maxLines = 1)
                }
                if (state.canUndo) GlassIconButton(Icons.AutoMirrored.Filled.Undo, "Annuler la dernière modification", vm::undo)
            }
            if (state.loading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Chargement…", color = t.onGlassSecondary) }
                return@Column
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                (state.error ?: state.message)?.let { msg ->
                    Text(msg, color = if (state.error != null) t.danger else t.success, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                if (state.showTemplates) TemplateGallery(onPick = vm::applyTemplate, onEmpty = vm::dismissTemplates)

                GlassCard(Modifier.fillMaxWidth()) {
                    OutlinedTextField(state.name, vm::setName, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Nom de la composition") }, placeholder = { Text("Ma composition") })
                    Spacer(Modifier.height(10.dp))
                    StudioLabel("Format")
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        WidgetSizeClass.entries.forEach { sz -> GlassChip(sz.label, sz == state.layout.sizeClass, { vm.changeSize(sz) }) }
                    }
                }

                GlassCard(Modifier.fillMaxWidth(), strong = true) {
                    GlassSegmented(BuilderView.entries, view, { it.label }, { view = it }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    if (view == BuilderView.EDIT || !showLivePreview) {
                        BuilderCanvas(state.layout, state.style, state.selectedId, vm::select, vm::moveTo, vm::resizeTo, vm::endGesture)
                        Spacer(Modifier.height(6.dp))
                        Text("Touchez un élément pour le sélectionner, faites-le glisser ou utilisez les flèches ci-dessous.",
                            color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
                    } else {
                        val json = remember(state.layout) { BuilderCodec.encode(state.layout) }
                        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                            LiveWidgetPreview(WidgetType.CUSTOM, state.style, state.layout.sizeClass,
                                settings = mapOf(PREVIEW_LAYOUT_KEY to json), builderLayoutId = state.layoutId)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    GlassButton("Ajouter un élément", { showAdd = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
                }

                if (state.layout.elements.isNotEmpty()) LayerList(state.layout, state.selectedId, vm::select)

                state.selected?.let { e ->
                    ElementControls(e, state.layout, vm)
                    ElementProperties(e, vm)
                }

                Text("Style du widget", style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.padding(top = 6.dp))
                StyleEditorSections(state.style, vm::updateStyle, vm::applyPreset, state.paletteColors, pickBg, vm::removeBackground)
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GlassButton(if (state.saving) "Enregistrement…" else "Enregistrer", { vm.save() }, Modifier.weight(1f).height(64.dp),
                    icon = Icons.Filled.Save, enabled = !state.saving)
                if (state.pinSupported) GlassIconButton(Icons.Filled.AddToHomeScreen, "Enregistrer et ajouter à l'écran d'accueil", vm::saveAndPin, size = 64.dp)
            }
        }
    }

    if (showAdd) {
        ModalBottomSheet(onDismissRequest = { showAdd = false }) {
            Text("Ajouter un composant", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                items(ElementKind.addable) { kind ->
                    Row(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp)
                            .clickable(role = Role.Button, onClickLabel = "Ajouter ${kind.label}") { vm.addElement(kind); showAdd = false }
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(kind.emoji, style = MaterialTheme.typography.headlineMedium)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(kind.label, style = MaterialTheme.typography.titleMedium)
                            Text(kind.description, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Modifications non enregistrées") },
            text = { Text("Enregistrer la composition avant de quitter ?") },
            confirmButton = { TextButton({ confirmExit = false; vm.save { onBack() } }) { Text("Enregistrer") } },
            dismissButton = {
                Row {
                    TextButton({ confirmExit = false }) { Text("Continuer") }
                    TextButton({ confirmExit = false; onBack() }) { Text("Quitter sans enregistrer") }
                }
            },
        )
    }
}

@Composable
private fun TemplateGallery(onPick: (BuilderTemplate) -> Unit, onEmpty: () -> Unit) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth()) {
        Text("Partir d'un modèle", style = MaterialTheme.typography.titleMedium, color = t.onGlass)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BuilderTemplates.all.forEach { tpl ->
                GlassCard(Modifier.width(170.dp).heightIn(min = 140.dp), onClick = { onPick(tpl) }, onClickLabel = "Utiliser le modèle ${tpl.name}",
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                    Text(tpl.emoji, style = MaterialTheme.typography.headlineMedium)
                    Text(tpl.name, style = MaterialTheme.typography.titleSmall, color = t.onGlass)
                    Text(tpl.description, style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
                    Text(tpl.layout.sizeClass.label, style = MaterialTheme.typography.labelMedium, color = t.onGlassSecondary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        GlassButton("Partir de zéro", onEmpty, primary = false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayerList(layout: BuilderLayout, selectedId: String?, onSelect: (String?) -> Unit) {
    StudioSection("Éléments (${layout.elements.size})", initiallyExpanded = false) {
        Text("Du premier plan à l'arrière-plan :", color = Glass.tokens.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            layout.elements.asReversed().forEach { e ->
                GlassChip("${e.kind.emoji} ${if (e.kind == ElementKind.TEXT) e.text.take(14) else e.kind.label}", e.id == selectedId, { onSelect(e.id) })
            }
        }
    }
}

/** Déplacement, taille, calques : alternative complète au glisser-déposer. */
@Composable
private fun ElementControls(e: BuilderElement, layout: BuilderLayout, vm: BuilderViewModel) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth()) {
        Text("${e.kind.emoji} ${e.kind.label}", style = MaterialTheme.typography.titleMedium, color = t.onGlass)
        Text(
            "Colonne ${e.x + 1}/${layout.grid.columns}, ligne ${e.y + 1}/${layout.grid.rows} · ${e.w} × ${e.h} cellules",
            color = t.onGlassSecondary, style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Spacer(Modifier.height(10.dp))
        StudioLabel("Déplacer")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton(Icons.Filled.KeyboardArrowLeft, "Déplacer à gauche", { vm.move(-1, 0) })
            GlassIconButton(Icons.Filled.KeyboardArrowUp, "Déplacer vers le haut", { vm.move(0, -1) })
            GlassIconButton(Icons.Filled.KeyboardArrowDown, "Déplacer vers le bas", { vm.move(0, 1) })
            GlassIconButton(Icons.Filled.KeyboardArrowRight, "Déplacer à droite", { vm.move(1, 0) })
        }
        Spacer(Modifier.height(10.dp))
        StudioLabel("Taille")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton(Icons.Filled.ZoomInMap, "Plus petit", { vm.resize(-1, -1) })
            GlassIconButton(Icons.Filled.ZoomOutMap, "Plus grand", { vm.resize(1, 1) })
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Largeur −", { vm.resize(-1, 0) }, primary = false)
            GlassButton("Largeur +", { vm.resize(1, 0) }, primary = false)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Hauteur −", { vm.resize(0, -1) }, primary = false)
            GlassButton("Hauteur +", { vm.resize(0, 1) }, primary = false)
        }
        Spacer(Modifier.height(10.dp))
        StudioLabel("Calque et actions")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton(Icons.Filled.FlipToFront, "Monter d'un calque", { vm.layer(true) })
            GlassIconButton(Icons.Filled.FlipToBack, "Descendre d'un calque", { vm.layer(false) })
            GlassIconButton(Icons.Filled.ContentCopy, "Dupliquer l'élément", vm::duplicateSelected)
            GlassIconButton(Icons.Filled.Delete, "Supprimer l'élément", vm::deleteSelected)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ElementProperties(e: BuilderElement, vm: BuilderViewModel) {
    val t = Glass.tokens
    val imgPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.importElementImage(uri) }
    var datePickerFor by remember { mutableStateOf<String?>(null) }
    var showApps by remember { mutableStateOf(false) }
    val textual = e.kind in setOf(ElementKind.TEXT, ElementKind.CLOCK, ElementKind.WEATHER, ElementKind.BATTERY, ElementKind.EVENT, ElementKind.COUNTER, ElementKind.ICON)

    StudioSection("Propriétés de l'élément", initiallyExpanded = true) {
        when (e.kind) {
            ElementKind.TEXT -> OutlinedTextField(e.text, { v -> vm.updateSelected("text") { it.copy(text = v.take(200)) } },
                Modifier.fillMaxWidth(), label = { Text("Texte") })
            ElementKind.CLOCK -> {
                StudioLabel("Affichage")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ClockFormat.entries.forEach { f -> GlassChip(f.label, e.clockFormat == f, { vm.updateSelected("clock") { it.copy(clockFormat = f) } }) }
                }
            }
            ElementKind.IMAGE -> {
                Text(if (e.imagePath != null) "Photo choisie" else "Aucune photo", color = t.onGlassSecondary)
                GlassButton(if (e.imagePath != null) "Changer la photo" else "Choisir une photo",
                    { imgPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = Icons.Filled.Image)
                GlassSlider(e.imageCornerDp, { v -> vm.updateSelected("corner") { it.copy(imageCornerDp = v) } }, "Arrondi de l'image",
                    valueRange = 0f..48f, step = 2f, valueText = { "${it.roundToInt()} dp" })
            }
            ElementKind.WEATHER -> StudioSwitchRow("Afficher la description et la ville", e.weatherShowDetails,
                { v -> vm.updateSelected("wdetails") { it.copy(weatherShowDetails = v) } })
            ElementKind.BATTERY -> StudioSwitchRow("Afficher la barre de niveau", e.batteryShowBar,
                { v -> vm.updateSelected("bbar") { it.copy(batteryShowBar = v) } })
            ElementKind.EVENT -> {
                StudioLabel("Source")
                GlassSegmented(EventSourceKind.entries, e.eventSource, { it.label }, { s -> vm.updateSelected("esrc") { it.copy(eventSource = s) } }, Modifier.fillMaxWidth())
            }
            ElementKind.SHORTCUT -> {
                GlassSegmented(ShortcutKind.entries, e.shortcutKind, { it.label }, { k -> vm.updateSelected("skind") { it.copy(shortcutKind = k) } }, Modifier.fillMaxWidth())
                if (e.shortcutKind == ShortcutKind.APP) {
                    Text(e.packageName?.let { "Application : ${e.text.ifBlank { it }}" } ?: "Aucune application choisie", color = t.onGlassSecondary)
                    GlassButton("Choisir une application", { vm.loadApps(); showApps = true }, icon = Icons.Filled.Apps)
                } else {
                    val valid = BuilderDataLoader.normalizeUrl(e.url) != null
                    OutlinedTextField(e.url.orEmpty(), { v -> vm.updateSelected("url") { it.copy(url = v.trim().take(500)) } }, Modifier.fillMaxWidth(),
                        label = { Text("Adresse web") }, singleLine = true, isError = !e.url.isNullOrBlank() && !valid,
                        supportingText = { if (!e.url.isNullOrBlank() && !valid) Text("Adresse invalide (ex. www.exemple.fr)") })
                }
                OutlinedTextField(e.text, { v -> vm.updateSelected("label") { it.copy(text = v.take(40)) } }, Modifier.fillMaxWidth(),
                    label = { Text("Libellé (facultatif)") }, singleLine = true)
                OutlinedTextField(e.emoji, { v -> vm.updateSelected("emoji") { it.copy(emoji = v.take(8)) } }, Modifier.fillMaxWidth(),
                    label = { Text("Émoji si l'icône de l'appli est indisponible") }, singleLine = true)
            }
            ElementKind.PROGRESS -> {
                StudioLabel("Période")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProgressKind.entries.forEach { k -> GlassChip(k.label, e.progressKind == k, { vm.updateSelected("pkind") { it.copy(progressKind = k) } }) }
                }
                GlassSegmented(ProgressStyle.entries, e.progressStyle, { it.label }, { s -> vm.updateSelected("pstyle") { it.copy(progressStyle = s) } }, Modifier.fillMaxWidth())
                if (e.progressKind == ProgressKind.COUNTDOWN) {
                    GlassButton("Début : " + (e.startMillis?.let { TimeFormat.shortDay(it) } ?: "à choisir"), { datePickerFor = "start" }, icon = Icons.Filled.CalendarMonth, primary = false)
                    GlassButton("Fin : " + (e.targetMillis?.let { TimeFormat.shortDay(it) } ?: "à choisir"), { datePickerFor = "target" }, icon = Icons.Filled.CalendarMonth, primary = false)
                }
                OutlinedTextField(e.text, { v -> vm.updateSelected("plabel") { it.copy(text = v.take(40)) } }, Modifier.fillMaxWidth(),
                    label = { Text("Libellé") }, singleLine = true)
            }
            ElementKind.COUNTER -> {
                GlassSegmented(CounterMode.entries, e.counterMode, { it.label }, { m -> vm.updateSelected("cmode") { it.copy(counterMode = m) } }, Modifier.fillMaxWidth())
                if (e.counterMode == CounterMode.COUNTDOWN) {
                    GlassButton("Date : " + (e.targetMillis?.let { TimeFormat.dayDate(it) } ?: "à choisir"), { datePickerFor = "target" }, icon = Icons.Filled.CalendarMonth)
                } else {
                    GlassSlider(e.counterStep.toFloat(), { v -> vm.updateSelected("cstep") { it.copy(counterStep = v.roundToInt().coerceIn(1, 100)) } },
                        "Pas des boutons + / −", valueRange = 1f..100f, step = 1f, valueText = { "${it.roundToInt()}" })
                    Text("La valeur se modifie depuis le widget, avec ses boutons + et −.", color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(e.text, { v -> vm.updateSelected("clabel") { it.copy(text = v.take(40)) } }, Modifier.fillMaxWidth(),
                    label = { Text("Libellé") }, singleLine = true)
            }
            ElementKind.ICON -> {
                OutlinedTextField(e.emoji, { v -> vm.updateSelected("emoji") { it.copy(emoji = v.take(8)) } }, Modifier.fillMaxWidth(),
                    label = { Text("Émoji ou symbole") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("⭐", "❤️", "🔥", "🎵", "☕", "🏀", "🎉", "🌙", "⚡", "✨", "📚", "🎮").forEach { em ->
                        GlassChip(em, e.emoji == em, { vm.updateSelected("emoji") { it.copy(emoji = em) } })
                    }
                }
            }
            ElementKind.UNKNOWN -> Unit
        }
        if (textual) {
            GlassSlider(e.textSizeSp, { v -> vm.updateSelected("size") { it.copy(textSizeSp = v) } }, "Taille du texte de l'élément",
                valueRange = 11f..72f, step = 1f, valueText = { "${it.roundToInt()} sp" })
            StudioSwitchRow("Gras", e.bold, { v -> vm.updateSelected("bold") { it.copy(bold = v) } })
        }
        StudioLabel("Alignement")
        GlassSegmented(ElementAlign.entries, e.align, { when (it) { ElementAlign.START -> "Gauche"; ElementAlign.CENTER -> "Centre"; ElementAlign.END -> "Droite" } },
            { a -> vm.updateSelected("align") { it.copy(align = a) } }, Modifier.fillMaxWidth())
        if (e.kind != ElementKind.IMAGE) {
            StudioLabel("Couleur")
            GlassChip("Automatique (lisible sur le verre)", e.color == null, { vm.updateSelected("color") { it.copy(color = null) } })
            ColorSwatches(StudioQuickColors, e.color, { c -> vm.updateSelected("color") { it.copy(color = c) } })
        }
    }

    datePickerFor?.let { which ->
        val initial = (if (which == "start") e.startMillis else e.targetMillis) ?: System.currentTimeMillis()
        val utcInitial = Instant.ofEpochMilli(initial).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = utcInitial)
        DatePickerDialog(
            onDismissRequest = { datePickerFor = null },
            confirmButton = {
                TextButton({
                    pickerState.selectedDateMillis?.let { utc ->
                        val local = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                        vm.updateSelected("date:$which") { if (which == "start") it.copy(startMillis = local) else it.copy(targetMillis = local) }
                    }
                    datePickerFor = null
                }) { Text("Valider") }
            },
            dismissButton = { TextButton({ datePickerFor = null }) { Text("Annuler") } },
        ) { DatePicker(pickerState) }
    }

    if (showApps) {
        val apps by vm.apps.collectAsState()
        AlertDialog(
            onDismissRequest = { showApps = false },
            title = { Text("Choisir une application") },
            text = {
                val list = apps
                when {
                    list == null -> Text("Chargement des applications…")
                    list.isEmpty() -> Text("Aucune application trouvée.")
                    else -> LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(list) { app ->
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(role = Role.Button) {
                                    vm.updateSelected("app") { it.copy(packageName = app.packageName, text = app.label, shortcutKind = ShortcutKind.APP) }
                                    showApps = false
                                }
                                .padding(vertical = 14.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton({ showApps = false }) { Text("Fermer") } },
        )
    }

    LaunchedEffect(e.id) { datePickerFor = null }
}
