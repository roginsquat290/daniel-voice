package com.daniel.voice

import android.content.Context
import android.content.Intent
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

    /** Les gestes de cette demande, s'ils sont connus sans IA. */
    fun known(ctx: Context, goal: String, here: String = ""): List<GuideStep>? = GuideLibrary.find(goal, InstalledApps.of(ctx).all(), here)?.steps ?: RouteBook(ctx).find(goal)?.steps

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
        val question = Phrases.how(goal)
        if (UnknownNumber.asked(asked) != null || listOf(asked, question).any { ReadyAnswers.find(it, AnswerActivity.brand) != null }) return Way.Read
        val known = known(ctx, goal) != null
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

    /** Commence à montrer. Rend la main aussitôt ; la fin est dite et affichée. */
    fun show(ctx: Context, goal: String) {
        stop()
        val mine = turn
        busy = true
        worker.execute {
            if (mine != turn) return@execute
            val said = try { guide(ctx.applicationContext, goal) { mine != turn } } catch (e: Exception) { tr("Je n'ai pas pu te montrer : {0}.", e.message ?: tr("erreur inconnue")) }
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
    internal fun guide(ctx: Context, goal: String, cancelled: () -> Boolean = { false }): String {
        val acc = ControlService.instance ?: return NO_SCREEN
        val prefs = Prefs(ctx)
        val index = InstalledApps.of(ctx)
        // La toute première fois, une bulle explique l'anneau avant que l'appli s'ouvre
        val read = CountDownLatch(if (prefs.seen(Tour.GUIDE.key)) 0 else 1)
        var quit = false
        val phone = GuidePhone(acc, AppLauncher(ctx), speak = { Say.aloud(ctx, it) }, onButton = { b ->
            when (b) {
                GuideOverlay.Button.DONE -> runner?.next()
                GuideOverlay.Button.STOP -> { quit = true; runner?.stop() }
                GuideOverlay.Button.ACTION -> runner?.press()
            }
            read.countDown()
        }, onLost = { quit = true; read.countDown(); runner?.stop() })
        val ai = GuideAi(ctx, prefs, brain)
        val book = RouteBook(ctx)
        phone.start()
        try {
            if (read.count > 0) {
                val t = Tour.GUIDE.steps.first().text
                phone.show(GuideCard(t, button = tr("J'ai compris"))); phone.say(t)
                var waited = 0
                while (!read.await(200, TimeUnit.MILLISECONDS) && !cancelled() && waited++ < READ_MS / 200) {}
                if (quit || cancelled()) return GuideText.STOPPED
                prefs.setSeen(Tour.GUIDE.key, true)
            }
            val here = phone.screen()
            val byHeart = GuideLibrary.find(goal, index.all(), here.pkg)?.steps
            val known = book.find(goal)?.takeIf { !it.old || byHeart == null }
            val rest = known?.from(here, phone::packageOf)
            val ready = rest ?: byHeart
            val named = AppNames.place(goal, index.all())
            val place = named.takeIf { ready == null }
            ai.onStep = phone::wake
            ai.picture = phone::picture
            val route = ready?.let { Route(it, closed = true) } ?: ai.ask(ai.first(goal, here, place))
                ?: return if (AiRouter.isSensitive(ctx, goal)) AiRouter.BLOCKED else GuideText.NEEDS_AI
            val g = GuideRunner(goal, phone, ai, Edition.GUIDE_ACTS, setOfNotNull(named?.pkg))
            runner = g
            if (cancelled()) g.stop()
            if (route[0] == null) Say.aloud(ctx, GuideText.START)
            val r = g.run(route, place?.label.orEmpty())
            when {
                // Connu d'avance, et l'IA n'a rien eu à corriger : il n'y a rien à retenir
                ready != null && rest == null && ai.asked == 0 -> {}
                r.steps.isNotEmpty() -> book.keep(goal, (if (rest == null) emptyList() else known.steps.dropLast(rest.size)) + r.steps)
                // Ce trajet ne mène plus au bout : la prochaine fois, l'IA en cherchera un autre
                rest != null && r.lost -> book.forget(goal)
            }
            return when {
                phone.asleep -> ""   // écran éteint, personne ne regarde
                ControlService.instance !== acc -> NO_SCREEN
                r.end == GuideRunner.End.FAILED && r.text == route.error -> tr("Je n'ai pas pu chercher le chemin : {0}.", r.text.trimEnd('.'))
                else -> r.text
            }
        } finally {
            runner = null
            ai.cancelAll()
            phone.close()
        }
    }
}
