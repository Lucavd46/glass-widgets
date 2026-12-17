package com.glass.widgets.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassTopBar
import com.glass.widgets.core.ui.theme.Glass

/**
 * Ouvre l'écran de gestion d'une fonctionnalité s'il est enregistré dans [FeatureRegistry.screens].
 * Sinon (fonctionnalité sans écran dédié), propose ce qui est réellement possible : personnaliser l'instance
 * ou retrouver le widget dans l'Explorer.
 */
@Composable
fun FeatureHost(type: WidgetType, appWidgetId: Int?, navigator: AppNavigator) {
    val screen = FeatureRegistry.screens[type]
    if (screen != null) {
        screen.Screen(appWidgetId, navigator::back)
        return
    }
    val t = Glass.tokens
    val pad = screenContentPadding()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(pad)) {
        GlassTopBar(type.title, onBack = navigator::back)
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Text(type.description, style = MaterialTheme.typography.titleMedium, color = t.onGlass)
            Spacer(Modifier.height(8.dp))
            Text(
                "Ce widget n'a pas d'écran de réglages dédié. Vous pouvez modifier son apparence dans le Widget Studio.",
                style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary,
            )
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (appWidgetId != null) {
                    GlassButton("Personnaliser ce widget", { navigator.studioInstance(appWidgetId) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Brush)
                } else {
                    GlassButton("Personnaliser", { navigator.studioNew(type) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Brush)
                }
                GlassButton("Voir dans l'Explorer", { navigator.tab(Tab.EXPLORE) }, Modifier.fillMaxWidth(), icon = Icons.Filled.Explore, primary = false)
            }
        }
    }
}
