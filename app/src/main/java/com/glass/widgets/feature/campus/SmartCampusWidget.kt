package com.glass.widgets.feature.campus

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.glance.sizeClassFor
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.util.TimeFormat

data class CampusWidgetData(
    val now: Long,
    val configured: Boolean,
    val courses: List<CourseItem>,
    val tasks: List<CampusTaskEntity>,
)

object CampusText {
    /** « en cours · fin dans 40 min » / « dans 25 min » / « demain 08:00 ». */
    fun status(c: CourseItem, now: Long): String = when {
        c.startMillis <= now && c.endMillis > now -> "en cours · fin ${TimeFormat.relative(c.endMillis, now)}"
        c.startMillis - now < 12 * 3_600_000L -> TimeFormat.relative(c.startMillis, now)
        else -> "${TimeFormat.shortDay(c.startMillis)} ${TimeFormat.hm(c.startMillis)}"
    }

    fun span(c: CourseItem) = "${TimeFormat.hm(c.startMillis)} – ${TimeFormat.hm(c.endMillis)}"

    fun taskLine(t: CampusTaskEntity, now: Long): String =
        (if (t.isExam) "📝 Examen · " else "📚 ") + t.title + " · " + TimeFormat.relative(t.dueMillis, now).removePrefix("dans ")
}

class SmartCampusWidget : GlassAppWidget<CampusWidgetData>(WidgetType.SMART_CAMPUS) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig): CampusWidgetData = runCatching {
        val repo = CampusRepository.get(context)
        CampusWidgetData(
            now = System.currentTimeMillis(),
            configured = repo.hasAnySource(),
            courses = repo.nextCourses(3),
            tasks = repo.dao.openTasks().take(3),
        )
    }.getOrElse { CampusWidgetData(System.currentTimeMillis(), false, emptyList(), emptyList()) }

    @Composable
    override fun Content(data: CampusWidgetData, config: WidgetInstanceConfig, palette: GlassPalette) {
        val sc = sizeClassFor(LocalSize.current, type.sizes)
        val compact = sc == WidgetSizeClass.S2x1 || sc == WidgetSizeClass.S4x1
        val next = data.courses.firstOrNull()
        if (next == null) {
            val msg = if (!data.configured) "Touchez pour importer votre emploi du temps (ICS ou agenda)."
            else "Aucun cours à venir dans l'emploi du temps importé."
            if (data.tasks.isNotEmpty() && !compact) {
                Column(GlanceModifier.fillMaxSize()) {
                    Text("🎓 Pas de cours à venir", style = palette.title(14f), maxLines = 1)
                    Spacer(GlanceModifier.height(6.dp))
                    data.tasks.forEach { Text(CampusText.taskLine(it, data.now), style = palette.body(12f), maxLines = 1) }
                }
            } else W4EmptyWidget(palette, "🎓", "Smart Campus", msg, compact)
            return
        }
        when (sc) {
            WidgetSizeClass.S2x1, WidgetSizeClass.S4x1 -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(next.title, style = palette.title(14f), maxLines = 1)
                    Text(listOfNotNull(next.room, CampusText.span(next)).joinToString(" · "), style = palette.caption(11.5f), maxLines = 1)
                }
                if (sc == WidgetSizeClass.S4x1) {
                    Spacer(GlanceModifier.width(8.dp))
                    Text(CampusText.status(next, data.now), style = palette.text(12f, FontWeight.Bold, palette.accent), maxLines = 2)
                }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Text("🎓 Prochain cours", style = palette.caption(11.5f), maxLines = 1)
                Text(next.title, style = palette.title(if (sc == WidgetSizeClass.S2x2) 15f else 17f), maxLines = 2)
                next.room?.let { Text("📍 $it", style = palette.body(12.5f), maxLines = 1) }
                Text("${CampusText.span(next)} · ${CampusText.status(next, data.now)}", style = palette.text(12f, FontWeight.Medium, palette.accent), maxLines = 1)
                Spacer(GlanceModifier.height(6.dp))
                val extra = if (sc == WidgetSizeClass.S2x2) 1 else 2
                data.courses.drop(1).take(if (sc == WidgetSizeClass.S2x2) 0 else 1).forEach {
                    Text("Ensuite : ${it.title} · ${TimeFormat.hm(it.startMillis)}", style = palette.caption(11.5f), maxLines = 1)
                }
                data.tasks.take(extra).forEach {
                    Text(CampusText.taskLine(it, data.now), style = palette.body(11.5f), maxLines = 1, modifier = GlanceModifier.fillMaxWidth())
                }
            }
        }
    }
}

class SmartCampusWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SmartCampusWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        com.glass.widgets.feature.transport.W4WidgetRefreshWorker.schedule(context)
    }
}
