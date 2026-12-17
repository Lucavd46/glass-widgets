package com.glass.widgets.ui.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glass.widgets.core.data.BuilderLayoutEntity
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.EmptyState
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassConfirmDialog
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.ui.common.ButtonFlow
import com.glass.widgets.ui.common.LocalSnackbar
import com.glass.widgets.ui.common.LocalUiServices
import com.glass.widgets.ui.common.TabHeader
import com.glass.widgets.ui.common.WidgetPreview
import com.glass.widgets.ui.common.rememberPinController
import com.glass.widgets.ui.shell.AppNavigator
import com.glass.widgets.ui.shell.tabContentPadding
import kotlinx.coroutines.launch

/** Onglet Créer : compositions du Widget Builder. */
@Composable
fun CreateScreen(navigator: AppNavigator) {
    val services = LocalUiServices.current
    val layouts by services.builderLayouts.collectAsStateWithLifecycle(initialValue = null)
    val placed by services.placedInstances.collectAsStateWithLifecycle(initialValue = emptyList())
    val pin = rememberPinController()
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf<BuilderLayoutEntity?>(null) }
    val t = Glass.tokens

    LazyColumn(Modifier.fillMaxSize().testTag("create_list"), contentPadding = tabContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { TabHeader("Widget Builder", "Créer", subtitle = "Assemblez textes, horloges, météo, images et raccourcis dans votre propre widget.") }
        item {
            GlassButton("Nouvelle composition", { navigator.builder(null) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Add)
        }
        val list = layouts
        if (list != null && list.isEmpty()) {
            item {
                EmptyState("Aucune composition", "Créez votre première composition : elle apparaîtra ici, prête à être posée sur l'écran d'accueil.",
                    actionLabel = "Commencer", onAction = { navigator.builder(null) })
            }
        }
        items(list.orEmpty(), key = { it.id }) { layout ->
            val size = runCatching { WidgetSizeClass.valueOf(layout.sizeClass) }.getOrDefault(WidgetSizeClass.S2x2)
            val usedBy = placed.count { it.builderLayoutId == layout.id }
            GlassCard(Modifier.fillMaxWidth().testTag("layout_${layout.id}")) {
                Text(layout.name.ifBlank { "Sans titre" }, style = MaterialTheme.typography.titleMedium, color = t.onGlass, modifier = Modifier.semantics { heading() })
                Text(
                    "${size.label} · modifiée ${TimeFormat.relative(layout.updatedAt)}" + if (usedBy > 0) " · posée $usedBy fois" else "",
                    style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary,
                )
                Spacer(Modifier.height(12.dp))
                WidgetPreview(WidgetType.CUSTOM, services.decodeStyle(layout.styleJson), size, Modifier.fillMaxWidth(), builderLayoutId = layout.id)
                Spacer(Modifier.height(12.dp))
                Row {
                    ButtonFlow(Modifier.weight(1f)) {
                        GlassButton("Poser", { pin.pin(WidgetType.CUSTOM, builderLayoutId = layout.id, label = layout.name.ifBlank { "Widget personnalisé" }) },
                            icon = Icons.Filled.AddToHomeScreen)
                        GlassButton("Modifier", { navigator.builder(layout.id) }, icon = Icons.Filled.Edit, primary = false)
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(Icons.Filled.Delete, "Supprimer « ${layout.name} »", { deleting = layout }, tint = t.danger)
                }
            }
        }
    }

    deleting?.let { layout ->
        val usedBy = placed.count { it.builderLayoutId == layout.id }
        GlassConfirmDialog(
            "Supprimer « ${layout.name.ifBlank { "Sans titre" }} » ?",
            "La composition sera définitivement supprimée." +
                if (usedBy > 0) " Elle est posée $usedBy fois sur l'écran d'accueil : ces widgets n'auront plus de contenu jusqu'à ce que vous les retiriez ou les modifiiez." else "",
            "Supprimer",
            onConfirm = { scope.launch { services.deleteBuilderLayout(layout.id); snackbar.showSnackbar("Composition supprimée.") } },
            onDismiss = { deleting = null },
        )
    }
}
