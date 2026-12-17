package com.glass.widgets.feature.sneakers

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
class SneakerRotationWidget : GlassAppWidget<Unit>(WidgetType.SNEAKER_ROTATION) {
    override suspend fun loadData(context: Context, config: WidgetInstanceConfig) = Unit

    @Composable
    override fun Content(data: Unit, config: WidgetInstanceConfig, palette: GlassPalette) {
        Column { Text(type.title, style = palette.title()) }
    }
}

class SneakerRotationWidgetReceiver : GlassWidgetReceiver() {
    override val glanceAppWidget = SneakerRotationWidget()
}
