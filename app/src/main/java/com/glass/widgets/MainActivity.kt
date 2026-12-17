package com.glass.widgets

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.glass.widgets.ui.AppUiServices
import com.glass.widgets.ui.UiServices
import com.glass.widgets.ui.shell.DeepLink
import com.glass.widgets.ui.shell.GlassAppRoot

/**
 * Activité unique : navigation à 5 onglets, présentation au premier lancement,
 * liens profonds depuis les widgets (écran de fonctionnalité ou Widget Studio d'une instance).
 */
class MainActivity : ComponentActivity() {
    private var pendingDeepLink by mutableStateOf<DeepLink?>(null)
    private lateinit var services: UiServices
    private var lastDark: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySystemBars(dark = true)
        services = AppUiServices(this)
        // Au premier démarrage seulement : après une recréation (rotation), la navigation est déjà restaurée.
        if (savedInstanceState == null) pendingDeepLink = DeepLink.from(intent)
        setContent {
            GlassAppRoot(
                services = services,
                pendingDeepLink = pendingDeepLink,
                onDeepLinkConsumed = { pendingDeepLink = null },
                onDarkThemeResolved = ::applySystemBars,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        DeepLink.from(intent)?.let { pendingDeepLink = it }
    }

    /** Bord à bord, icônes de barres système adaptées au thème effectif de l'app. */
    private fun applySystemBars(dark: Boolean) {
        if (lastDark == dark) return
        lastDark = dark
        val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
