package com.glass.widgets.feature.social

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.Text
import com.glass.widgets.app.PREVIEW_ID
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.ImageLoading
import com.glass.widgets.feature.focus.common.W2LiveWidget
import com.glass.widgets.feature.focus.common.W2Refresh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Raccourci prêt à afficher : icône déjà rendue + intent de lancement réel. */
class SocialTile(val entry: SocialEntry, val icon: Bitmap?, val launch: Intent)

data class SocialHubData(val settings: SocialSettings, val tiles: List<SocialTile>, val removed: List<String>)

class SocialHubWidget : W2LiveWidget<SocialHubData>(WidgetType.SOCIAL_HUB) {

    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): SocialHubData = runCatching {
        val repo = SocialRepository.get(context)
        val resolver = PackageManagerResolver(context)
        val state = if (config.appWidgetId == PREVIEW_ID || config.appWidgetId <= 0) repo.resolve(SocialSettings.from(config.settings))
        else repo.state(config.appWidgetId)
        val accent = config.style.normalized().primaryColor.toInt()
        val tiles = state.entries.mapNotNull { e ->
            val intent = resolver.launchIntent(e.pkg) ?: return@mapNotNull null
            val icon = runCatching {
                val custom = e.customIcon?.let { ImageLoading.decodeSampled(context, it, SocialIcons.SIZE_PX * 2) }
                when {
                    custom != null -> SocialIcons.custom(custom)
                    state.settings.iconMode == SocialIconMode.GLASS -> SocialIcons.glass(resolver.icon(e.pkg), e.label, accent)
                    else -> resolver.icon(e.pkg)?.let { SocialIcons.real(it) }
                }
            }.getOrNull()
            SocialTile(e, icon, intent)
        }
        SocialHubData(state.settings, tiles, state.removed)
    }.getOrElse { SocialHubData(SocialSettings(entries = emptyList()), emptyList(), emptyList()) }

    @Composable
    override fun Content(data: SocialHubData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val sizeDp = LocalSize.current
        val size = sizeClassFor(sizeDp, type.sizes)
        if (data.tiles.isEmpty()) { Empty(data, palette, size); return }
        val labels = data.settings.showLabels && size != WidgetSizeClass.S1x1
        val grid = SocialLogic.grid(size, labels)
        val (visible, overflow) = SocialLogic.visible(data.tiles.map { it.entry }, grid)
        val tiles = visible.map { e -> data.tiles.first { it.entry.pkg == e.pkg } }
        val cells = tiles.size + if (overflow > 0) 1 else 0
        val rows = ((cells + grid.cols - 1) / grid.cols).coerceIn(1, grid.rows)
        val showNotice = data.removed.isNotEmpty() && size in setOf(WidgetSizeClass.S2x2, WidgetSizeClass.S4x2, WidgetSizeClass.S4x4)
        val noticeH = if (showNotice) 16f else 0f
        val cellW = (sizeDp.width.value - 24f) / grid.cols
        val cellH = (sizeDp.height.value - 24f - noticeH) / grid.rows - (if (labels) 15f else 0f)
        val iconDp = (minOf(cellW, cellH) * 0.82f).coerceIn(24f, 58f)
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            for (r in 0 until rows) {
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    for (c in 0 until grid.cols) {
                        val i = r * grid.cols + c
                        Box(GlanceModifier.defaultWeight().fillMaxSize(), contentAlignment = Alignment.Center) {
                            when {
                                i < tiles.size -> Tile(tiles[i], iconDp, labels, palette)
                                i == tiles.size && overflow > 0 -> More(overflow, iconDp, palette, config)
                                else -> {}
                            }
                        }
                    }
                }
            }
            if (showNotice) {
                val pl = if (data.removed.size > 1) "s" else ""
                Text("Désinstallée$pl, retirée$pl : ${data.removed.joinToString(", ")}", style = palette.caption(11f), maxLines = 1)
            }
        }
    }

    @Composable
    private fun Tile(t: SocialTile, iconDp: Float, label: Boolean, palette: GlassPalette) {
        Column(
            GlanceModifier.clickable(actionStartActivity(t.launch)).semantics { contentDescription = "Ouvrir ${t.entry.label}" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val bmp = t.icon
            if (bmp != null) {
                Image(ImageProvider(bmp), contentDescription = "Ouvrir ${t.entry.label}", modifier = GlanceModifier.size(iconDp.dp))
            } else {
                Box(GlanceModifier.size(iconDp.dp), contentAlignment = Alignment.Center) {
                    Text(SocialLogic.initial(t.entry.label), style = palette.title(16f))
                }
            }
            if (label) {
                Spacer(GlanceModifier.height(2.dp))
                Text(t.entry.label, style = palette.caption(11f), maxLines = 1)
            }
        }
    }

    @Composable
    private fun More(n: Int, iconDp: Float, palette: GlassPalette, config: WidgetInstanceConfig) {
        val context = LocalContext.current
        Box(
            GlanceModifier.size(iconDp.dp).clickable(WidgetIntents.openFeatureAction(context, type, config.appWidgetId))
                .semantics { contentDescription = "$n autres raccourcis, ouvrir le Social Hub" },
            contentAlignment = Alignment.Center,
        ) { Text("+$n", style = palette.title(14f)) }
    }

    @Composable
    private fun Empty(data: SocialHubData, palette: GlassPalette, size: WidgetSizeClass) {
        Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            if (size == WidgetSizeClass.S2x2 || size == WidgetSizeClass.S4x2 || size == WidgetSizeClass.S4x4) Text("📱", style = palette.text(20f))
            Text(if (data.removed.isNotEmpty()) "Désinstallée : ${data.removed.joinToString(", ")}" else "Aucun raccourci",
                style = palette.body(12f), maxLines = 1)
            Text("Touchez pour ajouter vos applis", style = palette.caption(11f), maxLines = 1)
        }
    }

    companion object {
        /** Rafraîchit une instance (session Glance ouverte ou non). */
        suspend fun refresh(context: Context, appWidgetId: Int) {
            val glanceId = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
            W2Refresh.refresh(context, SocialHubWidget(), glanceId)
        }
    }
}

