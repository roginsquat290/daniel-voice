package com.pasapasdev.guidage

import java.util.concurrent.ConcurrentLinkedDeque

/*
 * « Montre-moi comment » : suit l'utilisateur geste par geste, sur le téléphone, sans rien demander à l'IA tant que le trajet se passe
 * comme prévu. Le téléphone est derrière une interface : les tests en simulent un, avec sa propre horloge (GuideRunnerTest).
 */

/** Un appui signalé par l'appli. Sa place n'est demandée à l'appli que si son nom ne suffit pas. */
class Click(val at: Long, val label: String, place: () -> Zone?, val long: Boolean = false) {
    val zone: Zone? by lazy(place)
}

/** Ce qui vient de se passer à l'écran : l'heure du dernier événement de chaque sorte (0 : aucun). */
class Marks {
    /** Un doigt posé en dehors des fenêtres de Guidâge. Toutes les applis, même celles qui ne signalent pas leurs appuis. */
    @Volatile var touch = 0L
    /** Un autre écran, une fenêtre, une autre appli. */
    @Volatile var window = 0L
    @Volatile var content = 0L
    @Volatile var scroll = 0L
        private set
    @Volatile var text = 0L
    /** Combien de fois la page a défilé depuis le dernier toucher. Une page qui s'installe le fait une fois, un doigt qui glisse, plusieurs. */
    @Volatile var scrolls = 0
        private set
    private val clicks = ConcurrentLinkedDeque<Click>()

    fun scrolled(at: Long) { scrolls = if (scroll < touch) 1 else scrolls + 1; scroll = at }

    fun click(c: Click) {
        clicks.addLast(c)
        while (clicks.size > 20) clicks.pollFirst()
    }

    fun clicksSince(t: Long): List<Click> = clicks.filter { it.at > t }

    /** Le dernier signe de vie de l'utilisateur ou de l'écran. */
    val last: Long get() = maxOf(touch, window, content, maxOf(scroll, text, clicks.peekLast()?.at ?: 0L))
    /** Le dernier signe de l'utilisateur. Un contenu qui change tout seul n'en est pas un. */
    val user: Long get() = maxOf(touch, window, scroll, maxOf(text, clicks.peekLast()?.at ?: 0L))
}

/**
 * Ce qui est affiché pendant un geste : la consigne, l'endroit entouré, et parfois un bouton (« Ouvrir WhatsApp »). Le reste aide à placer
 * la carte ([GuidePlace]) : elle ne doit couvrir ni ce que l'utilisateur va toucher, ni ce qu'il touchera juste après.
 */
data class GuideCard(
    val text: String, val counter: String = "", val zone: Zone? = null, val button: String = "",
    /** Où c'est, en mots : « En bas à droite ». */
    val place: String = "",
    /** Où l'endroit devrait apparaître, tant qu'il n'est pas trouvé (« bas droite »). */
    val at: String = "",
    /** L'endroit du geste suivant, s'il est déjà à l'écran. */
    val next: Zone? = null,
    /** L'utilisateur choisit lui-même dans la page : une photo, un message. */
    val free: Boolean = false,
    /** Le doigt reste posé. */
    val long: Boolean = false,
    /** Il y a une consigne d'avant : la flèche « précédent » est là. */
    val back: Boolean = false,
    /** Les réponses possibles à une question : un grand bouton chacune. */
    val choices: List<String> = emptyList(),
    /** Le chemin du doigt, qu'une main montre par-dessus l'appli ([GuideOverlay]) : up, down, left, right, et shade ou shade2 depuis le haut de l'écran. */
    val finger: String = ""
) {
    /** La consigne entière, comme elle est écrite et dite : « En bas à droite, touche le trombone. » */
    val said: String get() = GuideText.with(place, text)
}

/** La touche du clavier qui valide. [name] : ce que le clavier en dit, vide s'il n'en dit rien. [zone] : null si sa place n'est pas sûre. */
class EnterKey(val name: String, val zone: Zone?)

/** Le téléphone, vu par le guidage. */
interface GuideDevice {
    val marks: Marks
    /** Les lanceurs (écran d'accueil). */
    val homes: Set<String>
    fun now(): Long
    /** Attend qu'il se passe quelque chose (toucher, écran qui change, geste suivant arrivé, bouton de la carte), au plus [ms]. */
    fun await(ms: Long)
    /** Attend [ms], quoi qu'il se passe. */
    fun pause(ms: Long)
    /** Réveille [await]. Appelé depuis d'autres fils. */
    fun wake()
    fun screen(): GuideScreen
    fun show(card: GuideCard)
    fun say(text: String)
    /** Se tait tout de suite. */
    fun hush()
    /** Le geste a été vu : une petite vibration le dit aussitôt. */
    fun seen()
    /** Le paquet de cette appli, ou null si elle n'est pas installée. */
    fun packageOf(app: String): String?
    fun appName(pkg: String): String
    fun open(pkg: String): Boolean
    /** Guidâge écrit dans ce champ (jamais dans l'édition play). */
    fun write(field: Spot, text: String): Boolean
    /** Présent dans la page mais hors de l'écran : 1 plus bas, -1 plus haut, 0 s'il n'y est pas. */
    fun hidden(names: List<String>): Int
    /** Ce bouton envoie, appelle, publie, paie ou supprime. */
    fun engages(spot: Spot, screen: GuideScreen): ConsentGuard.Kind?
    /** La touche du clavier qui lance la recherche ou valide, ou null si aucun clavier n'est ouvert. */
    fun enterKey(): EnterKey? = null
}

/** Celui qui connaît le chemin : l'IA, ou rien si aucune n'est configurée. */
interface GuidePlanner {
    /** Où l'on en est quand on demande un trajet. [screen] null : l'écran n'est pas encore connu. */
    class Request(val goal: String, val screen: GuideScreen?, val situation: String = "", val done: List<String> = emptyList(), val missing: String = "")

    /** Demande un trajet et rend la main aussitôt : les gestes arrivent dans la [Route]. Null si aucune IA ne peut répondre. */
    fun ask(r: Request): Route?
    /** La réponse n'est plus attendue. */
    fun drop(route: Route)
    /** Cet écran peut être montré à une IA (il n'affiche rien de sensible, ou l'IA est sur le téléphone). */
    fun canSee(screen: GuideScreen): Boolean
}

