package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Les tours de main : les tâches que l'utilisateur a montrées une fois, et que Guidoigt refait à la demande, sans IA. Ils restent sur le
 * téléphone. Ceux d'avant la 2.0 sont repris ; les tâches qu'une IA avait apprises seule ne le sont pas.
 */
class Knacks(context: Context) {

    data class Knack(val name: String, val steps: List<TaskStep>) {
        /** « WhatsApp › Marie › Joindre ». */
        val summary: String get() = steps.mapNotNull { s -> s.title.ifBlank { s.text }.ifBlank { null } }.joinToString(" › ").take(160)
    }

    private val sp = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)

    fun all(): List<Knack> {
        val a = try { JSONArray(sp.getString("learned", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i)?.takeIf { it.optBoolean("taught") } ?: return@mapNotNull null
            val name = o.optString("phrase").ifBlank { null } ?: return@mapNotNull null
            TaskStep.all(o.optJSONArray("actions") ?: return@mapNotNull null)?.let { Knack(name, it) }
        }
    }

    private fun save(list: List<Knack>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("phrase", it.name).put("actions", TaskStep.json(it.steps)).put("taught", true)) }
        sp.edit().putString("learned", a.toString()).apply()
    }

    fun find(name: String): Knack? = Phrases.key(name).let { k -> all().firstOrNull { Phrases.key(it.name) == k } }

    /** Retient ce tour de main ; il remplace celui du même nom. False : il n'y a rien à refaire, ou pas de nom. */
    fun keep(name: String, steps: List<TaskStep>): Boolean {
        val clean = Phrases.cleanPhrase(name)
        if (clean.isBlank() || steps.isEmpty() || !steps.all { it.whole }) return false
        save(all().filter { Phrases.key(it.name) != Phrases.key(clean) } + Knack(clean, steps))
        return true
    }

    fun forget(name: String) = save(all().filter { Phrases.key(it.name) != Phrases.key(name) })

    fun clear() = save(emptyList())
}
