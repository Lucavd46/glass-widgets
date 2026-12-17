package com.glass.widgets.feature.drops

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.feature.dripr.W3Ui
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/** Champ date + heure accessible (deux boutons ouvrant les sélecteurs Material 3, aucun geste complexe). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateTimeField(millis: Long, onChange: (Long) -> Unit, label: String) {
    val zone = ZoneId.systemDefault()
    val zdt = Instant.ofEpochMilli(millis).atZone(zone)
    var dateOpen by remember { mutableStateOf(false) }
    var timeOpen by remember { mutableStateOf(false) }
    W3Ui.Caption(label)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassButton("📅 ${TimeFormat.shortDay(millis)}", { dateOpen = true }, Modifier.weight(1f), primary = false)
        GlassButton("🕒 ${TimeFormat.hm(millis)}", { timeOpen = true }, Modifier.weight(1f), primary = false)
    }
    if (dateOpen) {
        val state = rememberDatePickerState(initialSelectedDateMillis = zdt.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { dateOpen = false },
            confirmButton = {
                TextButton({
                    state.selectedDateMillis?.let { sel ->
                        val d: LocalDate = Instant.ofEpochMilli(sel).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(d.atTime(zdt.toLocalTime()).atZone(zone).toInstant().toEpochMilli())
                    }
                    dateOpen = false
                }) { Text("Valider") }
            },
            dismissButton = { TextButton({ dateOpen = false }) { Text("Annuler") } },
        ) { DatePicker(state) }
    }
    if (timeOpen) {
        val state = rememberTimePickerState(zdt.hour, zdt.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { timeOpen = false },
            confirmButton = {
                TextButton({
                    onChange(zdt.toLocalDate().atTime(LocalTime.of(state.hour, state.minute)).atZone(zone).toInstant().toEpochMilli())
                    timeOpen = false
                }) { Text("Valider") }
            },
            dismissButton = { TextButton({ timeOpen = false }) { Text("Annuler") } },
            text = { TimePicker(state) },
        )
    }
}

/** Carte d'état des notifications : demande la permission, ou explique le mode dégradé si refusée. */
@Composable
fun NotificationPermissionCard() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(W3Reminders.canNotify(context)) }
    var refused by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = W3Reminders.canNotify(context); refused = !ok
    }
    if (granted) return
    GlassCard(Modifier.fillMaxWidth(), contentPadding = W3Ui.CardPadding) {
        W3Ui.Title("Notifications désactivées")
        W3Ui.Caption(if (refused) "Permission refusée : les rappels restent planifiés mais ne s'afficheront pas. Vous pouvez l'activer dans les réglages."
            else "Autorisez les notifications pour recevoir les rappels avant l'événement.")
        Spacer(Modifier.height(8.dp))
        if (!refused) GlassButton("Autoriser les notifications", { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
        else GlassButton("Ouvrir les réglages de notifications", {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, Modifier.fillMaxWidth(), primary = false)
    }
    Spacer(Modifier.height(10.dp))
}
