package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Les tours de main : les tâches que l'utilisateur a montrées une fois, et que Guidoigt refait à la demande, sans IA. Ils restent sur le
 * téléphone. Ceux d'avant la 2.0 sont repris ; les tâches qu'une IA avait apprises seule ne le sont pas.
 */
class Knacks(context: Context) {

    /** [actions] : les gestes, désignés par le nom du bouton ([TaskRecorder.toActions]). */
    data class Knack(val name: String, val actions: JSONArray) {
        val count: Int get() = actions.length()
        /** « WhatsApp › Marie › Joindre ». */
        val summary: String get() = (0 until actions.length()).mapNotNull { i ->
            actions.optJSONObject(i)?.let { a -> listOf("name", "label", "text").map { a.optString(it) }.firstOrNull { it.isNotBlank() } }
        }.joinToString(" › ").take(160)
    }

    private val sp = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)

    fun all(): List<Knack> {
        val a = try { JSONArray(sp.getString("learned", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i)?.takeIf { it.optBoolean("taught") } ?: return@mapNotNull null
            Knack(o.optString("phrase"), o.optJSONArray("actions") ?: return@mapNotNull null).takeIf { it.name.isNotBlank() && replayable(it.actions) }
        }
    }

    private fun save(list: List<Knack>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("phrase", it.name).put("actions", it.actions).put("taught", true)) }
        sp.edit().putString("learned", a.toString()).apply()
    }

    fun find(name: String): Knack? = Phrases.key(name).let { k -> all().firstOrNull { Phrases.key(it.name) == k } }

    /** Retient ce tour de main ; il remplace celui du même nom. False : un geste n'a pas de nom, il ne se referait pas. */
    fun keep(name: String, actions: JSONArray): Boolean {
        val clean = Phrases.cleanPhrase(name)
        if (clean.isBlank() || !replayable(actions)) return false
        save(all().filter { Phrases.key(it.name) != Phrases.key(clean) } + Knack(clean, actions))
        return true
    }

    fun forget(name: String) = save(all().filter { Phrases.key(it.name) != Phrases.key(name) })

    fun clear() = save(emptyList())

    companion object {
        /** Chaque geste se retrouve par son nom, jamais par un numéro ou des coordonnées. */
        fun replayable(actions: JSONArray): Boolean = actions.length() > 0 && (0 until actions.length()).all { i ->
            val a = actions.optJSONObject(i) ?: return@all false
            when (a.optString("type")) {
                "open_app" -> a.optString("name").isNotBlank()
                "tap", "long_press" -> a.optString("label").isNotBlank()
                "type" -> a.optString("text").isNotBlank()
                else -> false
            }
        }
    }
}
