package com.pasapasdev.guidage

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * « Pas à pas » : montre où toucher, geste après geste. Une demande courante est connue d'avance ([GuideLibrary]) ; un trajet déjà montré
 * vient du carnet ([RouteBook]). Pour le reste, l'IA le donne en entier, en une seule réponse, pendant que l'appli nommée s'ouvre.
 */
object Hand {

    val NO_SCREEN: String get() = tr("Il me faut le contrôle de l'écran pour te montrer. Active-le, puis redemande-moi.")

    /** Tests : tient le rôle de l'IA. */
    internal var brain: ((String) -> String)? = null

    /** Au-delà, la bulle d'explication laisse la place au premier geste. */
    private const val READ_MS = 40_000
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var runner: GuideRunner? = null
    /** Une carte de guidage est à l'écran. */
    internal val guiding: Boolean get() = runner != null || coach != null
    /** Chaque demande annule la précédente. */
    @Volatile private var turn = 0

    /** Une demande est en cours. */
    @Volatile internal var busy = false
        private set

    fun stop() { turn++; busy = false; runner?.stop(); coach?.stop = true; wakePhone?.invoke() }

    /** Les gestes de cette demande, s'ils sont connus sans IA. Avec deux applis de mail, ceux de la première que Guidâge connaît. */
    fun known(ctx: Context, goal: String, here: String = ""): List<GuideStep>? = onPaper(ctx, goal) ?: InstalledApps.of(ctx).all().let { apps ->
        (GuideLibrary.find(goal, apps, here) ?: GuideLibrary.which(goal, apps, here).firstNotNullOfOrNull { GuideLibrary.find(goal, apps, it.pkg) })?.steps ?: RouteBook(ctx).find(goal)?.steps
    }

    /** Ce que la personne veut chercher sur internet, ou la démarche dont Guidâge connaît le site officiel. L'appli installée qu'elle nomme passe avant. */
    private fun web(ctx: Context, goal: String): WebSearch.Ask? {
        val apps = InstalledApps.of(ctx).all()
        // Une appli se cherche dans le Play Store, même si la demande dit « sur internet »
        if (GuideLibrary.install(goal, apps) != null) return null
        return WebSearch.of(goal) ?: WebSearch.official(goal, Lang.country)?.takeIf { AppNames.place(goal, apps) == null }
    }

    private fun onPaper(ctx: Context, goal: String): List<GuideStep>? =
        web(ctx, goal)?.let { a ->
            Helper.takesOver(a.subject, a.address)?.let { return@let listOf(GuideStep(Act.END, say = it)) }
                ?: WebSearch.steps(WebSearch.plan(a, Lang.country) ?: WebSearch.plain(a), browser(ctx)?.label ?: tr("ton navigateur internet"), paper = true)
        }

    /** Celui qu'Android ouvre d'habitude. Si Guidâge ne sait pas y lire l'adresse, un autre où il le sait. */
    private fun browser(ctx: Context): InstalledApp? = InstalledApps.of(ctx).run {
        val all = all().filter { AppRole.BROWSER in it.roles }
        val usual = AppFamily.byKey("navigateur")?.let { defaultFor(it) } ?: all.firstOrNull()
        usual?.takeIf { WebCoach.knows(it.pkg) } ?: all.firstOrNull { WebCoach.knows(it.pkg) } ?: usual
    }

    /** Ce qu'on fait d'une demande. */
    sealed interface Way {
        /** La page de réglages qui fait exactement cela. */
        class Setting(val entry: SettingsGuide.Entry) : Way
        /** Une question dont la réponse se lit : un compte à fermer, un numéro inconnu. */
        object Read : Way
        /** Le contrôle de l'écran est coupé, mais les étapes se lisent. */
        object Steps : Way
        object NeedsScreen : Way
        object NeedsAi : Way
        /** Banque, santé, mot de passe : aucune IA n'est interrogée. */
        object Private : Way
        object Show : Way
    }

    fun way(ctx: Context, asked: String, goal: String): Way {
        SettingsGuide.asked(goal)?.let { return Way.Setting(it) }
        val known = known(ctx, goal) != null
        if (UnknownNumber.asked(asked) != null) return Way.Read
        // Une réponse prête se lit, sauf si elle se montre dans l'appli
        if (listOf(asked, Phrases.how(goal)).any { ReadyAnswers.find(it, AnswerActivity.brand) != null } && (ControlService.instance == null || ReadyAnswers.key(goal) !in GuideLibrary.AT_ONCE || !known)) return Way.Read
        return when {
            ControlService.instance == null -> if (known) Way.Steps else Way.NeedsScreen
            known || brain != null -> Way.Show
            !AiRouter.ready(ctx) -> Way.NeedsAi
            AiRouter.isSensitive(ctx, goal) -> Way.Private
            else -> Way.Show
        }
    }

