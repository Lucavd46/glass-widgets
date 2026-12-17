package com.glass.widgets.feature.dripr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.glass.widgets.core.ui.components.GlassBackdrop
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass
import java.io.File

/** Composants Compose partagés par les écrans W3. */
object W3Ui {

    /** Squelette d'écran : fond, barre haute avec retour, contenu défilant. */
    @Composable
    fun Screen(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, scroll: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
        GlassBackdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
                    Spacer(Modifier.width(12.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, color = Glass.tokens.onGlass, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    actions()
                }
                val m = Modifier.fillMaxSize().padding(horizontal = 16.dp)
                Column(if (scroll) m.verticalScroll(rememberScrollState()) else m) {
                    content()
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    /** Vignette photo (fichier privé) ou pastille couleur + emoji. */
    @Composable
    fun Thumb(path: String?, color: Int, emoji: String, description: String, size: Dp = 56.dp, modifier: Modifier = Modifier) {
        val shape = RoundedCornerShape(size * 0.24f)
        Box(
            modifier.size(size).clip(shape).background(Color(color)).border(1.dp, Color.White.copy(alpha = 0.25f), shape)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            if (path != null && File(path).exists()) {
                AsyncImage(model = File(path), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else Text(emoji, fontSize = (size.value * 0.42f).sp)
        }
    }

    @Composable
    fun Swatch(color: Int, label: String, selected: Boolean, onClick: () -> Unit, size: Dp = 40.dp) {
        val t = Glass.tokens
        Box(
            Modifier.size(maxOf(size, t.minTouch)).clip(RoundedCornerShape(50))
                .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label + if (selected) " (sélectionnée)" else "" },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(size).clip(RoundedCornerShape(50)).background(Color(color))
                    .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.3f), RoundedCornerShape(50))
            )
        }
    }

    @Composable
    fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, keyboard: KeyboardType = KeyboardType.Text, singleLine: Boolean = true) {
        val t = Glass.tokens
        OutlinedTextField(
            value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = t.onGlass, unfocusedTextColor = t.onGlass, focusedLabelColor = t.onGlass, unfocusedLabelColor = t.onGlassSecondary,
                focusedBorderColor = t.accent, unfocusedBorderColor = t.rimLight,
            ),
        )
    }

    @Composable
    fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, sub: String? = null) {
        val t = Glass.tokens
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = t.minTouch).toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, color = t.onGlass, style = MaterialTheme.typography.bodyLarge)
                if (sub != null) Text(sub, color = t.onGlassSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    fun Flow(content: @Composable () -> Unit) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }

    @Composable
    fun Caption(text: String, modifier: Modifier = Modifier) =
        Text(text, color = Glass.tokens.onGlassSecondary, style = MaterialTheme.typography.bodySmall, modifier = modifier)

    @Composable
    fun Body(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) =
        Text(text, color = Glass.tokens.onGlass, style = MaterialTheme.typography.bodyMedium, modifier = modifier, maxLines = maxLines, overflow = TextOverflow.Ellipsis)

    @Composable
    fun Title(text: String, modifier: Modifier = Modifier) =
        Text(text, color = Glass.tokens.onGlass, style = MaterialTheme.typography.titleMedium, modifier = modifier)

    val CardPadding = PaddingValues(16.dp)
}
