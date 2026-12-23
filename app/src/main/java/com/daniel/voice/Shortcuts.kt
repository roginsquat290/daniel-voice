package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Raccourcis :
 *  - appris : quand l'IA réussit une tâche, Daniel retient les gestes faits. La prochaine fois que vous
 *    dites la même phrase, il les rejoue tout seul, sans réfléchir (quelques secondes au lieu de dizaines) ;
 *  - personnels : « quand je dis bonne nuit, fais mode silencieux puis éteins la lampe ».
 *
 * [onlyTaught] (édition play) : seules existent les tâches que l'utilisateur a montrées lui-même (« regarde-moi faire »).
 * Celles apprises par l'IA avec l'édition complète restent en mémoire, sans être montrées ni rejouées.
 */
class Shortcuts(context: Context, private val onlyTaught: Boolean = !Edition.AUTONOMOUS_AI) {

    private val sp = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)
    private val prefs = Prefs(context)

    init {
        migrate()
        expirePending()
    }

    /**
     * Anciennes versions : les tâches apprises étaient rejouées sans validation. Elles passent « à valider »
     * une fois (l'utilisateur les confirme), sauf celles gardées (épinglées), qui restent validées.
     */
    private fun migrate() {
        if (sp.getInt("learned_schema", 1) >= 2) return
        val a = learnedArray()
        val now = System.currentTimeMillis()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.has("pending")) continue
            if (o.optBoolean("pinned")) o.put("pending", false) else o.put("pending", true).put("created", now)
        }
        sp.edit().putString("learned", a.toString()).putInt("learned_schema", 2).apply()
    }

    /** Les tâches « à valider » depuis plus de [PENDING_DAYS] jours sont oubliées. Renvoie le nombre retiré. */
    fun expirePending(now: Long = System.currentTimeMillis()): Int {
        val a = learnedArray()
        val out = JSONArray()
        var removed = 0
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optBoolean("pending") && o.optLong("created") in 1 until now - PENDING_DAYS * 86_400_000L) removed++ else out.put(o)
        }
        if (removed > 0) sp.edit().putString("learned", out.toString()).apply()
        return removed
    }

    /**
     * Tâche apprise. [pinned] = « Garder » : jamais oubliée automatiquement ni par le rangement guidé.
     * [lastUsed] = dernière utilisation (ou date d'apprentissage), en millisecondes.
     */
    data class Learned(
        val phrase: String, val actions: JSONArray, val uses: Int, val avgMs: Long,
        val pinned: Boolean = false, val lastUsed: Long = 0L,
        /** « À valider » : jamais rejouée tant que l'utilisateur ne l'a pas validée. */
        val pending: Boolean = false, val created: Long = 0L,
        /** Montrée par l'utilisateur (« regarde-moi faire »), et non trouvée par l'IA. */
        val taught: Boolean = false
    )

    /** Raccourci personnel (« quand je dis … fais … »). */
    data class Alias(val trigger: String, val command: String, val pinned: Boolean, val lastUsed: Long)

    // ------------------------------------------------------------------ raccourcis appris

    private fun learnedArray(): JSONArray = try {
        JSONArray(sp.getString("learned", "[]"))
    } catch (_: Exception) {
        JSONArray()
    }

    private fun allLearned(): List<Learned> {
        val a = learnedArray()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            Learned(
                o.optString("phrase"), o.optJSONArray("actions") ?: JSONArray(), o.optInt("uses"), o.optLong("avgMs"),
                o.optBoolean("pinned"), o.optLong("last"), o.optBoolean("pending"), o.optLong("created"), o.optBoolean("taught")
            )
        }.filter { it.taught || !onlyTaught }
    }

    /** Tâches apprises validées (les seules rejouées). */
    fun learned(): List<Learned> = allLearned().filter { !it.pending }

    /** Tâches apprises « à valider », les plus récentes d'abord. */
    fun pendingLearned(): List<Learned> = allLearned().filter { it.pending }.sortedByDescending { it.created }

    /** Valide une tâche « à valider » : elle sera rejouée la prochaine fois. */
    fun validateLearned(phrase: String): Boolean {
        val n = key(phrase)
        val a = learnedArray()
        var done = false
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) == n && o.optBoolean("pending")) {
                o.put("pending", false).put("last", System.currentTimeMillis()); done = true
            }
        }
        if (done) sp.edit().putString("learned", a.toString()).apply()
        return done
    }

    /** Refuse une tâche « à valider » (ou toutes si [phrase] est nul). Les tâches validées ne sont pas touchées. */
    fun rejectPending(phrase: String? = null): Int {
        val n = phrase?.let { key(it) }
        val a = learnedArray()
        val out = JSONArray()
        var removed = 0
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optBoolean("pending") && (n == null || key(o.optString("phrase")) == n)) removed++ else out.put(o)
        }
        sp.edit().putString("learned", out.toString()).apply()
        return removed
    }

    /** Résumé lisible des gestes d'une tâche apprise (applications, boutons, textes). */
    fun summary(l: Learned): String {
        val parts = mutableListOf<String>()
        for (i in 0 until l.actions.length()) {
            val a = l.actions.optJSONObject(i) ?: continue
            val v = listOf("app", "name", "label", "text", "query", "contact", "place").map { a.optString(it) }.firstOrNull { it.isNotBlank() }
            parts.add(v ?: AiAgent.describeStep(a))
        }
        return parts.joinToString(" › ").take(160)
    }

    fun findLearned(raw: String): Learned? {
        val n = key(raw)
        return learned().firstOrNull { key(it.phrase) == n }
    }

    /**
     * Retient une tâche réussie, « à valider » : elle ne sera rejouée qu'après validation.
     * Seulement si la demande est claire et les gestes rejouables par libellé. Renvoie true si elle a été retenue
     * (à valider), false sinon (rien retenu, ou tâche déjà gardée).
     */
    fun saveLearned(goal: String, actions: JSONArray, taught: Boolean = false): Boolean {
        if (actions.length() == 0) return false
        // L'utilisateur peut couper l'apprentissage automatique (mémoire sélective) ; une tâche montrée exprès reste apprise
        if (!taught && (onlyTaught || !prefs.learnTasks)) return false
        if (!isClearGoal(goal) || !isReplayable(actions)) return false
        val phrase = cleanPhrase(goal)
        val n = key(phrase)
        val a = learnedArray()
        val out = mutableListOf<JSONObject>()
        var pinned = false
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (key(o.optString("phrase")) != n) out.add(o) else pinned = o.optBoolean("pinned")
        }
        val now = System.currentTimeMillis()
        // Une tâche gardée (épinglée) a déjà été validée : on met juste ses gestes à jour.
        out.add(
            JSONObject().put("phrase", phrase).put("actions", actions).put("uses", 0).put("avgMs", 0)
                .put("pinned", pinned).put("last", now).put("pending", !pinned).put("created", now).put("taught", taught)
        )
        // On garde les 60 plus récents ; les tâches gardées (épinglées) ne sont jamais retirées
        while (out.size > 60) {
            val idx = out.indexOfFirst { !it.optBoolean("pinned") }
            if (idx < 0) break
            out.removeAt(idx)
        }
        sp.edit().putString("learned", JSONArray(out).toString()).apply()
        pruneStale()
        return !pinned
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
        expirePending()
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
        /** Durée de vie d'une tâche « à valider » non confirmée. */
        const val PENDING_DAYS = 7

        private val FILLER = setOf("euh", "heu", "bon", "ben", "alors", "hein", "voila", "bah", "ok", "okay", "donc", "et", "puis")
        private val GREETING = Regex("^(bonjour|bonsoir|salut|coucou|hello|bonne nuit|merci|au revoir|ca va|oui|non|d accord)\\b")
        private val QUESTION = Regex(
            "^(qu est ce|quest ce|est ce que|quel|quelle|quels|quelles|comment|pourquoi|combien|quand|ou est|ou sont|c est quoi|qui est|qui a|tu peux me dire|sais tu|tu sais)\\b"
        )
        private val VAGUE_ANYWHERE = setOf("ca", "cela", "ceci", "truc", "machin", "pareil", "idem")
        private val VAGUE_END = setOf("le", "la", "les", "l", "lui", "leur", "y", "en", "encore", "aussi", "celui", "celle", "ici")
        private val META = Regex("^(refais|recommence|repete|continue|annule|stop|arrete)\\b|\\b(comme (tout a l heure|avant|la derniere fois|d habitude))\\b")

        /** Retire les mots de remplissage (euh, bon, alors…) en tête de phrase. */
        private fun stripFiller(k: String): String {
            val w = k.split(' ').filter { it.isNotBlank() }.toMutableList()
            while (w.isNotEmpty() && w.first() in FILLER) w.removeAt(0)
            return w.joinToString(" ")
        }

        /**
         * Demande claire, digne d'être apprise : au moins 2 mots utiles, pas une question, une salutation ni un
         * mot de remplissage, pas de pronom sans référence (« fais ça », « envoie-le »), pas de « refais ».
         */
        fun isClearGoal(goal: String): Boolean {
            if (goal.contains('?')) return false
            val k = stripFiller(key(goal))
            val words = k.split(' ').filter { it.isNotBlank() }
            if (words.size < 2) return false
            if (words.all { it in FILLER }) return false
            if (GREETING.containsMatchIn(k) || QUESTION.containsMatchIn(k) || META.containsMatchIn(k)) return false
            if (words.any { it in VAGUE_ANYWHERE }) return false
            if (words.last() in VAGUE_END) return false
            return true
        }

        /** Gestes rejouables sans IA : désignés par leur libellé, jamais par un numéro ou des coordonnées. */
        fun isReplayable(actions: JSONArray): Boolean {
            if (actions.length() == 0) return false
            for (i in 0 until actions.length()) {
                val a = actions.optJSONObject(i) ?: return false
                val type = a.optString("type")
                if (type.isBlank() || a.has("id") || type == "tap_xy") return false
                if (type in listOf("tap", "long_press") && a.optString("label").isBlank()) return false
            }
            return true
        }

        /** Texte de la demande nettoyé pour l'affichage (espaces, remplissage en tête, majuscule, sans ponctuation finale). */
        fun cleanPhrase(goal: String): String {
            var t = goal.trim().replace(Regex("\\s+"), " ")
            val lead = Regex("(?i)^(daniel|euh+|heu+|bon|alors|ben)[ ,.!]+")
            while (lead.containsMatchIn(t)) t = t.replace(lead, "")
            t = t.trimEnd('.', '!', ',', ';', ' ')
            return t.replaceFirstChar { it.uppercase() }
        }

        /** Forme comparable d'une phrase (sans accents, ponctuation ni « s'il te plaît »). */
        fun key(s: String): String = TextUtil.norm(s)
            .replace("'", " ")
            .replace(Regex("\\b(s il te plait|s il vous plait|stp|svp|merci|daniel)\\b"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }
}
