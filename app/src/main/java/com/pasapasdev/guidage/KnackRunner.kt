package com.pasapasdev.guidage

/** Le téléphone, vu par une tâche refaite. Les tests en simulent un, avec sa propre horloge (KnackRunnerTest). */
interface KnackDevice {
    val marks: Marks
    fun now(): Long
    /** Attend qu'il se passe quelque chose à l'écran, au plus [ms]. */
    fun await(ms: Long)
    fun screen(): GuideScreen
    /** La page ouverte (« appli/page »), vide si l'appli n'en dit rien. */
    fun page(): String
    /** Ouvre l'appli à sa première page. */
    fun open(pkg: String, name: String): Boolean
    fun touch(spot: Spot, long: Boolean): Boolean
    fun write(field: Spot, text: String): Boolean
    /** La touche du clavier qui lance la recherche. False : ce téléphone ne le permet pas. */
    fun enter(field: Spot): Boolean
    fun back(): Boolean
    /** Ouvre ou ferme les réglages rapides. */
    fun tiles(open: Boolean): Boolean
    /** Fait défiler la page d'un écran. False : elle est au bout. */
    fun scroll(down: Boolean): Boolean
    /** Ce geste envoie, paie, publie ou supprime : ce qu'il faut demander avant. */
    fun need(type: String, spot: Spot, s: GuideScreen): ConsentGuard.Need?
    fun ask(need: ConsentGuard.Need): Boolean
    fun progress(i: Int, n: Int)
    /** Rend la main à l'utilisateur avec cette carte ; null : la tâche reprend. */
    fun turn(card: GuideCard?)
    fun say(text: String)
}

/**
 * Refait une tâche montrée, geste après geste. Il laisse à l'appli le temps de s'afficher, cherche plus bas dans la page, et passe ce qui est
 * déjà fait. Quand un bouton reste introuvable, il rend la main à l'utilisateur et reprend ensuite, au lieu de s'arrêter. Un geste qui engage
 * attend toujours un « oui ».
 */
class KnackRunner(private val steps: List<TaskStep>, private val device: KnackDevice, private val cancelled: () -> Boolean) {

    /** « C'est fait », sur la carte. */
    @Volatile var done = false

    private sealed interface Went {
        /** La suite : le geste numéro [to]. */
        class On(val to: Int) : Went
        class Over(val text: String) : Went
    }

    private sealed interface Seek {
        class Here(val spot: Spot, val s: GuideScreen) : Seek
        object Nowhere : Seek
        object Stop : Seek
    }

    /** Ce qu'il faut dire à la fin. */
    fun run(): String {
        var i = 0
        while (i < steps.size) {
            if (cancelled()) return STOPPED
            device.progress(i + 1, steps.size)
            val step = steps[i]
            val went = when (step.kind) {
                TaskStep.Kind.OPEN -> open(i, step)
                TaskStep.Kind.TAP, TaskStep.Kind.LONG -> touch(i, step)
                TaskStep.Kind.TYPE -> type(i, step)
                TaskStep.Kind.BACK -> back(i, step)
                TaskStep.Kind.TILE -> tile(i, step)
                TaskStep.Kind.YOURS -> yours(i, tr("Touche le bouton suivant toi-même : il n'a pas de nom. Touche ensuite « C'est fait »."))
                TaskStep.Kind.SECRET -> yours(i, tr("Écris toi-même ton mot de passe ou ton code, puis touche « C'est fait »."), alone = false)
            }
            when (went) { is Went.On -> i = went.to; is Went.Over -> return went.text }
        }
        return DONE
    }

    // ------------------------------------------------------------------ attendre, chercher

    private fun until(max: Long, ok: () -> Boolean): Boolean {
        val t0 = device.now()
        while (!cancelled()) {
            if (ok()) return true
            if (device.now() - t0 >= max) return false
            device.await(120)
        }
        return false
    }

    /** Laisse à l'appli le temps de réagir, puis de se calmer. Un écran qui n'en finit pas de bouger n'est pas attendu. */
    private fun settle(since: Long, calm: Long = 250, max: Long = 2500) {
        until(max) {
            val now = device.now()
            val moved = maxOf(device.marks.window, device.marks.content)
            if (moved > since) now - moved >= calm else now - since >= 900
        }
    }

    /** Cherche ce bouton : d'abord à l'écran, le temps que la page arrive, puis plus bas, puis plus haut. */
    private fun seek(step: TaskStep, far: Boolean = true, patience: Long = PATIENCE): Seek {
        val t0 = device.now()
        var down = 0; var up = 0
        var ended = !far
        while (true) {
            if (cancelled()) return Seek.Stop
            val s = device.screen()
            TaskFinder.find(step, s)?.let { return Seek.Here(it, s) }
            val t = device.now()
            val calm = t - maxOf(t0, device.marks.window, device.marks.content) >= 600 || t - t0 > 3000
            when {
                !ended && t - t0 >= 1200 && calm -> {
                    val moved = if (down in 0 until MAX_DOWN) { down++; device.scroll(true) } else false
                    if (moved) settle(t, 200, 900) else if (up < down + MAX_UP && device.scroll(false)) { down = maxOf(down, MAX_DOWN); up++; settle(t, 200, 900) } else ended = true
                }
                ended && t - t0 >= patience -> return Seek.Nowhere
                else -> device.await(150)
            }
        }
    }

