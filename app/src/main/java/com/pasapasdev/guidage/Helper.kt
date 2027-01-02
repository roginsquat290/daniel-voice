package com.pasapasdev.guidage

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper

/**
 * « Un proche m'aide » : un proche écrit « Guidâge : envoyer une photo sur WhatsApp » dans sa messagerie habituelle, et Guidâge propose
 * aussitôt de montrer le geste. Une option, coupée tant que la personne ne l'a pas choisie. Rien ne se fait sans un « oui » ; la première
 * fois, Guidâge demande si elle connaît l'expéditeur. Ce qu'un escroc demanderait (argent, codes, prise de contrôle) n'est jamais montré.
 */
object Helper {

    /** Une demande reçue. [from] : l'expéditeur, tel que le téléphone l'affiche. */
    data class Request(val from: String, val goal: String, val at: Long)

    // ------------------------------------------------------------------ lire le message (pur, HelperTest)

    private val CALL = Regex("^[^\\p{L}]*guid(?:e?[ '’-]?)[âa]ge\\s*(?:[:,]\\s*|(?=(?:comment|montre)\\b))(.+)$", RegexOption.IGNORE_CASE)
    private val LINK = Regex("https?://\\S+")
    /** « Paul (2 messages) ». */
    private val COUNT = Regex("\\s*\\([^)]*\\)\\s*$")

    /** Ce que le message demande de montrer, ou null s'il ne s'adresse pas à Guidâge. */
    fun goal(message: String): String? {
        val line = message.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return null
        val said = CALL.find(line)?.groupValues?.get(1)?.replace(LINK, "")?.trim() ?: return null
        return Phrases.goal(said)?.takeIf { it.length in 3..160 && it.any { c -> c.isLetter() } }
    }

    /** Le message à envoyer pour montrer [goal]. */
    fun message(goal: String) = (if (Lang.french) "Guidâge : " else "Guidâge: ") + goal.trim().trimEnd('.', '?', '!', ' ')

    fun sender(title: String) = title.replace(COUNT, "").trim().take(60)

    /** Les applis qui laissent quelqu'un commander un téléphone ou un ordinateur de loin. */
    private const val REMOTE = "any ?desk|team ?viewer|quick ?support|rust ?desk|air ?(?:droid|mirror)|supremo|ultra ?viewer|ammyy|splashtop|zoho assist|logmein|getscreen|iperius|hoptodesk|rescue mobile|chrome remote desktop|remote desktop|bureau a distance"
    private val TAKES_OVER = Regex("\\b(?:$REMOTE)\\b")

    /** Cette appli en est une : la faire installer est la première demande d'un faux technicien ou d'un faux banquier. */
    fun remote(app: String): Boolean = taken(app) != null

    /** Dans une adresse, le nom se colle à d'autres mots : « getanydesk.com ». */
    private val STUCK = Regex("anydesk|teamviewer|quicksupport|rustdesk|airdroid|airmirror|ultraviewer|ammyy|splashtop|logmein|getscreen|iperius|hoptodesk")
    private val SPELLED = mapOf("anydesk" to "AnyDesk", "teamviewer" to "TeamViewer", "quicksupport" to "QuickSupport", "rustdesk" to "RustDesk", "airdroid" to "AirDroid")
    private fun taken(said: String): String? = (STUCK.find(AppCatalog.compact(said)) ?: TAKES_OVER.find(AppCatalog.words(said)))?.value?.let { SPELLED[it] ?: Lang.cap(it) }

    /** Une demande, une adresse ou une réponse de l'IA nomme une de ces applis : ce qu'il faut dire, au lieu d'y mener. Null si aucune ne le fait. */
    fun takesOver(vararg said: String): String? = said.firstNotNullOfOrNull { taken(it) }
        ?.let { tr("{0} laisse quelqu'un d'autre commander ton téléphone. C'est ce que demandent les escrocs par téléphone. Raccroche, et parles-en d'abord à un proche.", it) }

