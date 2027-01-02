package com.pasapasdev.guidage

/**
 * Ce que Guidâge reconnaît de lui-même sur un écran qui n'était pas prévu : une fenêtre à fermer, des profils entre lesquels choisir, un
 * album déjà ouvert, un champ de recherche, la touche du clavier qui valide. Sans IA, et sans rien envoyer. Logique pure (GuideSightTest).
 */
object GuideSight {

    private fun words(s: String) = GuideMatch.words(s)
    private fun Spot.touch() = (clickable || checked != null) && !editable
    /** Ce qui est écrit dessus, sans ce qui suit : « Fermer – bouton ». */
    private val Spot.head: String get() = words(label.substringBefore(" – "))

    // ------------------------------------------------------------------ une fenêtre s'est ouverte par-dessus

    /** Ce qui ferme une fenêtre venue d'elle-même. [name] : ce qui est écrit dessus, vide pour une croix. */
    class Closer(val zone: Zone, val name: String)

    /** Ces mots ne se lisent que sur une fenêtre que personne n'a demandée : une publicité, une nouveauté, les cookies. */
    private val LATER = setOf(
        "plus tard", "peut etre plus tard", "me le rappeler plus tard", "rappeler plus tard", "me rappeler plus tard", "non merci", "pas maintenant", "pas cette fois", "ignorer", "passer",
        "continuer sans accepter", "utiliser sans compte", "continuer sans compte", "rester deconnecte", "tout refuser", "refuser tout", "refuser tous les cookies", "ne plus afficher", "passer l annonce", "ignorer l annonce", "fermer l annonce", "fermer la publicite",
        "not now", "no thanks", "no thank you", "later", "maybe later", "remind me later", "skip", "skip ad", "dismiss", "reject all", "reject all cookies", "decline all", "continue without accepting", "close ad", "use without an account", "continue without an account", "stay signed out"
    )
    /** « Utiliser Messages sans compte ». */
    private val WITHOUT = Regex("(?:utiliser|continuer|use|continue) (?:\\w+ ){0,3}(?:sans|without)(?: un| an)? (?:compte|account)")
    private val CROSS = Regex(
        "(?:(?:bouton|icone|image|btn|button|iv|ic|icon|img|action|dialog|popup|pop up|modal|banner|toolbar|view) )*(?:fermer|croix|close|cross|dismiss)" +
            "(?: (?:la fenetre|la page|la banniere|la boite de dialogue|le message|ce message|le panneau|window|page|banner|dialog|message|popup|btn|button|icon|iv|view|image))*"
    )

    /**
     * Le bouton qui ferme cette fenêtre, ou null si rien ne dit que c'en est une. [alone] : elle s'est ouverte sans que l'utilisateur la
     * demande. Sinon, une croix seule ne suffit pas : ce serait quitter la page où il travaille.
     */
    fun closer(s: GuideScreen, alone: Boolean): Closer? {
        if (s.shade) return null
        val touched = s.spots.filter { it.touch() && it.zone.area in 1 until s.width.toLong() * s.height / 4 }
        if (alone && s.spots.none { it.editable }) {
            // La croix d'une fenêtre est en haut ; plus bas, elle appartient à un bandeau ou à une ligne
            touched.filter { CROSS.matches(it.head) && it.zone.cy < s.height * 0.6 }.minByOrNull { it.zone.top }
                ?.let { return Closer(it.zone, if (round(it.zone, s)) "" else it.label.substringBefore(" – ").trim()) }
        }
        return touched.firstOrNull { it.head in LATER || WITHOUT.matches(it.head) }?.let { Closer(it.zone, it.label.substringBefore(" – ").trim()) }
    }

    /** Ce que l'appli exige avant de s'ouvrir, et le bouton qui y mène : une mise à jour, ou un compte. */
    class Gate(val zone: Zone?, val name: String, val update: Boolean)

    private val UPDATE = setOf("mettre a jour maintenant", "mettre a jour", "update now", "update")
    private val OUTDATED = Regex("\\b(?:cette version n est plus|n est plus disponible|n est plus prise en charge|version (?:obsolete|is no longer)|no longer (?:available|supported)|update required|mise a jour (?:requise|necessaire|obligatoire)|mettez a jour votre application|mettez votre application a jour|update your app)\\b")
    private val SIGN_IN = setOf("se connecter", "connexion", "sign in", "log in")
    private val ACCOUNT = Regex("\\b(?:connectez vous|connecte toi|sign in|log in)\\b|\\bsauvegardee?s\\b|\\bbacked up\\b")

