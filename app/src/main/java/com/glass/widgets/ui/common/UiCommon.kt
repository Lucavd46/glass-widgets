package com.glass.widgets.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.glass.widgets.app.LiveWidgetPreview
import com.glass.widgets.core.glance.dpSize
import com.glass.widgets.core.model.WidgetSizeClass
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.style.WidgetStyle
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassDialog
import com.glass.widgets.core.ui.theme.Glass
import com.glass.widgets.ui.UiServices
import kotlinx.coroutines.launch

/** Services de l'UI fournis par la racine (réels dans l'app, factices dans les tests). */
val LocalUiServices = staticCompositionLocalOf<UiServices> { error("UiServices non fourni") }

/** Messages courts (snackbar) affichés par la racine de l'app. */
val LocalSnackbar = staticCompositionLocalOf { SnackbarHostState() }

/** Rendu d'aperçu de widget. Remplaçable dans les tests (le rendu Glance réel n'a pas de sens sous Robolectric). */
fun interface WidgetPreviewRenderer {
    @Composable
    fun Render(type: WidgetType, style: WidgetStyle, sizeClass: WidgetSizeClass, builderLayoutId: Long?, settings: Map<String, String>, modifier: Modifier)
}

val RealWidgetPreview = WidgetPreviewRenderer { type, style, sizeClass, layoutId, settings, modifier ->
    LiveWidgetPreview(type, style, sizeClass, modifier, settings = settings, builderLayoutId = layoutId)
}

/** Substitut neutre (tests) : cadre vide de la bonne taille, avec la même description accessible. */
val PlaceholderWidgetPreview = WidgetPreviewRenderer { type, _, sizeClass, _, _, modifier ->
    Box(
        modifier.size(sizeClass.dpSize).clip(RoundedCornerShape(24.dp)).background(Glass.tokens.glassFill)
            .semantics { contentDescription = "Aperçu du widget ${type.title}, format ${sizeClass.label}" },
    )
}

val LocalWidgetPreview = compositionLocalOf { RealWidgetPreview }

@Composable
fun WidgetPreview(
    type: WidgetType,
    style: WidgetStyle,
    sizeClass: WidgetSizeClass,
    modifier: Modifier = Modifier,
    builderLayoutId: Long? = null,
    settings: Map<String, String> = emptyMap(),
) {
    // Cadre centré : les aperçus gardent leurs vraies proportions de cellule.
    Box(modifier, contentAlignment = Alignment.Center) {
        LocalWidgetPreview.current.Render(type, style, sizeClass, builderLayoutId, settings, Modifier)
    }
}

/**
 * Pose d'un widget sur l'écran d'accueil : demande au lanceur, ou affiche la marche à suivre One UI
 * si l'épinglage n'est pas pris en charge.
 */
class PinController internal constructor(
    private val services: UiServices,
    private val snackbar: SnackbarHostState,
    private val launch: (suspend () -> Unit) -> Unit,
    private val showHelp: (String) -> Unit,
) {
    fun pin(type: WidgetType, savedConfigId: Long? = null, builderLayoutId: Long? = null, label: String = type.title) {
        val ok = services.isPinSupported() && services.requestPin(type, savedConfigId, builderLayoutId)
        if (ok) launch { snackbar.showSnackbar("Confirmez l'ajout de « $label » dans la fenêtre de l'écran d'accueil.") }
        else showHelp(label)
    }
}

@Composable
fun rememberPinController(): PinController {
    val services = LocalUiServices.current
    val snackbar = LocalSnackbar.current
    val scope = rememberCoroutineScope()
    var helpFor by remember { mutableStateOf<String?>(null) }
    helpFor?.let { label -> PinHelpDialog(label) { helpFor = null } }
    return remember(services, snackbar) {
        PinController(services, snackbar, { block -> scope.launch { block() } }, { helpFor = it })
    }
}

/** Marche à suivre manuelle (One UI) lorsque le lanceur ne prend pas en charge l'ajout depuis l'app. */
@Composable
fun PinHelpDialog(label: String, onDismiss: () -> Unit) {
    val t = Glass.tokens
    GlassDialog(onDismiss, "Ajouter « $label »", content = {
        Text("Votre écran d'accueil ne permet pas l'ajout direct depuis l'application. Faites-le en quelques gestes :",
            style = MaterialTheme.typography.bodyLarge, color = t.onGlassSecondary)
        Spacer(Modifier.height(12.dp))
        listOf(
            "Faites un appui long sur un espace vide de l'écran d'accueil.",
            "Touchez « Widgets ».",
            "Cherchez « GLASS Widgets » puis choisissez « $label ».",
            "Touchez « Ajouter », ou faites glisser le widget à l'endroit voulu.",
        ).forEachIndexed { i, s ->
            Text("${i + 1}. $s", style = MaterialTheme.typography.bodyLarge, color = t.onGlass, modifier = Modifier.padding(vertical = 4.dp))
        }
    }) {
        GlassButton("Compris", onDismiss)
    }
}

/** Petit bloc d'information centré (ex. liste vide dans une section). */
@Composable
fun InlineNote(text: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 6.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Glass.tokens.onGlassSecondary, textAlign = TextAlign.Start)
    }
}
