package com.glass.widgets.feature.jarvis

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.model.WidgetType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Actions intégrées utilisables comme raccourcis personnalisés (type ACTION). */
enum class JarvisAction(val label: String, val emoji: String) {
    VOICE("Parler à JARVIS", "🎙️"),
    MY_DAY("Lire ma journée", "🗓️"),
    ALARMS("Alarmes", "⏰"),
}

object JarvisShortcuts {
    const val KIND_APP = "APP"
    const val KIND_URL = "URL"
    const val KIND_ACTION = "ACTION"

    fun emoji(s: ShortcutEntity): String = when (s.kind) {
        KIND_APP -> "📱"
        KIND_URL -> "🔗"
        else -> runCatching { JarvisAction.valueOf(s.target).emoji }.getOrDefault("⭐")
    }

    /** Adresse web acceptée pour un raccourci : http(s) uniquement (ajoute https:// si absent). */
    fun normalizeUrl(raw: String): String? {
        val t = raw.trim()
        if (t.isEmpty() || ' ' in t) return null
        val u = if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
        return u.takeIf { Regex("^https?://[^/\\s]+\\.[^/\\s]+.*$", RegexOption.IGNORE_CASE).matches(it) }
    }

    /** Intent à lancer pour un raccourci ; null si la cible n'existe plus (appli désinstallée…). */
    fun intent(context: Context, s: ShortcutEntity): Intent? = when (s.kind) {
        KIND_APP -> JarvisApps.launchIntent(context, s.target)
        KIND_URL -> Intent(Intent.ACTION_VIEW, Uri.parse(s.target)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        KIND_ACTION -> when (runCatching { JarvisAction.valueOf(s.target) }.getOrNull()) {
            JarvisAction.VOICE -> JarvisVoiceActivity.intent(context)
            JarvisAction.MY_DAY -> JarvisVoiceActivity.intent(context, query = "ma journée")
            JarvisAction.ALARMS -> Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            null -> null
        }
        else -> null
    }

    suspend fun add(context: Context, label: String, kind: String, target: String) = withContext(Dispatchers.IO) {
        val dao = JarvisDatabase.get(context).dao()
        val pos = (dao.shortcuts().maxOfOrNull { it.position } ?: -1) + 1
        dao.upsertShortcut(ShortcutEntity(label = label.trim().ifEmpty { target }, kind = kind, target = target, position = pos))
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
    }

    suspend fun delete(context: Context, id: Long) = withContext(Dispatchers.IO) {
        JarvisDatabase.get(context).dao().deleteShortcut(id)
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
    }
}
