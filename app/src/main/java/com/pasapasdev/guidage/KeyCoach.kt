package com.pasapasdev.guidage

/**
 * Créer sa clé Gemini sans se perdre : pendant que la page de Google est ouverte, l'anneau entoure ce qu'il faut toucher. La page change
 * souvent et n'est pas la même pour tous : rien n'est prévu d'avance, [advice] regarde seulement ce qui est affiché. Rien n'est gardé
 * de la connexion à Google. Logique pure (KeyCoachTest).
 */
object KeyCoach {

    /** Où la personne en est. */
    enum class Move { WAIT, LOOK, SIGN_IN, AGREE, GO_ON, CREATE, KEY, COPY, COPIED, AWAY }

    class Advice(val move: Move, val text: String, val zone: Zone? = null, val button: String = "")

    private val COPY = Regex("^(?:content copy|(?:copy|copier)(?: (?:the |la |your |ta |votre )?(?:api )?(?:key|cle)(?: api)?)?)$")
    private val CREATE = Regex("^(?:add )?(?:create|creer|generer|generate|get|obtenir)(?: an?| une| la| your)? (?:new |nouvelle )?(?:(?:gemini )?api key|(?:cle|cles)(?: d)?(?: api)?(?: gemini)?|key)$")
    private val AGREE = Regex("\\b(?:terms|conditions|i agree|i accept|j accepte|consent|consens)\\b")
    private val GO_ON = Regex("^(?:continue|continuer|accept|accepter|agree|i accept|i agree|j accepte|accept (?:all|and continue)|accepter et continuer|get started|commencer|next|suivant)$")
    private val LOGIN = Regex("^(?:sign in|se connecter|connexion|connectez vous|choose an account|selectionnez un compte|choisissez un compte|verify it s you|confirmez votre identite)$")
    private val MAIL = Regex("\\b(?:email or phone|adresse e mail|e mail ou telephone|enter your password|saisissez votre mot de passe)\\b")
    /** « …a1B2 » : la liste ne montre que la fin de la clé ; la toucher l'affiche. */
    private val TAIL = Regex("^(?:\\.{3}|…)\\s?[0-9A-Za-z_\\-]{3,8}$")

    /** Ce ne sont pas des navigateurs : la fenêtre « Ouvrir avec », le volet. */
    private val NOT_A_BROWSER = setOf("android", "com.android.systemui", "com.android.intentresolver", "com.google.android.intentresolver")

    private fun words(s: String) = TextUtil.norm(s.replace('_', ' ')).replace("'", " ").replace(Regex(" +"), " ").trim()

    /** Ce qu'il faut dire et entourer. [browser] : l'appli qui affiche la page. [waited] : depuis combien de temps rien n'a été reconnu. */
    fun advice(s: GuideScreen, browser: String, waited: Long, copied: Boolean): Advice {
        if (copied) return Advice(Move.COPIED, tr("C'est copié. Reviens maintenant dans Guidâge."), button = tr("Revenir dans Guidâge"))
        val named = s.spots.filter { it.label.isNotBlank() }.map { it to words(it.label) }
        // La connexion à Google ne regarde que la personne
        fun creates(w: String) = CREATE.matches(w) || Guards.whole("creer la cle", w)
        fun copies(w: String) = COPY.matches(w) || Guards.whole("copier la cle", w)
        fun agrees(w: String) = AGREE.containsMatchIn(w) || Guards.holds("conditions", w)
        if (s.spots.any { it.password } || named.any { LOGIN.matches(it.second) || MAIL.containsMatchIn(it.second) || Guards.whole("se connecter", it.second) || Guards.holds("adresse google", it.second) } && named.none { creates(it.second) })
            return Advice(Move.SIGN_IN, tr("Connecte-toi avec ton compte Google, le même que pour tes mails. Je ne garde ni ton adresse, ni ton mot de passe."))
        if (browser.isNotEmpty() && s.pkg != browser || s.shade) return Advice(Move.AWAY, tr("Quand tu as fini ici, reviens sur la page de Google."), button = tr("Revenir à la page"))
        fun touch(what: (String) -> Boolean) = named.filter { (b, w) -> b.clickable && what(w) }.map { it.first }
        named.firstOrNull { (b, w) -> b.checked == false && agrees(w) }?.let { return Advice(Move.AGREE, tr("Ce sont les conditions de Google. Si tu es d'accord, coche cette case."), it.first.zone) }
        touch(::copies).firstOrNull()?.let { return Advice(Move.COPY, tr("Touche ce bouton pour copier ta clé."), it.zone) }
        if (named.any { (b, w) -> b.checked == true && agrees(w) } || named.any { agrees(it.second) } && named.none { creates(it.second) })
            touch { GO_ON.matches(it) || Guards.whole("accepter", it) || Guards.whole("continuer", it) }.lastOrNull()?.let { return Advice(Move.GO_ON, tr("Touche « {0} ».", it.label.trim()), it.zone) }
        s.spots.firstOrNull { it.clickable && TAIL.matches(it.label.trim()) }?.let { return Advice(Move.KEY, tr("Ta clé est prête. Touche-la pour l'ouvrir."), it.zone) }
        // Dans une fenêtre ouverte par-dessus la page, le bouton utile est le plus bas
        touch(::creates).lastOrNull()?.let { return Advice(Move.CREATE, tr("Touche « {0} ».", it.label.trim()), it.zone) }
        return if (waited < WAIT_MS) Advice(Move.WAIT, tr("La page de Google s'ouvre. Patiente un instant."))
        else Advice(Move.LOOK, tr("Cherche « Créer une clé API » sur cette page, puis copie la clé."))
    }

