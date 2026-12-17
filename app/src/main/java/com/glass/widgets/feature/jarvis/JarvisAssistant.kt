package com.glass.widgets.feature.jarvis

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.glass.widgets.app.AppContainer
import com.glass.widgets.app.WidgetUpdater
import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.security.SecretStore
import com.glass.widgets.core.util.Loadable
import com.glass.widgets.core.util.TimeFormat
import com.glass.widgets.core.weather.WeatherSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId

/** Application installée et lançable (pour « ouvre Spotify » et les raccourcis). */
data class AppTarget(val label: String, val packageName: String)

/** Réponse de JARVIS : texte affiché + lu à voix haute, et éventuellement une application à ouvrir. */
data class JarvisReply(val text: String, val openPackage: String? = null, val usedAi: Boolean = false)

/** Accès aux données réelles dont JARVIS a besoin (abstrait pour les tests). */
interface JarvisEnvironment {
    suspend fun weather(): Pair<WeatherSnapshot?, String?>
    suspend fun courses(limit: Int): List<CourseItem>
    suspend fun departures(limit: Int): List<DepartureItem>
    suspend fun briefing(): BriefingText
    suspend fun openReminders(): List<ReminderEntity>
    suspend fun addReminder(text: String, dueMillis: Long?): ReminderEntity
    suspend fun installedApps(): List<AppTarget>
    suspend fun askAi(question: String): AiResult
}