    /** Ouvre la page de ce réglage : le premier écran que ce téléphone accepte. */
    fun open(ctx: Context, e: SettingsGuide.Entry): Boolean {
        val ok = (e.actions + Settings.ACTION_SETTINGS).any { a ->
            val i = Intent(a).let { if (a == Intent.ACTION_SET_WALLPAPER) Intent.createChooser(it, tr("Fond d'écran")) else it }
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
        }
        if (ok) Say.tell(ctx, (tr("Voici {0}.", tr(e.label)) + " " + tr(e.tip)).trim())
        return ok
    }

    /** Commence à montrer. Rend la main aussitôt ; la fin est dite et affichée. [given] : le trajet d'une réponse prête. */
    fun show(ctx: Context, goal: String, given: GuideLibrary.Found? = null) {
        stop()
        val mine = turn
        busy = true
        worker.execute {
            if (mine != turn) return@execute
            val said = try { guide(ctx.applicationContext, goal, given) { mine != turn } } catch (e: Exception) { tr("Je n'ai pas pu te montrer : {0}.", e.message ?: tr("erreur inconnue")) }
            if (mine == turn) { Say.tell(ctx, said); busy = false }
        }
    }

    /** Ouvre la page de Google où se crée la clé Gemini et y montre où toucher ([KeyCoach]), puis ramène à l'écran [back]. Faux : le contrôle de l'écran est coupé. */
    fun key(ctx: Context, back: Intent): Boolean {
        val acc = ControlService.instance ?: return false
        stop()
        val mine = turn
        busy = true
        fun page() = try { acc.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GeminiKey.URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
        page()
        worker.execute {
            val buttons = KeyCoach.Buttons()
            val phone = GuidePhone(acc, AppLauncher(acc), speak = { Say.aloud(acc, it) }, onButton = { b ->
                when (b) {
                    GuideOverlay.Button.DONE -> buttons.done = true
                    GuideOverlay.Button.STOP -> buttons.stop = true
                    GuideOverlay.Button.ACTION -> buttons.action = true
                    GuideOverlay.Button.BACK -> {}
                }
                wakePhone?.invoke()
            }, onLost = { buttons.stop = true })
            wakePhone = phone::wake
            phone.start()
            try {
                // Une autre demande a pris la place : la bulle se range
                coach = buttons
                if (mine != turn) buttons.stop = true
                if (KeyCoach.run(phone, acc.packageName, buttons, ::page) == KeyCoach.End.BACK)
                    try { acc.startActivity(Intent(back).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) } catch (_: Exception) { }
            } finally {
                coach = null; wakePhone = null
                phone.close()
                if (mine == turn) busy = false
            }
        }
        return true
    }

    @Volatile private var coach: KeyCoach.Buttons? = null
    @Volatile private var wakePhone: (() -> Unit)? = null

    /** Montre le trajet jusqu'au bout. Renvoie la phrase de fin, vide s'il n'y a rien à dire. */
    internal fun guide(ctx: Context, asked: String, given: GuideLibrary.Found? = null, cancelled: () -> Boolean = { false }): String {
        val acc = ControlService.instance ?: return NO_SCREEN
        val prefs = Prefs(ctx)
        val index = InstalledApps.of(ctx)
        // La toute première fois, une bulle explique l'anneau avant que l'appli s'ouvre
        val read = CountDownLatch(if (prefs.seen(Tour.GUIDE.key)) 0 else 1)
        var quit = false
        val answer = Answer()
        val phone = GuidePhone(acc, AppLauncher(ctx), speak = { Say.aloud(ctx, it) }, onButton = { b ->
            when (b) {
                GuideOverlay.Button.DONE -> { runner?.next(); coach?.done = true }
                GuideOverlay.Button.STOP -> { quit = true; runner?.stop(); coach?.stop = true }
                GuideOverlay.Button.ACTION -> { runner?.press(); coach?.action = true }
                GuideOverlay.Button.BACK -> runner?.back()
            }
            read.countDown()
        }, onChoice = { answer.given = it }, onLost = { quit = true; read.countDown(); runner?.stop(); coach?.stop = true })
        val ai = GuideAi(ctx, prefs, brain)
        val book = RouteBook(ctx)
        fun left() = quit || cancelled()
        /** Une question, et ses réponses en grands boutons. Null : l'utilisateur a arrêté, ou n'est plus là. */
        fun ask(question: String, choices: List<String>): String? {
            answer.given = null
            phone.show(GuideCard(question, choices = choices)); phone.say(question + choices.joinToString("") { " " + it.trimEnd('.') + "." })
            var waited = 0
            while (answer.given == null && !left() && waited++ < READ_MS * 2 / 200) phone.await(200)
            return answer.given.takeUnless { left() }
        }
        phone.start()
        try {
            if (read.count > 0) {
                val t = Tour.GUIDE.steps.first().text
                phone.show(GuideCard(t, button = tr("J'ai compris"))); phone.say(t)
                var waited = 0
                while (!read.await(200, TimeUnit.MILLISECONDS) && !cancelled() && waited++ < READ_MS / 200) {}
                if (left()) return GuideText.STOPPED
                prefs.setSeen(Tour.GUIDE.key, true)
            }
            var goal = asked
            ai.onStep = phone::wake
            ai.picture = phone::picture
            if (given == null) web(ctx, goal)?.let { return search(ctx, phone, it, null, ::ask, ::left) }
            // Une demande qui peut vouloir dire plusieurs choses est précisée, puis reprise
            repeat(MAX_QUESTIONS + 1) { round ->
                val here = phone.screen()
                // « Envoyer un mail », avec deux applis de mail : celle d'Android, celle de la dernière fois, ou une question
                val rivals = if (given != null || book.find(goal) != null) emptyList() else GuideLibrary.which(goal, index.all(), here.pkg)
                val mine = if (rivals.isEmpty()) null else usual(ctx, prefs, rivals) ?: ask(tr("Avec quelle application ?"), rivals.take(MAX_CHOICES).map { it.label })?.let { said -> rivals.firstOrNull { it.label == said } }
                    ?.also { prefs.usualApp(MAILS, it.pkg) } ?: return GuideText.STOPPED
                val byHeart = (given ?: GuideLibrary.find(goal, index.all(), mine?.pkg ?: here.pkg))?.steps
                // Son document, son inscription : aucune IA ne regarde ces pages, et rien n'en est retenu
                val private = given != null && given.app == null
                val known = if (private) null else book.find(goal)?.takeIf { !it.old || byHeart == null }
                val rest = known?.from(here, phone::packageOf)
                val ready = rest ?: byHeart
                val named = mine ?: AppNames.place(goal, index.all())
                val place = named.takeIf { ready == null }
                val route = ready?.let { Route(it, closed = true) } ?: ai.ask(ai.first(goal, here, place))
                    ?: return if (AiRouter.isSensitive(ctx, goal)) AiRouter.BLOCKED else GuideText.NEEDS_AI
                val before = ai.asked
                val g = GuideRunner(goal, phone, if (private) Nobody else ai, Edition.GUIDE_ACTS, setOfNotNull(named?.pkg, given?.app?.pkg), patience = if (private) ARRIVES_MS else 0)
                runner = g
                if (left()) g.stop()
                if (route[0] == null) Say.aloud(ctx, GuideText.START)
                val r = g.run(route, place?.label.orEmpty())
                if (r.end == GuideRunner.End.ASK && round < MAX_QUESTIONS && r.choices.size > 1) {
                    runner = null
                    val said = ask(r.text, r.choices.take(MAX_CHOICES)) ?: return GuideText.STOPPED
                    goal = Phrases.precise(goal, said)
                    return@repeat
                }
                // L'IA a vu que la réponse est sur internet. C'est le code qui reconnaît les sujets où un faux site coûte cher
                if (r.end == GuideRunner.End.WEB) r.steps.first().let { s ->
                    val all = WebSearch.Ask(goal)
                    return search(ctx, phone, if (s.text.isEmpty() || WebSearch.plan(all, Lang.country) != null) all else WebSearch.Ask(s.text), WebAi.reply(s.text, s.app, s.say), ::ask, ::left)
                }
                when {
                    // Connu d'avance, et l'IA n'a rien eu à corriger : il n'y a rien à retenir
                    private || ready != null && rest == null && ai.asked == before -> {}
                    r.steps.isNotEmpty() -> book.keep(goal, (if (rest == null) emptyList() else known.steps.dropLast(rest.size)) + r.steps)
                    // Ce trajet ne mène plus au bout : la prochaine fois, l'IA en cherchera un autre
                    rest != null && r.lost -> book.forget(goal)
                }
                return when {
                    phone.asleep -> ""   // écran éteint, personne ne regarde
                    r.end == GuideRunner.End.ASK && r.choices.size > 1 -> GuideText.UNCLEAR
                    ControlService.instance !== acc -> NO_SCREEN
                    r.end == GuideRunner.End.FAILED && r.text == route.error -> tr("Je n'ai pas pu chercher le chemin : {0}.", r.text.trimEnd('.'))
                    else -> r.text
                }
            }
            return GuideText.UNCLEAR
        } finally {
            runner = null; coach = null
            ai.cancelAll()
            phone.close()
        }
    }

    /**
     * Une recherche sur internet. L'IA la prépare en silence, puis la personne dit si elle veut ce site ; rien ne s'ouvre à sa place. L'anneau la
     * mène ensuite jusqu'aux résultats ([GuideRunner]), et jusqu'au site ([WebCoach]). [found] : ce que l'IA a déjà trouvé.
     */
    private fun search(ctx: Context, phone: GuidePhone, a: WebSearch.Ask, found: WebAi.Reply?, ask: (String, List<String>) -> String?, left: () -> Boolean): String {
        Helper.takesOver(a.subject, a.address)?.let { return it }
        val browser = browser(ctx) ?: return tr("Je ne trouve pas d'application pour aller sur internet.")
        fun yes(question: String, yes: String, no: String): Boolean? = ask(question, listOf(yes, no))?.let { it == yes }
        var plan = WebSearch.plan(a, Lang.country)
        if (plan == null) {
            if (found == null && WebAi.ready(ctx, a)) { val t = tr("Je demande à l'IA le meilleur site. Un instant."); phone.show(GuideCard(t)); phone.say(t) }
            val r = found ?: WebAi.ask(ctx, a, left)
            if (r != null) Helper.takesOver(r.words, r.host, r.name)?.let { return it }
            plan = when {
                left() -> return GuideText.STOPPED
                r == null -> WebSearch.plain(a)
                r.host.isEmpty() -> WebSearch.found(r, false)
                else -> WebSearch.found(r, yes(tr("Je te propose le site {0}. Je te le montre dans les résultats ?", if (r.name.isEmpty()) r.host else "${r.name} (${r.host})"), tr("Oui, montre-moi"), tr("Non, je choisirai")) ?: return GuideText.STOPPED)
            }
        } else if (plan.care.isNotEmpty() && yes(plan.care, if (plan.official) tr("Aller sur {0}", plan.hosts.first()) else tr("Continuer quand même"), tr("Arrêter")) != true) return GuideText.STOPPED
        while (true) {
            val g = GuideRunner(a.subject, phone, Nothing, Edition.GUIDE_ACTS)
            runner = g
            if (left()) g.stop()
            val r = g.run(Route(WebSearch.steps(plan!!, browser.label), closed = true))
            runner = null
            if (phone.asleep) return ""
            if (r.end != GuideRunner.End.DONE) return r.text
            val buttons = KeyCoach.Buttons()
            coach = buttons
            if (left()) buttons.stop = true
            val end = WebCoach.run(phone, plan, browser.pkg, buttons)
            coach = null
            if (phone.asleep) return ""
            if (!end.direct) return end.text
            plan = WebSearch.straight(plan)
        }
    }

    /** Dans le navigateur, le trajet est le même pour tous : aucune IA ne regarde, mais la touche du clavier peut être montrée. */
    private object Nothing : GuidePlanner {
        override fun ask(r: GuidePlanner.Request): Route? = null
        override fun drop(route: Route) {}
        override fun canSee(screen: GuideScreen) = screen.spots.none { it.password }
    }

    /** Personne ne regarde l'écran : le trajet se suit sans aide. */
    private object Nobody : GuidePlanner {
        override fun ask(r: GuidePlanner.Request): Route? = null
        override fun drop(route: Route) {}
        override fun canSee(screen: GuideScreen) = false
    }

    /** La réponse touchée sur la carte. */
    private class Answer { @Volatile var given: String? = null }

    /** L'appli de mail qu'Android ouvre d'habitude, ou celle que l'utilisateur a choisie ici la dernière fois. */
    private fun usual(ctx: Context, prefs: Prefs, rivals: List<InstalledApp>): InstalledApp? {
        val android = try { ctx.packageManager.resolveActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName } catch (_: Exception) { null }
        return rivals.firstOrNull { it.pkg == android } ?: prefs.usualApp(MAILS).let { pkg -> rivals.firstOrNull { it.pkg == pkg } }
    }

    private const val MAILS = "mails"
    /** La page de Google met parfois longtemps à s'afficher. */
    private const val ARRIVES_MS = 10_000L
    private const val MAX_CHOICES = 4
    /** Deux questions au plus : au-delà, c'est un interrogatoire. */
    private const val MAX_QUESTIONS = 2
}
