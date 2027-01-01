package com.pasapasdev.guidage

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * « Montre-moi une tâche » : note les gestes de l'utilisateur pendant qu'il les fait, pour les refaire plus tard sans IA. Un mot de passe, un
 * code ou un numéro de carte n'est jamais retenu ([secret]) : à cet endroit, la tâche refaite lui rendra la main. Ce qu'aucun bouton ne dit
 * (une appli ouverte, un retour en arrière) se déduit des écrans qui passent. Essayé sans téléphone (TaskRecorderTest).
 */
class TaskRecorder(private val ownPackage: String, private val launchers: Set<String>, private val host: Host = object : Host {}) {

    /** Ce que le téléphone sait pendant que l'utilisateur montre. */
    interface Host {
        /** Le nom de cette appli, ou null si elle n'a pas d'icône : un clavier, une fenêtre d'Android. [icon] : ce qui est écrit sous l'icône touchée. */
        fun app(pkg: String, icon: String): String? = null
        /** L'appli du clavier : ses touches ne sont pas des gestes. */
        val typing: String get() = ""
        fun keyboardOpen(): Boolean = false
        /** L'écran tel qu'il était juste avant le geste. */
        fun before(): GuideScreen? = null
        /** L'écran un instant après, quand l'appli a réagi. */
        fun after(then: (GuideScreen) -> Unit) {}
        /** Une appli vient d'être ouverte : elle repart de sa première page, comme elle le fera quand la tâche sera refaite. */
        fun restart(pkg: String, name: String) {}
        /** L'écran a bougé. */
        fun stirred() {}
        /** Combien de gestes sont retenus. */
        fun counted(n: Int) {}
    }

    /** Un appui. [parts] : ce que l'appli en dit. [field] : sur un champ à remplir. [tile] : sur un bouton des réglages rapides. */
    internal class Tap(
        val pkg: String, val parts: List<String>, val view: String = "", val zone: Zone? = null, val at: Long = 0,
        val long: Boolean = false, val field: Boolean = false, val tile: Boolean = false
    )

    private class Entry(var step: TaskStep, val at: Long, val field: Boolean = false)

    private val raw = ArrayList<Entry>()

    /** L'accueil, les applis récentes ou le volet des notifications sont devant : la prochaine appli s'ouvre de là. */
    private var outside = true
    /** Ce qui est écrit sous la dernière icône touchée à l'accueil. */
    private var icon = ""
    /** Les pages traversées dans l'appli ouverte, pour reconnaître un retour en arrière. */
    private val pages = ArrayList<String>()
    private var tappedAt = 0L
    private var openedAt = 0L
    private var keyboard = false

    /** Un mot de passe, un code ou un numéro de carte a été écrit ou composé : il n'est pas dans [steps]. */
    val sawPassword: Boolean get() = steps().any { it.kind == TaskStep.Kind.SECRET }

    val count: Int get() = steps().size

    fun steps(): List<TaskStep> = clean(synchronized(raw) { raw.map { it.step } })

    // ------------------------------------------------------------------ ce que signale Android

