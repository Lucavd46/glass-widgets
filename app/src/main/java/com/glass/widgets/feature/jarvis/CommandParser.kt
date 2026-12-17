package com.glass.widgets.feature.jarvis

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

sealed interface JarvisCommand {
    data class AddReminder(val text: String, val dueMillis: Long?) : JarvisCommand
    data object Weather : JarvisCommand
    data object NextCourse : JarvisCommand
    data object MyDay : JarvisCommand
    data object NextDeparture : JarvisCommand
    data object Reminders : JarvisCommand
    data class OpenApp(val name: String) : JarvisCommand
    data class Free(val question: String) : JarvisCommand
    data object Empty : JarvisCommand
}

/** Analyse locale (sans IA) des commandes vocales ou écrites en français. */
class CommandParser(private val zone: ZoneId = ZoneId.systemDefault(), private val clock: () -> Long = System::currentTimeMillis) {

    fun parse(raw: String): JarvisCommand {
        val text = raw.trim().replace('’', '\'').replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return JarvisCommand.Empty
        val t = text.lowercase().removePrefix("jarvis").trim(' ', ',', '.')

        REMINDER.find(t)?.let { m -> return parseReminder(text.substring(text.lowercase().indexOf(m.value) + m.value.length)) }

        OPEN.matchEntire(t)?.let { m ->
            val name = m.groupValues[2].trim(' ', '.', '!', '?')
            if (name.isNotEmpty()) return JarvisCommand.OpenApp(name)
        }
        return when {
            Regex("\\b(prochain|prochains|prochaine)s? (bus|tram|tramway|passage)").containsMatchIn(t) || Regex("\\bquand passe\\b").containsMatchIn(t) -> JarvisCommand.NextDeparture
            Regex("(prochain cours|j'ai cours|mon cours|quel cours|quelle salle|cours suivant)").containsMatchIn(t) -> JarvisCommand.NextCourse
            Regex("(météo|meteo|quel temps|va-t-il pleuvoir|va pleuvoir|il fait (froid|chaud|beau)|température|parapluie)").containsMatchIn(t) -> JarvisCommand.Weather
            Regex("(mes rappels|liste des rappels|quels rappels)").containsMatchIn(t) -> JarvisCommand.Reminders
            Regex("(ma journée|mon programme|programme du jour|briefing|résumé|qu'est-ce que j'ai aujourd'hui|mon agenda|ma journee)").containsMatchIn(t) -> JarvisCommand.MyDay
            else -> JarvisCommand.Free(text)
        }
    }

    /** « appeler maman à 18 h 30 », « demain acheter du pain », « dans 20 minutes sortir le linge ». */
    fun parseReminder(rest: String): JarvisCommand.AddReminder {
        var body = " " + rest.trim() + " "
        val now = Instant.ofEpochMilli(clock()).atZone(zone)
        var date: LocalDate? = null
        var time: LocalTime? = null
        var relative: Long? = null

        fun cut(r: Regex, onMatch: (MatchResult) -> Unit) {
            r.find(body.lowercase())?.let { m -> onMatch(m); body = body.removeRange(m.range).let { " $it " } }
        }

        cut(Regex(" dans (\\d+|une?|deux|trois|quatre|cinq|dix|quinze|vingt|trente) ?(minutes?|min|heures?|h)\\b")) { m ->
            val n = number(m.groupValues[1])
            relative = if (m.groupValues[2].startsWith("h")) n * 3_600_000L else n * 60_000L
        }
        cut(Regex(" (après-demain|apres-demain|après demain)\\b")) { date = now.toLocalDate().plusDays(2) }
        cut(Regex(" demain( matin| après-midi| soir)?\\b")) { m ->
            date = now.toLocalDate().plusDays(1)
            when (m.groupValues[1].trim()) { "matin" -> time = LocalTime.of(9, 0); "après-midi" -> time = LocalTime.of(14, 0); "soir" -> time = LocalTime.of(19, 0) }
        }
        cut(Regex(" (aujourd'hui|tout à l'heure)\\b")) { date = now.toLocalDate() }
        cut(Regex(" ce (matin|midi|soir|après-midi)\\b")) { m ->
            date = now.toLocalDate()
            time = when (m.groupValues[1]) { "matin" -> LocalTime.of(9, 0); "midi" -> LocalTime.NOON; "après-midi" -> LocalTime.of(14, 0); else -> LocalTime.of(19, 0) }
        }
        cut(Regex(" (lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)( prochain)?\\b")) { m ->
            val dow = DAYS.getValue(m.groupValues[1])
            date = now.toLocalDate().with(TemporalAdjusters.next(dow))
        }
        cut(Regex(" (à|a|vers|pour) midi\\b")) { time = LocalTime.NOON }
        cut(Regex(" (à|a|vers|pour) minuit\\b")) { time = LocalTime.MIDNIGHT }
        cut(Regex(" (?:à|a|vers|pour) (\\d{1,2}) ?(?:h|heures?|:) ?(\\d{2})?(?: ?min(?:utes?)?)?\\b")) { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && min in 0..59) time = LocalTime.of(h, min)
        }
        if (time == null) cut(Regex(" (\\d{1,2})[h:](\\d{2})?\\b")) { m ->
            val h = m.groupValues[1].toInt(); val min = m.groupValues[2].toIntOrNull() ?: 0
            if (h in 0..23 && min in 0..59) time = LocalTime.of(h, min)
        }

        val text = body.trim().trim(',', '.', '!', ' ', ':', ';').replace(Regex("\\s+"), " ")
            .replace(Regex("^(de |d'|que |qu'|à )", RegexOption.IGNORE_CASE), "")
            .replace(Regex(" (à|a|de|pour)$", RegexOption.IGNORE_CASE), "")
            .trim().ifEmpty { "Rappel" }

        val due: Long? = when {
            relative != null -> clock() + relative!!
            date != null || time != null -> {
                val d = date ?: now.toLocalDate()
                val tm = time ?: LocalTime.of(9, 0)
                var z = ZonedDateTime.of(d, tm, zone)
                // heure seule déjà passée aujourd'hui → demain
                if (date == null && !z.isAfter(now)) z = z.plusDays(1)
                z.toInstant().toEpochMilli()
            }
            else -> null
        }
        return JarvisCommand.AddReminder(text, due)
    }

    private fun number(s: String): Long = s.toLongOrNull() ?: when (s) {
        "un", "une" -> 1; "deux" -> 2; "trois" -> 3; "quatre" -> 4; "cinq" -> 5; "dix" -> 10; "quinze" -> 15; "vingt" -> 20; "trente" -> 30
        else -> 1
    }

    companion object {
        private val REMINDER = Regex("(rappelle[- ]moi|rappelle moi|fais-moi penser|fais moi penser|n'oublie pas|ajoute un rappel|crée un rappel|nouveau rappel)( de | d'| que | qu'| pour |:| )?")
        private val OPEN = Regex("^(ouvre|ouvrir|lance|lancer|démarre|démarrer)(?: moi)? (?:l'application |l'appli |l'app |application |appli )?(.+)$")
        private val DAYS = mapOf(
            "lundi" to DayOfWeek.MONDAY, "mardi" to DayOfWeek.TUESDAY, "mercredi" to DayOfWeek.WEDNESDAY, "jeudi" to DayOfWeek.THURSDAY,
            "vendredi" to DayOfWeek.FRIDAY, "samedi" to DayOfWeek.SATURDAY, "dimanche" to DayOfWeek.SUNDAY,
        )
    }
}
