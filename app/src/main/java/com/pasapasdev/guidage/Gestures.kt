package com.pasapasdev.guidage

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

/**
 * « Tours de main » : regarder l'utilisateur faire une tâche ([TaskRecorder]), puis la refaire ([KnackRunner]). Aucune IA : ce sont ses gestes,
 * retrouvés par le nom des boutons. Avant un geste qui envoie, paie, publie ou supprime, Guidâge redemande toujours : le message ou le prix
 * ont pu changer.
 */
object Gestures {

    private val main = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------------ regarder

    /** Ce qui vient d'être montré, en attendant son nom ([KnacksActivity]). */
    class Seen(val steps: List<TaskStep>, val password: Boolean)

    @Volatile
    var seen: Seen? = null

    private const val WATCH_MS = 5 * 60_000L

    /** Commence à regarder. False : le contrôle de l'écran est coupé. */
    fun watch(ctx: Context): Boolean {
        val acc = ControlService.instance ?: return false
        Hand.stop(); stop()
        val eye = Eye(acc)
        val rec = TaskRecorder(ctx.packageName, AppLauncher(ctx).homes(), eye)
        val finish = { finish(acc, rec) }
        look(eye)
        eye.told = { n -> acc.pill.show(if (n == 1) tr("Un geste retenu. Touche ici quand c'est fini.") else tr("{0} gestes retenus. Touche ici quand c'est fini.", n), finish) }
        ControlService.recorder = rec
        acc.instantEvents(true)
        acc.pill.show(tr("Je regarde. Touche ici quand c'est fini."), finish)
        acc.home()
        Say.aloud(ctx, tr("Je regarde. Ouvre l'application et fais ta tâche normalement, puis touche le bouton en haut de l'écran."))
        // Sécurité : l'observation s'arrête seule
        main.postDelayed(finish, WATCH_MS)
        return true
    }

    private var eye: Eye? = null

    /** Regarde avec [next], ou ne regarde plus. */
    internal fun look(next: Any?) {
        ControlService.recorder = null
        eye?.close()
        eye = next as? Eye
    }

    private fun finish(acc: ControlService, rec: TaskRecorder) {
        if (ControlService.recorder !== rec) return
        look(null)
        acc.instantEvents(false)
        acc.pill.hide()
        val steps = rec.steps()
        val only = steps.singleOrNull()?.takeIf { it.kind == TaskStep.Kind.OPEN }
        when {
            steps.isEmpty() -> Say.tell(acc, tr("Je n'ai vu aucun geste. Recommence quand tu veux."))
            // Certains jeux et certaines banques ne laissent rien voir aux services d'accessibilité
            only != null -> Say.tell(acc, tr("Je t'ai vu ouvrir {0}, mais cette application ne me laisse pas voir tes gestes. Je ne pourrai pas les refaire.", only.label))
            else -> { seen = Seen(steps, rec.sawPassword); KnacksActivity.open(acc) }
        }
    }

    /** L'écran pendant que l'utilisateur montre : lu dès qu'il est calme, pour savoir ce qui était écrit sur chaque bouton avant qu'il soit touché. */
    private class Eye(private val acc: ControlService) : TaskRecorder.Host {
        private val launcher = AppLauncher(acc)
        private val phone = GuidePhone(acc, launcher, speak = {}, onButton = {}, onLost = {})
        private val reader = Executors.newSingleThreadScheduledExecutor()
        @Volatile private var last: GuideScreen? = null
        private var next: Future<*>? = null
        var told: (Int) -> Unit = {}

        private fun later(ms: Long, what: () -> Unit): Future<*>? = try {
            reader.schedule({ try { what() } catch (_: Exception) {} }, ms, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            null
        }

        override val typing = GuidePhone.keyboard(acc)
        override fun app(pkg: String, icon: String) = launcher.index.byPackage(pkg, icon)?.label
        override fun keyboardOpen() = try { acc.windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD } } catch (_: Exception) { false }
        override fun before() = last
        override fun after(then: (GuideScreen) -> Unit) { later(450) { then(phone.screen()) } }
        override fun restart(pkg: String, name: String) { launcher.index.byPackage(pkg, name)?.let { launcher.launch(it, fresh = true) } }
        override fun stirred() { next?.cancel(false); next = later(200) { last = phone.screen() } }
        override fun counted(n: Int) = told(n)
        fun close() { told = {}; reader.shutdownNow(); phone.close() }
    }

