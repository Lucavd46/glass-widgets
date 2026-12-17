package com.glass.widgets.app

import android.widget.FrameLayout
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import android.widget.RemoteViews
import com.glass.widgets.core.data.WidgetInstanceConfig
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle

/**
 * Aperçu en direct d'un widget : exécute le vrai rendu Glance du widget (mêmes données, même style)
 * et l'affiche via RemoteViews. Utilisé par l'Explorer, Mes widgets et le Widget Studio.
 */
@Composable
fun LiveWidgetPreview(
    type: WidgetType,
    style: WidgetStyle,
    sizeClass: WidgetSizeClass,
    modifier: Modifier = Modifier,
    settings: Map<String, String> = emptyMap(),
    builderLayoutId: Long? = null,
    /** Change cette clé pour forcer un nouveau rendu (ex. données modifiées). */
    refreshKey: Any? = null,
) {
    val context = LocalContext.current
    var views by remember { mutableStateOf<RemoteViews?>(null) }
    val size = sizeClass.dpSize
    LaunchedEffect(type, style, sizeClass, settings, builderLayoutId, refreshKey) {
        val config = WidgetInstanceConfig(PREVIEW_ID, type, style, settings, builderLayoutId)
        views = runCatching { WidgetRegistry.widget(type).renderPreview(context, config, size) }.getOrNull()
    }
    AndroidView(
        factory = { FrameLayout(it) },
        update = { frame ->
            val rv = views ?: return@AndroidView
            frame.removeAllViews()
            runCatching { frame.addView(rv.apply(frame.context, frame)) }
        },
        modifier = modifier.size(size).semantics { contentDescription = "Aperçu du widget ${type.title}, format ${sizeClass.label}" },
    )
}

/** Identifiant fictif d'instance pour les aperçus (jamais enregistré en base). */
const val PREVIEW_ID = -1