    fun onEvent(e: AccessibilityEvent) {
        // Chez certaines marques, le volet d'Android est en plusieurs parties
        val pkg = e.packageName?.toString().orEmpty().let { if ("systemui" in it) GuidePhone.SYSTEM_UI else it }
        if (pkg.isEmpty() || pkg == ownPackage || pkg == host.typing) return
        val at = e.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        when (e.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> {
                val n = source(e)
                val field = n?.isEditable == true
                val parts = (if (field) listOf(n?.hintText) else emptyList()).plus(listOf(e.contentDescription)).filterNot { it.isNullOrBlank() }
                    .ifEmpty { e.text.filterNot { it.isNullOrBlank() } }.ifEmpty { listOf(n?.contentDescription ?: n?.text) }.map { it?.toString().orEmpty() }
                tapped(Tap(pkg, parts, n?.viewIdResourceName.orEmpty(), n?.let(::zone), at, long = e.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED, field = field, tile = pkg == GuidePhone.SYSTEM_UI && n != null && tile(n)))
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val n = source(e)
                if (n != null && !n.isEditable) return
                val hint = (n?.hintText ?: e.contentDescription ?: n?.contentDescription)?.toString().orEmpty()
                val text = e.text.joinToString("").trim()
                // Un champ vidé annonce son indication à la place du texte : « Message »
                typed(pkg, hint, n?.viewIdResourceName.orEmpty(), if (n?.isShowingHintText == true || text == hint.trim()) "" else text, e.isPassword || n?.isPassword == true, at)
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> page(pkg, e.className?.toString().orEmpty(), at)
        }
        onKeyboard(host.keyboardOpen())
        host.stirred()
    }

    /** Le clavier s'est ouvert ou fermé : « Retour » ne ferait que le fermer. */
    internal fun onKeyboard(open: Boolean) { keyboard = open }

    private fun source(e: AccessibilityEvent): AccessibilityNodeInfo? = try { e.source } catch (_: Exception) { null }

    private fun zone(n: AccessibilityNodeInfo): Zone? = Rect().also { n.getBoundsInScreen(it) }.let { Zone(it.left, it.top, it.right, it.bottom) }.takeIf { it.area > 0 }

    /** Un interrupteur des réglages rapides. Une notification et ses boutons n'en sont pas : ce qu'ils disent ne regarde que l'utilisateur. */
    private fun tile(n: AccessibilityNodeInfo): Boolean {
        var p: AccessibilityNodeInfo? = n
        var known = n.isCheckable
        for (k in 0 until 10) {
            val id = p?.viewIdResourceName?.substringAfter('/')?.lowercase() ?: if (p == null) break else ""
            if (id.contains("notification")) return false
            if (TILES.containsMatchIn(id)) known = true
            p = p?.parent
        }
        return known
    }

    // ------------------------------------------------------------------ ce qu'il en retient

    private fun add(s: TaskStep, at: Long, field: Boolean = false): Entry {
        val e = Entry(s, at, field)
        synchronized(raw) { raw += e }
        host.counted(count)
        return e
    }

    private fun last(): Entry? = synchronized(raw) { raw.lastOrNull() }

    internal fun tapped(t: Tap) {
        val said = TaskStep.label(t.parts)
        if (t.pkg in launchers) { icon = said.substringBefore(TaskStep.PART); outside = true; return }
        if (t.pkg == GuidePhone.SYSTEM_UI && (!t.tile || t.long)) { system(t, said); return }
        if (outside && !t.tile) host.app(t.pkg, icon)?.let { open(t.pkg, it, t.at, restart = false) }
        tappedAt = t.at
        val s = host.before()
        // Le nom que portait le bouton quand le doigt l'a touché : ensuite, « Lire » est déjà devenu « Pause »
        val seen = if (t.zone == null) null else s?.spots?.filter { it.pkg == t.pkg && it.view == t.view && it.editable == t.field && it.zone.near(t.zone, NEAR) }?.minByOrNull { it.zone.area }
        val label = seen?.label?.takeIf { it.isNotBlank() }?.let { TaskStep.label(listOf(it)) } ?: said
        val kind = when { t.tile -> TaskStep.Kind.TILE; label.isBlank() && t.view.isBlank() -> TaskStep.Kind.YOURS; t.long -> TaskStep.Kind.LONG; else -> TaskStep.Kind.TAP }
        // Un doigt qui tremble touche deux fois, et une ligne s'annonce parfois avec son interrupteur. Le même bouton touché plus tard (« Suivant ») est un autre geste.
        last()?.let { l -> if (l.step.pkg == t.pkg && (l.step.aims || l.step.kind == kind) && t.at - l.at < (if (l.step.label == label && l.step.view == t.view) TWICE_MS else SAME_MS)) return }
        val w = s?.width ?: 0; val h = s?.height ?: 0
        val at = t.zone?.takeIf { w > 0 && h > 0 }
        val step = when (kind) {
            TaskStep.Kind.YOURS -> TaskStep(kind, pkg = t.pkg)
            // « Wi-Fi, Ma box » : le nom du réseau n'est pas celui du bouton
            TaskStep.Kind.TILE -> TaskStep(kind, label.substringBefore(TaskStep.PART).substringBefore(',').trim(), pkg = t.pkg, view = t.view)
            else -> TaskStep(kind, label, pkg = t.pkg, view = t.view, x = at?.let { it.cx * 1000 / w } ?: -1, y = at?.let { it.cy * 1000 / h } ?: -1)
        }
        if (!step.whole) return
        val e = add(step, t.at, t.field)
        if (kind == TaskStep.Kind.TAP || kind == TaskStep.Kind.TILE) host.after { now ->
            TaskFinder.find(e.step, now)?.let { TaskFinder.state(it, now) }?.let { on -> synchronized(raw) { e.step = e.step.copy(on = on) } }
        }
    }

    /** La barre d'Android et le volet des notifications. Seul « Retour » est un geste : l'accueil et une notification mènent à une appli, qui s'ouvrira par son nom. */
    private fun system(t: Tap, said: String) {
        val id = t.view.substringAfter('/')
        when {
            id == "back" || id.isEmpty() && GuideMatch.words(said) in BACK -> if (!keyboard) add(TaskStep(TaskStep.Kind.BACK, pkg = t.pkg, on = true), t.at)
            id.startsWith("home") || id.startsWith("recent") -> {}
            else -> outside = true
        }
    }

    internal fun typed(pkg: String, field: String, view: String, text: String, password: Boolean, at: Long) {
        if (pkg in launchers || pkg == GuidePhone.SYSTEM_UI) return
        if (password) { if (last()?.step?.kind != TaskStep.Kind.SECRET) add(TaskStep(TaskStep.Kind.SECRET, pkg = pkg), at); return }
        val step = TaskStep(TaskStep.Kind.TYPE, TaskStep.label(listOf(field)), text, pkg, view)
        val l = last()
        // Lettre après lettre, c'est le même geste : seul le dernier texte compte. Le doigt posé d'abord dans le champ en fait partie.
        if (l != null && (l.step.kind == TaskStep.Kind.TYPE || l.field && text.isNotEmpty()) && l.step.pkg == pkg && l.step.view == view && l.step.label == step.label) synchronized(raw) { l.step = step }
        else add(step, at)
    }

    /** Une page vient de s'afficher. */
    internal fun page(pkg: String, name: String, at: Long) {
        if (pkg in launchers || pkg == GuidePhone.SYSTEM_UI && name.contains("recents", ignoreCase = true)) {
            // « Retour » jusqu'à l'accueil ne se refait pas : l'appli suivante s'ouvrira par son nom
            synchronized(raw) { while (raw.lastOrNull()?.let { it.step.kind == TaskStep.Kind.BACK && it.step.page.isEmpty() && at - it.at < RETURN_MS } == true) raw.removeAt(raw.lastIndex) }
            outside = true; pages.clear()
            return
        }
        if (pkg == GuidePhone.SYSTEM_UI || pkg == ownPackage || pkg == host.typing) return
        if (outside) { val app = host.app(pkg, icon) ?: return; open(pkg, app, at, restart = true) }
        val key = page(pkg, name) ?: return
        // L'appli s'ouvre : ses pages de démarrage ne sont pas un chemin
        if (tappedAt < openedAt) pages.clear()
        val i = pages.lastIndexOf(key)
        if (i < 0) { pages += key; return }
        if (i == pages.lastIndex) return
        while (pages.size > i + 1) pages.removeAt(pages.lastIndex)
        val l = last()
        when {
            l != null && l.step.kind == TaskStep.Kind.BACK && at - l.at < RETURN_MS -> synchronized(raw) { l.step = l.step.copy(page = key) }
            // Un bouton vient d'être touché : c'est lui qui a ramené là
            at - tappedAt < TAPPED_MS -> {}
            else -> add(TaskStep(TaskStep.Kind.BACK, pkg = pkg, page = key), at)
        }
    }

    private fun open(pkg: String, name: String, at: Long, restart: Boolean) {
        outside = false; pages.clear(); openedAt = at
        add(TaskStep(TaskStep.Kind.OPEN, name, pkg = pkg), at)
        if (restart) host.restart(pkg, name)
    }

    companion object {
        private const val TWICE_MS = 450L
        private const val SAME_MS = 60L
        private const val TAPPED_MS = 1500L
        private const val RETURN_MS = 2500L
        /** Écart admis entre la place du bouton à l'écran et celle que donne l'appli au moment du geste. */
        private const val NEAR = 40
        private val OVER = Regex("^androidx?\\.|(?:Dialog|Sheet|Popup|Menu|Loading|Toast)[A-Za-z]*$")
        private val TILES = Regex("(?:^|_)(?:qs|qqs|quick_settings|tiles?|control_center)(?:_|$)")
        private val BACK = setOf("retour", "back", "precedent")

        private val CODE_FIELD = Regex("\\b(?:codes?|pin|cvv|cvc|cryptogramme|otp|2fa|verification|confirmation|securite|chiffres?|digits?)\\b")
        private val PASSWORD_FIELD = Regex("\\b(?:password|passcode|passphrase|mots? de passe)\\b")
        private val POSTAL = Regex("\\b(?:postal|zip)\\b")

        /** Là où composer des chiffres est l'usage normal : téléphone, calculatrice, horloge. */
        private val KEYPADS = Regex("dialer|phone|telecom|incallui|contacts|calc|clock")
        private const val CODE_TAPS = 3

        private fun digit(s: TaskStep) = s.kind == TaskStep.Kind.TAP && s.title.let { it.length == 1 && it[0].isDigit() }

        /** Le nom de cette page. Null pour ce qui s'ouvre par-dessus : une question, un menu, un chargement. */
        fun page(pkg: String, name: String): String? = if (pkg.isEmpty() || name.isEmpty() || pkg == GuidePhone.SYSTEM_UI || OVER.containsMatchIn(name)) null else "$pkg/$name"

        /** Un code composé sur un clavier de chiffres affiché à l'écran : plusieurs chiffres touchés d'affilée. L'utilisateur le composera lui-même. */
        fun withoutKeypad(steps: List<TaskStep>): List<TaskStep> {
            val out = ArrayList<TaskStep>()
            var i = 0
            while (i < steps.size) {
                var end = i
                while (end < steps.size && digit(steps[end]) && !KEYPADS.containsMatchIn(steps[end].pkg.lowercase())) end++
                if (end - i < CODE_TAPS) { end = maxOf(end, i + 1); out += steps.subList(i, end) } else out += TaskStep(TaskStep.Kind.SECRET, pkg = steps[i].pkg)
                i = end
            }
            return out
        }

        /**
         * Ce qui ne se garde pas, même écrit dans un champ ordinaire : un numéro de carte ou d'IBAN, un code reçu, et tout ce qui est
         * écrit ou composé chiffre à chiffre dans une appli de banque ou de santé. Un nombre court dans un champ sans nom est pris pour un code.
         */
        fun secret(s: TaskStep): Boolean {
            val private = AiRouter.privateApp(s.pkg)
            if (s.kind != TaskStep.Kind.TYPE) return private && digit(s)
            if (private || AiRouter.bankNumber(s.text.uppercase())) return true
            val field = TextUtil.norm(s.label)
            val words = AppCatalog.words(s.label)
            if (POSTAL.containsMatchIn(field) || Guards.holds("code postal", words)) return false
            if (PASSWORD_FIELD.containsMatchIn(field) || Guards.holds("mot de passe", words)) return true
            val digits = s.text.count { it.isDigit() }
            if (CODE_FIELD.containsMatchIn(field) || Guards.holds("code", words)) return digits > 0
            // Sans nom de champ : un nombre court, ou des chiffres mêlés de majuscules (« G-48291 »)
            return field.isBlank() && digits in 1..8 && s.text.length <= 12 && s.text.all { it.isDigit() || it == ' ' || it == '-' || digits >= 2 && it.isUpperCase() }
        }

        /**
         * Ce qui se refera : rien de secret, pas de champ laissé vide, pas d'appli ouverte pour rien, et la tâche s'arrête sur son résultat.
         * Vide si rien n'a pu être retenu.
         */
        fun clean(steps: List<TaskStep>): List<TaskStep> {
            val out = ArrayList<TaskStep>()
            for (s in withoutKeypad(steps)) {
                val t = if (secret(s)) TaskStep(TaskStep.Kind.SECRET, pkg = s.pkg) else s
                val last = out.lastOrNull()
                when {
                    !t.whole -> {}
                    t.kind == TaskStep.Kind.OPEN && last?.kind == TaskStep.Kind.OPEN -> out[out.lastIndex] = t
                    (t.kind == TaskStep.Kind.SECRET || t.kind == TaskStep.Kind.YOURS) && last?.kind == t.kind -> {}
                    else -> out += t
                }
            }
            while (out.lastOrNull()?.kind == TaskStep.Kind.BACK) out.removeAt(out.lastIndex)
            return if (out.any { it.aims || it.kind == TaskStep.Kind.OPEN || it.kind == TaskStep.Kind.TILE }) out else emptyList()
        }
    }
}
