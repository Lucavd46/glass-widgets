package com.glass.widgets.feature.jarvis

import com.glass.widgets.core.contracts.CourseItem
import com.glass.widgets.core.contracts.DepartureItem
import com.glass.widgets.core.weather.WeatherSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class JarvisAssistantTest {
    private val paris = ZoneId.of("Europe/Paris")
    private val now = ZonedDateTime.of(2026, 3, 10, 10, 0, 0, 0, paris).toInstant().toEpochMilli()

    private class FakeEnv : JarvisEnvironment {
        var courses = emptyList<CourseItem>()
        var deps = emptyList<DepartureItem>()
        val reminders = mutableListOf<ReminderEntity>()
        var aiCalls = 0
        var ai: AiResult = AiResult.NotConfigured
        override suspend fun weather(): Pair<WeatherSnapshot?, String?> = null to "La météo n'est pas configurée."
        override suspend fun courses(limit: Int) = courses.take(limit)
        override suspend fun departures(limit: Int) = deps.take(limit)
        override suspend fun briefing() = BriefingText("Bonjour", emptyList(), emptyList())
        override suspend fun openReminders() = reminders.toList()
        override suspend fun addReminder(text: String, dueMillis: Long?) =
            ReminderEntity(reminders.size + 1L, text, dueMillis, 0).also { reminders += it }
        override suspend fun installedApps() = listOf(AppTarget("Spotify", "com.spotify.music"), AppTarget("Google Maps", "com.google.android.apps.maps"), AppTarget("Météo", "com.sec.weather"))
        override suspend fun askAi(question: String): AiResult { aiCalls++; return ai }
    }

    private val env = FakeEnv()
    private val assistant = JarvisAssistant(env, paris) { now }
    private val parser = CommandParser(paris) { now }
    private suspend fun say(s: String) = assistant.handle(parser.parse(s))

    @Test fun reminderIsCreatedLocally() = runTest {
        val r = say("rappelle-moi d'appeler maman demain à 18h30")
        assertEquals("C'est noté : « appeler maman », demain à 18:30.", r.text)
        assertEquals(1, env.reminders.size)
        assertEquals(0, env.aiCalls)
        assertTrue(say("quels sont mes rappels").text.startsWith("Vous avez 1 rappel :"))
    }

    @Test fun emptyStatesWithoutData() = runTest {
        assertTrue(say("mon prochain cours").text.contains("Aucun cours"))
        assertTrue(say("prochain tram").text.contains("Aucun passage"))
        assertEquals("La météo n'est pas configurée.", say("quel temps fait-il").text)
        assertEquals("Vous n'avez aucun rappel en cours.", say("mes rappels").text)
        assertEquals("Bonjour. Rien de prévu pour l'instant.", say("ma journée").text)
    }

    @Test fun courseAndDeparturesAreLabelled() = runTest {
        env.courses = listOf(CourseItem("Réseaux", "Amphi 8", now + 3_600_000L, now + 7_200_000L))
        assertEquals("Prochain cours : « Réseaux », aujourd'hui à 11:00, salle Amphi 8.", say("c'est quand mon prochain cours").text)
        env.deps = listOf(DepartureItem("T1", "Nancy Gare", "Vandœuvre", now + 5 * 60_000L, false), DepartureItem("2", "Nancy Gare", "Pulnoy", now + 9 * 60_000L, true))
        val t = say("prochain bus").text
        assertTrue(t.contains("Ligne T1 vers Vandœuvre à Nancy Gare : dans 5 min (horaire théorique)."))
        assertTrue(t.contains("dans 9 min (temps réel)."))
    }

    @Test fun openApp() = runTest {
        val r = say("ouvre spotify")
        assertEquals("com.spotify.music", r.openPackage)
        assertEquals("com.google.android.apps.maps", say("lance maps").openPackage)
        assertEquals("com.sec.weather", say("ouvre meteo").openPackage) // accents ignorés
        assertNull(say("ouvre TikTok").openPackage)
    }

    @Test fun freeQuestionUsesAiOnlyIfConfigured() = runTest {
        val r = say("Qui a peint la Joconde ?")
        assertEquals(1, env.aiCalls)
        assertFalse(r.usedAi)
        assertTrue(r.text.contains("Réglages IA"))
        env.ai = AiResult.Answer("Léonard de Vinci.")
        val ok = say("Qui a peint la Joconde ?")
        assertTrue(ok.usedAi)
        assertEquals("Léonard de Vinci.", ok.text)
        env.ai = AiResult.Offline
        assertTrue(say("Pourquoi le ciel est bleu ?").text.contains("Pas de connexion"))
    }

    @Test fun findAppTolerance() {
        val apps = listOf(AppTarget("Samsung Notes", "a"), AppTarget("Notes", "b"))
        assertEquals("b", JarvisAssistant.findApp(apps, "notes")!!.packageName) // égalité exacte prioritaire
        assertEquals("a", JarvisAssistant.findApp(apps, "samsung")!!.packageName)
        assertNull(JarvisAssistant.findApp(apps, "x"))
    }

    @Test fun shortcutUrlValidation() {
        assertEquals("https://arche.univ-lorraine.fr", JarvisShortcuts.normalizeUrl("arche.univ-lorraine.fr"))
        assertEquals("http://exemple.org/a", JarvisShortcuts.normalizeUrl("http://exemple.org/a"))
        assertNull(JarvisShortcuts.normalizeUrl("pas une adresse"))
        assertNull(JarvisShortcuts.normalizeUrl("localhost"))
    }
}
