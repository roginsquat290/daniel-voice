package com.pasapasdev.guidage

import android.app.KeyguardManager
import android.content.Context
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Le rappel d'un réflexe, en grand par-dessus l'appli ouverte, jusqu'à ce que la personne touche « C'est fait ». Guidâge le dit à l'heure, et
 * l'affiche dès que l'écran s'y prête : jamais sur un téléphone verrouillé, une banque, un paiement, une demande d'Android, un appel ou un pas à
 * pas. Un rappel pas encore vu survit à un redémarrage.
 */
object Reminders {

    /** [at] : quand il a sonné. [goal] : ce que Guidâge propose de montrer, ou rien. [act] : ce que le réflexe aurait fait sur un téléphone déverrouillé. */
    data class Reminder(val text: String, val goal: String, val at: Long, val act: String = "")

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var card: Pill? = null
    private var shown: Reminder? = null

    /** Un rappel vieux d'une demi-journée n'a plus de sens. */
    private const val LATE_MS = 12 * 3_600_000L
    /** Sans réponse, il se répète une fois. C'est aussi le délai de « Dans 10 minutes ». */
    private const val AGAIN_MINUTES = 10L
    private const val LOOK_MS = 3_000L

    fun add(ctx: Context, text: String, goal: String = "", at: Long = System.currentTimeMillis(), act: String = "") {
        // « Boire un verre d'eau », resté trois fois sans réponse, ne fait qu'une carte : la dernière
        save(ctx, all(ctx).filter { it.text != text } + Reminder(text, goal, at, act))
        main.post { call(ctx, text); look() }
    }

    /** Rien ne s'ouvre sur un téléphone verrouillé : la carte le propose une fois déverrouillé. Sans un mot, car personne n'est devant. */
    fun ask(ctx: Context, text: String, act: String) {
        save(ctx, all(ctx).filter { it.act != act } + Reminder(text, "", System.currentTimeMillis(), act))
        main.post { look() }
    }