/** Exécute une commande analysée localement. Seules les questions libres peuvent partir vers l'IA (si configurée). */
class JarvisAssistant(
    private val env: JarvisEnvironment,
    private val zone: ZoneId = ZoneId.systemDefault(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun handle(command: JarvisCommand): JarvisReply = when (command) {
        JarvisCommand.Empty -> JarvisReply("Je n'ai rien entendu. Réessayez en parlant près du micro.")
        is JarvisCommand.AddReminder -> {
            val r = env.addReminder(command.text, command.dueMillis)
            JarvisReply(
                if (r.dueMillis != null) "C'est noté : « ${r.text} », ${whenText(r.dueMillis)}."
                else "C'est noté : « ${r.text} » (sans heure)."
            )
        }
        JarvisCommand.Weather -> {
            val (w, note) = env.weather()
            if (w == null) JarvisReply(note ?: "Météo indisponible.")
            else {
                val today = w.daily.firstOrNull()
                val rain = w.hourly.filter { it.epochMillis in clock()..(clock() + 12 * 3_600_000L) }.maxOfOrNull { it.precipitationProbability ?: 0 }
                JarvisReply(buildString {
                    append("À ${w.city}, il fait ${w.temperature.toInt()} degrés, ${w.description.lowercase()}")
                    if (today != null) append(". Minimum ${today.min.toInt()}, maximum ${today.max.toInt()}")
                    if (rain != null && rain >= 40) append(". Risque de pluie : $rain %")
                    append('.')
                    if (note != null) append(' ').append(note)
                })
            }
        }
        JarvisCommand.NextCourse -> {
            val c = env.courses(2).firstOrNull()
            if (c == null) JarvisReply("Aucun cours à venir. Importez votre emploi du temps dans Smart Campus.")
            else {
                val now = clock()
                val prefix = if (c.startMillis <= now) "En ce moment : « ${c.title} », jusqu'à ${TimeFormat.hm(c.endMillis, zone)}"
                else "Prochain cours : « ${c.title} », ${whenText(c.startMillis)}"
                JarvisReply(prefix + (c.room?.let { ", salle $it" } ?: "") + ".")
            }
        }
        JarvisCommand.NextDeparture -> {
            val d = env.departures(3)
            if (d.isEmpty()) JarvisReply("Aucun passage trouvé. Ajoutez un arrêt favori dans Smart Transport.")
            else JarvisReply(d.joinToString(" ") { dep ->
                val min = ((dep.departureMillis - clock()) / 60_000).coerceAtLeast(0)
                "Ligne ${dep.line} vers ${dep.direction} à ${dep.stopName} : " +
                    (if (min == 0L) "maintenant" else "dans $min min") + (if (dep.realtime) " (temps réel)." else " (horaire théorique).")
            })
        }
        JarvisCommand.Reminders -> {
            val list = env.openReminders()
            if (list.isEmpty()) JarvisReply("Vous n'avez aucun rappel en cours.")
            else JarvisReply("Vous avez ${list.size} rappel${if (list.size > 1) "s" else ""} : " +
                list.take(5).joinToString(" ; ") { r -> r.text + (r.dueMillis?.let { " ${whenText(it)}" } ?: "") } + ".")
        }
        JarvisCommand.MyDay -> {
            val b = env.briefing()
            JarvisReply(if (b.isEmpty) "${b.greeting}. Rien de prévu pour l'instant." else b.speech())
        }
        is JarvisCommand.OpenApp -> {
            val app = findApp(env.installedApps(), command.name)
            if (app == null) JarvisReply("Je ne trouve pas d'application « ${command.name} » sur ce téléphone.")
            else JarvisReply("J'ouvre ${app.label}.", openPackage = app.packageName)
        }
        is JarvisCommand.Free -> {
            when (val r = env.askAi(command.question)) {
                is AiResult.Answer -> JarvisReply(r.text, usedAi = true)
                else -> JarvisReply(r.message())
            }
        }
    }

    /** « aujourd'hui à 18:30 », « demain à 09:00 », « lundi 12 à 14:00 ». */
    fun whenText(millis: Long): String {
        val d = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()
        val day = when (d) {
            today -> "aujourd'hui"
            today.plusDays(1) -> "demain"
            else -> TimeFormat.shortDay(millis, zone)
        }
        return "$day à ${TimeFormat.hm(millis, zone)}"
    }

    companion object {
        private fun key(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").lowercase().filter { it.isLetterOrDigit() }

        /** Recherche tolérante : égalité, puis préfixe, puis inclusion (sans accents ni espaces). */
        fun findApp(apps: List<AppTarget>, name: String): AppTarget? {
            val k = key(name)
            if (k.isEmpty()) return null
            return apps.firstOrNull { key(it.label) == k }
                ?: apps.firstOrNull { key(it.label).startsWith(k) }
                ?: apps.firstOrNull { k.length >= 3 && key(it.label).contains(k) }
        }
    }
}

/** Environnement réel : Room, registre des fonctionnalités, météo du socle, applications installées, IA facultative. */
class AndroidJarvisEnvironment(private val context: Context) : JarvisEnvironment {
    private val app = context.applicationContext
    private val dao get() = JarvisDatabase.get(app).dao()

    override suspend fun weather(): Pair<WeatherSnapshot?, String?> =
        when (val w = withTimeoutOrNull(12_000) { runCatching { AppContainer.get(app).weather.get() }.getOrNull() }) {
            is Loadable.Ready -> w.value to (if (w.stale) "(Données hors ligne du ${TimeFormat.shortDay(w.fetchedAt)} ${TimeFormat.hm(w.fetchedAt)}.)" else null)
            Loadable.NotConfigured -> null to "La météo n'est pas configurée : choisissez une ville dans les réglages."
            is Loadable.Error -> null to "Météo indisponible : ${w.message}."
            null -> null to "Météo indisponible."
        }

    override suspend fun courses(limit: Int) = runCatching { FeatureRegistry.courses.nextCourses(limit) }.getOrDefault(emptyList())
    override suspend fun departures(limit: Int) = runCatching { FeatureRegistry.transport.nextDepartures(limit) }.getOrDefault(emptyList())
    override suspend fun briefing() = BriefingFormatter.format(BriefingCollector.collect(app))
    override suspend fun openReminders() = withContext(Dispatchers.IO) { dao.openReminders() }
    override suspend fun addReminder(text: String, dueMillis: Long?) = JarvisReminders.add(app, text, dueMillis)
    override suspend fun installedApps() = JarvisApps.launchable(app)

    override suspend fun askAi(question: String): AiResult {
        val c = AppContainer.get(app)
        val cfg = JarvisSettings(app).ai
        if (cfg.provider == AiProvider.NONE) return AiResult.NotConfigured
        return JarvisAi(c.httpClient).ask(cfg, c.secrets.get(SecretStore.AI_API_KEY), question)
    }
}

/** Création / suppression des rappels avec planification des alarmes et mise à jour du widget. */
object JarvisReminders {
    suspend fun add(context: Context, text: String, dueMillis: Long?): ReminderEntity = withContext(Dispatchers.IO) {
        val dao = JarvisDatabase.get(context).dao()
        val r = ReminderEntity(text = text.trim().ifEmpty { "Rappel" }, dueMillis = dueMillis, createdAt = System.currentTimeMillis())
        val saved = r.copy(id = dao.upsertReminder(r))
        JarvisAlarms.scheduleReminder(context, saved)
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
        saved
    }

    suspend fun setDone(context: Context, r: ReminderEntity, done: Boolean) = withContext(Dispatchers.IO) {
        val updated = r.copy(done = done)
        JarvisDatabase.get(context).dao().upsertReminder(updated)
        if (done) JarvisAlarms.cancelReminder(context, r.id) else JarvisAlarms.scheduleReminder(context, updated)
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
    }

    suspend fun delete(context: Context, id: Long) = withContext(Dispatchers.IO) {
        JarvisAlarms.cancelReminder(context, id)
        JarvisDatabase.get(context).dao().deleteReminder(id)
        WidgetUpdater.updateType(context, WidgetType.JARVIS)
    }
}

/** Applications lançables (requête ciblée MAIN/LAUNCHER déclarée par le socle, pas QUERY_ALL_PACKAGES). */
object JarvisApps {
    suspend fun launchable(context: Context): List<AppTarget> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        runCatching {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
                .map { AppTarget(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
                .filter { it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    fun launchIntent(context: Context, packageName: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
