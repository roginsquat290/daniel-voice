package com.pasapasdev.guidage

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Les tours de main : les tâches que l'utilisateur a montrées une fois, et que Guidâge refait à la demande, sans IA. Ils restent sur le
 * téléphone.
 */
class Knacks(context: Context) {

    data class Knack(val name: String, val steps: List<TaskStep>) {
        /** « WhatsApp › Marie › Joindre ». */
        val summary: String get() = steps.mapNotNull { s -> s.title.ifBlank { s.text }.ifBlank { null } }.joinToString(" › ").take(160)
    }

    private val sp = context.getSharedPreferences("tours", Context.MODE_PRIVATE)

    fun all(): List<Knack> {
        val a = try { JSONArray(sp.getString("liste", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("nom").ifBlank { null } ?: return@mapNotNull null
            TaskStep.all(o.optJSONArray("gestes") ?: return@mapNotNull null)?.let { Knack(name, it) }
        }
    }

    private fun save(list: List<Knack>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("nom", it.name).put("gestes", TaskStep.json(it.steps))) }
        sp.edit().putString("liste", a.toString()).apply()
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