    private val ASKS = Regex("^(?:connectez vous|connecte toi|sign in|log in) (?:a|avec|pour|to|with) .*")
    /** « D'accord », sur une petite fenêtre qui informe seulement. */
    private val FINE = setOf("ok", "j ai compris", "compris", "d accord", "got it")

    /** Une petite fenêtre couvre l'endroit à toucher : le doigt tomberait sur un de ses boutons. Ce qui la ferme, ou null. */
    fun over(z: Zone, s: GuideScreen): Closer? {
        if (s.shade) return null
        // Un bouton dans une ligne, ou la ligne autour : ce n'est pas une fenêtre par-dessus
        fun inside(a: Zone, b: Zone) = a.left >= b.left && a.top >= b.top && a.right <= b.right && a.bottom <= b.bottom
        if (s.spots.none { it.touch() && it.head.isNotEmpty() && it.zone.holds(z) && !inside(it.zone, z) && !inside(z, it.zone) }) return null
        return closer(s, alone = false)?.takeIf { it.zone != z } ?: s.spots.firstOrNull { it.touch() && it.head in FINE && it.zone != z }?.let { Closer(it.zone, it.label.substringBefore(" – ").trim()) }
    }

    /** Une page qui ne propose que cela, ou presque. Un simple bouton « Se connecter » dans une appli qui marche n'en est pas une. */
    fun gate(s: GuideScreen): Gate? {
        if (s.shade || s.spots.any { it.editable || it.web }) return null
        val touched = s.spots.filter { it.touch() && it.head.isNotEmpty() }
        if (touched.size > 3) return null
        fun says(r: Regex) = s.spots.any { r.containsMatchIn(words(it.label)) && it.head !in SIGN_IN }
        // Le bouton peut être dans une autre langue que la phrase : seul sur la page, c'est lui
        (touched.firstOrNull { it.head in UPDATE } ?: touched.singleOrNull())?.takeIf { says(OUTDATED) }?.let { return Gate(it.zone, it.label.substringBefore(" – ").trim(), true) }
        touched.firstOrNull { it.head in SIGN_IN }?.takeIf { says(ACCOUNT) }?.let { return Gate(it.zone, it.label.substringBefore(" – ").trim(), false) }
        // Le Play Store le demande parfois sans montrer de bouton
        return if (touched.size <= 2 && says(ASKS)) Gate(null, "", false) else null
    }

    /** Petit et à peu près carré : une icône, pas un mot. */
    private fun round(z: Zone, s: GuideScreen) = z.width <= s.width * 0.18 && z.height <= z.width * 1.7 && z.width <= z.height * 1.7

    // ------------------------------------------------------------------ des profils, des comptes

    /** La page demande qui est là. [zone] : tous les profils ensemble, null s'ils ne se distinguent pas. [account] : ce sont des comptes. */
    class Who(val zone: Zone?, val names: List<String>, val account: Boolean)

    private val WHO = Regex(
        "(?:^|.* )(?:qui est ce|c est qui|qui regarde|qui va regarder|qui es tu|qui etes vous|who s watching|who is watching|who are you)(?: .*)?|" +
            "(?:choisi(?:r|s|ssez)|selectionne[rz]?|changer de|changez de|quel|avec quel|avec quel autre) (?:un |une |le |ton |votre |d )?(?:profil|compte|utilisateur)(?: .*)?|" +
            "(?:choose|select|pick|switch|which)(?: an?| your| the)? (?:profile|account|user)s?(?: .*)?"
    )
    private val OTHER = Regex("(?:ajouter|ajoute|creer|nouveau|modifier|gerer|supprimer|utiliser un autre|autre|add|create|new|edit|manage|remove|use another|another|kids|en savoir|learn).*")