class GuideRunner(
    private val goal: String, private val device: GuideDevice, private val planner: GuidePlanner,
    /** Guidâge ouvre lui-même les applis du trajet et écrit les textes connus. Sinon (édition play), l'utilisateur fait tout. */
    private val acts: Boolean,
    /** L'appli que Guidâge peut ouvrir même sans [acts] : celle que l'utilisateur a nommée (docs/play/DECLARATIONS.md le promet). */
    private val free: Set<String> = emptySet(),
    /** Ce qui s'affiche tant que l'IA n'a pas donné le premier geste. */
    private val searching: GuideCard = GuideCard(GuideText.SEARCHING),
    /** Le trajet commence sur une page qui vient de s'ouvrir : le temps qu'on lui laisse pour arriver. */
    private val patience: Long = 0
) {
    enum class End { DONE, ANSWER, ASK, WEB, STOPPED, IDLE, FAILED }

    /**
     * [steps] : le trajet vraiment suivi, avec les noms lus à l'écran ; vide s'il n'est pas à retenir. [lost] : l'endroit cherché n'était
     * nulle part. [choices] : la demande n'est pas claire, et voici ce qu'elle peut vouloir dire ([End.ASK]). [End.WEB] : cela se cherche sur
     * internet, et l'unique geste dit quoi écrire.
     */
    class Result(val end: End, val text: String, val steps: List<GuideStep> = emptyList(), val lost: Boolean = false, val choices: List<String> = emptyList())

    /**
     * Un geste fait, à la place [index] de [route]. [sure] : vu avec certitude ; sinon, on peut y revenir si la suite ne vient pas.
     * [zone] : l'endroit touché. [skipped] : il n'y avait rien à faire.
     */
    private class Made(
        val step: GuideStep, val route: Route, val index: Int, val screen: GuideScreen?, val pkg: String, val sure: Boolean, val zone: Zone? = null, val skipped: Boolean = false,
        /** Un texte écrit par l'utilisateur, et non par Guidâge. */
        val byUser: Boolean = false
    )

    private sealed class Next {
        object Done : Next()
        object Skipped : Next()
        class Jump(val index: Int) : Next()
        class Back(val made: Int) : Next()
        class Replan(val route: Route) : Next()
        /** Un geste manquait avant celui-ci. */
        class First(val step: GuideStep) : Next()
        class Over(val result: Result) : Next()
    }

    private var route = Route()
    private var i = 0
    private val made = mutableListOf<Made>()
    private var replans = 0
    private var stuck = 0
    /** « Suivant » a été touché : le geste n'a pas été vu, le trajet n'est pas à retenir. */
    private var byHand = false
    /** Un écran sensible a été traversé, ou un bouton n'avait pas de nom : rien n'est à retenir. */
    private var private = false
    /** Gestes crus faits à tort : la fois suivante, il faut une preuve. */
    private val doubted = HashSet<GuideStep>()
    /** Le dernier appui reconnu. Certaines applis signalent deux fois le même. */
    private var lastHit: Click? = null
    /** L'utilisateur a pris de l'avance : l'heure à partir de laquelle le geste suivant est à regarder. */
    private var ahead = 0L
    /** Un message vocal vient de partir. */
    private var sent = false

    /** L'heure de la première consigne affichée, 0 s'il n'y en a pas eu. */
    var began = 0L
        private set
    private var showing = false

    /** L'utilisateur enregistre un message vocal : Guidâge se tait, sa voix y serait. */
    @Volatile var recording = false
        private set

    @Volatile private var stop = false
    @Volatile private var next = false
    @Volatile private var repeat = false
    @Volatile private var pressed = false
    @Volatile private var back = false

    fun stop() { stop = true; device.wake() }
    /** « Suivant », au doigt ou à la voix. */
    fun next() { next = true; device.wake() }
    fun repeat() { repeat = true; device.wake() }
    /** Le bouton de la carte (« Ouvrir WhatsApp », « Continuer »). */
    fun press() { pressed = true; device.wake() }
    /** La flèche « précédent » : revoir la consigne d'avant. */
    fun back() { back = true; device.wake() }

    /** [first] : le trajet déjà demandé. [app] : l'appli à ouvrir tout de suite, pendant que l'IA répond. */
    fun run(first: Route, app: String = ""): Result {
        route = first
        if (app.isNotEmpty()) (open(GuideStep(Act.OPEN, app = app)) as? Next.Over)?.let { return it.result }
        else if (first[0] == null) card(searching)
        while (true) {
            val step = arrive() ?: rest() ?: return over(null)
            if (stop) return stopped()
            if (step.act == Act.ASK) return Result(End.ASK, step.say.ifEmpty { GuideText.of(step) }, choices = step.on)
            if (step.act == Act.WEB) return Result(End.WEB, step.text, listOf(step))
            if (step.act == Act.END) {
                // L'appli est ouverte, et c'est tout : la personne voulait savoir comment faire la suite
                if (opened() && !OPENS.containsMatchIn(TextUtil.norm(goal)) && rest() != null) continue
                if (made.lastOrNull()?.step?.act == Act.TYPE && unsent(device.screen())) { route.insert(i, ENTER); keyed = made.size; continue }
                return over(step)
            }
            // Choisir un résultat : encore faut-il avoir lancé la recherche
            if (step.act == Act.PICK && made.lastOrNull()?.step?.act == Act.TYPE && device.screen().let { unsent(it) && proposals(it).isEmpty() }) { route.insert(i, ENTER); keyed = made.size; continue }
            next = false; pressed = false; instruction = null
            when (val r = if (step.act == Act.OPEN) open(step) else follow(step)) {
                Next.Done -> { if (made.lastOrNull()?.skipped != true) keep(step); i++ }
                Next.Skipped -> { keep(step); byHand = true; i++ }
                is Next.Jump -> i = r.index
                is Next.Back -> {
                    i = made[r.made].index
                    while (made.size > r.made) made.removeAt(made.size - 1)
                    past.removeAll { it.route === route && it.index >= i }
                }
                is Next.Replan -> { route = r.route; i = 0 }
                is Next.First -> { route.insert(i, r.step); keyed = made.size }
                is Next.Over -> return r.result
            }
            review = -1; reviewed = null
            if (stop) return stopped()
        }
    }

    private fun stopped() = Result(End.STOPPED, GuideText.STOPPED)

    /** Le geste à montrer, dès qu'il est arrivé. Null : il n'y en a plus. */
    private fun arrive(): GuideStep? {
        val from = device.now()
        while (!stop) {
            route[i]?.let { return it }
            if (route.closed || device.now() - from > ANSWER_MS) return null
            // L'appli est ouverte, l'IA réfléchit encore
            if (device.now() - from > 700) if (made.any { it.step.act != Act.OPEN }) card(GuideText.LOOKING) else card(searching)
            device.await(200)
        }
        return null
    }

    /** Rien n'a encore été montré, à part l'ouverture de l'appli. */
    private fun opened() = made.isNotEmpty() && made.all { it.step.act == Act.OPEN }

    /** Le trajet s'arrête sans dire que c'est fini (réponse coupée, petite IA) : on demande la suite, une fois l'écran calmé. */
    private fun rest(): GuideStep? {
        if (stop || made.isEmpty() || byHand && opened() || stuck >= 1) return null
        card(GuideText.LOOKING)
        repeat(8) { if (!stop && device.now() - device.marks.last < 300) device.pause(120) }
        val s = device.screen()
        if (!planner.canSee(s)) return null
        route = replan(s, if (opened()) ai("l'application est ouverte : donne maintenant chaque geste à faire dedans, jusqu'au bout", "the app is open: now give every gesture to make in it, to the very end")
            else ai("tous les gestes prévus sont faits : donne la suite, ou seulement \"end\" si c'est fini", "all the planned steps are done: give the next ones, or only \"end\" if it is finished")) ?: return null
        i = 0
        return arrive()
    }

    /** La touche du clavier a été ajoutée au trajet à ce moment-là : une fois suffit, même si l'utilisateur n'en a pas voulu. */
    private var keyed = -1

    /** Une recherche est écrite, et le clavier attend encore : sans sa touche, rien ne se lance. L'IA l'oublie souvent. */
    private fun unsent(s: GuideScreen): Boolean {
        val m = made.lastOrNull()?.takeIf { keyed != made.size } ?: return false
        if (m.step.act != Act.TYPE || s.keyboardTop <= 0) return false
        val field = written(s) ?: return false
        return field.text.isNotBlank() && !field.password && (GuideSight.searches(field.label) || GuideSight.searches(m.step))
    }

    private fun over(end: GuideStep?): Result {
        if (stop) return stopped()
        val said = end?.say?.takeUnless { GuideText.releases(it) }.orEmpty()
        return when {
            end == null && made.isEmpty() -> Result(End.FAILED, route.error ?: tr("Je n'ai pas trouvé comment faire."), lost = true)
            // Ouvrir l'appli n'est pas montrer comment faire : autant le dire
            opened() && !byHand && said.isEmpty() && !OPENS.containsMatchIn(TextUtil.norm(goal)) -> device.appName(made.last().pkg).let { app ->
                val why = route.error
                Result(End.FAILED, if (why != null) tr("J'ai ouvert {0}, mais je n'ai pas pu chercher la suite : {1}.", app, why.trimEnd('.')) else tr("J'ai ouvert {0}, mais je n'ai pas trouvé la suite. Redemande-moi avec d'autres mots.", app), lost = true)
            }
            made.isEmpty() && !byHand -> Result(End.ANSWER, said.ifEmpty { GuideText.OVER })
            byHand -> Result(End.DONE, GuideText.OVER)
            else -> Result(End.DONE, said.ifEmpty { GuideText.OVER }, if (private) emptyList() else made.map { it.step } + (end ?: GuideStep(Act.END)))
        }
    }

    // ------------------------------------------------------------------ ce qui s'affiche

    private var shown: GuideCard? = null

    private fun card(text: String, button: String = "") = card(GuideCard(text, button = button))

    /** [own] : la consigne de ce geste, que l'on pourra revoir. Le reste (« Je regarde où c'est ») ne se revoit pas. */
    private fun card(c: GuideCard, own: Boolean = false) = c.copy(counter = counter(), back = past.isNotEmpty()).let {
        if (showing && began == 0L) began = device.now()
        if (own) instruction = it
        // Pendant que l'on revoit une consigne, celle du moment attend
        if (it != shown) { shown = it; if (review < 0) device.show(it) }
    }

    // ------------------------------------------------------------------ revoir la consigne d'avant

    /** Une consigne déjà donnée, celle du geste [index] de [route]. */
    private class Past(val step: GuideStep, val card: GuideCard, val route: Route, val index: Int)
    private val past = ArrayList<Past>()
    /** La consigne du geste en cours, telle qu'elle a été affichée la dernière fois. */
    private var instruction: GuideCard? = null
    /** La consigne que l'on revoit, à cette place de [past] ; -1 : celle du moment est affichée. */
    private var review = -1
    private var reviewed: GuideScreen? = null

    private fun keep(step: GuideStep) { instruction?.takeIf { it.text.isNotBlank() }?.let { past.add(Past(step, it, route, i)) } }

    /** La flèche « précédent » et le bouton « Continuer ». Le geste du moment reste suivi pendant ce temps. */
    private fun look(s: GuideScreen?) {
        if (back) {
            back = false
            if (past.isEmpty()) return
            review = if (review < 0) past.lastIndex else maxOf(0, review - 1)
            reviewed = s ?: device.screen()
            val p = past[review]
            // Le même bouton est peut-être encore là : l'anneau y revient. Une case déjà cochée ne se touche pas deux fois
            val f = if (p.step.located) GuideMatch.find(p.step, reviewed!!)?.takeIf { it.score >= GuideMatch.SURE && it.spot.checked == null } else null
            device.show(p.card.copy(zone = f?.zone, next = null, button = GuideText.RESUME, back = review > 0, place = if (f != null) GuideText.place(f.zone, reviewed!!) else p.card.place))
            device.say(p.card.said)
        } else if (review >= 0) {
            val asked = pressed
            pressed = false
            // « Continuer », ou l'écran a changé : la personne a refait le geste
            if (asked || s != null && s.spots.isNotEmpty() && reviewed?.let { s.likeness(it) < CHANGED } == true) {
                review = -1; reviewed = null
                shown?.let { device.show(it); if (!recording) device.say(it.said) }
            }
        }
    }

    /** Choisir parmi ce que l'appli propose pendant que l'on écrit. Une seule ligne : c'est elle. Dans une recherche, le clavier en trouve davantage. */
    private fun among(step: GuideStep, some: List<Spot>, s: GuideScreen): GuideCard {
        val one = some.singleOrNull()?.zone
        val c = awaited(step)
        return c.copy(text = if (unsent(s)) tr("{0} S'il n'y est pas, touche la loupe du clavier.", c.text) else c.text, zone = one, place = if (one != null) GuideText.place(one, s) else "")
    }

    /** Le geste [step], avant que l'endroit soit trouvé : la carte laisse libre la partie de l'écran où il devrait apparaître. */
    private fun awaited(step: GuideStep): GuideCard {
        val finger = finger(step)
        return GuideCard(
            GuideText.of(step), place = if (step.act.target) GuideText.expected(step.at) else "", at = if (finger.startsWith("shade")) "haut" else if (step.act.target || step.act == Act.LOOK) step.at else "",
            free = step.act == Act.PICK || step.act == Act.SCROLL, long = step.act == Act.LONG, finger = finger
        )
    }

    /** Faire défiler vers le bas, c'est pousser la page vers le haut. */
    private fun finger(step: GuideStep): String {
        val dir = when (step.dir) { "up", "haut" -> "up"; "left", "gauche" -> "left"; "right", "droite" -> "right"; else -> "down" }
        return when (step.act) {
            Act.SCROLL -> mapOf("up" to "down", "down" to "up", "left" to "right", "right" to "left").getValue(dir)
            Act.SWIPE -> dir
            Act.NOTIFICATIONS -> "shade"
            Act.QUICK -> "shade2"
            else -> ""
        }
    }

    /** « 2 sur 4 » quand tout le trajet est connu, « Étape 2 » tant qu'il arrive. */
    private fun counter(): String {
        fun GuideStep.gesture() = act != Act.OPEN && act != Act.END
        if (route[0] == null && made.none { it.step.gesture() }) return ""
        val k = made.count { it.step.gesture() && !it.skipped } + 1
        // Un geste qui n'aura peut-être pas lieu n'est compté qu'une fois affiché
        val total = k - 1 + route.steps().drop(i).withIndex().count { (n, it) -> it.gesture() && (n == 0 || it.skip != Skip.ABSENT && it.skip != Skip.NO_CHAT) }
        return when { !route.complete -> tr("Étape {0}", k); total <= 1 || k > total -> ""; else -> tr("{0} sur {1}", k, total) }
    }

    // ------------------------------------------------------------------ ouvrir une appli

    private fun open(step: GuideStep): Next {
        val pkg = device.packageOf(step.app) ?: return replan(device.screen(), ai("l'application « ${step.app} » n'est pas installée", "the app \"${step.app}\" is not installed"))?.let { Next.Replan(it) }
            ?: Next.Over(Result(End.FAILED, tr("L'application {0} n'est pas installée.", step.app), lost = true))
        fun there() = device.screen().let { it.pkg == pkg && !it.shade }
        fun done(): Next {
            if (made.lastOrNull()?.let { it.step.act == Act.OPEN && it.pkg == pkg } != true) made.add(Made(step.copy(say = "", on = emptyList()), route, i, null, pkg, sure = true))
            return Next.Done
        }
        if (there()) return done()
        val name = device.appName(pkg)
        var since = device.now()
        // L'IA a choisi cette appli, et dans l'édition play c'est l'utilisateur qui l'ouvre
        var waiting = !acts && pkg !in free
        if (waiting) { showing = true; card(tr("Ouvre {0}.", name), button = tr("Ouvrir {0}", name)); device.say(tr("Ouvre {0}.", name)) }
        else if (device.open(pkg)) card(tr("J'ouvre {0}.", name))
        else return Next.Over(Result(End.FAILED, tr("Je n'arrive pas à ouvrir {0}.", name)))
        while (!stop) {
            if (next) return Next.Skipped
            if (back || review >= 0) look(null)
            if (repeat) { repeat = false; device.say(shown?.text ?: tr("Ouvre {0}.", name)) }
            if (pressed) { pressed = false; if (device.open(pkg)) { waiting = false; since = device.now(); card(tr("J'ouvre {0}.", name)) } }
            if (there()) return done()
            if (!waiting && device.now() - since > OPEN_MS) return done() // une appli lente, ou qui passe par une autre : la suite s'adapte
            if (waiting && device.now() - maxOf(since, device.marks.user) > IDLE_MS) return Next.Over(Result(End.IDLE, GuideText.IDLE))
            device.await(150)
        }
        return Next.Done
    }

    // ------------------------------------------------------------------ suivre un geste

    /** Ce que l'on sait du geste en cours. */
    private inner class Watch(val step: GuideStep) {
        var t0 = if (ahead > 0) ahead else device.now()
        /** L'écran de départ : celui où l'endroit à toucher est apparu, ou l'écran calmé pour un geste sans endroit précis. */
        var before: GuideScreen? = null
        var target: GuideMatch.Found? = null
        /** 0 : l'endroit à toucher n'est pas à l'écran. */
        var seenAt = 0L
        var missingAt = t0
        var goneAt = 0L
        /** Le geste suivant était déjà possible avant que celui-ci soit fait. */
        var nextBefore = false
        /** Il y était sous son propre nom, et non à défaut d'un autre champ. */
        var sureBefore = false
        /** L'endroit du geste suivant : la carte ne le couvre pas non plus. */
        var next: Zone? = null
        var nextAt = 0L
        /** La consigne a été dite ; l'avertissement aussi. */
        var told = false
        /** Ce qui a été proposé pour un geste d'un trajet connu d'avance ([offer]). */
        var offered = ""
        var warned = false
        /** Guidâge a écrit le texte lui-même. */
        var wrote = false
        val notes = HashSet<String>()
        var spokenAt = t0
        var reminded = false
        /** L'écran du geste précédent n'est plus là : s'il revient, c'est que l'utilisateur est revenu en arrière. */
        var left = false
        var replan: Route? = null
        /** L'IA n'a pas pu aider pour cet écran. */
        var alone: GuideScreen? = null
        var drags = 0
        var lastScroll = 0L
        /** Le dernier toucher qui ressemble à un appui : ni un défilement, ni une frappe au clavier. */
        var tapAt = 0L
        /** Après un message vocal, la barre du message est revenue. */
        var backAt = 0L
        var hushedAt = 0L
        /** Depuis quand l'écran se lit vide. */
        var blankAt = 0L
        /** La liste des discussions a été affichée pendant ce geste : celle qui s'ouvre ensuite, l'utilisateur l'a choisie. */
        var listed = false
        /** Ce qui s'est mis en travers du chemin ([hurdle]), tant que c'est à l'écran ; les profils proposés ; ce que l'utilisateur a voulu garder ouvert. */
        var aside = ""
        var who: GuideSight.Who? = null
        val kept = HashSet<String>()
        /** La touche du clavier, et l'heure où elle a été cherchée. */
        var key: EnterKey? = null
        var keyAt = 0L
        var closedAt = 0L
        init { ahead = 0L }

        /** Le nom de l'endroit cherché, pour les phrases. */
        val name: String get() = step.name.substringBefore(" – ").take(40)
    }

    private val marks get() = device.marks
    private fun following(): GuideStep? = route[i + 1]

    /** Le bouton suivant, s'il est à l'écran. Un geste qui n'aura peut-être pas lieu ne cache pas celui d'après. */
    private fun nextFound(s: GuideScreen): GuideMatch.Found? {
        var k = i + 1
        while (true) {
            val n = route[k++] ?: return null
            if (n.located) GuideMatch.find(n, s)?.let { return it }
            if (n.skip != Skip.ABSENT) return null
        }
    }

    private fun nextSure(s: GuideScreen) = (nextFound(s)?.score ?: 0) >= GuideMatch.SURE

    /** C'est le dernier geste du trajet. */
    private fun ending(): Boolean {
        var k = i + 1
        while (route[k]?.skip == Skip.ABSENT) k++
        return route[k].let { it == null || it.act == Act.END }
    }

    private fun follow(step: GuideStep): Next {
        showing = true
        val last = made.lastOrNull()
        val sends = step.act == Act.TAP && GuideMatch.name(step.on, "envoyer") >= GuideMatch.SURE
        // Le message vocal est parti quand le doigt s'est levé : « Touche Envoyer » n'a plus d'objet
        if (sent) { sent = false; if (sends && GuideMatch.find(step, device.screen()) == null) return Next.Jump(i + 1) }
        val w = Watch(step)
        // L'enregistrement tourne peut-être encore
        if (sends && last?.step?.talks == true) { w.told = true; w.warned = true }
        // La consigne tout de suite ; l'anneau dès que l'endroit est trouvé. Un geste peut-être inutile attend d'avoir vu l'écran.
        if (step.skip == null) card(if (step.act == Act.TYPE && acts && step.text.isNotEmpty()) GuideCard(step.say.ifEmpty { tr("J'écris « {0} ».", step.text) }, at = step.at) else awaited(step), own = true)
        var looked = 0L
        var cost = 0L
        try {
            while (!stop) {
                if (next) { next = false; if (w.aside.isEmpty()) return Next.Skipped else w.kept.add(w.aside) }
                if (back || pressed && review >= 0) look(null)
                if (repeat) { repeat = false; say(w, shown?.said ?: GuideText.of(step)) }
                if (pressed) { pressed = false; if (step.act == Act.LOOK && shown?.button == GuideText.RESUME) return done(w); last?.pkg?.let { device.open(it) } }
                // Un doigt se pose sur le micro : Guidâge se tait avant même de relire l'écran, sa voix serait enregistrée
                if (w.seenAt != 0L && marks.touch > maxOf(w.seenAt, w.hushedAt) && speaks(w)) { w.hushedAt = marks.touch; device.hush() }

                // L'appui est signalé par l'appli : inutile de relire l'écran, le geste suivant s'affiche aussitôt
                reported(w)?.let { lastHit = it; return done(w) }

                // Relire l'écran coûte : souvent juste après un geste, plus rarement quand seul le contenu bouge
                val gap = maxOf(if (device.now() - maxOf(w.t0, marks.user) < 2500) 60L else 300L, cost)
                (looked + gap - device.now()).let { if (it > 0) device.pause(it) }
                val start = device.now()
                val s = device.screen()
                val now = device.now()
                looked = now
                cost = now - start
                watchTouch(w, now)
                // Une page qui se redessine se lit vide un instant : cela ne prouve rien
                if (s.spots.isNotEmpty()) w.blankAt = 0L else if (w.blankAt == 0L) w.blankAt = now
                if (w.blankAt != 0L && now - w.blankAt < BLANK_MS) { device.await(60); continue }
                if (last?.screen != null && s.likeness(last.screen) < CHANGED) w.left = true
                if (review >= 0) look(s)
                if (hurdle(w, s, now, last)) { if (!idle(w, now)) { device.await(200); continue } else return Next.Over(Result(End.IDLE, GuideText.IDLE)) }
                w.who?.let { who ->
                    // Le profil est choisi : si c'était le geste demandé, il est fait
                    w.who = null
                    if (step.located && step.on.any { GuideMatch.words(it) in who.names }) return done(w)
                }

                val needed = if (step.skip == null) true else needed(w, s, now, last)
                if (needed == false) return if (w.told) done(w) else passed(w, s)
                if (needed == null) {
                    // Rien d'autre à suivre : la fin de ce geste se lit dans needed()
                } else if (step.located) {
                    val f = GuideMatch.find(step, s)
                    if (step.talks) talk(w, s, now)?.let { return it }
                    if (!recording) {
                        if (step.act == Act.TYPE) typing(w, f, s, now)?.let { return it } else if (w.seenAt != 0L) tapped(w, f, s, now)?.let { return it }
                        if (f != null) found(w, f, s, now) else missing(w, s, now, last)?.let { return it }
                    }
                } else if (step.act == Act.ENTER) {
                    enter(w, s, now, last)?.let { return it }
                } else if (step.act == Act.LOOK) {
                    if (away(s, last)) comeBack(w, last) else card(awaited(step).copy(zone = GuideSight.look(step, s), button = GuideText.RESUME), own = true)
                } else {
                    if (w.before == null && (now - marks.last >= 200 || now - w.t0 >= 900 || step.act == Act.SCROLL)) {
                        w.before = s
                        w.nextBefore = nextFound(s) != null
                        w.sureBefore = nextSure(s)
                    }
                    free(w, s, now)?.let { return it }
                    if (away(s, last)) comeBack(w, last) else if (shown?.button?.isNotEmpty() == true) card(awaited(step), own = true)
                    // « Choisis ton profil » : ils sont tous entourés ensemble
                    else if (step.act == Act.PICK) GuideSight.who(s)?.zone?.let { card(awaited(step).copy(zone = it), own = true) } ?: proposals(s).let { p -> if (p.isNotEmpty()) card(among(step, p, s), own = true) }
                }
                if (!w.told && needed == true && (!step.located || now - w.t0 >= SPEAK_MS)) { w.told = true; say(w, shown?.said ?: GuideText.of(step)) }

                if (idle(w, now)) return Next.Over(Result(End.IDLE, GuideText.IDLE, lost = step.located && w.seenAt == 0L))

                device.await(if (w.seenAt == 0L || now - marks.touch < 2500 || step.act == Act.TYPE) 120 else 700)
            }
        } finally {
            recording = false
            w.replan?.let { if (it !== route && it[0] == null) planner.drop(it) }
        }
        return Next.Done
    }

    /** Personne ne touche rien : Guidâge répète une fois, puis s'arrête. */
    private fun idle(w: Watch, now: Long): Boolean {
        val still = now - maxOf(w.t0, w.spokenAt, marks.user)
        if (still >= REMIND_MS && still < IDLE_MS && !w.reminded) { w.reminded = true; say(w, shown?.said ?: GuideText.of(w.step)) }
        return still >= IDLE_MS
    }

    /** Pendant que l'on revoit une consigne, celle du moment attend son tour : elle sera dite en y revenant. */
    private fun say(w: Watch, text: String) {
        w.spokenAt = device.now()
        if (!recording && review < 0) device.say(text)
    }

    /** Une phrase affichée à la place de la consigne, et dite une seule fois pendant ce geste. */
    private fun note(w: Watch, text: String, button: String = "", finger: String = "") {
        card(GuideCard(text, button = button, finger = finger))
        if (w.notes.add(text)) { w.told = true; say(w, text) }
    }

    /**
     * Un trajet connu d'avance part de n'importe quel écran de l'appli : ce geste est-il à faire ? False : il est fait, ou n'a pas lieu
     * d'être. Null : on ne le sait pas encore (l'appli s'ouvre), ou la suite se lit ici, et non dans [tapped] ou [free].
     */
    private fun needed(w: Watch, s: GuideScreen, now: Long, last: Made?): Boolean? {
        val step = w.step
        val settled = now - marks.last >= SETTLED_MS
        if (step.skip == Skip.ABSENT) {
            if (w.seenAt != 0L) return true
            val f = GuideMatch.find(step, s)
            // Le bouton qui vient d'être touché est encore là un instant : ce n'est pas la confirmation attendue
            if (f != null && (last?.zone?.near(f.zone, 8) != true || GuideMatch.name(last.step.on, f.spot.label) < GuideMatch.SURE)) return true
            shown?.let { card(it.copy(zone = null, place = "", next = null)) }
            val age = now - w.t0
            return if (nextSure(s) || age >= ABSENT_MS && settled || age >= LOOK_MS) false else null
        }
        if (permission(s)) { note(w, GuideText.YOUR_CHOICE); return null }
        if (away(s, last)) { if (now - w.t0 >= SLOW_MS) comeBack(w, last); return null }
        if (s.shade || s.spots.size < 3 || last != null && last.pkg.isNotEmpty() && s.pkg != last.pkg) return null
        val calm = settled || now - w.t0 >= SLOW_MS
        when (step.skip) {
            Skip.NEXT_HERE -> {
                // Un détour, que la suite n'a pas évité : ce bouton est à toucher comme un autre
                if (step.located && (w.seenAt != 0L || calm && !nextSure(s) && GuideMatch.find(step, s) != null)) return true
                if (step.located && !calm) return if (nextSure(s)) false else null
                val some = if (step.act == Act.PICK) proposals(s) else emptyList()
                if (some.isEmpty() && nextSure(s)) return false
                offer(w, if (some.isEmpty()) awaited(step) else among(step, some, s), sure = calm)
            }
            Skip.NO_CHAT -> {
                if (!s.chat) return if (calm || nextSure(s)) false else null
                offer(w, awaited(step))
                return null
            }
            else -> {
                if (s.chat) {
                    if (step.on.isEmpty() || w.listed || GuideMatch.titled(step.name, s)) return false
                    // Une autre discussion est ouverte : ce serait envoyé à quelqu'un d'autre
                    offer(w, GuideCard(GuideText.GO_BACK))
                    return null
                }
                if (calm || marks.touch > w.t0) w.listed = true
                val row = if (step.on.isEmpty()) null else GuideMatch.person(step.name, s)
                offer(w, if (row == null) awaited(step) else GuideCard(GuideText.of(step), zone = row.zone, place = GuideText.place(row.zone, s)), sure = w.listed)
            }
        }
        // L'utilisateur a choisi, l'écran a changé, et la suite ne vient pas : l'appli n'est pas comme prévu, on cherche plus loin
        if (w.before == null && calm) w.before = s
        val start = w.before
        return if (start != null && w.tapAt > w.t0 && now - maxOf(w.tapAt, marks.window) >= LOST_MS && s.likeness(start) < CHANGED) false else null
    }

    /** La consigne d'un geste qui a bien lieu d'être. Affichée aussitôt ; dite quand c'est [sure], l'écran ne bougeant plus : une phrase ne se reprend pas. */
    private fun offer(w: Watch, c: GuideCard, sure: Boolean = true) {
        card(c, own = c.text != GuideText.GO_BACK)
        if (sure && c.text != w.offered) { w.offered = c.text; w.told = true; say(w, shown!!.said) }
    }

    /** Il n'y avait rien à faire : on passe à la suite sans rien montrer. */
    private fun passed(w: Watch, s: GuideScreen): Next {
        made.add(Made(w.step, route, i, null, s.pkg, sure = true, skipped = true))
        return Next.Done
    }

    private fun done(w: Watch, sure: Boolean = true): Next {
        device.seen()
        val label = w.target?.takeIf { it.score >= GuideMatch.SURE }?.spot?.label?.substringBefore(" – ")?.trim().orEmpty()
        // Le nom lu sur ce téléphone d'abord : la prochaine fois, l'endroit sera reconnu du premier coup
        val names = if (w.step.act == Act.TYPE || label.isEmpty() || label.length > 40) w.step.on else (listOf(label) + w.step.on).distinct().take(5)
        val screen = w.before ?: device.screen()
        if (w.step.located && w.step.act != Act.TYPE && names.isEmpty()) private = true
        made.add(Made(w.step.copy(on = names, spot = null, n = 0, xy = null), route, i, screen, screen.pkg, sure, w.target?.zone, byUser = w.step.act == Act.TYPE && marks.text > w.t0 && !w.wrote))
        stuck = 0
        return Next.Done
    }

    /** L'endroit est à l'écran : l'anneau s'y pose, et le suit s'il se déplace. */
    private fun found(w: Watch, f: GuideMatch.Found, s: GuideScreen, now: Long) {
        if (w.seenAt == 0L) {
            w.seenAt = now
            w.before = s
            w.next = nextFound(s)?.zone
            w.nextBefore = w.next != null
        }
        w.target = f
        w.missingAt = 0L
        w.goneAt = 0L
        w.replan?.let { planner.drop(it); w.replan = null }
        val opener = w.step.act == Act.TYPE && !f.spot.editable
        val text = when {
            opener -> GuideText.of(GuideStep(Act.TAP, w.step.on), f.spot.label)
            // Le doigt s'est levé aussitôt : rien n'a été enregistré
            speaks(w) && w.tapAt > w.seenAt && now - w.tapAt >= 1000 -> GuideText.HOLD
            else -> GuideText.of(w.step, f.spot.label, f.spot.password).let { if (w.step.act == Act.TYPE && (s.keyboardTop <= 0 || !f.spot.focused)) GuideText.tapFirst(it) else it }
        }
        val warn = if (w.step.act == Act.TYPE) "" else GuideText.warning(device.engages(f.spot, s), text)
        val whole = if (warn.isEmpty()) text else "$text $warn"
        card(GuideCard(if (writing) GuideText.afterTyping(whole) else whole, zone = f.zone, place = GuideText.place(f.zone, s), next = w.next?.takeIf { it != f.zone }, long = w.step.act == Act.LONG), own = true)
        if (!w.told) { w.told = true; say(w, shown!!.said) } else if (warn.isNotEmpty() && !w.warned) say(w, warn)
        w.warned = warn.isNotEmpty()
    }

    /** La personne vient d'écrire elle-même, et s'est arrêtée un instant : elle n'a peut-être pas fini. */
    private val writing: Boolean get() = made.lastOrNull()?.let { it.step.act == Act.TYPE && it.byUser } == true

    /** L'appui de ce geste, si l'appli l'a signalé. */
    private fun reported(w: Watch): Click? = if (!w.step.located || w.step.act == Act.TYPE || w.step.talks) null else marks.clicksSince(w.t0).firstOrNull { hits(it, w) }

    private fun hits(c: Click, w: Watch): Boolean {
        if (c.long != (w.step.act == Act.LONG)) return false
        lastHit?.let { if (c.at - it.at < 150 && (c.label == it.label || c.label.isBlank() || it.label.isBlank())) return false }
        val t = w.target
        val same = t != null && c.label.isNotBlank() && GuideMatch.words(c.label) == GuideMatch.words(t.spot.label)
        // Un seul élément porte ce nom : inutile de demander sa place à une appli qui prépare déjà l'écran suivant
        if (same && w.before?.spots?.count { it.label == t!!.spot.label } == 1) return true
        val z = c.zone
        if (t != null && z != null && z.area > 0) return t.zone.overlap(z) >= 0.6f && z.area <= t.zone.area * 6
        return if (c.label.isNotBlank()) same || GuideMatch.name(w.step.on, c.label) >= GuideMatch.SURE else t != null
    }

    /** Un toucher sans défilement ni frappe juste après est un appui. */
    private fun watchTouch(w: Watch, now: Long) {
        val t = marks.touch
        if (t > w.t0 && now - t >= 250) w.tapAt = if (marks.scroll in t..(t + 700) || marks.text in t..(t + 700)) 0L else t
    }

    /** L'utilisateur a-t-il touché l'endroit entouré ? Beaucoup d'applis ne le signalent pas : l'écran le dit alors à leur place. */
    private fun tapped(w: Watch, f: GuideMatch.Found?, s: GuideScreen, now: Long): Next? {
        val was = w.before ?: return null
        val alike = s.likeness(was)
        val changed = alike < CHANGED
        val touched = marks.touch > w.t0
        // Ce téléphone n'a encore jamais signalé un toucher : seul l'écran peut dire ce qui s'est passé
        val blind = marks.touch == 0L
        if (!touched && !blind) {
            // Personne n'a touché : c'est l'écran du geste précédent qui finit de changer. On repart du nouvel écran.
            if (f == null) { w.seenAt = 0L; w.target = null; w.missingAt = now } else if (changed) { w.before = s; w.next = nextFound(s)?.zone; w.nextBefore = w.next != null }
            return null
        }
        if (f != null) {
            // La case a basculé, ou le champ est prêt à écrire
            val box = boxIn(f.zone, s)
            if (box != null && boxIn(f.zone, was).let { it != null && it != box }) return done(w)
            if (f.spot.editable && f.spot.focused && was.spots.any { it.editable && !it.focused && it.zone.near(f.zone, 8) }) return done(w)
            w.goneAt = 0L
        } else if (w.goneAt == 0L) w.goneAt = now
        // Un doigt qui fait défiler emporte aussi l'endroit entouré : ce n'est pas un appui
        if (marks.scroll > marks.touch && marks.window <= marks.touch && (now - marks.touch < 400 || marks.scrolls >= 2 && alike >= 0.1f)) return null
        if (blind) {
            // Une page qui finit de se charger bouge aussi : sans le bouton suivant, un changement d'écran ne prouve pas que l'on a touché
            val waits = following()?.located == true && (nextFound(s) == null || w.nextBefore)
            if (waits && (f != null || now - w.goneAt < SLOW_LOAD_MS)) return null
            return if ((f == null || changed) && now - maxOf(w.goneAt, w.seenAt, marks.window) >= 700 && marks.window > w.seenAt) done(w, sure = false) else null
        }
        // Revenu à la liste sans avoir parlé : ce n'était pas la bonne discussion
        if (speaks(w) && !s.chat && made.lastOrNull()?.let { it.step.skip == Skip.IN_CHAT || (it.screen?.likeness(s) ?: 0f) >= SAME } == true) {
            w.seenAt = 0L; w.target = null; w.missingAt = now
            return null
        }
        if (changed || f == null) return done(w, sure = changed)
        // Le geste suivant est devenu possible
        if (nextFound(s) == null) w.nextAt = 0L
        else {
            if (w.nextAt == 0L) w.nextAt = now
            if (!w.nextBefore) return done(w)
        }
        // Rien ne dit que l'on a parlé : un micro touché trop vite n'enregistre pas
        if (speaks(w)) return null
        // Quelque chose a bougé sur place après l'appui (un onglet, un cœur) : sans doute fait. Si la suite ne vient pas, on y revient.
        val ending = ending()
        val calm = when {
            maxOf(marks.content, marks.window) > w.tapAt -> if (ending || w.step.act == Act.LONG) 900 else 350
            ending -> 2500 // dernier geste, dans une appli qui ne montre rien : Guidâge ne reste pas à attendre
            else -> return null
        }
        return if (w.tapAt > w.seenAt && now - w.tapAt >= calm && w.step !in doubted) done(w, sure = false) else null
    }

    // ------------------------------------------------------------------ parler dans un micro

    /** Ce qui entoure le micro d'une messagerie : le champ du message, le trombone. */
    private fun bar(w: Watch): List<Spot> {
        val mic = w.target?.zone ?: return emptyList()
        return w.before?.spots.orEmpty().filter { (it.clickable || it.editable) && it.label.isNotBlank() && !mic.holds(it.zone) && kotlin.math.abs(it.zone.cy - mic.cy) < mic.height }
    }

    /** Ce micro enregistre un message (il est à côté du champ où on l'écrirait), quel que soit le geste que l'IA a donné. */
    private fun speaks(w: Watch) = w.step.talks && (w.step.act == Act.LONG || bar(w).any { it.editable })

    /**
     * Un message vocal. Selon l'appli et sa version, on garde le doigt sur le micro et on le relâche pour envoyer, ou on le touche une fois
     * et on touche Envoyer à la fin. Dans les deux cas, un compteur prend la place de la barre du message : tant qu'elle n'est pas
     * revenue, l'utilisateur parle. Son retour dit que c'est parti.
     */
    private fun talk(w: Watch, s: GuideScreen, now: Long): Next? {
        val was = w.before ?: return null
        val mic = w.target?.zone ?: return null
        if (marks.touch <= w.seenAt || !speaks(w)) return null
        fun Spot.on(o: GuideScreen) = o.spots.any { it.label == label && it.editable == editable }
        val bar = bar(w)
        val page = was.spots.filter { (it.clickable || it.long) && it.label.isNotBlank() && it !in bar && !mic.holds(it.zone) }
        val counts = s.spots.any { COUNTER.matches(it.label) && kotlin.math.abs(it.zone.cy - mic.cy) < mic.height && !it.on(was) }
        val speaking = s.pkg == was.pkg && !s.shade && page.count { it.on(s) } * 2 >= page.size && (counts || bar.count { !it.on(s) } * 2 > bar.size)
        if (speaking) {
            recording = true
            w.backAt = 0L
            w.spokenAt = now
            val send = GuideMatch.find(SEND, s)?.takeIf { GuideMatch.find(SEND, was) == null }
            card(if (send == null) GuideCard(GuideText.TALK, zone = mic, long = true) else GuideCard(GuideText.LOCKED, zone = send.zone, place = GuideText.place(send.zone, s)))
        } else if (recording) {
            if (w.backAt == 0L) w.backAt = now
            if (now - w.backAt >= 300) { sent = true; return done(w) }
        }
        return null
    }

    private fun boxIn(z: Zone, s: GuideScreen): Boolean? = s.spots.filter { it.checked != null && (z.holds(it.zone) || it.zone.near(z, 4)) }.minByOrNull { it.zone.area }?.checked

    /** Écrire : Guidâge le fait s'il en a le droit et connaît le texte ; sinon l'utilisateur, à son rythme. */
    private fun typing(w: Watch, f: GuideMatch.Found?, s: GuideScreen, now: Long): Next? {
        val step = w.step
        val field = f?.spot?.takeIf { it.editable } ?: GuideMatch.fields(s).firstOrNull { it.focused }
        val typed = marks.text > w.t0
        val quiet = now - marks.text
        if (field != null && !field.password && step.text.isNotEmpty()) {
            if (GuideText.written(step.text, field.text) && (!typed || quiet >= 600)) return done(w)
            if (acts && !typed && device.write(field, step.text)) { w.wrote = true; return done(w) }
        }
        if (!typed) return null
        // L'utilisateur a déjà touché la suite (« Envoyer ») : le geste suivant verra cet appui
        val after = following()
        val early = after?.let { a -> marks.clicksSince(w.t0).firstOrNull { it.label.isNotBlank() && GuideMatch.name(a.on, it.label) >= GuideMatch.SURE } }
        if (early != null) { ahead = early.at - 1; return done(w) }
        val ready = after == null || !after.located || GuideMatch.find(after, s) != null
        if (quiet >= PAUSE_MS || ready && quiet >= 1800) return done(w)
        // Le champ a disparu : le message est parti, ou la recherche est lancée
        if (field == null && w.before?.let { s.likeness(it) < CHANGED } == true) return done(w)
        return null
    }

    /** Les gestes sans endroit précis : choisir, valider, défiler, revenir en arrière. */
    private fun free(w: Watch, s: GuideScreen, now: Long): Next? {
        rerouted(w)?.let { return it }
        val step = w.step
        val was = w.before
        val calm = now - marks.last
        if (marks.scroll > maxOf(w.t0, w.lastScroll)) { if (marks.scroll > w.lastScroll + 500) w.drags++; w.lastScroll = marks.scroll }
        val nextHere = nextFound(s) != null
        // À défaut du bon champ, [nextFound] se contente du seul de la page : celui du numéro, avant que le message ne puisse s'écrire
        if (was != null && step.act != Act.SCROLL && (nextHere && !w.nextBefore || !w.sureBefore && nextSure(s))) return done(w)
        if (permission(s)) { note(w, GuideText.YOUR_CHOICE); return null }
        val changed = was != null && s.likeness(was) < CHANGED
        when (step.act) {
            Act.SCROLL -> {
                val wanted = step.on.ifEmpty { following()?.on.orEmpty() }
                if (nextHere || GuideMatch.visible(wanted, s) != null) return done(w)
                if (w.drags == 0) return null
                if (wanted.isEmpty() && calm >= 400) return done(w)
                // Tout a défilé et le nom attendu n'y est pas : l'IA regarde la page
                if (w.drags >= 6 && calm >= 700 || now - marks.scroll >= 5000) return lookUp(w, s)
                if (w.replan == null) card(GuideCard(GuideText.MORE, free = true))
            }
            Act.PICK, Act.TAP, Act.LONG -> {
                val click = marks.clicksSince(w.t0).lastOrNull()?.at ?: 0L
                if (click == 0L && (w.tapAt <= w.t0 || marks.window <= w.tapAt) || calm < 300) return null
                val since = now - maxOf(marks.window, click, w.tapAt)
                val locatable = following()?.located == true
                // Le bouton suivant n'est pas encore là : l'utilisateur est peut-être en train de chercher dans la liste
                if (nextHere || changed && since >= (if (locatable) 1800 else 500) || click != 0L && !locatable && since >= 900) return done(w, sure = nextHere || !locatable)
            }
            Act.HOME -> if (s.pkg in device.homes && !s.shade) return done(w)
            Act.NOTIFICATIONS, Act.QUICK -> if (s.shade) return done(w)
            Act.SWIPE -> if ((w.drags > 0 || changed) && calm >= 250) return done(w)
            else -> if (changed) return done(w)
        }
        return null
    }

    /** Ce que l'appli propose d'après ce que l'utilisateur vient d'écrire : « Damien Petit » dès qu'il a tapé « Dami ». */
    private fun proposals(s: GuideScreen): List<Spot> =
        if (made.lastOrNull()?.step?.act != Act.TYPE) emptyList() else written(s)?.let { GuideSight.proposals(s, it.text) }.orEmpty()

    /** Le champ où l'on écrit. */
    private fun written(s: GuideScreen): Spot? = GuideMatch.fields(s).let { f -> f.firstOrNull { it.focused } ?: f.singleOrNull() }

    // ------------------------------------------------------------------ l'endroit n'est pas à l'écran

    private fun permission(s: GuideScreen) = ConsentGuard.placeOf(s.pkg, null) == ConsentGuard.Place.PERMISSION

    /** L'utilisateur est revenu à l'accueil de lui-même : Guidâge ne rouvre pas l'appli de force, il propose. */
    private fun away(s: GuideScreen, last: Made?) = last != null && last.pkg.isNotEmpty() && last.pkg !in device.homes && s.pkg in device.homes && !s.shade &&
        last.step.act !in LEAVES && route[i]?.act !in LEAVES

    private fun comeBack(w: Watch, last: Made?) {
        val name = last?.pkg?.let { device.appName(it) } ?: return
        note(w, tr("Pour continuer, reviens dans {0}.", name), button = tr("Ouvrir {0}", name))
    }

    private fun missing(w: Watch, s: GuideScreen, now: Long, last: Made?): Next? {
        if (w.missingAt == 0L) w.missingAt = now
        w.seenAt = 0L
        // Android demande une autorisation : c'est à l'utilisateur de décider
        if (permission(s)) { note(w, GuideText.YOUR_CHOICE); w.missingAt = now; return null }
        if (away(s, last)) { if (now - w.t0 >= 900) comeBack(w, last); w.missingAt = now; return null }
        rerouted(w)?.let { return it }
        if (made.isEmpty() && patience > 0 && s.spots.size < 2) { if (now - w.t0 >= OPENING_MS) note(w, GuideText.OPENING); w.missingAt = now; return null }
        if (made.isEmpty() && now - w.t0 < patience) return null
        val age = now - w.missingAt
        val calm = now - marks.last
        if (age >= 500) skip(s)?.let { return Next.Jump(it) }
        if (age >= 400 && calm >= 300 && unsent(s)) return Next.First(ENTER)
        if (w.step.on.isNotEmpty() && age >= 250) when (device.hidden(w.step.on)) {
            1 -> { note(w, tr("Fais défiler vers le bas, jusqu'à « {0} ».", w.name), finger = "up"); return null }
            -1 -> { note(w, tr("Fais défiler vers le haut, jusqu'à « {0} ».", w.name), finger = "down"); return null }
        }
        if (age < QUIET_MS || calm < QUIET_MS && age < LOOK_MS || s.spots.size < 2 && age < EMPTY_MS) return null
        // L'appui vient d'être signalé, pendant la lecture de l'écran : pas besoin d'aide
        if (reported(w) != null) return null
        backTo(w, s)?.let { return it }
        // Deux « Marie » dans la liste : l'IA n'en saurait pas plus que la personne
        if (GuideMatch.several(w.step, s)) { note(w, GuideText.SEVERAL); return null }
        return lookUp(w, s)
    }

    // ------------------------------------------------------------------ ce qui se met en travers du chemin

    /**
     * Android qui vérifie l'empreinte, des profils entre lesquels choisir, une fenêtre venue d'elle-même : l'utilisateur s'en occupe d'abord, et le geste prévu reprend
     * ensuite. Vrai tant que c'est à l'écran.
     */
    private fun hurdle(w: Watch, s: GuideScreen, now: Long, last: Made?): Boolean {
        val c = when {
            recording -> null
            // L'empreinte ou le code : rien n'est lu ni cherché ici, et le geste attend
            GuideSight.lock(s) && !(w.step.located && GuideMatch.find(w.step, s) != null) -> GuideCard(GuideText.LOCK)
            s.shade || permission(s) || away(s, last) -> null
            else -> side(w, s, now, last)
        }
        if (c == null || c.text in w.kept) {
            // La consigne du geste revient, et se redit. Le doigt qui a fermé la fenêtre n'a pas fait ce geste, même au même endroit
            if (w.aside.isNotEmpty()) { w.aside = ""; w.told = false; w.t0 = now; w.missingAt = now; w.tapAt = 0L; if (w.step.skip == null) card(awaited(w.step), own = true) }
            return false
        }
        w.seenAt = 0L; w.target = null; w.before = null; w.missingAt = now
        card(c)
        if (w.aside != c.text) { w.aside = c.text; w.told = true; say(w, shown!!.said) }
        return true
    }

    private fun side(w: Watch, s: GuideScreen, now: Long, last: Made?): GuideCard? {
        val step = w.step
        if (step.act in LEAVES) return null
        if (step.act != Act.PICK) GuideSight.who(s)?.let { who ->
            // Un profil nommé dans la demande peut être montré ; sinon, lui seul sait lequel est le sien
            if (step.on.none { n -> GuideMatch.words(n).let { it in who.names && " $it " in " ${GuideMatch.words(goal)} " } }) { w.who = who; return GuideCard(GuideText.who(who), zone = who.zone) }
        }
        // Une petite fenêtre est venue par-dessus le bouton : d'abord la fermer, sinon le doigt tombe sur elle
        if (step.located && (w.aside.isNotEmpty() || now - marks.last >= 300)) GuideMatch.find(step, s)?.let { GuideSight.over(it.zone, s) }?.let { return GuideCard(GuideText.close(it), zone = it.zone, place = GuideText.place(it.zone, s)) }
        if (w.aside.isEmpty() && (now - w.t0 < 500 || now - marks.last < 300 || w.seenAt != 0L)) return null
        // Elle s'est ouverte avec l'appli, ou longtemps après le dernier toucher : personne ne l'a demandée
        val alone = step.act != Act.PICK && (last == null || last.step.act == Act.OPEN || marks.touch in 1 until marks.window - 2500)
        val closer = GuideSight.closer(s, alone)
        if (closer == null) return GuideSight.gate(s)?.takeIf { (it.update || last == null || last.step.act == Act.OPEN) && !(step.located && GuideMatch.find(step, s) != null) }
            ?.let { GuideCard(GuideText.gate(it), zone = it.zone, place = it.zone?.let { z -> GuideText.place(z, s) }.orEmpty()) }
        if (step.located && GuideMatch.find(step, s) != null || nextSure(s)) return null
        return GuideCard(GuideText.close(closer), zone = closer.zone, place = GuideText.place(closer.zone, s))
    }

    // ------------------------------------------------------------------ la touche du clavier

    /** Lancer la recherche, valider : la touche est sur le clavier, pas dans l'appli. */
    private fun enter(w: Watch, s: GuideScreen, now: Long, last: Made?): Next? {
        rerouted(w)?.let { return it }
        if (permission(s)) { note(w, GuideText.YOUR_CHOICE); return null }
        if (away(s, last)) { comeBack(w, last); return null }
        val field = written(s)
        if (s.keyboardTop > 0) {
            // Tant que le clavier est là, rien n'est parti : les mots proposés changent à chaque lettre
            w.before = s
            w.closedAt = 0L
            // Mot de passe, code, banque, santé : le clavier n'est pas regardé, et la consigne reste la même
            if (w.key == null || now - w.keyAt >= 1500) { w.key = if (field?.password == true || field != null && GuideField.of(field.label) == GuideField.CODE || !planner.canSee(s)) null else device.enterKey(); w.keyAt = now }
            val search = field?.let { GuideSight.searches(it.label) } == true || last?.step?.let { GuideSight.searches(it) } == true || GuideSight.searches(w.step.say)
            val z = w.key?.zone
            val text = GuideText.enter(w.key?.let { GuideSight.key(it.name) }, search)
            card(GuideCard(if (writing || marks.text > w.t0) GuideText.afterTyping(text) else text, zone = z, place = if (z != null) GuideText.place(z, s) else GuideText.expected("bas droite")), own = true)
            return null
        }
        // Le clavier s'est refermé : la recherche est partie, ou la personne l'a fermé sans le vouloir
        val was = w.before ?: s.also { w.before = it }
        if (w.closedAt == 0L) w.closedAt = now
        val shut = now - w.closedAt
        if (shut >= 200 && marks.last > w.t0 && s.likeness(was) < CHANGED) return done(w)
        if (shut < 800) return null
        if (w.keyAt != 0L && marks.touch > w.keyAt && (following()?.located != true || nextFound(s) != null)) return done(w)
        if (field != null && (w.keyAt == 0L || shut >= 2000)) card(GuideCard(GuideText.REOPEN, zone = field.zone, place = GuideText.place(field.zone, s)))
        return null
    }

    /** Le nouveau trajet demandé pendant ce geste est arrivé. */
    private fun rerouted(w: Watch): Next? {
        val r = w.replan ?: return null
        if (r[0] != null) { w.replan = null; return Next.Replan(r) }
        if (r.closed) { w.replan = null; w.alone = lookedAt }
        return null
    }

    private var lookedAt: GuideScreen? = null

    /** L'écran n'est pas celui que l'IA imaginait : elle le regarde et donne la suite. Guidâge continue de surveiller pendant ce temps. */
    private fun lookUp(w: Watch, s: GuideScreen): Next? {
        if (w.replan != null) return null
        if (!planner.canSee(s)) {
            private = true
            note(w, GuideText.PRIVATE)
            return null
        }
        if (w.alone?.let { it.likeness(s) >= CHANGED } != true && stuck < MAX_STUCK && replans < MAX_REPLANS) {
            w.replan = replan(s, if (w.name.isEmpty()) "" else ai("« ${w.name} » n'est pas sur cet écran", "\"${w.name}\" is not on this screen"))
            if (w.replan != null) { card(GuideCard(GuideText.LOOKING, at = w.step.at)); return null }
            w.alone = s
        }
        // Personne pour aider : l'utilisateur cherche, et Guidâge reprend dès que l'endroit est visible
        note(w, if (w.name.isEmpty()) GuideText.LOST else tr("Je ne vois pas « {0} » ici. Cherche-le : je reprends dès qu'il est à l'écran.", w.name))
        return null
    }

    private fun replan(s: GuideScreen, missing: String): Route? {
        if (!planner.canSee(s)) return null
        replans++; stuck++
        lookedAt = s
        return planner.ask(GuidePlanner.Request(goal, s, done = made.filter { !it.skipped }.map { GuideText.of(it.step) }, missing = missing))
    }

    /** Des gestes devenus inutiles : la suite est déjà visible. Jamais jusqu'à un bouton qui engage, ni par-dessus un choix ou un texte. */
    private fun skip(s: GuideScreen): Int? {
        // Les photos sont déjà là : inutile de passer par la galerie
        for (k in i..i + 1) if (route[k + 1]?.act == Act.PICK && route[k]?.let { it.act == Act.TAP && GuideMatch.name(it.on, "galerie") >= GuideMatch.SURE } == true && GuideSight.album(s)) return k + 1
        for (k in i..i + 1) {
            if (route[k]?.act !in SKIPPABLE) return null
            val n = route[k + 1] ?: return null
            if (!n.located) continue
            val f = GuideMatch.find(n, s) ?: continue
            if (f.score >= GuideMatch.SURE && device.engages(f.spot, s) == null) return k + 1
        }
        return null
    }

    /** Un geste cru fait à tort, ou un retour sur un écran précédent : on reprend à cet endroit. */
    private fun backTo(w: Watch, s: GuideScreen): Next? {
        // La discussion ouverte n'était pas la bonne : l'utilisateur est revenu à la liste pour en choisir une autre
        made.lastOrNull()?.let { m -> if (m.step.skip == Skip.IN_CHAT && m.route === route && !s.chat && s.pkg == m.pkg) return Next.Back(made.lastIndex) }
        for (k in made.indices.reversed().take(3)) {
            val m = made[k]
            val step = m.route[m.index] ?: continue
            if (m.route !== route || !step.located || m.screen == null || step in doubted) continue
            if (s.likeness(m.screen) < SAME || GuideMatch.find(step, s) == null) continue
            // Le dernier geste a été vu avec certitude et l'écran n'a pas bougé depuis : le refaire ne servirait à rien
            if (k == made.lastIndex && m.sure && !w.left) return null
            doubted.add(step)
            return Next.Back(k)
        }
        return null
    }

    private companion object {
        val SEND = GuideStep(Act.TAP, listOf("Envoyer"))
        val ENTER = GuideStep(Act.ENTER)
        /** La demande n'est que d'ouvrir l'appli : une fois qu'elle est là, c'est fait. */
        val OPENS = Regex("^(?:(?:je|j|tu|il|faut|peux|veux|voudrais|aimerais|pour|comment|i|want|to|how|do|can|you|please) )*(?:ouvr\\w*|lanc\\w*|demarr\\w*|aller|va|open|launch|start|go)(?: |$)")
        /** « 0:07 » : la durée de ce que l'on est en train de dire. */
        val COUNTER = Regex("\\d{1,2}[:,.]\\d{2}(?:[:,.]\\d{1,2})?")
        val SKIPPABLE = setOf(Act.TAP, Act.SCROLL, Act.BACK, Act.SWIPE)
        /** Ces gestes mènent normalement à l'écran d'accueil. */
        val LEAVES = setOf(Act.HOME, Act.RECENTS, Act.BACK)
        /** Sous cette ressemblance, l'écran a vraiment changé. */
        const val CHANGED = 0.6f
        /** Au-dessus, c'est le même écran, à un détail près. */
        const val SAME = 0.85f
        const val SPEAK_MS = 400L
        const val QUIET_MS = 600L
        const val LOOK_MS = 2200L
        const val EMPTY_MS = 3500L
        const val BLANK_MS = 400L
        /** Une page qui vient de s'ouvrir, et où rien ne se lit encore. */
        const val OPENING_MS = 2500L
        /** L'écran ne bouge plus depuis ce temps ; au-delà de [SLOW_MS], on fait avec ce qui est affiché. */
        const val SETTLED_MS = 250L
        const val SLOW_MS = 900L
        /** Une confirmation, un menu : passé ce temps, il n'y en aura pas. */
        const val ABSENT_MS = 900L
        const val LOST_MS = 4000L
        /** Une page lente : son bouton disparaît, puis revient. */
        const val SLOW_LOAD_MS = 4000L
        const val PAUSE_MS = 4000L
        const val OPEN_MS = 5000L
        const val ANSWER_MS = 45_000L
        const val REMIND_MS = 25_000L
        const val IDLE_MS = 90_000L
        const val MAX_STUCK = 3
        const val MAX_REPLANS = 12
    }
}
