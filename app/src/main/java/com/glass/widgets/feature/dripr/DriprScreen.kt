package com.glass.widgets.feature.dripr

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocalLaundryService
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.HueColorPicker
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

private enum class DriprTab(val label: String) { TENUES("Tenues"), DRESSING("Dressing"), FAVORIS("Favoris"), ECHANGE("Échange") }

@Composable
fun DriprScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current
    val vm: DriprViewModel = viewModel(factory = viewModelFactory {
        initializer { DriprViewModel(DriprRepository.get(context)) { DriprWidgets.refreshAll(context.applicationContext) } }
    })
    var tab by rememberSaveable { mutableStateOf(DriprTab.TENUES) }
    var editing by remember { mutableStateOf<Garment?>(null) }
    val message by vm.message.collectAsState()

    if (editing != null) {
        GarmentEditor(editing!!, vm, onClose = { editing = null })
        return
    }

    W3Ui.Screen("DRIPR Daily", onBack) {
        GlassSegmented(DriprTab.entries, tab, { it.label }, { tab = it }, Modifier.fillMaxWidth())
        message?.let { m ->
            Spacer(Modifier.height(10.dp))
            GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding, onClick = vm::consumeMessage, onClickLabel = "Masquer le message") {
                W3Ui.Body(m)
            }
        }
        Spacer(Modifier.height(8.dp))
        when (tab) {
            DriprTab.TENUES -> OutfitsTab(vm, onAdd = { editing = newGarment() })
            DriprTab.DRESSING -> WardrobeTab(vm, onEdit = { editing = it }, onAdd = { editing = newGarment() })
            DriprTab.FAVORIS -> FavoritesTab(vm)
            DriprTab.ECHANGE -> ExchangeTab(vm)
        }
    }
}

internal fun newGarment(category: GarmentCategory = GarmentCategory.TSHIRT) = Garment(0, "", category, 0xFF111111.toInt())

// ------------------------------------------------------------------------------------------ Tenues

