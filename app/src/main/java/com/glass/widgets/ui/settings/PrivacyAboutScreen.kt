package com.glass.widgets.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.glass.widgets.BuildConfig
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassTopBar
import com.glass.widgets.core.ui.components.SectionHeader
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.common.KeyValueRow
import com.glass.widgets.ui.shell.screenContentPadding

@Composable
fun PrivacyAboutScreen(onBack: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenContentPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { GlassTopBar("Confidentialité et à propos", onBack) }
        item { SectionHeader("Confidentialité") }
        item {
            InfoCard(
                "Aucun traceur" to "Pas de publicité, pas de statistiques d'usage, pas de compte. L'application ne contient aucun SDK de suivi.",
                "Données locales" to "Vos réglages, configurations, compositions, photos choisies et listes restent sur ce téléphone (stockage privé de l'application). Les clés d'API sont chiffrées.",
                "Ce qui part sur le réseau" to "• Open-Meteo : coordonnées de la ville (ou position approximative) pour la météo.\n• Les services que vous configurez vous-même (clé d'API saisie dans un écran de fonctionnalité) : uniquement les requêtes nécessaires à cette fonctionnalité.\nRien d'autre n'est envoyé.",
                "Autorisations" to "Toutes facultatives et révocables à tout moment dans Réglages › Autorisations.",
            )
        }
        item { SectionHeader("À propos") }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                KeyValueRow("Application", "GLASS Widgets")
                KeyValueRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                KeyValueRow("Données météo", "Open-Meteo.com (CC BY 4.0)")
            }
        }
    }
}

@Composable
private fun InfoCard(vararg blocks: Pair<String, String>) {
    val t = Glass.tokens
    GlassCard(Modifier.fillMaxWidth()) {
        blocks.forEachIndexed { i, (title, body) ->
            if (i > 0) Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleSmall, color = t.onGlass)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = t.onGlassSecondary, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
