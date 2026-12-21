package com.daniel.voice

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Appels aux IA en ligne : Gemini (gratuit) et les IA payantes (Claude d'Anthropic, OpenAI, Mistral).
 * Un seul tour de question / réponse, avec une image facultative.
 *
 * On passe par HttpURLConnection (déjà utilisé partout dans l'application) plutôt que par les SDK
 * officiels : ils ajoutent plusieurs Mo et des dépendances (Jackson, OkHttp) fragiles sous Android avec R8.
 */
object CloudAi {

    /** Erreur « on peut essayer une autre IA » (quota, réseau, refus, clé invalide…). */
    class CloudException(msg: String) : RuntimeException(msg)

    val PAID = listOf("claude", "openai", "mistral")

    fun label(provider: String): String = when (provider) {
        "claude" -> "Claude (Anthropic)"
        "openai" -> "ChatGPT (OpenAI)"
        "mistral" -> "Mistral (français)"
        "gemini" -> "Gemini"
        else -> provider
    }

    fun defaultModel(provider: String): String = when (provider) {
        "claude" -> "claude-opus-5-5"
        "openai" -> "gpt-5-mini"
        "mistral" -> "mistral-medium-latest"
        else -> Prefs.DEFAULT_MODEL
    }

    fun keyUrl(provider: String): String = when (provider) {
        "claude" -> "https://console.anthropic.com/settings/keys"
        "openai" -> "https://platform.openai.com/api-keys"
        "mistral" -> "https://console.mistral.ai/api-keys"
        else -> "https://aistudio.google.com/apikey"
    }

    fun keyHint(provider: String): String = when (provider) {
        "claude" -> "Clé API Anthropic (sk-ant-…)"
        "openai" -> "Clé API OpenAI (sk-…)"
        "mistral" -> "Clé API Mistral"
        else -> "Clé API Gemini (AIza…)"
    }

    /** Appel bloquant. [json] = on attend une réponse JSON. */
    fun ask(prefs: Prefs, provider: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean): String =
        when (provider) {
            "gemini" -> gemini(prefs.apiKey, prefs.aiModel, system, prompt, jpeg, json)
            "claude" -> claude(prefs.paidKey("claude"), prefs.paidModel("claude"), system, prompt, jpeg)
            "openai" -> openAiCompatible("https://api.openai.com/v1/chat/completions", prefs.paidKey("openai"), prefs.paidModel("openai"), system, prompt, jpeg, json)
            "mistral" -> openAiCompatible("https://api.mistral.ai/v1/chat/completions", prefs.paidKey("mistral"), prefs.paidModel("mistral"), system, prompt, jpeg, json)
            else -> throw CloudException("IA inconnue : $provider")
        }

    // ---------------------------------------------------------------- Gemini

    private fun gemini(key: String, model: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean): String {
        val parts = JSONArray()
        if (jpeg != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64(jpeg))))
        parts.put(JSONObject().put("text", prompt))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        if (json) body.put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
        val (code, text) = post(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            mapOf("x-goog-api-key" to key), body
        )
        if (code !in 200..299) throw httpError("Gemini", code, text)
        val p = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw CloudException("réponse vide de Gemini")
        val sb = StringBuilder()
        for (i in 0 until p.length()) {
            val o = p.getJSONObject(i)
            if (!o.optBoolean("thought")) sb.append(o.optString("text"))
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- Claude (API Messages d'Anthropic)

    private fun claude(key: String, model: String, system: String, prompt: String, jpeg: ByteArray?): String {
        val content = JSONArray()
        if (jpeg != null) {
            content.put(
                JSONObject().put("type", "image").put(
                    "source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", b64(jpeg))
                )
            )
        }
        content.put(JSONObject().put("type", "text").put("text", prompt))
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 4096)
            .put("system", system)
            // Réflexion adaptative, effort bas : des gestes simples à enchaîner vite sur le téléphone.
            .put("thinking", JSONObject().put("type", "adaptive"))
            .put("output_config", JSONObject().put("effort", "low"))
            // Si un filtre de sécurité refuse, l'API repasse automatiquement la demande à un autre modèle.
            .put("fallbacks", "default")
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        val (code, text) = post(
            "https://api.anthropic.com/v1/messages",
            mapOf(
                "x-api-key" to key,
                "anthropic-version" to "2023-06-01",
                "anthropic-beta" to "server-side-fallback-2026-07-01"
            ),
            body
        )
        if (code !in 200..299) throw httpError("Claude", code, text)
        val json = JSONObject(text)
        // Toujours vérifier la raison d'arrêt avant de lire le contenu.
        when (json.optString("stop_reason")) {
            "refusal" -> throw CloudException("Claude a refusé cette demande")
            "max_tokens" -> if (extractClaudeText(json).isBlank()) throw CloudException("réponse de Claude trop longue")
        }
        return extractClaudeText(json)
    }

    private fun extractClaudeText(json: JSONObject): String {
        val blocks = json.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            if (b.optString("type") == "text") sb.append(b.optString("text"))
        }
        return sb.toString()
    }

    // ---------------------------------------------------------------- OpenAI et Mistral (même format)

    private fun openAiCompatible(
        url: String, key: String, model: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean
    ): String {
        val user: Any = if (jpeg == null) prompt else JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + b64(jpeg))))
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
        if (json) body.put("response_format", JSONObject().put("type", "json_object"))
        val name = if (url.contains("mistral")) "Mistral" else "OpenAI"
        val (code, text) = post(url, mapOf("Authorization" to "Bearer $key"), body)
        if (code !in 200..299) throw httpError(name, code, text)
        val msg = JSONObject(text).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw CloudException("réponse vide de $name")
        if (msg.optString("refusal").isNotBlank() && msg.isNull("content")) throw CloudException("$name a refusé cette demande")
        return msg.optString("content")
    }

    // ---------------------------------------------------------------- outils

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun post(url: String, headers: Map<String, String>, body: JSONObject): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } catch (e: java.io.IOException) {
            throw CloudException("pas de connexion internet")
        } finally {
            conn.disconnect()
        }
    }

    private fun httpError(name: String, code: Int, text: String): CloudException {
        val msg = try {
            JSONObject(text).optJSONObject("error")?.optString("message") ?: text.take(160)
        } catch (_: Exception) {
            text.take(160)
        }
        return CloudException(
            when (code) {
                401, 403 -> "clé $name refusée"
                402 -> "crédit $name épuisé"
                404 -> "modèle $name introuvable, change-le dans les réglages"
                429 -> "quota $name atteint pour le moment"
                in 500..599 -> "$name est surchargé"
                else -> "$name : erreur $code ($msg)"
            }
        )
    }
}