    /** Argent, codes, prise de contrôle du téléphone, applis venues d'ailleurs, protections coupées : ce que demande un escroc. */
    private val RISKY = Regex(
        "\\b(?:$REMOTE|prise de (?:main|controle)|(?:controler?|controle) a distance|(?:partag\\w*|diffus\\w*) (?:mon |ton |l |son )?ecran|" +
            "virements?|virer|pay(?:er|e|ez|ement)|paiements?|paypal|lydia|wero|western union|moneygram|mandats?|cartes? (?:cadeaux?|bancaires?|bleues?|prepayees?|pcs)|pcs|transcash|neosurf|steam|bitcoins?|crypto\\w*|argent|euros?|" +
            "(?<!qr )codes? (?:recus?|secrets?|sms|pin|de (?:verification|confirmation|securite)|(?:par|du) (?:sms|texto|message)|" +
            // « le code que tu viens de recevoir », « the code you just got »
            "(?:\\w+ ){0,5}(?:re(?:cu|cev|coi)\\w*|arriv\\w*|envoy\\w*|got|get|receiv\\w*|sent|came|texted))|mots? de passe|(?:sources?|applis?|applications?) inconnues?|apk|play protect|antivirus)\\b"
    )

    /** Une adresse que Guidâge n'a pas vérifiée en fait partie : elle mène souvent à un faux site. */
    fun risky(goal: String): Boolean = AppCatalog.words(goal).let { w -> RISKY.containsMatchIn(w) || Lang.ALL.any { it.book.guard.holds("arnaque", w) } } || WebSearch.strange(goal)

    // ------------------------------------------------------------------ proposer

    private val main by lazy { Handler(Looper.getMainLooper()) }
    /** La dernière demande, en attente que le téléphone soit déverrouillé et Guidâge libre. */
    @Volatile private var waiting: Request? = null
    @Volatile private var asking = false
    private var last: Triple<String, String, Long>? = null

    /** Une demande qui attend trop longtemps n'a plus de sens. */
    private const val LATE_MS = 2 * 3_600_000L
    private const val AGAIN_MS = 30_000L

    /** Un message vient d'arriver ([ControlService]). [sent] : son heure, pour ne pas répondre deux fois au même. */
    fun onMessage(ctx: Context, pkg: String, title: String, text: String, sent: Long, now: Long = System.currentTimeMillis()) {
        val prefs = Prefs(ctx)
        if (!prefs.remoteHelp || !Automations.isMessageApp(pkg)) return
        val goal = goal(text) ?: return
        val from = sender(title)
        if (from.isEmpty()) return
        val seen = last
        if (seen != null && seen.first == from && seen.second == goal && (sent > 0 && seen.third == sent || sent <= 0 && now - seen.third < AGAIN_MS)) return
        last = Triple(from, goal, if (sent > 0) sent else now)
        waiting = Request(from, goal, now)
        offer(ctx)
    }

    /** Pose la question dès que possible. Rappelé quand l'écran change. */
    fun offer(ctx: Context) {
        val r = waiting ?: return
        if (asking) return
        if (System.currentTimeMillis() - r.at > LATE_MS) { waiting = null; return }
        if (Hand.busy || Hand.guiding || Gestures.busy || ControlService.recorder != null || ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        val acc = ControlService.instance ?: return
        waiting = null
        asking = true
        Thread({ try { ask(acc, r) } finally { asking = false } }, "guidage-proche").start()
    }

    private fun ask(acc: ControlService, r: Request) {
        val prefs = Prefs(acc)
        if (risky(r.goal) || AiRouter.isSensitive(acc, r.goal)) {
            Say.tell(acc, tr("Un message de {0} demande quelque chose de risqué. Je ne le montre pas. Appelle cette personne pour vérifier que c'est bien elle.", r.from))
            return
        }
        val known = r.from in prefs.relatives
        val yes = acc.pill.ask(question(r, known), "") { ControlService.instance !== acc }
        if (!yes) return
        prefs.relatives += r.from
        main.post { show(acc, r.goal) }
    }

    internal fun question(r: Request, known: Boolean) =
        if (known) tr("{0} te propose de te montrer : « {1} ». Je te montre ?", r.from, r.goal)
        else tr("Un message de {0} me demande de te montrer : « {1} ». C'est bien quelqu'un que tu connais ?", r.from, r.goal)

    /** Montre aussitôt ce qui peut l'être par-dessus l'appli affichée ; le reste se lit dans Guidâge. */
    internal fun show(ctx: Context, goal: String) {
        when (val w = Hand.way(ctx, goal, goal)) {
            is Hand.Way.Setting -> Hand.open(ctx, w.entry)
            Hand.Way.Show -> Hand.show(ctx, goal)
            else -> try { ctx.startActivity(AnswerActivity.how(ctx, goal).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
        }
    }

    internal fun reset() { waiting = null; asking = false; last = null }
}
