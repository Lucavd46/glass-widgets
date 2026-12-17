package com.glass.widgets.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glass.widgets.core.ui.theme.Glass

/** Champ de saisie « verre » en pilule (recherche, renommage…). Bouton d'effacement accessible. */
@Composable
fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
) {
    val t = Glass.tokens
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .defaultMinSize(minHeight = t.minTouch)
            .clip(shape)
            .background(t.glassFillStrong)
            .border(1.dp, t.rimLight.copy(alpha = 0.6f), shape)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, null, tint = t.onGlassSecondary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
            if (value.isEmpty()) Text(placeholder, color = t.onGlassSecondary, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = t.onGlass),
                cursorBrush = SolidColor(t.accent),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(onAny = { onImeAction?.invoke() }),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = placeholder },
            )
        }
        if (value.isNotEmpty()) {
            GlassIconButton(Icons.Filled.Close, "Effacer", { onValueChange("") }, size = 44.dp, filled = Color.Transparent, tint = t.onGlassSecondary)
        } else Spacer(Modifier.width(12.dp))
    }
}

/** Ligne avec interrupteur : toute la ligne est la zone tactile (≥ minTouch), rôle Switch pour TalkBack. */
@Composable
fun GlassSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val t = Glass.tokens
    Row(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = t.minTouch)
            .clip(RoundedCornerShape(t.radiusSmall))
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { stateDescription = if (checked) "Activé" else "Désactivé" }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = t.onGlass)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = t.onGlassSecondary)
        }
        Spacer(Modifier.width(12.dp))
        GlassToggle(checked)
    }
}

/** Interrupteur visuel en pilule (purement décoratif : l'état est porté par la ligne parente). */
@Composable
fun GlassToggle(checked: Boolean) {
    val t = Glass.tokens
    Box(
        Modifier
            .size(width = 54.dp, height = 32.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) t.accent else t.glassFillStrong)
            .border(1.dp, t.rimLight.copy(alpha = 0.6f), RoundedCornerShape(50))
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color.White))
    }
}

/** Barre haute des écrans secondaires : bouton retour rond + titre. */
@Composable
fun GlassTopBar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    val t = Glass.tokens
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
            Spacer(Modifier.width(12.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = t.onGlass, modifier = Modifier.weight(1f).semantics { heading() },
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/**
 * Boîte de dialogue « verre » lisible : panneau presque opaque (le flou derrière une fenêtre de dialogue
 * n'est pas garanti) avec liseré lumineux.
 */
@Composable
fun GlassDialog(onDismiss: () -> Unit, title: String, content: @Composable ColumnScope.() -> Unit, buttons: @Composable RowScope.() -> Unit) {
    val t = Glass.tokens
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(t.radiusLarge)
        val panel = t.glassFillStrong.compositeOver(t.backgroundAlt.copy(alpha = 1f))
        Column(
            Modifier
                .padding(24.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .glass(shape, panel, t.rimLight, t.rimDark, elevation = 24.dp)
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = t.onGlass, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(10.dp))
            content()
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically, content = buttons)
        }
    }
}

/** Confirmation d'une action destructive. */
@Composable
fun GlassConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) {
    val t = Glass.tokens
    GlassDialog(onDismiss, title, content = {
        Text(message, style = MaterialTheme.typography.bodyLarge, color = t.onGlassSecondary)
    }) {
        GlassButton("Annuler", onDismiss, primary = false)
        GlassButton(confirmLabel, { onConfirm(); onDismiss() }, color = if (destructive) t.danger else null)
    }
}
