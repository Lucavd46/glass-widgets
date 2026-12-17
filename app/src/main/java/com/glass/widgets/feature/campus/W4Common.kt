package com.glass.widgets.feature.campus

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.Glass

/** Utilitaires partagés par les fonctionnalités W4 (campus, colis, transport, JARVIS). */
object W4Notify {
    const val CHANNEL_CAMPUS = "w4_campus"
    const val CHANNEL_PARCEL = "w4_parcel"
    const val CHANNEL_JARVIS = "w4_jarvis"
    const val CHANNEL_JARVIS_REMINDERS = "w4_jarvis_reminders"

    fun canNotify(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        listOf(
            NotificationChannel(CHANNEL_CAMPUS, "Smart Campus — devoirs et examens", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_PARCEL, "Parcel Tracker — suivi des colis", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_JARVIS, "JARVIS — briefing du matin", NotificationManager.IMPORTANCE_DEFAULT),
            NotificationChannel(CHANNEL_JARVIS_REMINDERS, "JARVIS — rappels", NotificationManager.IMPORTANCE_HIGH),
        ).forEach { nm.createNotificationChannel(it) }
    }

    /**
     * Publie une notification si la permission est accordée. Refus → rien (fonctionnalité dégradée, pas de crash).
     * @return true si la notification a été publiée.
     */
    fun notify(context: Context, channel: String, id: Int, title: String, text: String, contentIntent: Intent?): Boolean {
        if (!canNotify(context)) return false
        ensureChannels(context)
        val pi = contentIntent?.let {
            PendingIntent.getActivity(context, id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull() ?: text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .apply { if (pi != null) setContentIntent(pi) }
            .build()
        return runCatching { NotificationManagerCompat.from(context).notify(id, n); true }.getOrDefault(false)
    }
}

/** Barre haute commune : bouton retour (TalkBack « Retour ») + titre. */
@Composable
fun W4TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, "Retour", onBack)
        Spacer(Modifier.width(12.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Glass.tokens.onGlass, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
fun W4Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    val t = Glass.tokens
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType),
        modifier = modifier.fillMaxWidth(),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = t.onGlass, unfocusedTextColor = t.onGlass,
            focusedLabelColor = t.onGlass, unfocusedLabelColor = t.onGlassSecondary,
            focusedBorderColor = t.accent, unfocusedBorderColor = t.rimLight,
            cursorColor = t.accent,
        ),
    )
}

@Composable
fun W4Text(text: String, secondary: Boolean = false, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text, style = style, color = if (secondary) Glass.tokens.onGlassSecondary else Glass.tokens.onGlass, modifier = modifier)
}
