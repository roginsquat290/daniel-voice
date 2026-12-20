package com.daniel.voice

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Questions sur une photo (caméra arrière) : IA intégrée avec vision, ou Gemini. */
object AiVision {

    private const val SYSTEM = "Tu es Daniel, l'assistant vocal d'un téléphone. Tu regardes à travers la caméra arrière. " +
        "Réponds en français, en une à trois phrases courtes et naturelles, faites pour être lues à voix haute. " +
        "Ne décris jamais de détails sensibles sur des personnes (identité, santé, origine)."

    /** null si aucune IA capable de voir n'est disponible. */
    fun provider(ctx: Context): String? {
        val prefs = Prefs(ctx)
        val local = LocalAi.installed(ctx)
        return when {
            !prefs.aiEnabled -> null
            prefs.geminiReady && (prefs.preferGemini || local?.vision != true) -> "gemini"
            local?.vision == true -> "local"
            else -> null
        }
    }

    fun unavailableMessage(ctx: Context): String =
        if (LocalAi.installed(ctx) != null)
            "Pour que je voie, il faut l'IA complète Gemma 4, ou une clé Gemini gratuite. L'IA légère ne voit pas les images."
        else "Pour que je voie, installe l'IA intégrée complète, ou ajoute une clé Gemini gratuite dans les réglages."

    /** Appel bloquant. */
    fun ask(ctx: Context, jpeg: ByteArray, question: String): String {
        return when (provider(ctx)) {
            "local" -> LocalAi.generate(ctx, SYSTEM, question, jpeg).trim()
            "gemini" -> gemini(ctx, jpeg, question).trim()
            else -> throw IllegalStateException(unavailableMessage(ctx))
        }
    }

    private fun gemini(ctx: Context, jpeg: ByteArray, question: String): String {
        val prefs = Prefs(ctx)
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${prefs.aiModel}:generateContent")
        val parts = JSONArray()
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))))
            .put(JSONObject().put("text", question))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", prefs.apiKey)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val txt = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code == 429) throw RuntimeException("quota gratuit atteint, réessaie plus tard")
            if (code !in 200..299) throw RuntimeException("erreur $code")
            val p = JSONObject(txt).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?: return ""
            val sb = StringBuilder()
            for (i in 0 until p.length()) {
                val o = p.getJSONObject(i)
                if (!o.optBoolean("thought")) sb.append(o.optString("text"))
            }
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }
}
