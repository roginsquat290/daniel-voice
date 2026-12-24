package com.daniel.voice

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Les trajets que Daniel a déjà montrés en entier. Redemandés, ils s'affichent aussitôt, sans IA ni internet. Ils restent sur le
 * téléphone ; on les voit et on les efface dans Mémoire ([MemoryActivity]).
 */
class RouteBook(private val context: Context) {

    /**
     * [goal] : la demande, telle qu'elle a été faite. [steps] : du premier geste au dernier, avec les noms lus sur ce téléphone.
     * [old] : retenu avant la version 1.16. Quand Daniel connaît ce trajet d'avance ([GuideLibrary]), le sien part de n'importe quel écran.
     */
    data class Known(val goal: String, val steps: List<GuideStep>, val uses: Int = 0, val lastUsed: Long = 0L, val pinned: Boolean = false, val old: Boolean = false) {
        /** « WhatsApp › Marie › Joindre ». */
        val summary: String get() = steps.filter { it.act != Act.END }.mapNotNull { s -> s.app.ifBlank { s.name }.ifBlank { s.text }.takeIf { it.isNotBlank() } }.joinToString(" › ").take(160)

        /**
         * Ce qu'il reste à montrer depuis cet écran, ou null si le trajet ne peut pas commencer ici. Déjà dans l'appli, et plus loin que
         * son premier écran : le trajet reprend au premier bouton visible. [packageOf] : le paquet d'une appli, d'après son nom.
         */
        fun from(screen: GuideScreen, packageOf: (String) -> String?): List<GuideStep>? {
            fun here(s: GuideStep?) = s != null && s.located && (GuideMatch.find(s, screen)?.score ?: 0) >= GuideMatch.SURE
            val first = steps.first()
            // Un trajet connu d'avance sait de lui-même quels gestes sont déjà faits
            if (steps.any { it.skip != null }) return steps
            if (first.act !in FROM_ANYWHERE) return steps.takeIf { here(first) }
            if (first.act != Act.OPEN || packageOf(first.app) != screen.pkg || here(steps.getOrNull(1))) return steps
            return steps.dropWhile { !here(it) }.ifEmpty { steps }
        }
    }

    private val sp = context.getSharedPreferences("routes", Context.MODE_PRIVATE)
    private val prefs = Prefs(context)

    fun all(): List<Known> {
        val a = try { JSONArray(sp.getString("routes", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val s = o.optJSONArray("steps") ?: return@mapNotNull null
            Known(o.optString("goal"), (0 until s.length()).mapNotNull { k -> s.optJSONObject(k)?.let { GuideStep.of(it) } }, o.optInt("uses"), o.optLong("last"), o.optBoolean("pinned"), o.optInt("v") < FORMAT)
                .takeIf { it.goal.isNotBlank() && it.steps.isNotEmpty() }
        }
    }

    private fun save(list: List<Known>) {
        val a = JSONArray()
        list.forEach { k ->
            a.put(JSONObject().put("goal", k.goal).put("steps", JSONArray(k.steps.map { it.toJson() })).put("uses", k.uses).put("last", k.lastUsed).put("pinned", k.pinned).put("v", if (k.old) 0 else FORMAT))
        }
        sp.edit().putString("routes", a.toString()).apply()
    }

    fun find(goal: String): Known? = key(goal).let { k -> all().firstOrNull { key(it.goal) == k } }

    /** Retient un trajet suivi jusqu'au bout. Pas si la demande est vague, ou si elle touche à la banque, à la santé ou à un mot de passe. */
    fun keep(goal: String, steps: List<GuideStep>): Boolean {
        val gestures = steps.filter { it.act != Act.END && it.act != Act.OPEN }
        if (!prefs.keepRoutes || gestures.isEmpty() || !Shortcuts.isClearGoal(goal)) return false
        if (AiRouter.isSensitive(context, goal, screenText = steps.joinToString("\n") { "${it.name} ${it.text}" })) return false
        val old = find(goal)
        val rest = all().filter { key(it.goal) != key(goal) }
        val free = rest.filter { !it.pinned }.sortedByDescending { it.lastUsed }.take(MAX - 1)
        save(rest.filter { it.pinned || it in free } + Known(Shortcuts.cleanPhrase(goal), steps, (old?.uses ?: 0) + 1, System.currentTimeMillis(), old?.pinned == true))
        return true
    }

    fun forget(goal: String) = key(goal).let { k -> save(all().filter { key(it.goal) != k }) }

    /** Oublie tout, sauf ce qui est gardé. Renvoie le nombre de trajets oubliés. */
    fun forgetAll(): Int = all().let { l -> save(l.filter { it.pinned }); l.count { !it.pinned } }

    fun setPinned(goal: String, pinned: Boolean) = key(goal).let { k -> save(all().map { if (key(it.goal) == k) it.copy(pinned = pinned) else it }) }

    /** Oubli automatique de ce qui ne sert plus ([Prefs.memoryForgetDays]). */
    fun pruneStale(now: Long = System.currentTimeMillis()): Int {
        val days = prefs.memoryForgetDays
        if (days <= 0) return 0
        val (old, kept) = all().partition { !it.pinned && it.lastUsed in 1 until now - days * 86_400_000L }
        if (old.isNotEmpty()) save(kept)
        return old.size
    }

    companion object {
        const val MAX = 40
        private const val FORMAT = 2
        private val FROM_ANYWHERE = setOf(Act.OPEN, Act.HOME, Act.RECENTS, Act.NOTIFICATIONS, Act.QUICK)
        private val ARTICLES = setOf("le", "la", "les", "l", "un", "une", "des", "mon", "ma", "mes", "appli", "application", "app")
        private val PLACES = setOf("sur", "dans", "avec", "via", "depuis")

        /** « Envoyer des photos sur WhatsApp » et « envoyer une photo avec l'appli WhatsApp » : la même demande. */
        internal fun key(goal: String): String = Shortcuts.key(goal).split(' ').filter { it.isNotEmpty() && it !in ARTICLES }
            .joinToString(" ") { if (it in PLACES) "sur" else if (it.length > 3) it.trimEnd('s', 'x') else it }
    }
}
