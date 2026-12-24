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

    /** Gemini a un quota gratuit par modèle : quand celui choisi tarde, est épuisé ou surchargé, l'autre répond à sa place. */
    fun spareModel(model: String): String = if (model == SPARE_MODEL) Prefs.DEFAULT_MODEL else SPARE_MODEL
    private const val SPARE_MODEL = "gemini-3.1-flash-lite"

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
        else -> "La clé copiée dans Google AI Studio"
    }

    /** Source web citée par une IA (titre lisible + adresse). */
    data class Source(val title: String, val url: String)

    /** Réponse avec ses sources web (vide quand l'IA n'a pas cherché sur internet). */
    data class Grounded(val text: String, val sources: List<Source>, val searched: Boolean)

    /**
     * Appel bloquant. [json] = on attend une réponse JSON.
     * [fast] = réponse éclair (réflexion minimale chez Gemini, effort bas chez Claude).
     */
    fun ask(
        prefs: Prefs, provider: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean,
        fast: Boolean = false
    ): String =
        when (provider) {
            "gemini" -> geminiOrSpare(prefs, system, prompt, jpeg, json, fast).text
            "claude" -> claude(prefs.paidKey("claude"), prefs.paidModel("claude"), system, prompt, jpeg, search = false).text
            "openai" -> openAiCompatible("https://api.openai.com/v1/chat/completions", prefs.paidKey("openai"), prefs.paidModel("openai"), system, prompt, jpeg, json)
            "mistral" -> openAiCompatible("https://api.mistral.ai/v1/chat/completions", prefs.paidKey("mistral"), prefs.paidModel("mistral"), system, prompt, jpeg, json)
            else -> throw CloudException("IA inconnue : $provider")
        }

    /** Une réponse en cours d'arrivée, que l'on peut abandonner depuis un autre fil. */
    class Call {
        @Volatile
        var cancelled = false
            private set

        @Volatile
        internal var conn: HttpURLConnection? = null

        fun cancel() {
            cancelled = true
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    /**
     * Comme [ask] en JSON, mais la réponse est donnée à [onText] pendant qu'elle s'écrit : le début sert sans attendre la fin.
     * Réflexion au minimum. Bloquant jusqu'au dernier morceau, ou jusqu'à [Call.cancel]. [model] : le modèle de Gemini.
     */
    fun stream(prefs: Prefs, provider: String, system: String, prompt: String, jpeg: ByteArray?, call: Call, model: String = prefs.aiModel, onText: (String) -> Unit) {
        val img = jpeg?.let { b64(it) }
        try {
            when (provider) {
                "gemini" -> {
                    val url = "$GEMINI/$model:streamGenerateContent?alt=sse"
                    fun go(fast: Boolean) = events("Gemini", url, mapOf("x-goog-api-key" to prefs.apiKey), geminiBody(system, prompt, img, json = true, search = false, if (fast) model else null), call) { geminiPiece(it)?.let(onText) }
                    // Ce modèle n'accepte pas ce réglage de réflexion : même demande sans lui
                    try { go(true) } catch (e: HttpFail) { if (e.code == 400) go(false) else throw e }
                }
                "claude" -> {
                    val headers = mapOf("x-api-key" to prefs.paidKey("claude"), "anthropic-version" to "2023-06-01", "anthropic-beta" to "server-side-fallback-2026-07-01")
                    val body = claudeBody(prefs.paidModel("claude"), system, prompt, img, search = false).put("stream", true)
                    events("Claude", "https://api.anthropic.com/v1/messages", headers, body, call) { claudePiece(it)?.let(onText) }
                }
                "openai", "mistral" -> {
                    val name = if (provider == "openai") "OpenAI" else "Mistral"
                    val url = if (provider == "openai") "https://api.openai.com/v1/chat/completions" else "https://api.mistral.ai/v1/chat/completions"
                    val body = chatBody(prefs.paidModel(provider), system, prompt, img, json = true).put("stream", true)
                    try {
                        events(name, url, mapOf("Authorization" to "Bearer " + prefs.paidKey(provider)), body, call) { chatPiece(it)?.let(onText) }
                    } catch (e: HttpFail) {
                        // Ce modèle ne sait pas répondre au fil de l'eau : la réponse arrive d'un bloc
                        if (e.code == 400) onText(ask(prefs, provider, system, prompt, jpeg, json = true)) else throw e
                    }
                }
                else -> throw CloudException("IA inconnue : $provider")
            }
        } catch (e: HttpFail) {
            throw e.cloud
        }
    }

    /** Ce moteur sait-il chercher sur internet pendant sa réponse ? */
    fun canSearch(provider: String) = provider == "gemini" || provider == "claude"

    /**
     * Appel bloquant avec recherche web quand le moteur la propose (Gemini : outil Google Search,
     * Claude : outil serveur web_search). OpenAI et Mistral : réponse sans recherche.
     * Si l'outil est refusé (la clé gratuite de Gemini n'y a pas droit), on refait une fois la demande sans lui.
     */
    fun askGrounded(prefs: Prefs, provider: String, system: String, prompt: String, jpeg: ByteArray?): Grounded =
        when (provider) {
            "gemini" -> try {
                gemini(prefs.apiKey, prefs.aiModel, system, prompt, jpeg, json = false, search = true, fast = false)
            } catch (e: HttpFail) {
                if (e.code !in 400..499) throw e.cloud
                geminiOrSpare(prefs, system, prompt, jpeg, json = false, fast = false)
            }
            "claude" -> try {
                claude(prefs.paidKey("claude"), prefs.paidModel("claude"), system, prompt, jpeg, search = true)
            } catch (e: HttpFail) {
                if (e.code != 400) throw e.cloud
                claude(prefs.paidKey("claude"), prefs.paidModel("claude"), system, prompt, jpeg, search = false)
            }
            else -> Grounded(ask(prefs, provider, system, prompt, jpeg, json = false), emptyList(), false)
        }

    /** Échec HTTP qui garde le code, pour décider d'un nouvel essai sans outil. */
    internal class HttpFail(val code: Int, val cloud: CloudException) : RuntimeException(cloud.message)

    // ---------------------------------------------------------------- Gemini

    private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/models"

    /**
     * Ouvre la connexion à Gemini pendant que l'utilisateur parle encore : elle sera prête quand la demande partira. Seule la clé est
     * envoyée. Bloquant, sans erreur.
     */
    fun warm(prefs: Prefs) {
        try {
            val conn = URL("$GEMINI/${prefs.aiModel}").openConnection() as HttpURLConnection
            conn.connectTimeout = CONNECT_MS
            conn.readTimeout = CONNECT_MS
            conn.setRequestProperty("x-goog-api-key", prefs.apiKey)
            // Lue jusqu'au bout, la connexion resservira
            (if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream)?.use { it.readBytes() }
        } catch (_: Exception) {
        }
    }

    /** Le modèle choisi, ou celui de secours s'il est épuisé, surchargé ou retiré. */
    private fun geminiOrSpare(prefs: Prefs, system: String, prompt: String, jpeg: ByteArray?, json: Boolean, fast: Boolean): Grounded = try {
        gemini(prefs.apiKey, prefs.aiModel, system, prompt, jpeg, json, search = false, fast = fast)
    } catch (e: HttpFail) {
        if (e.code != 404 && e.code != 429 && e.code !in 500..599) throw e.cloud
        try { gemini(prefs.apiKey, spareModel(prefs.aiModel), system, prompt, jpeg, json, search = false, fast = fast) } catch (_: HttpFail) { throw e.cloud }
    }

    private fun gemini(
        key: String, model: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean,
        search: Boolean, fast: Boolean
    ): Grounded {
        val img = jpeg?.let { b64(it) }
        val url = "$GEMINI/$model:generateContent"
        val headers = mapOf("x-goog-api-key" to key)
        var (code, text) = post(url, headers, geminiBody(system, prompt, img, json, search, if (fast) model else null))
        // Réglage de réflexion refusé par ce modèle : on refait la demande sans lui.
        if (code == 400 && fast) {
            val r = post(url, headers, geminiBody(system, prompt, img, json, search, null))
            code = r.first; text = r.second
        }
        if (code !in 200..299) throw HttpFail(code, httpError("Gemini", code, text))
        return parseGemini(text, searched = search)
    }

    /**
     * Corps generateContent. [search] ajoute l'outil Google Search ; [fastModel] (nom du modèle)
     * demande une réflexion minimale : thinkingLevel pour Gemini 3 et plus, thinkingBudget 0 pour Gemini 2.x.
     */
    internal fun geminiBody(
        system: String, prompt: String, imageB64: String?, json: Boolean, search: Boolean, fastModel: String?
    ): JSONObject {
        val parts = JSONArray()
        if (imageB64 != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", imageB64)))
        parts.put(JSONObject().put("text", prompt))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        val gen = JSONObject()
        // Le format JSON imposé n'est pas compatible avec l'outil de recherche.
        if (json && !search) gen.put("responseMimeType", "application/json")
        if (fastModel != null) {
            gen.put(
                "thinkingConfig",
                if (fastModel.contains("gemini-2")) JSONObject().put("thinkingBudget", 0)
                else JSONObject().put("thinkingLevel", "minimal")
            )
        }
        if (gen.length() > 0) body.put("generationConfig", gen)
        return body
    }

    /** Texte (sans les pensées) et sources de groundingMetadata.groundingChunks[].web. */
    internal fun parseGemini(text: String, searched: Boolean = false): Grounded {
        val cand = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)
            ?: throw CloudException("réponse vide de Gemini")
        val p = cand.optJSONObject("content")?.optJSONArray("parts")
        if (p == null) {
            if (cand.optString("finishReason") == "SAFETY") throw CloudException("Gemini a refusé cette demande")
            throw CloudException("réponse vide de Gemini")
        }
        val sb = StringBuilder()
        for (i in 0 until p.length()) {
            val o = p.getJSONObject(i)
            if (!o.optBoolean("thought")) sb.append(o.optString("text"))
        }
        val sources = ArrayList<Source>()
        val chunks = cand.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        if (chunks != null) for (i in 0 until chunks.length()) {
            val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
            addSource(sources, web.optString("title"), web.optString("uri"))
        }
        return Grounded(sb.toString(), sources.take(MAX_SOURCES), searched)
    }

    const val MAX_SOURCES = 3

    private fun addSource(list: MutableList<Source>, title: String, url: String) {
        if (url.isBlank() && title.isBlank()) return
        if (list.any { (url.isNotBlank() && it.url == url) || (title.isNotBlank() && it.title == title) }) return
        list.add(Source(title.ifBlank { url }, url))
    }

    // ---------------------------------------------------------------- Claude (API Messages d'Anthropic)

    /** Outil serveur de recherche web (filtrage dynamique), au plus 3 recherches pour rester rapide. */
    internal const val CLAUDE_WEB_SEARCH = "web_search_20260318"

    private fun claude(key: String, model: String, system: String, prompt: String, jpeg: ByteArray?, search: Boolean): Grounded {
        val body = claudeBody(model, system, prompt, jpeg?.let { b64(it) }, search)
        val headers = HashMap<String, String>().apply {
            put("x-api-key", key)
            put("anthropic-version", "2023-06-01")
            if (!search) put("anthropic-beta", "server-side-fallback-2026-07-01")
        }
        val messages = body.getJSONArray("messages")
        val text = StringBuilder()
        val sources = ArrayList<Source>()
        // pause_turn : la boucle de recherche côté serveur a atteint sa limite, on renvoie la réponse telle quelle.
        for (round in 0 until 4) {
            val (code, raw) = post("https://api.anthropic.com/v1/messages", headers, body)
            if (code !in 200..299) {
                val err = httpError("Claude", code, raw)
                if (search && round == 0) throw HttpFail(code, err) else throw err
            }
            val json = JSONObject(raw)
            val r = parseClaude(json)
            text.append(r.text)
            r.sources.forEach { addSource(sources, it.title, it.url) }
            when (r.stopReason) {
                "refusal" -> throw CloudException("Claude a refusé cette demande")
                "max_tokens" -> if (text.isBlank()) throw CloudException("réponse de Claude trop longue")
                "pause_turn" -> {
                    resumeAfterPause(body, messages, json)
                    continue
                }
            }
            break
        }
        return Grounded(text.toString(), sources.take(MAX_SOURCES), search)
    }

    /** Ajoute la réponse en pause comme message assistant, sans message utilisateur, et garde le conteneur. */
    internal fun resumeAfterPause(body: JSONObject, messages: JSONArray, response: JSONObject) {
        messages.put(JSONObject().put("role", "assistant").put("content", response.optJSONArray("content") ?: JSONArray()))
        response.optJSONObject("container")?.optString("id")?.takeIf { it.isNotBlank() }?.let { body.put("container", it) }
    }

    internal fun claudeBody(model: String, system: String, prompt: String, imageB64: String?, search: Boolean): JSONObject {
        val content = JSONArray()
        if (imageB64 != null) {
            content.put(
                JSONObject().put("type", "image").put(
                    "source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", imageB64)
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
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        if (search) {
            body.put("tools", JSONArray().put(JSONObject().put("type", CLAUDE_WEB_SEARCH).put("name", "web_search").put("max_uses", 3)))
        } else {
            // Si un filtre de sécurité refuse, l'API repasse automatiquement la demande à un autre modèle.
            body.put("fallbacks", "default")
        }
        return body
    }

    internal data class ClaudeParsed(val text: String, val sources: List<Source>, val stopReason: String)

    /** Texte des blocs « text » et sources de leurs citations (web_search_result_location). */
    internal fun parseClaude(json: JSONObject): ClaudeParsed {
        val blocks = json.optJSONArray("content") ?: JSONArray()
        val sb = StringBuilder()
        val sources = ArrayList<Source>()
        for (i in 0 until blocks.length()) {
            val b = blocks.optJSONObject(i) ?: continue
            if (b.optString("type") != "text") continue
            sb.append(b.optString("text"))
            val cits = b.optJSONArray("citations") ?: continue
            for (j in 0 until cits.length()) {
                val c = cits.optJSONObject(j) ?: continue
                addSource(sources, c.optString("title"), c.optString("url"))
            }
        }
        return ClaudeParsed(sb.toString(), sources, json.optString("stop_reason"))
    }

    // ---------------------------------------------------------------- OpenAI et Mistral (même format)

    private fun openAiCompatible(
        url: String, key: String, model: String, system: String, prompt: String, jpeg: ByteArray?, json: Boolean
    ): String {
        val name = if (url.contains("mistral")) "Mistral" else "OpenAI"
        val (code, text) = post(url, mapOf("Authorization" to "Bearer $key"), chatBody(model, system, prompt, jpeg?.let { b64(it) }, json))
        if (code !in 200..299) throw httpError(name, code, text)
        val msg = JSONObject(text).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            ?: throw CloudException("réponse vide de $name")
        if (msg.optString("refusal").isNotBlank() && msg.isNull("content")) throw CloudException("$name a refusé cette demande")
        return msg.optString("content")
    }

    private fun chatBody(model: String, system: String, prompt: String, imageB64: String?, json: Boolean): JSONObject {
        val user: Any = if (imageB64 == null) prompt else JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageB64")))
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
        if (json) body.put("response_format", JSONObject().put("type", "json_object"))
        return body
    }

    // ---------------------------------------------------------------- réponses au fil de l'eau (SSE)

    /** Le texte d'un morceau de réponse de Gemini, sans les pensées. */
    internal fun geminiPiece(o: JSONObject): String? {
        o.optJSONObject("error")?.let { throw CloudException("Gemini : ${it.optString("message").take(160)}") }
        val cand = o.optJSONArray("candidates")?.optJSONObject(0) ?: return null
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        if (parts == null) { if (cand.optString("finishReason") == "SAFETY") throw CloudException("Gemini a refusé cette demande"); return null }
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
    }

    internal fun claudePiece(o: JSONObject): String? = when (o.optString("type")) {
        "content_block_delta" -> o.optJSONObject("delta")?.takeIf { it.optString("type") == "text_delta" }?.optString("text")
        "message_delta" -> if (o.optJSONObject("delta")?.optString("stop_reason") == "refusal") throw CloudException("Claude a refusé cette demande") else null
        "error" -> throw CloudException("Claude : ${o.optJSONObject("error")?.optString("message")?.take(160)}")
        else -> null
    }

    internal fun chatPiece(o: JSONObject): String? = when (val c = o.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")?.opt("content")) {
        is String -> c
        // Mistral peut séparer la réflexion du texte
        is JSONArray -> (0 until c.length()).mapNotNull { c.optJSONObject(it) }.filter { it.optString("type") == "text" }.joinToString("") { it.optString("text") }
        else -> null
    }

    /** Envoie la demande et passe chaque événement « data: {…} » à [each]. */
    internal fun events(name: String, url: String, headers: Map<String, String>, body: JSONObject, call: Call, each: (JSONObject) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        call.conn = conn
        if (call.cancelled) throw CloudException("demande abandonnée")
        try {
            conn.connectTimeout = CONNECT_MS
            conn.readTimeout = 25_000
            conn.setRequestProperty("Accept", "text/event-stream")
            conn.setRequestProperty("Accept-Encoding", "identity")   // compressé, le début attendrait la suite
            send(conn, headers, body)
            val code = conn.responseCode
            if (code !in 200..299) throw HttpFail(code, httpError(name, code, conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""))
            conn.inputStream.bufferedReader().use { r -> pieces(r, { call.cancelled }, each) }
        } catch (e: java.io.IOException) {
            conn.disconnect()
            throw CloudException(if (call.cancelled) "demande abandonnée" else "pas de connexion internet")
        } catch (e: RuntimeException) {
            conn.disconnect()
            throw e
        } finally {
            call.conn = null
        }
    }

    /** Lit un flux SSE. Un événement tient sur une ou plusieurs lignes « data: », jusqu'à une ligne vide. */
    internal fun pieces(r: java.io.BufferedReader, stopped: () -> Boolean = { false }, each: (JSONObject) -> Unit) {
        val data = StringBuilder()
        fun flush() {
            val t = data.toString().trim()
            data.setLength(0)
            if (t.isEmpty() || t == "[DONE]") return
            each(try { JSONObject(t) } catch (_: org.json.JSONException) { return })
        }
        while (!stopped()) {
            val line = r.readLine() ?: break
            if (line.isEmpty()) flush() else if (line.startsWith("data:")) data.append(line.substring(5).trimStart()).append('\n')
        }
        if (!stopped()) flush()
    }

    // ---------------------------------------------------------------- outils

    /** Quelqu'un attend devant son écran : une adresse qui ne répond pas est vite abandonnée pour la suivante. */
    private const val CONNECT_MS = 4_000

    private fun send(conn: HttpURLConnection, headers: Map<String, String>, body: JSONObject) {
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun post(url: String, headers: Map<String, String>, body: JSONObject): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 20_000
            conn.readTimeout = 90_000
            send(conn, headers, body)
            val code = conn.responseCode
            // Pas de disconnect() après une réponse lue en entier : la connexion sécurisée resservira à la demande suivante, sans délai
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return code to text
        } catch (e: java.io.IOException) {
            conn.disconnect()
            throw CloudException("pas de connexion internet")
        }
    }

    private fun httpError(name: String, code: Int, text: String): CloudException {
        val msg = try {
            JSONObject(text).optJSONObject("error")?.optString("message") ?: text.take(160)
        } catch (_: Exception) {
            text.take(160)
        }
        return CloudException(
            when {
                name == "Gemini" && GeminiKey.refused(code, text) -> GeminiKey.REFUSED
                code == 401 || code == 403 -> "clé $name refusée"
                code == 402 -> "crédit $name épuisé"
                code == 404 -> "modèle $name introuvable, change-le dans les réglages"
                code == 429 -> "quota $name atteint pour le moment"
                code in 500..599 -> "$name est surchargé"
                else -> "$name : erreur $code ($msg)"
            }
        )
    }
}
