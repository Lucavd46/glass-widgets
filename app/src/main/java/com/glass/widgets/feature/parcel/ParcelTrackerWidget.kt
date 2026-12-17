package com.glass.widgets.feature.parcel

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.layout.Column
import androidx.glance.text.Text
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.glance.GlassPalette
import com.glass.widgets.core.glance.GlassWidgetReceiver
import com.glass.widgets.core.model.WidgetType

// STUB généré par le socle — à remplacer par l'implémentation réelle.
class ParcelTrackerWidget : GlassAppWidget<Unit>(WidgetType.PARCEL_TRACKER) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig) = Unit

    @Composable
    override fun Content(data: Unit, config: WidgetInstanceConfig, palette: GlassPalette) {
        Column { Text(type.title, style = palette.title()) }
    }
}

class ParcelTrackerWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = ParcelTrackerWidget()
}