@Composable
private fun OutfitsTab(vm: DriprViewModel, onAdd: () -> Unit) {
    val daily by vm.daily.collectAsState()
    val shown by vm.shown.collectAsState()
    val busy by vm.busy.collectAsState()
    var weatherEditor by remember { mutableStateOf(false) }

    SectionHeader("Occasion")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Occasion.entries.forEach { o -> GlassChip("${o.emoji} ${o.label}", daily?.occasion == o, { vm.setOccasion(o) }) }
    }

    SectionHeader("Météo") { }
    val d = daily
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        if (d != null) {
            W3Ui.Title(d.weather.label)
            W3Ui.Caption(d.weather.description.ifBlank { if (d.weather.manual) "Saisie manuelle" else "" })
            if (!d.weather.known) W3Ui.Caption("Configurez la météo dans les réglages de l'app ou indiquez-la manuellement.")
        }
        Spacer(Modifier.height(8.dp))
        GlassButton(if (weatherEditor) "Fermer" else "Indiquer la météo manuellement", { weatherEditor = !weatherEditor }, primary = false)
        if (weatherEditor) ManualWeatherEditor(vm) { weatherEditor = false }
    }

    SectionHeader("Tenues du jour") {
        GlassIconButton(Icons.Filled.Autorenew, "Régénérer les tenues", vm::regenerate)
    }
    if (busy && d == null) { CircularProgressIndicator(); return }
    when (val r = d?.result) {
        null -> {}
        is GenerationResult.Incomplete -> EmptyState("Dressing incomplet", r.message, actionLabel = "Ajouter une pièce", onAction = onAdd)
        is GenerationResult.Success -> {
            r.warnings.forEach { W3Ui.Caption("⚠️ $it", Modifier.padding(bottom = 6.dp)) }
            shown.forEachIndexed { i, o -> OutfitCard(i, o, vm); Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun ManualWeatherEditor(vm: DriprViewModel, onDone: () -> Unit) {
    val current = vm.settings.manualWeather
    var temp by remember { mutableStateOf((current?.temperatureC ?: 15.0).toFloat()) }
    var rain by remember { mutableStateOf(current?.rainy ?: false) }
    var force by remember { mutableStateOf(vm.settings.forceManualWeather) }
    Spacer(Modifier.height(10.dp))
    GlassSlider(temp, { temp = it.roundToInt().toFloat() }, "Température", valueRange = -15f..40f, step = 1f, valueText = { "${it.roundToInt()} °C" })
    W3Ui.SwitchRow("Pluie", rain, { rain = it })
    W3Ui.SwitchRow("Toujours utiliser la météo manuelle", force, { force = it }, sub = "Sinon : utilisée seulement si la météo automatique est indisponible")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton("Enregistrer", { vm.setManualWeather(temp.toDouble(), rain, force); onDone() })
        if (current != null) GlassButton("Effacer", { vm.clearManualWeather(); onDone() }, primary = false)
    }
}

@Composable
private fun OutfitCard(index: Int, o: ScoredOutfit, vm: DriprViewModel) {
    var details by remember { mutableStateOf(index == 0) }
    var replacing by remember { mutableStateOf(false) }
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (index == 0) "Meilleure tenue" else "Tenue ${index + 1}", color = t.onGlassSecondary, style = MaterialTheme.typography.labelMedium)
                Text("${o.score.display} / 10", color = t.onGlass, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { contentDescription = "Note ${o.score.display} sur 10" })
            }
            GlassIconButton(Icons.Filled.FavoriteBorder, "Ajouter aux favoris", { vm.favorite(o) })
        }
        Spacer(Modifier.height(8.dp))
        o.outfit.pieces.forEach { g ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                W3Ui.Thumb(g.photoPath, g.primaryColor, g.category.emoji, "${g.category.label} ${g.name}", 48.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    W3Ui.Body(g.name, maxLines = 1)
                    W3Ui.Caption("${g.category.label} · ${ColorHarmony.name(g.primaryColor)}" + (g.lastWornAt?.let { " · porté ${TimeFormat.relative(it)}" } ?: ""))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        GlassButton(if (details) "Masquer le détail de la note" else "Pourquoi cette note ?", { details = !details }, primary = false)
        if (details) {
            Spacer(Modifier.height(8.dp))
            ScoreBar("Couleurs", o.score.colors, ScoreBreakdown.MAX_COLORS)
            ScoreBar("Styles", o.score.style, ScoreBreakdown.MAX_STYLE)
            ScoreBar("Météo", o.score.weather, ScoreBreakdown.MAX_WEATHER)
            ScoreBar("Occasion", o.score.occasion, ScoreBreakdown.MAX_OCCASION)
            ScoreBar("Fraîcheur", o.score.freshness, ScoreBreakdown.MAX_FRESHNESS)
            o.score.reasons.forEach { W3Ui.Caption("• $it") }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton("Je la porte", { vm.wear(o.outfit, toLaundry = false) }, Modifier.weight(1f))
            GlassButton("Remplacer…", { replacing = !replacing }, Modifier.weight(1f), icon = Icons.Filled.SwapHoriz, primary = false)
        }
        Spacer(Modifier.height(8.dp))
        GlassButton("Portée → t-shirt au panier", { vm.wear(o.outfit, toLaundry = true) }, Modifier.fillMaxWidth(), icon = Icons.Filled.LocalLaundryService, primary = false)
        if (replacing) {
            Spacer(Modifier.height(8.dp))
            W3Ui.Caption("Choisir l'emplacement à remplacer par la meilleure alternative :")
            Spacer(Modifier.height(6.dp))
            W3Ui.Flow {
                OutfitSlot.entries.forEach { slot ->
                    GlassChip(slot.label, false, { vm.replace(index, slot) })
                }
                if (o.outfit.sweater != null) GlassChip("Sans pull", false, { vm.removeLayer(index, OutfitSlot.SWEATER) })
                if (o.outfit.jacket != null) GlassChip("Sans veste", false, { vm.removeLayer(index, OutfitSlot.JACKET) })
            }
        }
    }
}