    /** Plusieurs profils ou plusieurs comptes sont proposés : c'est à l'utilisateur de dire lequel est le sien. */
    fun who(s: GuideScreen): Who? {
        if (s.shade) return null
        val title = s.spots.firstOrNull { !it.touch() && !it.editable && it.label.length <= 70 && it.zone.cy < s.height * 0.6 && WHO.matches(words(it.label)) } ?: return null
        val all = s.spots.filter { it.touch() && it.head.isNotEmpty() && !OTHER.matches(it.head) && it.zone.top >= title.zone.top && it.zone.area < s.width.toLong() * s.height / 4 }
        // Les profils se ressemblent : la même largeur, à peu de chose près
        val group = all.groupBy { it.zone.width / (s.width / 12).coerceAtLeast(1) }.values.maxByOrNull { it.size }.orEmpty().takeIf { it.size >= 2 }.orEmpty()
        val zone = if (group.isEmpty()) null else Zone(group.minOf { it.zone.left }, group.minOf { it.zone.top }, group.maxOf { it.zone.right }, group.maxOf { it.zone.bottom })
        return Who(zone, (group.ifEmpty { all }).map { it.head }, Regex("compte|account").containsMatchIn(words(title.label)))
    }

    // ------------------------------------------------------------------ le téléphone vérifie qui est là

    /** Ce qui demande l'empreinte, le code ou le schéma : Android lui-même, jamais une autre appli. */
    private val KEEPERS = setOf("com.android.systemui", "com.android.settings", "com.google.android.gms", "com.miui.securitycenter", "com.samsung.android.biometrics.app.setting", "com.android.credentialmanager")
    private const val SECRET = "identite|empreinte|schema|code|mot de passe|visage|verrouillage|identity|fingerprint|pattern|pin|passcode|password|face|screen lock"
    private val CHECKS = Regex(
        "\\b(?:confirme[rz]?|verifie[rz]?|verification|confirm|verify|verifying) .{0,40}\\b(?:$SECRET|c est (?:bien )?(?:vous|toi)|it s (?:really )?you|you re you)\\b|" +
            "\\b(?:saisi[rs]|saisissez|entre[rz]?|dessine[rz]?|tracez|trace|utilise[rz]?|enter|draw|use) (?:(?:le|la|l|votre|ton|your|the|device|un|a) )*(?:$SECRET)\\b"
    )
    private val SENSOR = Regex("\\b(?:capteur|empreinte|lecteur d empreintes?|fingerprint|sensor|face unlock|reconnaissance faciale)\\b")

    /**
     * Android demande l'empreinte ou le code avant d'aller plus loin : ajouter un compte, voir un mot de passe. Une page de réglages en parle
     * aussi, mais elle propose bien plus de choses à toucher.
     */
    fun lock(s: GuideScreen): Boolean {
        if (s.pkg !in KEEPERS || s.spots.count { it.touch() && it.head.length > 2 } > 6) return false
        return s.spots.any { b -> words(b.label).let { CHECKS.containsMatchIn(it) || s.shade && SENSOR.containsMatchIn(it) } }
    }

    // ------------------------------------------------------------------ ce qui se lit

    /** Ce qu'il y a à regarder ([Act.LOOK]) : le plus récent de ceux qui portent ce nom, donc le plus bas ; sans nom, le haut de la discussion. */
    fun look(step: GuideStep, s: GuideScreen): Zone? {
        if (step.on.isEmpty()) {
            val bar = s.spots.filter { !it.editable && it.zone.bottom < s.height * if (s.width > s.height) 0.3 else 0.16 }
            val title = bar.filter { it.label.isNotBlank() && it.zone.width > s.width / 4 }.maxByOrNull { it.zone.width } ?: return null
            return title.zone.copy(left = bar.filter { it.zone.cy in title.zone.top..title.zone.bottom }.minOf { it.zone.left })
        }
        val names = step.on.map { words(it) }
        return s.spots.filter { b -> b.label.split(" – ").any { words(it) in names } }.maxByOrNull { it.zone.bottom }?.zone
    }

    // ------------------------------------------------------------------ un album de photos

    private val PICTURE = Regex("(?:^| )(?:photos?|images?|videos?|pictures?|gif|selfies?|captures?|screenshots?)(?: |$)")