    /** Le bouton « copier » vient d'être touché : l'appli le dit, ou un doigt s'est posé sans faire défiler la page. */
    private fun pressed(m: Marks, since: Long, now: Long): Boolean =
        m.clicksSince(since).any { words(it.label).let { w -> COPY.matches(w) || Guards.whole("copier la cle", w) } } || m.touch.let { it > since && now - it >= 300 && m.scroll !in it..it + 700 }

    private const val WAIT_MS = 9_000L
    /** Personne ne touche plus rien : Guidâge range sa bulle. */
    private const val IDLE_MS = 6 * 60_000L

    /** La personne veut revenir ; elle est revenue d'elle-même ; elle a arrêté. */
    enum class End { BACK, HERE, STOPPED }

    /** Les boutons de la bulle, touchés depuis un autre fil. */
    class Buttons {
        @Volatile var stop = false
        @Volatile var done = false
        @Volatile var action = false
    }

    /** Suit la personne sur la page, jusqu'à ce qu'elle revienne ou arrête. [reopen] : rouvre la page. */
    fun run(phone: GuideDevice, own: String, buttons: Buttons, reopen: () -> Unit): End {
        var browser = ""
        var shown: Advice? = null
        var copyAt = 0L
        var copied = false
        val start = phone.now()
        var known = start
        while (!buttons.stop) {
            val s = phone.screen()
            val now = phone.now()
            if (browser.isNotEmpty() && s.pkg == own) return End.HERE
            if (browser.isEmpty() && s.pkg != own && s.pkg !in phone.homes && s.pkg !in NOT_A_BROWSER && !s.shade && s.spots.size >= 2) browser = s.pkg
            val before = shown
            if (before?.move == Move.COPY && !copied) copied = pressed(phone.marks, copyAt, now)
            val a = advice(s, browser, now - known, copied)
            if (a.move != Move.WAIT && a.move != Move.LOOK) known = now
            if (a.move == Move.COPY && before?.move != Move.COPY) copyAt = now
            if (before == null || before.text != a.text || before.zone != a.zone) {
                shown = a
                phone.show(GuideCard(a.text, zone = a.zone, button = a.button, place = a.zone?.let { GuideText.place(it, s) }.orEmpty()))
                if (before?.text != a.text) phone.say(a.text)
            }
            if (buttons.done || buttons.action && a.move == Move.COPIED) return End.BACK
            if (buttons.action) { buttons.action = false; reopen() }
            if (now - maxOf(start, phone.marks.user) > IDLE_MS) return End.STOPPED
            phone.await(350)
        }
        return End.STOPPED
    }
}
