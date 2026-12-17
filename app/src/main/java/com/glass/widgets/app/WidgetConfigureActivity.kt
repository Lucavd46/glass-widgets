package com.glass.widgets.app

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.glass.widgets.core.data.AppSettings
import com.glass.widgets.core.ui.theme.GlassTheme
import com.glass.widgets.studio.StudioTarget
import com.glass.widgets.studio.WidgetStudioScreen

/**
 * Configuration d'une instance, lancée par le launcher : à l'ajout du widget, ou depuis One UI
 * (appui long sur le widget › Paramètres, grâce à `reconfigurable`).
 *
 * La configuration est facultative (`configuration_optional`) : le résultat OK est renvoyé dès l'ouverture,
 * le widget est donc posé même si l'utilisateur quitte sans enregistrer. Enregistrer met à jour l'instance et ferme.
 */
class WidgetConfigureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        enableEdgeToEdge()
        val prefs = AppContainer.get(this).preferences
        setContent {
            val s by prefs.settings.collectAsState(initial = AppSettings())
            GlassTheme(
                themeMode = s.themeMode,
                accent = Color(s.accentColor.toInt()),
                textScale = s.textScale,
                highContrast = s.highContrast,
                reduceMotion = s.reduceMotion,
                largeTouch = s.largeTouchTargets,
            ) {
                WidgetStudioScreen(StudioTarget.Instance(appWidgetId), onBack = { finish() })
            }
        }
    }
}