    /** Des photos sont déjà à l'écran, en colonnes : inutile d'aller chercher la galerie, il reste à en choisir une. */
    fun album(s: GuideScreen): Boolean {
        val small = s.spots.filter { (it.touch() || it.long) && it.zone.width in s.width / 8..s.width / 2 && it.zone.height > it.zone.width / 2 && (it.label.isBlank() || PICTURE.containsMatchIn(words(it.label))) }
        val same = small.groupBy { it.zone.width / (s.width / 24).coerceAtLeast(1) }.values.maxByOrNull { it.size } ?: return false
        return same.size >= 6 && same.map { it.zone.left / (s.width / 24).coerceAtLeast(1) }.distinct().size >= 2
    }

    // ------------------------------------------------------------------ chercher

    private val SEARCH = Regex("(?:^| )(?:recherch\\w*|cherch\\w*|search\\w*|find|loupe|url|omnibox|adresse web|web address|poser une question|posez une question|ask google|ask anything|ou allez vous|ou va t on|where to)(?: |$)")

    /** Ce champ, ou ce geste, sert à chercher quelque chose : il faut encore lancer la recherche. */
    fun searches(said: String): Boolean = SEARCH.containsMatchIn(words(said))

    /** Ce geste écrit ce que l'on cherche. */
    fun searches(step: GuideStep): Boolean = step.act == Act.TYPE && (searches(step.say) || step.on.any { searches(it) } || step.spot?.let { searches(it.label) } == true)

    private val EXAMPLE = Regex("^(?:essayez|essaie|essaye|try) .*")

    /** La longue barre de recherche, en haut, qui n'est pas encore un champ. Dans Maps, elle montre des exemples qui changent : « Essayez "station-service" ». */
    fun searchBar(s: GuideScreen): Spot? = s.spots.filter { b ->
        b.touch() && !b.web && b.zone.width > s.width * 0.4 && b.zone.height < s.height / 8 && b.zone.cy < s.height * 0.3 && words(b.label).let { EXAMPLE.matches(it) || SEARCH.containsMatchIn(it) }
    }.maxByOrNull { it.zone.width }

    /** Ce que l'appli propose pendant que l'on écrit : les lignes qui reprennent ce qui est déjà tapé. */
    fun proposals(s: GuideScreen, typed: String): List<Spot> {
        val w = words(typed.substringAfterLast(','))
        if (w.length < 2) return emptyList()
        val bottom = if (s.keyboardTop > 0) s.keyboardTop else s.height
        return s.spots.filter { it.touch() && it.zone.width > s.width / 2 && it.zone.cy < bottom && " $w" in " ${words(it.label)}" }
    }

    // ------------------------------------------------------------------ la touche du clavier qui valide

    /** Ce que dessine cette touche, et ce qu'elle fait. */
    enum class Key { SEARCH, GO, SEND, NEXT, DONE, LINE }

    private val KEYS = listOf(
        Key.SEARCH to Regex("(?:^| )(?:rechercher|recherche|chercher|search|loupe)(?: |$)"),
        Key.SEND to Regex("(?:^| )(?:envoyer|envoi|send)(?: |$)"),
        Key.NEXT to Regex("(?:^| )(?:suivant|next)(?: |$)"),
        Key.DONE to Regex("(?:^| )(?:termine|terminer|ok|done|valider|fini)(?: |$)"),
        Key.GO to Regex("(?:^| )(?:aller|go|acceder|ouvrir)(?: |$)"),
        Key.LINE to Regex("(?:^| )(?:entree|enter|retour|return|nouvelle ligne|new line|a la ligne)(?: |$)")
    )

    /** La touche que le clavier appelle [name] (« Rechercher », « Touche Entrée »), ou null si ce n'est pas celle qui valide. */
    fun key(name: String): Key? = words(name).let { w -> if (w.length > 40) null else KEYS.firstOrNull { it.second.containsMatchIn(w) }?.first }

    /**
     * Où elle est, quand le clavier ne le dit pas : tout en bas à droite, sur chaque clavier courant. [keyboard] : sa place à l'écran, sans
     * la barre d'Android. Il a cinq rangées, avec celle des mots proposés.
     */
    fun keyPlace(keyboard: Zone): Zone {
        val row = keyboard.height / 5
        val right = keyboard.right - keyboard.width / 90
        val bottom = keyboard.bottom - row / 5
        return Zone(right - keyboard.width * 14 / 100, bottom - row * 4 / 5, right, bottom)
    }
}
