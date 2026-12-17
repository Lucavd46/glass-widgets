package com.glass.widgets.feature.jarvis

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.glass.widgets.core.glance.WidgetIntents
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.core.ui.components.GlassButton
import com.glass.widgets.core.ui.components.GlassCard
import com.glass.widgets.core.ui.components.GlassIconButton
import com.glass.widgets.core.ui.theme.GlassTheme
import com.glass.widgets.feature.campus.W4Field
import com.glass.widgets.feature.campus.W4Text
import kotlinx.coroutines.launch
import java.util.Locale

/** Synthèse vocale française (facultative : si le moteur est absent, la réponse reste affichée en texte). */
class JarvisSpeaker(context: Context) {
    private var ready = false
    private var pending: String? = null
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        if (status == TextToSpeech.SUCCESS) {
            val r = tts.setLanguage(Locale.FRANCE)
            ready = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            pending?.let { speak(it) }
            pending = null
        }
    }

    fun speak(text: String) {
        if (!ready) { pending = text; return }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    fun stop() = runCatching { tts.stop() }
    fun shutdown() = runCatching { tts.stop(); tts.shutdown() }
}

/**
 * Activité transparente des commandes vocales : lance la reconnaissance vocale système (fr-FR), analyse la phrase
 * localement ([CommandParser]), exécute ([JarvisAssistant]) puis répond en texte + synthèse vocale.
 * Fonctionne sans IA externe ; seule une question libre peut être envoyée à l'IA si l'utilisateur l'a configurée.
 */
class JarvisVoiceActivity : ComponentActivity() {
    private var heard by mutableStateOf<String?>(null)
    private var reply by mutableStateOf<String?>(null)
    private var status by mutableStateOf("Je vous écoute…")
    private var speaker: JarvisSpeaker? = null

    private val recognizer = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (res.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) process(text)
        else status = "Rien entendu. Touchez le micro pour réessayer ou écrivez votre demande."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (JarvisSettings(this).speakReplies) speaker = JarvisSpeaker(this)
        setContent { GlassTheme { VoiceUi() } }
        if (savedInstanceState == null) {
            val q = intent.getStringExtra(EXTRA_QUERY)
            if (!q.isNullOrBlank()) process(q) else listen()
        }
    }

    override fun onDestroy() { speaker?.shutdown(); super.onDestroy() }

    private fun listen() {
        speaker?.stop()
        status = "Je vous écoute…"
        try {
            recognizer.launch(recognizeIntent())
        } catch (e: ActivityNotFoundException) {
            status = "Aucun service de reconnaissance vocale sur ce téléphone. Écrivez votre demande ci-dessous."
        }
    }

    private fun process(text: String) {
        heard = text
        reply = null
        status = "Je réfléchis…"
        lifecycleScope.launch {
            val r = runCatching {
                JarvisAssistant(AndroidJarvisEnvironment(this@JarvisVoiceActivity)).handle(CommandParser().parse(text))
            }.getOrElse { JarvisReply("Une erreur est survenue : ${it.message ?: "inconnue"}.") }
            reply = r.text
            status = if (r.usedAi) "Réponse de l'IA (question envoyée au fournisseur configuré)" else "Réponse locale"
            speaker?.speak(r.text)
            r.openPackage?.let { pkg -> JarvisApps.launchIntent(this@JarvisVoiceActivity, pkg)?.let { startActivity(it); finish() } }
        }
    }

    @androidx.compose.runtime.Composable
    private fun VoiceUi() {
        var typed by remember { mutableStateOf("") }
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))
                .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Fermer") { finish() },
            contentAlignment = Alignment.BottomCenter,
        ) {
            GlassCard(
                Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(12.dp)
                    .clickable(remember { MutableInteractionSource() }, null) { /* absorbe le clic */ },
                strong = true,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W4Text("🎙️ JARVIS", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    GlassIconButton(Icons.Filled.Mic, "Parler à nouveau", { listen() })
                }
                Spacer(Modifier.height(6.dp))
                W4Text(status, secondary = true, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                heard?.let { W4Text("Vous : « $it »", secondary = true, modifier = Modifier.padding(top = 8.dp)) }
                reply?.let {
                    W4Text(it, style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(top = 8.dp).verticalScroll(rememberScrollState()).semantics { liveRegion = LiveRegionMode.Polite })
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    W4Field(typed, { typed = it }, "Écrire à JARVIS", Modifier.weight(1f))
                    Spacer(Modifier.padding(4.dp))
                    GlassIconButton(Icons.AutoMirrored.Filled.Send, "Envoyer", { if (typed.isNotBlank()) { process(typed); typed = "" } })
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassButton("Ouvrir JARVIS", { startActivity(WidgetIntents.openFeature(this@JarvisVoiceActivity, WidgetType.JARVIS)); finish() }, primary = false)
                    GlassButton("Fermer", { finish() })
                }
            }
        }
    }

    companion object {
        const val EXTRA_QUERY = "com.glass.widgets.w4.JARVIS_QUERY"

        fun recognizeIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Je vous écoute…")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

        fun intent(context: Context, query: String? = null): Intent =
            Intent(context, JarvisVoiceActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .apply { if (query != null) putExtra(EXTRA_QUERY, query).setData(android.net.Uri.parse("glass://jarvis/query/${query.hashCode()}")) }
    }
}
