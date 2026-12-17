package com.glass.widgets.feature.focus.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassChip
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass

/** Squelette commun des écrans W2 : fond verre, barre haute avec retour, liste défilante. */
@Composable
fun W2Screen(
    title: String,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    val t = Glass.tokens
    GlassBackdrop {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
                Spacer(Modifier.width(14.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = t.onGlass,
                    modifier = Modifier.weight(1f).semantics { heading() })
                actions()
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
    }
}

/**
 * Sélecteur de l'instance de widget posée dont on règle les paramètres.
 * Renvoie l'id sélectionné (ou null si aucune instance n'est posée).
 */
@Composable
fun W2InstancePicker(type: WidgetType, initial: Int?, onSelected: (Int?) -> Unit) {
    val context = LocalContext.current
    var ids by remember { mutableStateOf<List<Int>>(emptyList()) }
    var selected by remember { mutableStateOf(initial) }
    LaunchedEffect(type) {
        ids = WidgetUpdater.instanceIds(context, type).toList().sorted()
        if (selected == null) selected = ids.firstOrNull()
        onSelected(selected)
    }
    val t = Glass.tokens
    if (ids.size > 1) {
        Text("Widget à régler", style = MaterialTheme.typography.labelLarge, color = t.onGlassSecondary)
        Spacer(Modifier.width(4.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ids) { id ->
                GlassChip("Widget n°${ids.indexOf(id) + 1}", selected = id == selected, onClick = { selected = id; onSelected(id) })
            }
        }
    }
}

@Composable
fun W2ConfirmDialog(title: String, message: String, confirmLabel: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val t = Glass.tokens
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirmLabel, color = t.danger) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        containerColor = t.backgroundAlt,
        titleContentColor = t.onGlass,
        textContentColor = t.onGlassSecondary,
    )
}

@Composable
fun W2TextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    number: Boolean = false,
    singleLine: Boolean = true,
) {
    val t = Glass.tokens
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label) }, singleLine = singleLine,
        modifier = modifier.fillMaxWidth(),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = t.onGlass, unfocusedTextColor = t.onGlass,
            focusedBorderColor = t.accent, unfocusedBorderColor = t.rimLight,
            focusedLabelColor = t.accent, unfocusedLabelColor = t.onGlassSecondary, cursorColor = t.accent,
        ),
    )
}

@Composable
fun W2Label(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Glass.tokens.onGlassSecondary, modifier = modifier)
}