    // ------------------------------------------------------------------ refaire

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var turn = 0
    @Volatile var busy = false
        private set

    fun stop() { turn++ }

    /** Refait ce tour de main. Rend la main aussitôt. */
    fun replay(ctx: Context, k: Knacks.Knack) {
        Hand.stop()
        val mine = ++turn
        worker.execute {
            busy = true
            val said = try { run(ctx.applicationContext, k) { mine != turn } } catch (_: Exception) { tr("Je n'ai pas réussi à refaire « {0} ».", k.name) } finally {
                busy = false
                ControlService.instance?.pill?.hide()
            }
            Say.tell(ctx, said)
        }
    }

    private fun run(ctx: Context, k: Knacks.Knack, cancelled: () -> Boolean): String {
        val acc = ControlService.instance ?: return tr("Il me faut le contrôle de l'écran pour refaire tes gestes.")
        if (ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return tr("Ton téléphone est verrouillé. Déverrouille-le, puis redemande-moi « {0} ».", k.name)
        val hands = Hands(acc, ctx, k.name, cancelled)
        try {
            return KnackRunner(k.steps, hands, cancelled).also { hands.runner = it }.run()
        } finally {
            hands.close()
        }
    }

    /** Le vrai téléphone, pour une tâche refaite : il lit l'écran comme le guidage, et fait les gestes à la place de l'utilisateur. */
    private class Hands(private val acc: ControlService, private val ctx: Context, private val name: String, private val cancelled: () -> Boolean) : KnackDevice {
        private val launcher = AppLauncher(ctx)
        var runner: KnackRunner? = null
        private val phone = GuidePhone(
            acc, launcher, speak = {},
            onButton = { if (it == GuideOverlay.Button.DONE) { runner?.done = true; wake() } else stop() },
            // Le contrôle de l'écran vient d'être coupé, ou l'écran éteint
            onLost = { stop() }
        ).also { it.start() }

        private fun wake() { phone.wake() }
        fun close() { phone.close() }

        override val marks get() = phone.marks
        override fun now() = phone.now()
        override fun await(ms: Long) = phone.await(ms)
        override fun screen() = phone.screen()
        override fun page() = acc.currentPage
        override fun open(pkg: String, name: String): Boolean = (launcher.index.byPackage(pkg, name) ?: launcher.find(name))?.let { launcher.launch(it, fresh = true) } == true
        override fun touch(spot: Spot, long: Boolean): Boolean = (spot.ref as? AccessibilityNodeInfo)?.let { acc.click(it, spot.zone, long) } == true
        override fun write(field: Spot, text: String): Boolean = (field.ref as? AccessibilityNodeInfo)?.let { acc.setText(it, text) } == true
        override fun enter(field: Spot): Boolean = (field.ref as? AccessibilityNodeInfo)?.let { acc.enter(it) } == true
        override fun back() = acc.back()
        override fun tiles(open: Boolean) = acc.quickSettings(open)
        override fun scroll(down: Boolean) = phone.scroll(down)
        override fun need(type: String, spot: Spot, s: GuideScreen) = ConsentGuard.check(type, spot.label, phone.sight(s, spot))
        override fun ask(need: ConsentGuard.Need) = acc.pill.ask(need.question, need.content, cancelled)
        override fun progress(i: Int, n: Int) = acc.pill.show(tr("{0} : {1} sur {2}. Toucher pour arrêter.", name, i, n)) { stop() }
        override fun turn(card: GuideCard?) { if (card == null) phone.rest() else { acc.pill.hide(); phone.show(card) } }
        override fun say(text: String) = Say.aloud(ctx, text)
    }
}