    // ------------------------------------------------------------------ les gestes

    private fun open(i: Int, step: TaskStep): Went {
        val t0 = device.now()
        if (!device.open(step.pkg, step.label)) return Went.Over(tr("Je ne trouve plus « {0} » sur ce téléphone.", step.label))
        until(6000) { step.pkg.isEmpty() || device.screen().pkg == step.pkg }
        settle(t0)
        return Went.On(i + 1)
    }

    private fun touch(i: Int, step: TaskStep): Went {
        // Juste après un geste fait par l'utilisateur, la page est la sienne : elle ne défile pas toute seule
        val here = when (val k = seek(step)) { Seek.Stop -> return Went.Over(STOPPED); Seek.Nowhere -> return missing(i, step); is Seek.Here -> k }
        // L'interrupteur est déjà dans la bonne position : le toucher ferait l'inverse
        if (step.on != null && TaskFinder.state(here.spot, here.s) == step.on) return Went.On(i + 1)
        val spot = when (val a = agree(step.kind.key, here)) { Answer.No -> return Went.Over(if (cancelled()) STOPPED else tr("D'accord, je m'arrête là, sans le faire.")); Answer.Gone -> return missing(i, step); is Answer.Go -> a.on }
        val t0 = device.now()
        if (!device.touch(spot, step.kind == TaskStep.Kind.LONG)) return missing(i, step)
        settle(t0)
        // « Suivant », puis encore « Suivant » : le second est sur la page d'après
        steps.getOrNull(i + 1)?.let { n -> if (n.kind == step.kind && n.label == step.label && n.view == step.view) until(4000) { device.screen().likeness(here.s) < 0.9f } }
        return Went.On(i + 1)
    }

    private fun type(i: Int, step: TaskStep): Went {
        // Jamais dans un autre champ, ni dans une autre appli, que ce qui a été montré
        val here = when (val k = seek(step)) { Seek.Stop -> return Went.Over(STOPPED); Seek.Nowhere -> return missing(i, step); is Seek.Here -> k }
        var t0 = device.now()
        if (!device.write(here.spot, step.text)) return missing(i, step)
        settle(t0)
        if (!TaskFinder.searches(step, here.spot)) return Went.On(i + 1)
        // La recherche est écrite : si la suite n'apparaît pas d'elle-même, il reste à la lancer, comme avec la loupe du clavier
        val next = steps.getOrNull(i + 1)?.takeIf { it.aims }
        if (next != null && until(1500) { TaskFinder.find(next, device.screen()) != null }) return Went.On(i + 1)
        val s = device.screen()
        val field = TaskFinder.again(here.spot, s) ?: s.spots.firstOrNull { it.editable && it.focused && it.pkg == here.spot.pkg } ?: return Went.On(i + 1)
        if (device.need("enter", field, s) != null) return Went.On(i + 1)
        t0 = device.now()
        if (!device.enter(field)) return yours(i, tr("Touche le champ, puis la loupe du clavier. Je continue ensuite."))
        settle(t0)
        return Went.On(i + 1)
    }

    private fun back(i: Int, step: TaskStep): Went {
        fun there() = step.page.isNotEmpty() && device.page() == step.page
        // Sans bouton « Retour » vu au moment de montrer, la page s'était peut-être refermée toute seule
        if (step.on != true) until(3000, ::there)
        var left = if (step.page.isEmpty()) 1 else 2
        while (left > 0 && !there()) {
            if (cancelled()) return Went.Over(STOPPED)
            // Le premier « Retour » ferme seulement le clavier
            if (device.screen().keyboardTop == 0) left--
            val t0 = device.now()
            if (!device.back()) break
            settle(t0)
            if (step.page.isNotEmpty()) until(1500, ::there)
        }
        return Went.On(i + 1)
    }

    private fun tile(i: Int, step: TaskStep): Went {
        var t0 = device.now()
        if (device.tiles(true)) { until(2500) { device.screen().shade }; settle(t0) }
        val here = when (val k = seek(step, patience = 2500)) { Seek.Stop -> { device.tiles(false); return Went.Over(STOPPED) }; Seek.Nowhere -> return missing(i, step).also { device.tiles(false) }; is Seek.Here -> k }
        t0 = device.now()
        if (step.on == null || TaskFinder.state(here.spot, here.s) != step.on) { device.touch(here.spot, false); settle(t0) }
        t0 = device.now()
        device.tiles(false)
        settle(t0)
        return Went.On(i + 1)
    }

    // ------------------------------------------------------------------ un geste qui engage

