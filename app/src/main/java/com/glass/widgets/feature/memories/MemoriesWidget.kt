package com.glass.widgets.feature.memories

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.unit.ColorProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.glass.widgets.R
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.focus.common.W2LiveWidget
import com.glass.widgets.feature.focus.common.W2Refresh
import com.glass.widgets.feature.focus.common.W2RoundButton
import com.glass.widgets.feature.focus.common.W2Settings
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class LoadedPhoto(val photo: PhotoEntity, val bitmap: Bitmap)

data class MemoriesData(
    val settings: MemoriesSettings,
    val total: Int,
    val current: LoadedPhoto?,
    val tiles: List<LoadedPhoto>,
    val albumName: String?,
)

class MemoriesWidget : W2LiveWidget<MemoriesData>(WidgetType.MEMORIES) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): MemoriesData {
        val s = MemoriesSettings.from(config.settings)
        return runCatching {
            val repo = MemoriesRepository.get(context)
            val photos = repo.photosFor(s.albumId)
            val albumName = s.albumId?.let { id -> repo.albums().firstOrNull { it.id == id }?.name }
            val idx = MemoriesRotation.normalize(s.index, photos.size)
            if (idx == null) return@runCatching MemoriesData(s, 0, null, emptyList(), albumName)
            if (s.format == PhotoFormat.MOSAIC) {
                val tiles = MemoriesRotation.mosaicIndices(idx, photos.size, 16).mapNotNull { i ->
                    ImageLoading.decodeSampled(context, photos[i].path, MemoriesRender.TILE_SOURCE_SIDE)?.let { LoadedPhoto(photos[i], it) }
                }
                MemoriesData(s, photos.size, tiles.firstOrNull(), tiles, albumName)
            } else {
                val p = photos[idx]
                val bmp = ImageLoading.decodeSampled(context, p.path, MemoriesRender.SOURCE_SIDE)
                MemoriesData(s, photos.size, bmp?.let { LoadedPhoto(p, it) }, emptyList(), albumName)
            }
        }.getOrElse { MemoriesData(s, 0, null, emptyList(), null) }
    }

    @Composable
    override fun Content(data: MemoriesData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val sizeDp = LocalSize.current
        val size = sizeClassFor(sizeDp, type.sizes)
        val current = data.current
        if (current == null) { Empty(data, palette); return }
        val density = LocalContext.current.resources.displayMetrics.density
        val st = config.style.normalized()
        val inner = st.spacingDp + st.shadow * 6f
        val contentW = ((sizeDp.width.value - inner * 2) * density).roundToInt().coerceAtLeast(16)
        val contentH = ((sizeDp.height.value - inner * 2) * density).roundToInt().coerceAtLeast(16)
        val radius = (st.cornerRadiusDp - inner).coerceAtLeast(8f) * density
        val format = if (size == WidgetSizeClass.S1x1 && data.settings.format == PhotoFormat.POLAROID) PhotoFormat.ROUNDED else data.settings.format
        val showNav = size != WidgetSizeClass.S1x1 && data.total > 1
        Box(GlanceModifier.fillMaxSize()) {
            when (format) {
                PhotoFormat.FULL -> PhotoImage(current, contentW, contentH, radius, GlanceModifier.fillMaxSize())
                PhotoFormat.ROUNDED -> {
                    val m = 6f * density
                    Box(GlanceModifier.fillMaxSize().padding(6.dp)) {
                        PhotoImage(current, (contentW - 2 * m).roundToInt(), (contentH - 2 * m).roundToInt(), 22f * density, GlanceModifier.fillMaxSize())
                    }
                }
                PhotoFormat.POLAROID -> Polaroid(current, contentW, contentH, density, size)
                PhotoFormat.MOSAIC -> Mosaic(data, size, contentW, contentH, density)
            }
            if (showNav) NavOverlay(palette, format == PhotoFormat.POLAROID)
        }
    }

    @Composable
    private fun PhotoImage(p: LoadedPhoto, w: Int, h: Int, radiusPx: Float, modifier: GlanceModifier) {
        val bmp = remember(p.photo, w, h, radiusPx) {
            MemoriesRender.cropped(p.bitmap, w, h, p.photo.focusX, p.photo.focusY, p.photo.zoom, radiusPx, maxSide = 480)
        }
        Image(ImageProvider(bmp), contentDescription = describe(p.photo), contentScale = ContentScale.FillBounds, modifier = modifier)
    }

    private fun describe(p: PhotoEntity): String =
        p.caption.ifBlank { "Photo du ${TimeFormat.dayDate(p.takenAt ?: p.addedAt)}" }

    @Composable
    private fun Polaroid(p: LoadedPhoto, w: Int, h: Int, density: Float, size: WidgetSizeClass) {
        val frame = 7f
        val captionDp = if (size == WidgetSizeClass.S2x2) 26f else 34f
        val photoW = (w - 2 * frame * density).roundToInt()
        val photoH = (h - (frame * 2 + captionDp) * density).roundToInt().coerceAtLeast(16)
        val ink = Color(0xFF1B1C22)
        Column(GlanceModifier.fillMaxSize().cornerRadius(6.dp).background(ColorProvider(Color(0xFFFAF8F3))).padding(start = frame.dp, end = frame.dp, top = frame.dp)) {
            PhotoImage(p, photoW, photoH, 2f * density, GlanceModifier.fillMaxWidth().defaultWeight())
            Column(GlanceModifier.fillMaxWidth().height(captionDp.dp).padding(top = 3.dp)) {
                val caption = p.photo.caption
                val date = TimeFormat.shortDay(p.photo.takenAt ?: p.photo.addedAt)
                Text(caption.ifBlank { date }, maxLines = 1,
                    style = androidx.glance.text.TextStyle(color = ColorProvider(ink), fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp), fontWeight = FontWeight.Medium))
                if (caption.isNotBlank() && size != WidgetSizeClass.S2x2) {
                    Text(date, maxLines = 1, style = androidx.glance.text.TextStyle(color = ColorProvider(ink.copy(alpha = 0.6f)), fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)))
                }
            }
        }
    }

    @Composable
    private fun Mosaic(data: MemoriesData, size: WidgetSizeClass, w: Int, h: Int, density: Float) {
        val (cols, rows) = when (size) {
            WidgetSizeClass.S1x1 -> 1 to 1
            WidgetSizeClass.S4x2 -> 4 to 2
            WidgetSizeClass.S4x4 -> 4 to 4
            else -> 2 to 2
        }
        val tiles = data.tiles.take(cols * rows)
        val bmp = remember(tiles.map { it.photo }, cols, rows, w, h) {
            MemoriesRender.mosaic(tiles.map { MemoriesRender.Tile(it.bitmap, it.photo.focusX, it.photo.focusY, it.photo.zoom) }, cols, rows, w, h, 4f * density, 10f * density)
        }
        Image(ImageProvider(bmp), contentDescription = "Mosaïque de ${tiles.size} photos", contentScale = ContentScale.FillBounds, modifier = GlanceModifier.fillMaxSize())
    }

    @Composable
    private fun NavOverlay(palette: GlassPalette, polaroid: Boolean) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = if (polaroid) Alignment.Top else Alignment.Bottom) {
            Row(GlanceModifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                W2RoundButton(R.drawable.w2_ic_prev, "Photo précédente",
                    actionRunCallback<MemoriesNavAction>(actionParametersOf(MemoriesNavAction.DELTA to -1)), palette.copy(onGlass = Color.White), size = 32.dp)
                Spacer(GlanceModifier.defaultWeight())
                W2RoundButton(R.drawable.w2_ic_next, "Photo suivante",
                    actionRunCallback<MemoriesNavAction>(actionParametersOf(MemoriesNavAction.DELTA to 1)), palette.copy(onGlass = Color.White), size = 32.dp)
            }
        }
    }

    @Composable
    private fun Empty(data: MemoriesData, palette: GlassPalette) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🖼", style = palette.text(22f))
            Spacer(GlanceModifier.height(4.dp))
            Text(if (data.albumName != null) "Album « ${data.albumName} » vide" else "Ajoutez vos photos", style = palette.body(12f), maxLines = 2)
            Text("Touchez pour importer", style = palette.caption(11f), maxLines = 1)
        }
    }
}

