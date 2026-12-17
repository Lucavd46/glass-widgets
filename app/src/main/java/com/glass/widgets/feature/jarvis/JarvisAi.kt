package com.glass.widgets.feature.jarvis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

sealed interface AiResult {
    data class Answer(val text: String) : AiResult
    data object NotConfigured : AiResult
    data object InvalidKey : AiResult
    data object Offline : AiResult
    data class Error(val message: String) : AiResult
}

fun AiResult.message(): String = when (this) {
    is AiResult.Answer -> text
    AiResult.NotConfigured -> "Je ne sais pas encore répondre à ça localement. Vous pouvez activer une IA facultative dans JARVIS → Réglages IA."
    AiResult.InvalidKey -> "La clé API de l'IA a été refusée. Vérifiez-la dans les réglages IA."
    AiResult.Offline -> "Pas de connexion : l'IA en ligne est indisponible. Les commandes locales fonctionnent toujours."
    is AiResult.Error -> "L'IA n'a pas pu répondre : $message"
}

/**
 * IA FACULTATIVE, utilisée uniquement pour les questions libres. Seul le texte de la question est envoyé
 * (aucune donnée d'agenda, de cours ou de rappel).
 */
class JarvisAi(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun ask(cfg: AiConfig, apiKey: String?, question: String): AiResult = withContext(Dispatchers.IO) {
        if (cfg.provider == AiProvider.NONE || apiKey.isNullOrBlank() || cfg.model.isBlank()) return@withContext AiResult.NotConfigured
        val client = http.newBuilder().callTimeout(45, TimeUnit.SECONDS).cache(null).build()
        val req = when (cfg.provider) {
            AiProvider.ANTHROPIC -> {
                val base = cfg.baseUrl.ifBlank { AiConfig.ANTHROPIC_BASE }.trimEnd('/')
                val body = buildJsonObject {
                    put("model", cfg.model); put("max_tokens", 400); put("system", SYSTEM)
                    putJsonArray("messages") { addJsonObject { put("role", "user"); put("content", question) } }
                }
                Request.Builder().url("$base/v1/messages")
                    .header("x-api-key", apiKey.trim()).header("anthropic-version", "2023-06-01")
                    .post(body.toString().toRequestBody(JSON))
            }
            AiProvider.OPENAI -> {
                val base = cfg.baseUrl.ifBlank { AiConfig.OPENAI_BASE }.trimEnd('/')
                val body = buildJsonObject {
                    put("model", cfg.model); put("max_tokens", 400)
                    putJsonArray("messages") {
                        addJsonObject { put("role", "system"); put("content", SYSTEM) }
                        addJsonObject { put("role", "user"); put("content", question) }
                    }
                }
                Request.Builder().url("$base/chat/completions")
                    .header("Authorization", "Bearer ${apiKey.trim()}")
                    .post(body.toString().toRequestBody(JSON))
            }
            AiProvider.NONE -> return@withContext AiResult.NotConfigured
        }
        val built = runCatching { req.build() }.getOrElse { return@withContext AiResult.Error("URL de base invalide") }
        try {
            client.newCall(built).execute().use { r ->
                val text = r.body?.string().orEmpty()
                when {
                    r.code == 401 || r.code == 403 -> AiResult.InvalidKey
                    !r.isSuccessful -> AiResult.Error("HTTP ${r.code}" + errorMessage(text)?.let { " — $it" }.orEmpty())
                    else -> parse(cfg.provider, text)?.let { AiResult.Answer(it.trim()) } ?: AiResult.Error("réponse illisible")
                }
            }
        } catch (e: IOException) {
            AiResult.Offline
        }
    }

    fun parse(provider: AiProvider, body: String): String? = runCatching {
        val o = json.parseToJsonElement(body).jsonObject
        when (provider) {
            AiProvider.ANTHROPIC -> o["content"]!!.jsonArray.mapNotNull { b ->
                b.jsonObject.takeIf { it["type"]?.jsonPrimitive?.contentOrNull == "text" }?.get("text")?.jsonPrimitive?.contentOrNull
            }.joinToString("\n").ifBlank { null }
            AiProvider.OPENAI -> o["choices"]!!.jsonArray.first().jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.contentOrNull
            AiProvider.NONE -> null
        }
    }.getOrNull()

    private fun errorMessage(body: String): String? = runCatching {
        val e = json.parseToJsonElement(body).jsonObject["error"]
        (e as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        private val JSON = "application/json".toMediaType()
        const val SYSTEM = "Tu es JARVIS, l'assistant personnel d'un étudiant. Réponds en français, brièvement (3 phrases maximum), sans mise en forme Markdown."
    }
}
