package com.daniel.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * « Tours de main » : regarder l'utilisateur faire une tâche, puis la refaire. Aucune IA : ce sont ses gestes, retrouvés par le nom des
 * boutons. Avant un geste qui envoie, paie, publie ou supprime, Guidoigt redemande toujours : le message ou le prix ont pu changer.
 */
object Gestures {

    private val main = Handler(Looper.getMainLooper())

    // ------------------------------------------------------------------ regarder

    /** Ce qui vient d'être montré, en attendant son nom ([KnacksActivity]). */
    class Seen(val steps: List<TaskRecorder.Step>, val password: Boolean)

    @Volatile
    var seen: Seen? = null

    private const val WATCH_MS = 5 * 60_000L

    /** Commence à regarder. False : le contrôle de l'écran est coupé. */
    fun watch(ctx: Context): Boolean {
        val acc = ControlService.instance ?: return false
        val rec = TaskRecorder(ctx.packageName, AppLauncher(ctx).homes())
        ControlService.recorder = rec
        acc.pill.show(tr("Je regarde. Touche ici quand c'est fini.")) { finish(acc, rec) }
        acc.home()
        Say.aloud(ctx, tr("Je regarde. Fais la tâche normalement, puis touche le bouton en haut de l'écran."))
        // Sécurité : l'observation s'arrête seule
        main.postDelayed({ finish(acc, rec) }, WATCH_MS)
        return true
    }

    private fun finish(acc: ControlService, rec: TaskRecorder) {
        if (ControlService.recorder !== rec) return
        ControlService.recorder = null
        acc.pill.hide()
        val steps = rec.steps()
        if (steps.isEmpty()) { Say.tell(acc, tr("Je n'ai vu aucun geste. Recommence quand tu veux.")); return }
        seen = Seen(steps, rec.sawPassword)
        KnacksActivity.open(acc)
    }

    // ------------------------------------------------------------------ refaire

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var turn = 0
    @Volatile var busy = false
        private set

    fun stop() { turn++ }

    /** Refait ce tour de main. Rend la main aussitôt. */
    fun replay(ctx: Context, k: Knacks.Knack) {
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

    internal fun run(ctx: Context, k: Knacks.Knack, cancelled: () -> Boolean): String {
        val acc = ControlService.instance ?: return tr("Il me faut le contrôle de l'écran pour refaire tes gestes.")
        val launcher = AppLauncher(ctx)
        val n = k.actions.length()
        for (i in 0 until n) {
            if (cancelled()) return STOPPED
            val a = k.actions.optJSONObject(i) ?: continue
            acc.pill.show(tr("{0} : {1} sur {2}. Toucher pour arrêter.", k.name, i + 1, n)) { stop() }
            val label = a.optString("label")
            val ok = when (a.optString("type")) {
                "open_app" -> launcher.find(a.optString("name"))?.let { launcher.launch(it) } == true
                "type" -> {
                    val e = if (label.isNotBlank()) acc.waitFor(label, editableOnly = true) else null
                    // Jamais dans un autre champ, ni dans une autre appli, que ce qui a été montré. Les tâches d'avant la 2.0 ne disent pas l'appli.
                    val pkg = a.optString("pkg")
                    if (label.isBlank()) acc.setText(null, a.optString("text"), pkg)
                    else e != null && (pkg.isEmpty() || e.pkg == pkg) && acc.setText(e.node, a.optString("text"))
                }
                else -> {
                    val long = a.optString("type") == "long_press"
                    val e = acc.waitFor(label)
                    val target = when (val r = if (e == null) Answer.Gone else agree(ctx, acc, a, e, cancelled)) {
                        Answer.No -> return if (cancelled()) STOPPED else tr("D'accord, je m'arrête là, sans le faire.")
                        Answer.Gone -> null
                        is Answer.Go -> r.on
                    }
                    target != null && acc.clickElement(target, long)
                }
            }
            if (!ok) return tr("Je me suis arrêté : je ne trouve pas « {0} ». L'appli a peut-être changé. Montre-moi la tâche à nouveau.", label.ifBlank { a.optString("name") }.ifBlank { tr("le champ à remplir") })
            acc.waitIdle(200, 1200)
        }
        return tr("C'est fait.")
    }

    private val STOPPED: String get() = tr("Arrêté.")

    private sealed interface Answer {
        object No : Answer
        /** L'écran a changé pendant la réponse : le bouton n'est plus là. */
        object Gone : Answer
        class Go(val on: ControlService.UiElement) : Answer
    }

    /** Un geste qui engage attend un « Oui », qui vaut pour ce message, cette personne et ce prix seulement. */
    private fun agree(ctx: Context, acc: ControlService, a: JSONObject, e: ControlService.UiElement, cancelled: () -> Boolean): Answer {
        var here = e
        var agreed: ConsentGuard.Need? = null
        repeat(3) {
            val need = ConsentGuard.check(a.optString("type"), here.label, sight(ctx, acc, here, acc.collectElements())) ?: return Answer.Go(here)
            if (need == agreed) return Answer.Go(here)
            if (!acc.pill.ask(need.question, need.content, cancelled) || cancelled()) return Answer.No
            agreed = need
            acc.waitIdle(250, 1500)
            here = again(acc, here) ?: return Answer.Gone
        }
        return Answer.No
    }

    /** Le même élément sur l'écran actuel : même appli, même nom. Jamais un nom ressemblant. */
    private fun again(acc: ControlService, e: ControlService.UiElement): ControlService.UiElement? =
        acc.collectElements().filter { it.pkg == e.pkg && it.className == e.className && it.label == e.label }
            .minByOrNull { abs(it.bounds.centerX() - e.bounds.centerX()) + abs(it.bounds.centerY() - e.bounds.centerY()) }

    /** L'écran, sous la forme que comprend [ConsentGuard]. */
    private fun sight(ctx: Context, acc: ControlService, e: ControlService.UiElement, now: List<ControlService.UiElement>): ConsentGuard.Sight {
        val pkg = e.pkg.ifBlank { acc.currentPackage }
        val app = InstalledApps.of(ctx).byPackage(pkg)
        val here = now.filter { it.pkg == pkg }
        val items = here.map {
            val hint = if (!it.editable) "" else listOfNotNull(it.node.hintText, it.node.viewIdResourceName?.substringAfter('/')?.replace('_', ' ')).joinToString(" ")
            val typed = if (!it.editable || it.node.isShowingHintText) "" else it.node.text?.toString().orEmpty()
            ConsentGuard.Item(it.label, it.clickable, it.editable, typed, hint, it.editable && it.node.isFocused)
        }
        return ConsentGuard.Sight(pkg, app?.label.orEmpty(), ConsentGuard.placeOf(pkg, AppCatalog.byPackage(pkg)?.kind, app?.roles.orEmpty()), items,
            target = here.indexOfFirst { it.label == e.label && it.bounds == e.bounds })
    }
}