    private sealed interface Answer {
        object No : Answer
        /** L'écran a changé pendant la réponse : le bouton n'est plus là. */
        object Gone : Answer
        class Go(val on: Spot) : Answer
    }

    /** Un geste qui engage attend un « Oui », qui vaut pour ce message, cette personne et ce prix seulement. */
    private fun agree(type: String, here: Seek.Here): Answer {
        var spot = here.spot
        var s = here.s
        var agreed: ConsentGuard.Need? = null
        repeat(3) {
            val need = device.need(type, spot, s) ?: return Answer.Go(spot)
            if (need == agreed) return Answer.Go(spot)
            if (!device.ask(need) || cancelled()) return Answer.No
            agreed = need
            settle(device.now(), 250, 1500)
            s = device.screen()
            spot = TaskFinder.again(spot, s) ?: return Answer.Gone
        }
        return Answer.No
    }

    // ------------------------------------------------------------------ à l'utilisateur de faire

    private fun missing(i: Int, step: TaskStep): Went = when {
        step.title.isEmpty() -> yours(i, if (step.kind == TaskStep.Kind.TYPE) tr("Touche le champ à remplir toi-même : je ne trouve pas où il est. Je continue ensuite.") else tr("Touche le bouton suivant toi-même : je ne trouve pas où il est. Je continue ensuite."), step)
        step.kind == TaskStep.Kind.TYPE -> yours(i, tr("Touche le champ « {0} » toi-même : je ne trouve pas où il est. Je continue ensuite.", step.title), step)
        else -> yours(i, tr("Touche « {0} » toi-même : je ne trouve pas où c'est. Je continue ensuite.", step.title), step)
    }

    /**
     * Rend la main pour un geste, et la reprend dès qu'il est fait. [sought] : le bouton cherché, entouré s'il finit par apparaître.
     * [alone] : la suite reprend d'elle-même quand elle apparaît. Pas pour un code : son bouton « Valider » est là avant qu'il soit écrit.
     */
    private fun yours(i: Int, text: String, sought: TaskStep? = null, alone: Boolean = true): Went {
        val next = steps.getOrNull(i + 1)?.takeIf { it.aims }
        val t0 = device.now()
        val already = next != null && TaskFinder.find(next, device.screen()) != null
        val counter = tr("{0} sur {1}", i + 1, steps.size)
        var shown: GuideCard? = null
        done = false
        device.say(text)
        try {
            while (true) {
                if (cancelled()) return Went.Over(STOPPED)
                if (done) return Went.On(i + 1)
                val s = device.screen()
                val now = device.now()
                val spot = sought?.let { TaskFinder.find(it, s) }
                val clicks = device.marks.clicksSince(t0)
                val touched = maxOf(device.marks.touch, device.marks.text, clicks.lastOrNull()?.at ?: 0L).takeIf { it > t0 } ?: 0L
                when {
                    // Le champ est là : il reste à écrire
                    spot != null && sought.kind == TaskStep.Kind.TYPE && now - maxOf(t0, touched) >= 400 -> return Went.On(i)
                    // Il est apparu sans que personne n'y touche : la page était seulement lente
                    spot != null && touched == 0L -> return Went.On(i)
                    sought != null && sought.kind != TaskStep.Kind.TYPE && clicks.any { TaskFinder.names(sought, it.label) } -> { settle(now); return Went.On(i + 1) }
                    next != null && clicks.any { TaskFinder.names(next, it.label) } -> { settle(now); return Went.On(i + 2) }
                    // La suite vient d'apparaître : le geste est fait, même si l'appli n'en a rien dit
                    alone && next != null && !already && touched > 0 && now - touched >= 700 && TaskFinder.find(next, s) != null -> return Went.On(i + 1)
                    alone && i == steps.lastIndex && touched > 0 && device.marks.window > touched && now - device.marks.window >= 700 -> return Went.On(i + 1)
                    now - maxOf(t0, touched) >= GIVE_UP_MS -> return Went.Over(
                        if (sought == null) tr("Je me suis arrêté. Redemande-moi quand tu veux.")
                        else tr("Je me suis arrêté : je ne trouve pas « {0} ». L'appli a peut-être changé. Montre-moi la tâche à nouveau.", sought.title.ifEmpty { tr("le bouton suivant") })
                    )
                }
                val card = if (spot != null && sought.title.isNotEmpty()) GuideCard(tr("Touche « {0} ».", sought.title), counter, spot.zone) else GuideCard(text, counter, free = true)
                if (card != shown) { device.turn(card); shown = card }
                device.await(200)
            }
        } finally {
            device.turn(null)
        }
    }

    companion object {
        val DONE: String get() = tr("C'est fait.")
        val STOPPED: String get() = tr("Arrêté.")
        /** Une page lente a ce temps-là pour arriver, avant que la main soit rendue. */
        private const val PATIENCE = 7000L
        private const val MAX_DOWN = 8
        private const val MAX_UP = 6
        private const val GIVE_UP_MS = 60_000L
    }
}