@Composable
private fun ScoreBar(label: String, value: Double, max: Double) {
    val t = Glass.tokens
    val f = (value / max).coerceIn(0.0, 1.0).toFloat()
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics { contentDescription = "$label : ${"%.1f".format(value)} sur ${"%.1f".format(max)}" },
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(80.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)).background(t.glassFillStrong)) {
            Box(Modifier.fillMaxWidth(f).height(8.dp).clip(RoundedCornerShape(50)).background(t.accent))
        }
        Text(" ${"%.1f".format(value)}/${"%.1f".format(max)}", color = t.onGlass, style = MaterialTheme.typography.bodySmall)
    }
}

// ------------------------------------------------------------------------------------------ Dressing

@Composable
private fun WardrobeTab(vm: DriprViewModel, onEdit: (Garment) -> Unit, onAdd: () -> Unit) {
    val items by vm.wardrobe.collectAsState()
    var filter by rememberSaveable { mutableStateOf<GarmentCategory?>(null) }
    val dirty = items.count { it.status == GarmentStatus.SALE }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton("Ajouter", onAdd, Modifier.weight(1f), icon = Icons.Filled.Add)
        GlassButton("Lessive ($dirty)", vm::washAll, Modifier.weight(1f), icon = Icons.Filled.LocalLaundryService, primary = false, enabled = dirty > 0)
    }
    W3Ui.Caption("« Lessive » : tout le panier (pièces sales) redevient propre.", Modifier.padding(top = 4.dp))
    Spacer(Modifier.height(8.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassChip("Tout (${items.size})", filter == null, { filter = null })
        GarmentCategory.entries.forEach { c -> GlassChip("${c.emoji} ${c.label} (${items.count { it.category == c }})", filter == c, { filter = c }) }
    }
    Spacer(Modifier.height(8.dp))
    if (items.isEmpty()) {
        EmptyState("Dressing vide", "Ajoutez vos pièces (photo, couleurs, styles) pour générer des tenues.", actionLabel = "Ajouter une pièce", onAction = onAdd)
        return
    }
    items.filter { filter == null || it.category == filter }.forEach { g ->
        GarmentRow(g, vm, onEdit)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun GarmentRow(g: Garment, vm: DriprViewModel, onEdit: (Garment) -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            W3Ui.Thumb(g.photoPath, g.primaryColor, g.category.emoji, "${g.category.label} ${g.name}", 56.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                W3Ui.Title(g.name)
                W3Ui.Caption("${g.category.label} · ${ColorHarmony.name(g.primaryColor)} · ${g.wearCount} port${if (g.wearCount > 1) "s" else ""}" +
                    (g.lastWornAt?.let { " · ${TimeFormat.relative(it)}" } ?: ""))
                if (g.styles.isNotEmpty()) W3Ui.Caption(g.styles.joinToString(" · ") { it.label })
            }
            GlassIconButton(if (g.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                if (g.favorite) "Retirer des favoris" else "Ajouter aux favoris", { vm.toggleFavoriteGarment(g) }, selected = g.favorite)
            Spacer(Modifier.width(6.dp))
            GlassIconButton(Icons.Filled.Edit, "Modifier ${g.name}", { onEdit(g) })
        }
        Spacer(Modifier.height(8.dp))
        GlassSegmented(GarmentStatus.entries, g.status, { it.label }, { vm.setStatus(listOf(g.id), it) }, Modifier.fillMaxWidth())
    }
}

// ------------------------------------------------------------------------------------------ Éditeur

private val quickColors = listOf(
    0xFF111111, 0xFFF5F5F5, 0xFF8A8A8A, 0xFF3A3A3A, 0xFFD8C3A5, 0xFF1B2440, 0xFF6B6B3A, 0xFF6B4226, 0xFF4A6A93, 0xFFD32F2F,
).map { it.toInt() }

@Composable
internal fun GarmentEditor(initial: Garment, vm: DriprViewModel, onClose: () -> Unit) {
    var g by remember { mutableStateOf(initial) }
    var extracted by remember { mutableStateOf<List<Int>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            vm.importPhoto(uri)?.let { p ->
                g = g.copy(photoPath = p.path, primaryColor = p.primary ?: g.primaryColor, secondaryColors = p.secondary)
                extracted = listOfNotNull(p.primary) + p.secondary
            }
            importing = false
        }
    }
    W3Ui.Screen(if (initial.id == 0L) "Nouvelle pièce" else "Modifier la pièce", onClose) {
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                W3Ui.Thumb(g.photoPath, g.primaryColor, g.category.emoji, "Photo de la pièce", 88.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    GlassButton(if (g.photoPath == null) "Choisir une photo" else "Changer la photo",
                        { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, icon = Icons.Filled.PhotoCamera)
                    if (importing) W3Ui.Caption("Import et analyse des couleurs…")
                    else W3Ui.Caption("Les couleurs sont extraites automatiquement de la photo.")
                }
            }
            Spacer(Modifier.height(10.dp))
            W3Ui.Field(g.name, { g = g.copy(name = it.take(80)) }, "Nom (ex. Hoodie noir oversize)")
            Spacer(Modifier.height(8.dp))
            W3Ui.Field(g.brand.orEmpty(), { g = g.copy(brand = it.take(40)) }, "Marque (facultatif)")
        }
        SectionHeader("Catégorie")
        W3Ui.Flow { GarmentCategory.entries.forEach { c -> GlassChip("${c.emoji} ${c.label}", g.category == c, { g = g.copy(category = c) }) } }

        SectionHeader("Couleur principale : ${ColorHarmony.name(g.primaryColor)}")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            if (extracted.isNotEmpty()) {
                W3Ui.Caption("Extraites de la photo (toucher pour choisir la principale) :")
                W3Ui.Flow { extracted.forEach { c -> W3Ui.Swatch(c, ColorHarmony.name(c), g.primaryColor == c, { g = g.copy(primaryColor = c, secondaryColors = (extracted - c).take(3)) }) } }
                Spacer(Modifier.height(8.dp))
            }
            W3Ui.Caption("Couleurs courantes :")
            W3Ui.Flow { quickColors.forEach { c -> W3Ui.Swatch(c, ColorHarmony.name(c), g.primaryColor == c, { g = g.copy(primaryColor = c) }) } }
            Spacer(Modifier.height(8.dp))
            HueColorPicker(g.primaryColor.toLong() and 0xFFFFFFFFL, { g = g.copy(primaryColor = it.toInt()) })
            Spacer(Modifier.height(8.dp))
            W3Ui.Caption("Secondaires : " + (g.secondaryColors.joinToString { ColorHarmony.name(it) }.ifBlank { "aucune" }))
            W3Ui.Flow {
                g.secondaryColors.forEach { c -> GlassChip("✕ ${ColorHarmony.name(c)}", false, { g = g.copy(secondaryColors = g.secondaryColors - c) }) }
                if (g.secondaryColors.size < 3) GlassChip("+ ajouter la couleur actuelle", false, {
                    g = g.copy(secondaryColors = (g.secondaryColors + Color(g.primaryColor).toArgb()).distinct().take(3))
                })
            }
        }

        SectionHeader("Styles")
        W3Ui.Flow { StyleTag.entries.forEach { s -> GlassChip(s.label, s in g.styles, { g = g.copy(styles = g.styles.toggle(s)) }) } }

        SectionHeader("Occasions adaptées (aucune = polyvalent)")
        W3Ui.Flow { Occasion.entries.forEach { o -> GlassChip("${o.emoji} ${o.label}", o in g.occasions, { g = g.copy(occasions = g.occasions.toggle(o)) }) } }

        SectionHeader("Météo & matière")
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            GlassSlider(g.warmth.toFloat(), { g = g.copy(warmth = it.roundToInt().coerceIn(1, 5)) }, "Chaleur", valueRange = 1f..5f, step = 1f,
                valueText = { "${it.roundToInt()} / 5" })
            W3Ui.SwitchRow("Imperméable", g.waterproof, { g = g.copy(waterproof = it) })
            Sensitivity.entries.forEach { s ->
                W3Ui.SwitchRow(s.label, s in g.sensitivities, { g = g.copy(sensitivities = g.sensitivities.toggle(s)) }, sub = "Évitée sous la pluie")
            }
        }

        SectionHeader("État")
        GlassSegmented(GarmentStatus.entries, g.status, { it.label }, { g = g.copy(status = it) }, Modifier.fillMaxWidth())
        if (g.id != 0L) W3Ui.Caption("Porté ${g.wearCount} fois" + (g.lastWornAt?.let { " · dernier port ${TimeFormat.relative(it)}" } ?: ""), Modifier.padding(top = 6.dp))

        Spacer(Modifier.height(16.dp))
        GlassButton("Enregistrer", { vm.save(g); if (g.name.isNotBlank()) onClose() }, Modifier.fillMaxWidth(), enabled = g.name.isNotBlank())
        if (initial.id != 0L) {
            Spacer(Modifier.height(8.dp))
            if (!confirmDelete) GlassButton("Supprimer", { confirmDelete = true }, Modifier.fillMaxWidth(), icon = Icons.Filled.Delete, primary = false)
            else GlassButton("Confirmer la suppression définitive", { vm.delete(initial); onClose() }, Modifier.fillMaxWidth(), color = Glass.tokens.danger)
        }
    }
}

private fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v

// ------------------------------------------------------------------------------------------ Favoris

@Composable
private fun FavoritesTab(vm: DriprViewModel) {
    val favs by vm.favorites.collectAsState()
    if (favs.isEmpty()) {
        EmptyState("Aucun favori", "Touchez le cœur d'une tenue générée pour l'enregistrer ici.")
        return
    }
    favs.forEach { f ->
        GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
            W3Ui.Title(f.entity.name)
            val occ = runCatching { Occasion.valueOf(f.entity.occasion) }.getOrNull()
            W3Ui.Caption((occ?.let { "${it.emoji} ${it.label} · " } ?: "") + (f.score?.let { "note actuelle ${it.display}/10" } ?: "une pièce a été supprimée"))
            Spacer(Modifier.height(6.dp))
            f.outfit?.let { o ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    o.pieces.forEach { g -> W3Ui.Thumb(g.photoPath, g.primaryColor, g.category.emoji, g.name, 44.dp) }
                }
                val unavailable = o.pieces.filter { !it.isWearable }
                if (unavailable.isNotEmpty()) W3Ui.Caption("Indisponible : " + unavailable.joinToString { "${it.name} (${it.status.label.lowercase()})" })
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                f.outfit?.let { o -> GlassButton("Je la porte", { vm.wear(o, false) }, Modifier.weight(1f)) }
                GlassButton("Supprimer", { vm.deleteFavorite(f.entity.id) }, Modifier.weight(1f), primary = false)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

// ------------------------------------------------------------------------------------------ Échange

@Composable
private fun ExchangeTab(vm: DriprViewModel) {
    val context = LocalContext.current
    var photos by rememberSaveable { mutableStateOf(true) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.export(context, uri, photos)
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(context, uri)
    }
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        W3Ui.Title("Exporter le dressing")
        W3Ui.Caption("Fichier JSON au format « dripr-wardrobe v1 » : pièces, couleurs, styles, compteurs de port et favoris.")
        W3Ui.SwitchRow("Inclure les photos", photos, { photos = it }, sub = "Vignettes JPEG 512 px intégrées au fichier")
        GlassButton("Exporter…", { exporter.launch("dripr-wardrobe-${LocalDate.now()}.json") }, Modifier.fillMaxWidth())
    }
    Spacer(Modifier.height(12.dp))
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        W3Ui.Title("Importer un dressing")
        W3Ui.Caption("Fusion : les pièces déjà présentes (même nom, catégorie et couleur) sont ignorées.")
        Spacer(Modifier.height(8.dp))
        GlassButton("Importer un fichier…", { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, Modifier.fillMaxWidth(), primary = false)
    }
    Spacer(Modifier.height(12.dp))
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        W3Ui.Title("Application DRIPR")
        W3Ui.Caption("La synchronisation directe avec l'application DRIPR n'est pas encore disponible. Le format d'échange est prêt : " +
            "exportez ici puis importez le fichier dans DRIPR (et inversement).")
    }
}
