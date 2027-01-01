package com.daniel.voice

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Gemini, l'IA gratuite de Google : une question, avec une image facultative, et la réponse donnée pendant qu'elle s'écrit.
 * Par HttpURLConnection, sans bibliothèque : l'application reste légère.
 */
object CloudAi {

    /** L'IA n'a pas répondu (quota, réseau, refus, clé invalide…). */
    class CloudException(msg: String) : RuntimeException(msg)

    /** Gemini a un quota gratuit par modèle : quand celui choisi tarde, est épuisé ou surchargé, l'autre répond à sa place. */
    fun spareModel(model: String): String = if (model == SPARE_MODEL) Prefs.DEFAULT_MODEL else SPARE_MODEL
    private const val SPARE_MODEL = "gemini-3.1-flash-lite"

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
     * La réponse est donnée à [onText] pendant qu'elle s'écrit : le début sert sans attendre la fin. Réflexion au minimum.
     * Bloquant jusqu'au dernier morceau, ou jusqu'à [Call.cancel].
     */
    fun stream(prefs: Prefs, system: String, prompt: String, jpeg: ByteArray?, call: Call, model: String = prefs.aiModel, json: Boolean = true, onText: (String) -> Unit) {
        val img = jpeg?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val url = "$GEMINI/$model:streamGenerateContent?alt=sse"
        fun go(fast: Boolean) = events("Gemini", url, mapOf("x-goog-api-key" to prefs.apiKey), geminiBody(system, prompt, img, json, if (fast) model else null), call) { geminiPiece(it)?.let(onText) }
        try {
            // Ce modèle n'accepte pas ce réglage de réflexion : même demande sans lui
            try { go(true) } catch (e: HttpFail) { if (e.code == 400) go(false) else throw e }
        } catch (e: HttpFail) {
            throw e.cloud
        }
    }

    /** Échec HTTP qui garde le code, pour décider d'un nouvel essai. */
    internal class HttpFail(val code: Int, val cloud: CloudException) : RuntimeException(cloud.message)

    private const val GEMINI = "https://generativelanguage.googleapis.com/v1beta/models"

    /**
     * Corps generateContent. [fastModel] (nom du modèle)
     * demande une réflexion minimale : thinkingLevel pour Gemini 3 et plus, thinkingBudget 0 pour Gemini 2.x.
     */
    internal fun geminiBody(
        system: String, prompt: String, imageB64: String?, json: Boolean, fastModel: String?
    ): JSONObject {
        val parts = JSONArray()
        if (imageB64 != null) parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", imageB64)))
        parts.put(JSONObject().put("text", prompt))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        val gen = JSONObject()
        if (json) gen.put("responseMimeType", "application/json")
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

    internal fun geminiPiece(o: JSONObject): String? {
        o.optJSONObject("error")?.let { throw CloudException("Gemini : ${it.optString("message").take(160)}") }
        val cand = o.optJSONArray("candidates")?.optJSONObject(0) ?: return null
        val parts = cand.optJSONObject("content")?.optJSONArray("parts")
        if (parts == null) { if (cand.optString("finishReason") == "SAFETY") throw CloudException("Gemini a refusé cette demande"); return null }
        return (0 until parts.length()).mapNotNull { parts.optJSONObject(it) }.filter { !it.optBoolean("thought") }.joinToString("") { it.optString("text") }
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
