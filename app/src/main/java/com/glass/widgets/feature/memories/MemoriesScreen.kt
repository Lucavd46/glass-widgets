package com.glass.widgets.feature.memories

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.contracts.FeatureScreen
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.components.GlassSegmented
import com.glass.widgets.core.ui.components.GlassSlider
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.focus.common.W2ConfirmDialog
import com.glass.widgets.feature.focus.common.W2InstancePicker
import com.glass.widgets.feature.focus.common.W2Label
import com.glass.widgets.feature.focus.common.W2Screen
import com.glass.widgets.feature.focus.common.W2Settings
import com.glass.widgets.feature.focus.common.W2TextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

object MemoriesFeature {
    val screen = FeatureScreen { appWidgetId, onBack -> MemoriesScreen(appWidgetId, onBack) }
}

@Composable
fun MemoriesScreen(appWidgetId: Int?, onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val repo = remember { MemoriesRepository.get(context) }
    val configs = remember { AppContainer.get(context).widgetConfigs }
    val albums by remember { repo.observeAlbums() }.collectAsState(null)
    var albumId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(albums) { val a = albums; if (a != null && (albumId == null || a.none { it.id == albumId })) albumId = a.firstOrNull()?.id }
    val photos by remember(albumId) { albumId?.let { repo.observePhotos(it) } ?: flowOf(emptyList()) }.collectAsState(emptyList())
    var importing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var newAlbumDialog by remember { mutableStateOf(false) }
    var renameDialog by remember { mutableStateOf(false) }
    var confirmDeleteAlbum by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Long?>(null) }
    var selected by remember { mutableStateOf(appWidgetId) }
    var config by remember { mutableStateOf<WidgetInstanceConfig?>(null) }
    LaunchedEffect(selected) { config = selected?.let { configs.getOrCreate(it, WidgetType.MEMORIES) } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        val target = albumId ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true; message = null
        scope.launch {
            val n = repo.importPhotos(target, uris)
            importing = false
            message = when {
                n == uris.size -> "$n photo(s) importée(s)."
                n == 0 -> "Aucune photo n'a pu être importée."
                else -> "$n photo(s) importée(s) sur ${uris.size} (certaines n'ont pas pu être lues)."
            }
            MemoriesScheduler.ensure(context)
        }
    }

    fun saveSettings(s: MemoriesSettings) {
        val id = selected ?: return
        config = config?.let { it.copy(settings = it.settings + s.toMap()) }
        scope.launch {
            W2Settings.update(context, id, WidgetType.MEMORIES, s.toMap(), MemoriesWidget())
            MemoriesScheduler.reschedule(context)
        }
    }

    W2Screen("Memories", onBack, actions = {
        GlassIconButton(Icons.Filled.CreateNewFolder, "Nouvel album", { newAlbumDialog = true })
    }) {
        item { SectionHeader("Albums") }
        val list = albums
        if (list == null) item { Text("Chargement…", color = Glass.tokens.onGlassSecondary) }
        else if (list.isEmpty()) item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("Aucun album", style = MaterialTheme.typography.titleMedium, color = Glass.tokens.onGlass)
                Text("Créez un album puis importez vos photos. Elles sont copiées dans l'application et restent disponibles après un redémarrage.",
                    color = Glass.tokens.onGlassSecondary)
                Spacer(Modifier.height(12.dp))
                GlassButton("Créer un album", { newAlbumDialog = true }, icon = Icons.Filled.CreateNewFolder)
            }
        } else {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { a -> GlassChip("${a.name} (${a.count})", a.id == albumId, { albumId = a.id; editing = null }) }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassButton(if (importing) "Importation…" else "Importer des photos", { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        icon = Icons.Filled.AddPhotoAlternate, enabled = !importing && albumId != null, modifier = Modifier.weight(1f))
                    GlassIconButton(Icons.Filled.Edit, "Renommer l'album", { renameDialog = true })
                    GlassIconButton(Icons.Filled.Delete, "Supprimer l'album", { confirmDeleteAlbum = true })
                }
            }
            message?.let { m -> item { Text(m, color = Glass.tokens.onGlassSecondary) } }
            if (photos.isEmpty()) item { Text("Cet album est vide. Importez des photos depuis votre galerie (aucune permission requise).", color = Glass.tokens.onGlassSecondary) }
            photos.chunked(3).forEach { row ->
                item(key = "row-${row.first().id}") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p ->
                            AsyncImage(
                                model = File(p.path), contentDescription = "Modifier la photo ${p.caption.ifBlank { TimeFormat.shortDay(p.takenAt ?: p.addedAt) }}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(14.dp))
                                    .then(if (editing == p.id) Modifier.border(3.dp, Glass.tokens.accent, RoundedCornerShape(14.dp)) else Modifier)
                                    .clickable(onClickLabel = "Recadrer") { editing = if (editing == p.id) null else p.id },
                            )
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                val edited = row.firstOrNull { it.id == editing }
                if (edited != null) item(key = "edit-${edited.id}") { PhotoEditor(edited, config, repo) { editing = null } }
            }
        }

        item { SectionHeader("Widget") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                W2InstancePicker(WidgetType.MEMORIES, appWidgetId) { selected = it }
                val cfg = config
                if (selected == null || cfg == null) {
                    Text("Aucun widget Memories posé. Ajoutez-le à l'écran d'accueil pour choisir son album, son format et la rotation.",
                        color = Glass.tokens.onGlassSecondary)
                    return@GlassCard
                }
                val s = MemoriesSettings.from(cfg.settings)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2).forEach { sc ->
                        LiveWidgetPreview(WidgetType.MEMORIES, cfg.style, sc, settings = cfg.settings, refreshKey = photos)
                    }
                }
                Spacer(Modifier.height(12.dp))
                W2Label("Album affiché")
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip("Toutes les photos", s.albumId == null, { saveSettings(s.copy(albumId = null, index = 0)) })
                    albums.orEmpty().forEach { a -> GlassChip(a.name, s.albumId == a.id, { saveSettings(s.copy(albumId = a.id, index = 0)) }) }
                }
                Spacer(Modifier.height(12.dp))
                W2Label("Changement de photo")
                GlassSegmented(RotationInterval.entries.toList(), s.interval, { it.label }, { saveSettings(s.copy(interval = it)) })
                Spacer(Modifier.height(12.dp))
                W2Label("Format")
                GlassSegmented(PhotoFormat.entries.toList(), s.format, { it.label }, { saveSettings(s.copy(format = it)) })
            }
        }
    }

    if (newAlbumDialog) NameDialog("Nouvel album", "", { name -> scope.launch { repo.createAlbum(name)?.let { albumId = it } } }) { newAlbumDialog = false }
    val current = albums?.firstOrNull { it.id == albumId }
    if (renameDialog && current != null) NameDialog("Renommer l'album", current.name, { name -> scope.launch { repo.renameAlbum(current.id, name) } }) { renameDialog = false }
    if (confirmDeleteAlbum && current != null) {
        W2ConfirmDialog("Supprimer l'album « ${current.name} » ?",
            "Ses ${current.count} photo(s) seront supprimées de l'application (les originaux de votre galerie ne sont pas touchés).", "Supprimer",
            onConfirm = { scope.launch { repo.deleteAlbum(current.id) } }, onDismiss = { confirmDeleteAlbum = false })
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val t = Glass.tokens
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { W2TextField(name, { name = it }, "Nom de l'album") },
        confirmButton = { TextButton(onClick = { onSave(name); onDismiss() }, enabled = name.isNotBlank()) { Text("Enregistrer", color = t.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        containerColor = t.backgroundAlt, titleContentColor = t.onGlass,
    )
}

/** Recadrage d'une photo : point focal (flèches ou glisser) et zoom, légende, suppression. */
@Composable
private fun PhotoEditor(photo: PhotoEntity, config: WidgetInstanceConfig?, repo: MemoriesRepository, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var p by remember(photo.id) { mutableStateOf(photo) }
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
    var caption by remember(photo.id) { mutableStateOf(photo.caption) }
    var confirmDelete by remember { mutableStateOf(false) }
    var aspect by remember { mutableStateOf(1f) }
    LaunchedEffect(photo.id) { bitmap = withContext(Dispatchers.IO) { ImageLoading.decodeSampled(context, photo.path, 900) } }
    fun update(np: PhotoEntity) {
        p = np.copy(focusX = np.focusX.coerceIn(0f, 1f), focusY = np.focusY.coerceIn(0f, 1f), zoom = np.zoom.coerceIn(CropMath.MIN_ZOOM, CropMath.MAX_ZOOM))
        scope.launch { repo.updatePhoto(p) }
    }
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth(), strong = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Recadrage", style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.weight(1f))
            GlassIconButton(Icons.Filled.Close, "Fermer le recadrage", onClose)
        }
        Spacer(Modifier.height(8.dp))
        GlassSegmented(listOf(1f, 2f, 0.8f), aspect, { when (it) { 1f -> "Carré"; 2f -> "Large"; else -> "Portrait" } }, { aspect = it })
        Spacer(Modifier.height(10.dp))
        val bmp = bitmap
        Box(
            Modifier.fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(18.dp))
                .semantics { contentDescription = "Aperçu du recadrage. Glissez pour déplacer le cadrage, ou utilisez les flèches."; stateDescription = "Zoom ${"%.1f".format(p.zoom)}" }
                .pointerInput(photo.id, bmp) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        val b = bmp ?: return@detectDragGestures
                        val cr = CropMath.cropRect(b.width, b.height, size.width, size.height, p.focusX, p.focusY, p.zoom)
                        // Glisser vers la droite montre la partie gauche : le point focal recule.
                        val dx = -drag.x / size.width * cr.width / b.width
                        val dy = -drag.y / size.height * cr.height / b.height
                        p = p.copy(focusX = (p.focusX + dx).coerceIn(0f, 1f), focusY = (p.focusY + dy).coerceIn(0f, 1f))
                    }
                }
                .pointerInput(photo.id) { detectDragGestures(onDragEnd = { scope.launch { repo.updatePhoto(p) } }) { _, _ -> } },
        ) {
            if (bmp == null) Text("Chargement…", color = t.onGlassSecondary, modifier = Modifier.align(Alignment.Center))
            else {
                val image = remember(bmp) { bmp.asImageBitmap() }
                Canvas(Modifier.matchParentSizeCompat()) {
                    val cr = CropMath.cropRect(bmp.width, bmp.height, size.width.roundToInt(), size.height.roundToInt(), p.focusX, p.focusY, p.zoom)
                    drawImage(image, IntOffset(cr.left, cr.top), IntSize(cr.width, cr.height), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            GlassIconButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Décaler le cadrage vers la gauche", { update(p.copy(focusX = p.focusX - 0.05f)) })
            GlassIconButton(Icons.Filled.KeyboardArrowUp, "Décaler le cadrage vers le haut", { update(p.copy(focusY = p.focusY - 0.05f)) })
            GlassIconButton(Icons.Filled.CenterFocusStrong, "Recentrer", { update(p.copy(focusX = 0.5f, focusY = 0.5f, zoom = 1f)) })
            GlassIconButton(Icons.Filled.KeyboardArrowDown, "Décaler le cadrage vers le bas", { update(p.copy(focusY = p.focusY + 0.05f)) })
            GlassIconButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Décaler le cadrage vers la droite", { update(p.copy(focusX = p.focusX + 0.05f)) })
        }
        Spacer(Modifier.height(10.dp))
        GlassSlider(p.zoom, { update(p.copy(zoom = it)) }, "Zoom", valueRange = CropMath.MIN_ZOOM..CropMath.MAX_ZOOM, step = 0.25f,
            valueText = { "×${"%.2f".format(it)}" })
        Spacer(Modifier.height(10.dp))
        W2TextField(caption, { caption = it.take(60) }, "Légende (polaroïd)")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassButton("Enregistrer la légende", { update(p.copy(caption = caption.trim())) }, primary = false)
            GlassButton("Supprimer", { confirmDelete = true }, icon = Icons.Filled.Delete, color = t.danger)
        }
    }
    if (confirmDelete) {
        W2ConfirmDialog("Supprimer cette photo ?", "La copie de la photo sera supprimée de l'application (l'original reste dans votre galerie).", "Supprimer",
            onConfirm = { scope.launch { repo.deletePhoto(photo.id) }; onClose() }, onDismiss = { confirmDelete = false })
    }
}

private fun Modifier.matchParentSizeCompat(): Modifier = this.then(Modifier.fillMaxWidth().aspectRatio(1f, matchHeightConstraintsFirst = true))