    /** Un son, puis la phrase. Pendant un appel, rien : la carte attend. */
    private fun call(ctx: Context, text: String) {
        if (calling(ctx)) return
        try { RingtoneManager.getRingtone(ctx, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() } catch (_: Exception) { }
        Say.aloud(ctx, text)
    }

    private fun calling(ctx: Context) = ctx.getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL

    private val look = Runnable { look() }

    /** L'écran vient de changer, ou le téléphone d'être déverrouillé : la carte s'affiche, ou se range. */
    fun look() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post(look); return }
        main.removeCallbacks(look)
        val acc = ControlService.instance ?: return close()
        val first = all(acc).also { l -> l.filter { System.currentTimeMillis() - it.at < LATE_MS }.let { if (it.size < l.size) save(acc, it) } }.firstOrNull { System.currentTimeMillis() - it.at < LATE_MS } ?: return close()
        if (!free(acc)) { close(); if (awake(acc)) main.postDelayed(look, LOOK_MS); return }
        if (shown == first) { main.postDelayed(look, LOOK_MS); return }
        close()
        shown = first
        // Il a sonné pendant que la personne ne pouvait pas le voir
        if (System.currentTimeMillis() - first.at > 60_000L) Say.aloud(acc, first.text)
        card = Pill(acc).also { it.panel(tr("Rappel de {0}", Automations.clock(time(first.at))), first.text, buttons(acc, first)) }
        if (first.act.isEmpty()) main.postDelayed({ if (shown === first) call(acc, first.text) }, AGAIN_MINUTES * 60_000L)
        main.postDelayed(look, LOOK_MS)
    }

    private fun buttons(acc: ControlService, r: Reminder) = if (r.act.isNotEmpty()) listOf(
        Pill.Choice(tr("Oui"), "rappel:oui", true) { drop(acc, r); RuleActions.parse(acc, r.act)?.let { RuleActions.run(acc, it) } },
        Pill.Choice(tr("Non"), "rappel:non", false) { drop(acc, r) }
    ) else listOfNotNull(
        if (r.goal.isEmpty()) null else Pill.Choice(tr("Montre-moi"), "rappel:montrer", true) { drop(acc, r); Helper.show(acc, r.goal) },
        Pill.Choice(tr("C'est fait"), "rappel:fait", r.goal.isEmpty()) { drop(acc, r) },
        Pill.Choice(tr("Dans 10 minutes"), "rappel:tard", false) { drop(acc, r); later(acc, r) }
    )

    private fun drop(ctx: Context, r: Reminder) { save(ctx, all(ctx) - r); Say.hush(); close(); look() }

    /** Il sonnera comme un autre réflexe, même si Android arrête Guidâge entre-temps. */
    private fun later(ctx: Context, r: Reminder) {
        val at = LocalDateTime.now().plusMinutes(AGAIN_MINUTES)
        val command = if (r.goal.isEmpty()) RuleActions.SHOW + r.text else RuleActions.GUIDANCE + r.goal
        Automations.add(ctx, Automations.Rule(0, r.text, Automations.Kind.TIME, ReflexTime.HHMM.format(at), Automations.Act.COMMAND, command, date = at.toLocalDate().toString()))
    }

    /** Le contrôle de l'écran s'arrête, ou l'écran ne s'y prête plus : la carte se range, le rappel reste. */
    fun close() { shown = null; card?.hide(); card = null; main.removeCallbacks(look) }

    private fun awake(ctx: Context) = ctx.getSystemService(PowerManager::class.java).isInteractive && ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != true

    private fun free(acc: ControlService): Boolean =
        awake(acc) && !calling(acc) && !Hand.busy && !Hand.guiding && !Gestures.busy && ControlService.recorder == null && !engaged(acc)

    /** Banque, paiement, mot de passe, demande d'autorisation : rien ne se pose par-dessus, même sur un écran partagé entre deux applis. */
    private fun engaged(acc: ControlService): Boolean {
        val roots = try { acc.windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }.mapNotNull { it.root }.ifEmpty { listOfNotNull(acc.rootInActiveWindow) } } catch (_: Exception) { emptyList() }
        if (roots.isEmpty()) return guarded(acc.currentPackage)
        var left = MOST_NODES
        fun private(n: AccessibilityNodeInfo): Boolean {
            // Une page trop longue pour être lue en entier : la carte attend, comme devant un paiement
            if (left-- <= 0) return true
            val label = listOfNotNull(n.text, n.contentDescription, if (n.isEditable) n.hintText else null).joinToString(" ").take(120)
            if (n.isPassword || n.isEditable && AiRouter.isSensitive(acc, label) || n.isClickable && ConsentGuard.Kind.PAY in ConsentGuard.kindsIn(label)) return true
            return (0 until n.childCount).any { i -> n.getChild(i)?.let(::private) == true }
        }
        return roots.any { root -> root.packageName?.toString().orEmpty().let { guarded(it) || it !in homes(acc) && private(root) } }
    }

    private fun guarded(pkg: String) = AiRouter.privateApp(pkg) || ConsentGuard.placeOf(pkg, null) == ConsentGuard.Place.PERMISSION || INSTALLS.containsMatchIn(pkg)

    private const val MOST_NODES = 800
    /** Xiaomi demande ses autorisations avec sa propre appli. */
    private val INSTALLS = Regex("lbe\\.security|packageinstaller|securitycenter")
    private var homes: Set<String>? = null
    private fun homes(ctx: Context) = homes ?: AppLauncher(ctx).homes().also { homes = it }

    private fun time(at: Long) = ReflexTime.HHMM.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

    // ------------------------------------------------------------------ enregistrement

    private const val KEY = "rappels"
    private fun sp(ctx: Context) = ctx.getSharedPreferences("automations", Context.MODE_PRIVATE)

    fun all(ctx: Context): List<Reminder> = try {
        JSONArray(sp(ctx).getString(KEY, "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Reminder(it.getString("text"), it.optString("goal"), it.getLong("at"), it.optString("act")) } }
    } catch (_: Exception) { emptyList() }

    private fun save(ctx: Context, list: List<Reminder>) = sp(ctx).edit()
        .putString(KEY, JSONArray().apply { list.forEach { put(JSONObject().put("text", it.text).put("goal", it.goal).put("at", it.at).put("act", it.act)) } }.toString()).apply()
}
