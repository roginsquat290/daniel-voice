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
    private val prefs = Prefs(context)

    /**
     * Tâche apprise. [pinned] = « Garder » : jamais oubliée automatiquement ni par le rangement guidé.
     * [lastUsed] = dernière utilisation (ou date d'apprentissage), en millisecondes.
     */
    data class Learned(
        val phrase: String, val actions: JSONArray, val uses: Int, val avgMs: Long,
        val pinned: Boolean = false, val lastUsed: Long = 0L
    )

    /** Raccourci personnel (« quand je dis … fais … »). */
    data class Alias(val trigger: String, val command: String, val pinned: Boolean, val lastUsed: Long)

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
            Learned(
                o.optString("phrase"), o.optJSONArray("actions") ?: JSONArray(), o.optInt("uses"), o.optLong("avgMs"),
                o.optBoolean("pinned"), o.optLong("last")
            )
        }
    }

    /** Résumé lisible des gestes d'une tâche apprise (applications, boutons, textes). */
    fun summary(l: Learned): String {
        val parts = mutableListOf<String>()
        for (i in 0 until l.actions.length()) {
            val a = l.actions.optJSONObject(i) ?: continue
            val v = listOf("app", "label", "text", "query").map { a.optString(it) }.firstOrNull { it.isNotBlank() }
            parts.add(v ?: a.optString("type").replace('_', ' '))
        }
        return parts.joinToString(" › ").take(160)
    }

    fun findLearned(raw: String): Learned? {
        val n = key(raw)
        return learned().firstOrNull { key(it.phrase) == n }
    }

    fun saveLearned(phrase: String, actions: JSONArray) {
        if (actions.length() == 0) return
        // L'utilisateur peut couper l'apprentissage automatique (mémoire sélective)
        if (!prefs.learnTasks) return
        val n = key(phrase)
        val a = learnedArray()
        val out = mutableListOf<JSONObject>()
        var pinned = false
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) != n) out.add(o) else pinned = o.optBoolean("pinned")
        }
        out.add(
            JSONObject().put("phrase", phrase).put("actions", actions).put("uses", 0).put("avgMs", 0)
                .put("pinned", pinned).put("last", System.currentTimeMillis())
        )
        // On garde les 60 plus récents ; les tâches gardées (épinglées) ne sont jamais retirées
        while (out.size > 60) {
            val idx = out.indexOfFirst { !it.optBoolean("pinned") }
            if (idx < 0) break
            out.removeAt(idx)
        }
        sp.edit().putString("learned", JSONArray(out).toString()).apply()
        pruneStale()
    }

    /** Épingle (« Garder ») ou libère une tâche apprise. */
    fun setLearnedPinned(phrase: String, pinned: Boolean) {
        val n = key(phrase)
        val a = learnedArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) == n) o.put("pinned", pinned)
        }
        sp.edit().putString("learned", a.toString()).apply()
    }

    /**
     * Oubli automatique : retire les tâches apprises et raccourcis non gardés, inutilisés depuis
     * [Prefs.memoryForgetDays] jours (0 = jamais). Renvoie le nombre d'éléments oubliés.
     */
    fun pruneStale(): Int {
        val days = prefs.memoryForgetDays
        if (days <= 0) return 0
        val limit = System.currentTimeMillis() - days * 86_400_000L
        var removed = 0
        val a = learnedArray()
        val out = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val last = o.optLong("last")
            if (!o.optBoolean("pinned") && last in 1 until limit) removed++ else {
                // Anciennes tâches sans date : on part d'aujourd'hui
                if (last == 0L) o.put("last", System.currentTimeMillis())
                out.put(o)
            }
        }
        sp.edit().putString("learned", out.toString()).apply()
        val meta = aliasMeta()
        val al = JSONObject(aliases())
        for (k in aliases().keys) {
            val m = meta.optJSONObject(k)
            if (m?.optBoolean("pinned") == true) continue
            val last = m?.optLong("last") ?: 0L
            if (last == 0L) meta.put(k, (m ?: JSONObject()).put("last", System.currentTimeMillis()))
            else if (last < limit) {
                al.remove(k); meta.remove(k); removed++
            }
        }
        sp.edit().putString("aliases", al.toString()).putString("alias_meta", meta.toString()).apply()
        return removed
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
                    .put("last", System.currentTimeMillis())
            }
        }
        sp.edit().putString("learned", a.toString()).apply()
    }

    /** Oublie une tâche, ou toutes (sauf celles gardées si [keepPinned]). */
    fun forgetLearned(phrase: String? = null, keepPinned: Boolean = true) {
        if (phrase == null) {
            if (!keepPinned) {
                sp.edit().remove("learned").apply(); return
            }
            val a = learnedArray()
            val out = JSONArray()
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                if (o.optBoolean("pinned")) out.put(o)
            }
            sp.edit().putString("learned", out.toString()).apply()
            return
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
        val meta = aliasMeta().apply { remove(key(trigger)) }
        sp.edit().putString("aliases", o.toString()).putString("alias_meta", meta.toString()).apply()
        return had
    }

    fun alias(raw: String): String? {
        val k = key(raw)
        val v = aliases()[k] ?: return null
        val meta = aliasMeta()
        meta.put(k, (meta.optJSONObject(k) ?: JSONObject()).put("last", System.currentTimeMillis()))
        sp.edit().putString("alias_meta", meta.toString()).apply()
        return v
    }

    private fun aliasMeta(): JSONObject = try {
        JSONObject(sp.getString("alias_meta", "{}"))
    } catch (_: Exception) {
        JSONObject()
    }

    /** Raccourcis personnels avec leur état « gardé » et leur dernière utilisation. */
    fun aliasList(): List<Alias> {
        val meta = aliasMeta()
        return aliases().map { (k, v) ->
            val m = meta.optJSONObject(k)
            Alias(k, v, m?.optBoolean("pinned") == true, m?.optLong("last") ?: 0L)
        }
    }

    fun setAliasPinned(trigger: String, pinned: Boolean) {
        val k = key(trigger)
        val meta = aliasMeta()
        meta.put(k, (meta.optJSONObject(k) ?: JSONObject()).put("pinned", pinned))
        sp.edit().putString("alias_meta", meta.toString()).apply()
    }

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