/** Boutons précédent / suivant du widget. */
class MemoriesNavAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[DELTA] ?: return
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val cfg = AppContainer.get(context).widgetConfigs.getOrCreate(appWidgetId, WidgetType.MEMORIES)
        val s = MemoriesSettings.from(cfg.settings)
        val count = MemoriesRepository.get(context).photosFor(s.albumId).size
        if (count == 0) return
        val next = s.copy(index = MemoriesRotation.step(s.index, count, delta), lastRotate = System.currentTimeMillis())
        W2Settings.update(context, appWidgetId, WidgetType.MEMORIES, next.toMap(), MemoriesWidget())
    }

    companion object { val DELTA = ActionParameters.Key<Int>("w2.memories.delta") }
}

/** Rotation automatique : un seul travail périodique, seulement s'il existe des instances. */
class MemoriesRotationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val ids = WidgetUpdater.instanceIds(ctx, WidgetType.MEMORIES)
        if (ids.isEmpty()) { MemoriesScheduler.cancel(ctx); return Result.success() }
        val configs = AppContainer.get(ctx).widgetConfigs
        val repo = MemoriesRepository.get(ctx)
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            val s = MemoriesSettings.from(configs.getOrCreate(id, WidgetType.MEMORIES).settings)
            val next = MemoriesRotation.tick(s, repo.photosFor(s.albumId).size, now)
            if (next != s) W2Settings.update(ctx, id, WidgetType.MEMORIES, next.toMap(), MemoriesWidget())
        }
        MemoriesScheduler.reschedule(ctx)
        return Result.success()
    }
}

object MemoriesScheduler {
    const val WORK = "w2_memories_rotation"

    /** Période = plus petit intervalle parmi les instances (≥ 15 min, minimum WorkManager). */
    fun periodFor(intervals: List<RotationInterval>): Long = (intervals.minOfOrNull { it.millis } ?: RotationInterval.HOUR1.millis)
        .coerceAtLeast(RotationInterval.MIN15.millis)

    fun ensure(context: Context) {
        if (WidgetUpdater.instanceIds(context, WidgetType.MEMORIES).isEmpty()) { cancel(context); return }
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<MemoriesRotationWorker>(RotationInterval.MIN15.millis, TimeUnit.MILLISECONDS).build(),
        )
    }

    suspend fun reschedule(context: Context) {
        val ids = WidgetUpdater.instanceIds(context, WidgetType.MEMORIES)
        if (ids.isEmpty()) { cancel(context); return }
        val configs = AppContainer.get(context).widgetConfigs
        val period = periodFor(ids.map { MemoriesSettings.from(configs.getOrCreate(it, WidgetType.MEMORIES).settings).interval })
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<MemoriesRotationWorker>(period, TimeUnit.MILLISECONDS).build(),
        )
    }

    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(WORK) }
}

class MemoriesWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = MemoriesWidget()

    override fun onEnabled(context: Context) { super.onEnabled(context); MemoriesScheduler.ensure(context) }

    override fun onUpdate(context: Context, appWidgetManager: android.appwidget.AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        MemoriesScheduler.ensure(context)
    }

    override fun onDisabled(context: Context) { super.onDisabled(context); MemoriesScheduler.cancel(context) }
}
