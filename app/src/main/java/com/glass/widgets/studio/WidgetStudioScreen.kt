package com.glass.widgets.studio

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.theme.Glass

/** Cible du Widget Studio. */
sealed interface StudioTarget {
    /** Instance posée sur l'écran d'accueil. */
    data class Instance(val appWidgetId: Int) : StudioTarget
    /** Configuration enregistrée (« Mes widgets »). */
    data class Saved(val savedConfigId: Long) : StudioTarget
    /** Nouvelle configuration pour un type. */
    data class New(val type: WidgetType) : StudioTarget
}

/**
 * Widget Studio : éditeur visuel avec aperçu en direct (vrai rendu du widget).
 * Enregistrer applique les changements puis ferme ([onBack]).
 */
@Composable
fun WidgetStudioScreen(target: StudioTarget, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val vm: StudioViewModel = viewModel(
        key = "studio:$target",
        factory = viewModelFactory { initializer { StudioViewModel.factory(context, target) } },
    )
    StudioContent(vm, onBack)
}

/** Contenu du Studio (séparé pour les tests : ViewModel injecté, aperçu en direct désactivable). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioContent(vm: StudioViewModel, onBack: () -> Unit, showLivePreview: Boolean = true) {
    val state by vm.state.collectAsState()
    val t = Glass.tokens
    var confirmExit by rememberSaveable { mutableStateOf(false) }
    var showFeature by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.importBackground(uri) }
    val pickImage = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val type = state.type
    val featureScreen = type?.let { FeatureRegistry.screens[it] }

    fun requestExit() { if (state.dirty) confirmExit = true else onBack() }
    fun doSave() = vm.save { outcome -> if (outcome is SaveOutcome.Saved) onBack() }

    if (showFeature && featureScreen != null) {
        BackHandler { showFeature = false }
        featureScreen.Screen(state.appWidgetId) { showFeature = false }
        return
    }
    BackHandler(enabled = state.dirty) { confirmExit = true }

    GlassBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Barre haute
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", { requestExit() })
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text("Widget Studio", style = MaterialTheme.typography.titleLarge, color = t.onGlass)
                    if (type != null) Text(type.title, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary)
                }
                if (state.canUndo) {
                    GlassIconButton(Icons.AutoMirrored.Filled.Undo, "Annuler la dernière modification", vm::undo)
                    Spacer(Modifier.width(8.dp))
                }
                if (type != null) GlassIconButton(Icons.Filled.RestartAlt, "Réinitialiser le style", vm::resetToDefault)
            }

            when {
                state.loading -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("Chargement…", color = t.onGlassSecondary)
                }
                type == null -> Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp)) {
                    GlassCard(Modifier.fillMaxWidth()) {
                        Text(state.error ?: "Widget introuvable", style = MaterialTheme.typography.titleMedium, color = t.onGlass)
                        Spacer(Modifier.height(12.dp))
                        GlassButton("Fermer", onBack)
                    }
                }
                else -> {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Aperçu en direct
                        GlassCard(Modifier.fillMaxWidth(), strong = true) {
                            Box(
                                Modifier.fillMaxWidth().heightIn(min = 180.dp).clip(RoundedCornerShape(t.radiusMedium))
                                    .background(backdropBrush(state.backdrop)).padding(16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (showLivePreview) {
                                    LiveWidgetPreview(type, state.style, state.previewSize, settings = state.settings, builderLayoutId = state.builderLayoutId)
                                } else {
                                    Text("Aperçu ${state.previewSize.label}", color = Color.White)
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            if (type.sizes.size > 1) {
                                Text("Format de l'aperçu", style = MaterialTheme.typography.labelLarge, color = t.onGlass)
                                Spacer(Modifier.height(6.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    type.sizes.sortedBy { it.ordinal }.forEach { sz ->
                                        GlassChip(sz.label, sz == state.previewSize, { vm.setPreviewSize(sz) })
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                            }
                            Text("Fond de l'aperçu", style = MaterialTheme.typography.labelLarge, color = t.onGlass)
                            Spacer(Modifier.height(6.dp))
                            GlassSegmented(PreviewBackdrop.entries, state.backdrop, { it.label }, vm::setBackdrop, Modifier.fillMaxWidth())
                        }

                        if (state.hasName) {
                            GlassCard(Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = state.name, onValueChange = vm::setName, singleLine = true,
                                    label = { Text("Nom de la configuration") },
                                    placeholder = { Text(StudioViewModel.defaultName(type)) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (state.pinSupported && state.savedConfigId == null) {
                                    Spacer(Modifier.height(6.dp))
                                    StudioSwitchRow("Ajouter à l'écran d'accueil après l'enregistrement", state.pinAfterSave, vm::setPinAfterSave)
                                }
                            }
                        }

                        if (featureScreen != null) {
                            GlassButton("Réglages de la fonctionnalité", { showFeature = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Tune, primary = false)
                        }

                        StyleEditorSections(
                            style = state.style,
                            onUpdate = vm::update,
                            onApplyPreset = vm::applyPreset,
                            paletteColors = state.paletteColors,
                            onPickBackground = pickImage,
                            onRemoveBackground = vm::removeBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    // Bouton Enregistrer fixe et grand
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        state.error?.let {
                            Text(it, color = t.danger, style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.padding(bottom = 6.dp))
                        }
                        GlassButton(
                            if (state.saving) "Enregistrement…" else "Enregistrer", { doSave() },
                            Modifier.fillMaxWidth().height(64.dp), icon = Icons.Filled.Save, enabled = !state.saving,
                        )
                    }
                }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Modifications non enregistrées") },
            text = { Text("Voulez-vous enregistrer vos modifications avant de quitter ?") },
            confirmButton = { TextButton({ confirmExit = false; doSave() }) { Text("Enregistrer") } },
            dismissButton = {
                Row {
                    TextButton({ confirmExit = false }) { Text("Continuer") }
                    TextButton({ confirmExit = false; vm.discard(); onBack() }) { Text("Quitter sans enregistrer") }
                }
            },
        )
    }
}

private fun backdropBrush(b: PreviewBackdrop): Brush = when (b) {
    PreviewBackdrop.LIGHT -> Brush.linearGradient(listOf(Color(0xFFF4F5F9), Color(0xFFDDE1EA)))
    PreviewBackdrop.DARK -> Brush.linearGradient(listOf(Color(0xFF0B0B12), Color(0xFF1B1C26)))
    PreviewBackdrop.COLORFUL -> Brush.linearGradient(listOf(Color(0xFFFF7A45), Color(0xFF8B5CFF), Color(0xFF2E7BFF)))
}
