package com.pasapasdev.guidage

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Un geste d'une tâche montrée ([TaskRecorder]), tel qu'il sera refait ([KnackRunner]). Un bouton se retrouve par ce qui est écrit dessus et
 * par le nom que l'appli lui donne, jamais par sa place seule.
 */
data class TaskStep(
    val kind: Kind,
    /** Ce qui est écrit sur le bouton, son titre d'abord : « Wi-Fi – Connecté ». Le nom de l'appli pour [Kind.OPEN]. */
    val label: String = "",
    val text: String = "", val pkg: String = "",
    /** Le nom que l'appli donne au bouton, quand elle en donne un : « com.whatsapp:id/send ». */
    val view: String = "",
    /** Un interrupteur : la position où l'utilisateur l'a laissé. [Kind.BACK] : vrai si le bouton « Retour » a été touché. */
    val on: Boolean? = null,
    /** [Kind.BACK] : la page où l'utilisateur est revenu. */
    val page: String = "",
    /** Où était le bouton, en millièmes de l'écran : cela départage seulement deux boutons du même nom. */
    val x: Int = -1, val y: Int = -1
) {
    enum class Kind(val key: String) {
        OPEN("open_app"), TAP("tap"), LONG("long_press"), TYPE("type"), BACK("back"),
        /** Un bouton des réglages rapides, en haut de l'écran. */
        TILE("tile"),
        /** Un bouton dont rien ne dit le nom : l'utilisateur le touchera lui-même. */
        YOURS("yours"),
        /** Un mot de passe, un code ou un numéro de carte : il n'est pas retenu, l'utilisateur l'écrira lui-même. */
        SECRET("secret")
    }

    val title: String get() = label.substringBefore(PART).trim()

    /** Un bouton ou un champ à retrouver dans une appli. */
    val aims: Boolean get() = kind == Kind.TAP || kind == Kind.LONG || kind == Kind.TYPE

    /** Il peut se refaire : on sait ce qu'il faut ouvrir, toucher ou écrire. */
    val whole: Boolean get() = when (kind) {
        Kind.OPEN -> label.isNotBlank() || pkg.isNotBlank()
        Kind.TAP, Kind.LONG -> label.isNotBlank() || view.isNotBlank()
        Kind.TILE -> label.isNotBlank()
        Kind.TYPE -> text.isNotBlank()
        Kind.BACK, Kind.YOURS, Kind.SECRET -> true
    }

    fun json(): JSONObject = JSONObject().put("type", kind.key).apply {
        if (label.isNotBlank()) put(if (kind == Kind.OPEN) "name" else "label", label)
        if (text.isNotBlank()) put("text", text)
        if (pkg.isNotBlank()) put("pkg", pkg)
        if (view.isNotBlank()) put("view", view)
        if (on != null) put("on", on)
        if (page.isNotBlank()) put("page", page)
        if (x >= 0) put("x", x).put("y", y)
    }

    /** Le geste en mots : « toucher Wi-Fi ». */
    fun told(): String = when (kind) {
        Kind.OPEN -> tr("ouvrir {0}", label)
        Kind.TYPE -> tr("écrire « {0} »", text.take(40))
        Kind.LONG -> if (title.isEmpty()) tr("garder le doigt sur un bouton sans nom") else tr("garder le doigt sur {0}", title)
        Kind.TAP -> when {
            title.isEmpty() -> tr("toucher un bouton sans nom")
            on == true -> tr("activer {0}", title)
            on == false -> tr("désactiver {0}", title)
            else -> tr("toucher {0}", title)
        }
        Kind.TILE -> when (on) {
            true -> tr("activer {0} dans les réglages rapides", title)
            false -> tr("désactiver {0} dans les réglages rapides", title)
            null -> tr("toucher {0} dans les réglages rapides", title)
        }
        Kind.BACK -> tr("revenir en arrière")
        Kind.YOURS -> tr("un geste que tu feras toi-même")
        Kind.SECRET -> tr("ton mot de passe ou ton code, que tu écriras toi-même")
    }

    companion object {
        const val PART = " – "
        /** Un titre plus long est un message ou un article : il n'est pas gardé en entier. */
        private const val MAX_TITLE = 60
        private const val MAX = 120
        const val CUT = "…"

        /** Le nom d'un bouton à partir de ce qui est écrit dessus : chaque texte une seule fois, son titre d'abord. */
        fun label(parts: List<String>): String {
            val clean = parts.flatMap { it.split(PART) }.map { it.replace('\n', ' ').trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
            val title = clean.firstOrNull() ?: return ""
            if (title.length > MAX_TITLE) return title.take(MAX_TITLE).substringBeforeLast(' ') + CUT
            return clean.take(4).joinToString(PART).take(MAX)
        }

        fun of(o: JSONObject): TaskStep? {
            val kind = Kind.entries.firstOrNull { it.key == o.optString("type") } ?: return null
            return TaskStep(
                kind, o.optString("name").ifBlank { o.optString("label") }, o.optString("text"), o.optString("pkg"), o.optString("view"),
                if (o.has("on")) o.optBoolean("on") else null, o.optString("page"), o.optInt("x", -1), o.optInt("y", -1)
            ).takeIf { it.whole }
        }

        /** Les gestes gardés, ou null s'il en manque un : la tâche ne se referait pas. */
        fun all(a: JSONArray): List<TaskStep>? = (0 until a.length()).map { i -> a.optJSONObject(i)?.let { of(it) } ?: return null }.ifEmpty { null }

        fun json(steps: List<TaskStep>): JSONArray = JSONArray().apply { steps.forEach { put(it.json()) } }
    }
}

/** Retrouve à l'écran le bouton ou le champ qui a été montré. Mieux vaut ne rien trouver que toucher un bouton qui lui ressemble. */
object TaskFinder {

    private fun words(s: String) = GuideMatch.words(s)
    /** Sans ce qui change d'un jour à l'autre : « Messages, 3 non lus » et « Messages (3) » sont « messages ». « Lyon, Rhône » reste entier. */
    private fun core(s: String): String = s.indexOfFirst { it == ',' || it == '(' }.let { i -> words(if (i > 0 && s.drop(i).any { it.isDigit() }) s.take(i) else s) }
    private fun touch(s: Spot) = s.clickable || s.long || s.checked != null

    fun find(step: TaskStep, s: GuideScreen): Spot? {
        val field = step.kind == TaskStep.Kind.TYPE
        val here = s.spots.filter { (step.pkg.isEmpty() || it.pkg == step.pkg || step.kind == TaskStep.Kind.TILE && s.shade) && !it.password && it.editable == field && (it.label.isNotEmpty() || touch(it)) }
        if (step.label.isEmpty() && step.view.isEmpty()) return if (field) here.firstOrNull { it.focused } ?: here.singleOrNull() else null
        val all = if (field) here else here.filter(::touch)
        val full = words(step.label)
        val title = words(step.title)
        fun id(it: Spot) = step.view.isNotEmpty() && it.view == step.view
        fun whole(it: Spot) = it.label.trim() == step.label || full.isNotEmpty() && words(it.label) == full
        fun titled(it: Spot) = title.isNotEmpty() && words(it.label.substringBefore(TaskStep.PART)) == title
        // Le même nom : s'il y en a plusieurs, celui qui est le plus près de l'endroit montré
        for (same in listOf<(Spot) -> Boolean>({ id(it) && whole(it) }, ::whole, { id(it) && titled(it) }, ::titled))
            all.filter(same).let { if (it.isNotEmpty()) return nearest(step, it, s) }
        // Un nom un peu différent : seulement s'il n'y en a qu'un
        val start = if (step.title.endsWith(TaskStep.CUT)) words(step.title.removeSuffix(TaskStep.CUT)) else ""
        val core = core(step.title)
        for (close in listOf<(Spot) -> Boolean>(
            { id(it) && (step.label.isEmpty() || it.label.isEmpty()) },
            { start.isNotEmpty() && words(it.label).startsWith(start) },
            { core.length > 1 && core(it.label.substringBefore(TaskStep.PART)) == core },
            { title.length > 2 && it.label.split(TaskStep.PART).any { p -> words(p) == title } },
            { b -> b.label.isNotEmpty() && words(b.label.substringBefore(TaskStep.PART)).let { w -> w.length > 2 && step.label.split(TaskStep.PART).any { p -> words(p) == w } } }
        )) all.filter(close).let { if (it.size == 1) return it[0] else if (it.size > 1) return null }
        // Certaines applis ne disent pas qu'un texte se touche
        return if (field) null else here.filter { !touch(it) && whole(it) }.let { if (it.isEmpty()) null else nearest(step, it, s) }
    }

    private fun nearest(step: TaskStep, found: List<Spot>, s: GuideScreen): Spot =
        if (step.x < 0 || found.size == 1) found[0]
        else found.minByOrNull { abs(it.zone.cx * 1000 / s.width.coerceAtLeast(1) - step.x) + abs(it.zone.cy * 1000 / s.height.coerceAtLeast(1) - step.y) }!!

    /** Le même élément sur l'écran d'après : même appli, même nom, au plus près. */
    fun again(spot: Spot, s: GuideScreen): Spot? = s.spots.filter { it.pkg == spot.pkg && it.label == spot.label && it.view == spot.view && it.editable == spot.editable && touch(it) == touch(spot) }
        .minByOrNull { abs(it.zone.cx - spot.zone.cx) + abs(it.zone.cy - spot.zone.cy) }

    /** La position de cet interrupteur, ou de celui qui est sur cette ligne. Null : ce n'en est pas un. */
    fun state(spot: Spot, s: GuideScreen): Boolean? =
        spot.checked ?: s.spots.filter { it.checked != null && it.pkg == spot.pkg && spot.zone.holds(it.zone) && it.zone.area < spot.zone.area }.let { if (it.size == 1) it[0].checked else null }

    /** L'appli dit que ce bouton vient d'être touché. */
    fun names(step: TaskStep, label: String): Boolean {
        val title = words(step.title)
        return label.trim() == step.label || title.isNotEmpty() && (words(label) == words(step.label) || label.split(TaskStep.PART).any { words(it) == title })
    }

    /** Ce champ sert à chercher : il faut encore lancer la recherche. */
    fun searches(step: TaskStep, field: Spot): Boolean = listOf(step.label, field.label, field.view.substringAfter('/').replace('_', ' ')).any { GuideSight.searches(it) }
}
