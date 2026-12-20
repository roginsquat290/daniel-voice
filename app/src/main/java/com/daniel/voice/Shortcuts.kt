package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Raccourcis :
 *  - appris : quand l'IA réussit une tâche, Daniel retient les gestes faits. La prochaine fois que vous
 *    dites la même phrase, il les rejoue tout seul, sans réfléchir (quelques secondes au lieu de dizaines) ;
 *  - personnels : « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe ».
 */
class Shortcuts(context: Context) {

    private val sp = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)

    data class Learned(val phrase: String, val actions: JSONArray, val uses: Int, val avgMs: Long)

    // ------------------------------------------------------------------ raccourcis appris

    private fun learnedArray(): JSONArray = try {
        JSONArray(sp.getString("learned", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    fun learned(): List<Learned> {
        val a = learnedArray()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Learned(o.optString("phrase"), o.optJSONArray("actions") ?: JSONArray(), o.optInt("uses"), o.optLong("avgMs"))
        }
    }

    fun findLearned(raw: String): Learned? {
        val n = key(raw)
        return learned().firstOrNull { key(it.phrase) == n }
    }

    fun saveLearned(phrase: String, actions: JSONArray) {
        if (actions.length() == 0) return
        val n = key(phrase)
        val a = learnedArray()
        val out = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) != n) out.put(o)
        }
        out.put(JSONObject().put("phrase", phrase).put("actions", actions).put("uses", 0).put("avgMs", 0))
        // On garde les 60 plus récents
        val trimmed = JSONArray()
        for (i in maxOf(0, out.length() - 60) until out.length()) trimmed.put(out.get(i))
        sp.edit().putString("learned", trimmed.toString()).apply()
    }

    fun recordUse(phrase: String, ms: Long) {
        val n = key(phrase)
        val a = learnedArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) == n) {
                val uses = o.optInt("uses") + 1
                val avg = o.optLong("avgMs")
                o.put("uses", uses).put("avgMs", if (avg == 0L) ms else (avg * 2 + ms) / 3)
            }
        }
        sp.edit().putString("learned", a.toString()).apply()
    }

    fun forgetLearned(phrase: String? = null) {
        if (phrase == null) {
            sp.edit().remove("learned").apply(); return
        }
        val n = key(phrase)
        val a = learnedArray()
        val out = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) != n) out.put(o)
        }
        sp.edit().putString("learned", out.toString()).apply()
    }

    // ------------------------------------------------------------------ raccourcis personnels

    fun aliases(): Map<String, String> {
        val o = try {
            JSONObject(sp.getString("aliases", "{}"))
        } catch (_: Exception) {
            JSONObject()
        }
        return o.keys().asSequence().associateWith { o.optString(it) }
    }

    fun setAlias(trigger: String, command: String) {
        val o = try {
            JSONObject(sp.getString("aliases", "{}"))
        } catch (_: Exception) {
            JSONObject()
        }
        o.put(key(trigger), command.trim())
        sp.edit().putString("aliases", o.toString()).apply()
    }

    fun removeAlias(trigger: String): Boolean {
        val o = try {
            JSONObject(sp.getString("aliases", "{}"))
        } catch (_: Exception) {
            JSONObject()
        }
        val had = o.has(key(trigger))
        o.remove(key(trigger))
        sp.edit().putString("aliases", o.toString()).apply()
        return had
    }

    fun alias(raw: String): String? = aliases()[key(raw)]

    // ------------------------------------------------------------------ dernière commande (« refais »)

    var lastCommand: String
        get() = sp.getString("last", "") ?: ""
        set(v) = sp.edit().putString("last", v).apply()

    // ------------------------------------------------------------------ temps moyen d'une étape d'IA

    fun avgAiStepMs(provider: String): Long = sp.getLong("step_$provider", if (provider == "local") 9000L else 3500L)

    fun recordAiStep(provider: String, ms: Long) {
        val old = avgAiStepMs(provider)
        sp.edit().putLong("step_$provider", (old * 3 + ms) / 4).apply()
    }

    companion object {
        /** Forme comparable d'une phrase (sans accents, ponctuation ni « s'il te plaît »). */
        fun key(s: String): String = TextUtil.norm(s)
            .replace("'", " ")
            .replace(Regex("\\b(s il te plait|s il vous plait|stp|svp|merci|daniel)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }
}