/** Rendu des icônes en Bitmap (≤ [SIZE_PX] px, sûr pour RemoteViews). */
object SocialIcons {
    const val SIZE_PX = 144

    private fun canvas(): Pair<Bitmap, Canvas> {
        val b = Bitmap.createBitmap(SIZE_PX, SIZE_PX, Bitmap.Config.ARGB_8888)
        return b to Canvas(b)
    }

    /** Icône réelle de l'appli (adaptative ou non). */
    fun real(d: Drawable): Bitmap {
        val (b, c) = canvas()
        d.setBounds(0, 0, SIZE_PX, SIZE_PX)
        d.draw(c)
        return b
    }

    /** Pastille de verre teintée + glyphe monochrome (icône thématique Android 13+), sinon initiale. */
    fun glass(d: Drawable?, label: String, tint: Int): Bitmap {
        val (b, c) = canvas()
        val r = RectF(2f, 2f, SIZE_PX - 2f, SIZE_PX - 2f)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = (tint and 0x00FFFFFF) or (0x66 shl 24) }
        c.drawOval(r, fill)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = 0x66FFFFFF }
        c.drawOval(r, rim)
        val mono: Drawable? = if (Build.VERSION.SDK_INT >= 33 && d is AdaptiveIconDrawable) d.monochrome else null
        if (mono != null) {
            // Le calque monochrome occupe 108 dp dont 72 visibles : on l'agrandit pour remplir la pastille.
            val extra = SIZE_PX / 4
            mono.setBounds(-extra, -extra, SIZE_PX + extra, SIZE_PX + extra)
            mono.colorFilter = PorterDuffColorFilter(android.graphics.Color.WHITE, PorterDuff.Mode.SRC_IN)
            mono.draw(c)
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; textSize = SIZE_PX * 0.46f; textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val y = SIZE_PX / 2f - (p.descent() + p.ascent()) / 2
            c.drawText(SocialLogic.initial(label), SIZE_PX / 2f, y, p)
        }
        return b
    }

    /** Image perso recadrée au centre, en cercle. */
    fun custom(src: Bitmap): Bitmap {
        val (b, c) = canvas()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        c.drawOval(RectF(0f, 0f, SIZE_PX.toFloat(), SIZE_PX.toFloat()), p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val side = minOf(src.width, src.height)
        val l = (src.width - side) / 2
        val t = (src.height - side) / 2
        c.drawBitmap(src, Rect(l, t, l + side, t + side), Rect(0, 0, SIZE_PX, SIZE_PX), p)
        return b
    }
}

class SocialHubWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SocialHubWidget()
}

/** Appli désinstallée : les instances se rafraîchissent et la retirent (avec signalement). */
class SocialPackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_PACKAGE_FULLY_REMOVED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { W2Refresh.refresh(context, SocialHubWidget()) } finally { pending.finish() }
        }
    }
}
