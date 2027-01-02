package com.pasapasdev.guidage

/**
 * « Montre-moi comment » : les trajets que Guidâge connaît d'avance, pour les demandes les plus courantes. Le premier geste s'affiche
 * aussitôt, sans IA ni internet. Une demande n'est reconnue que si chacun de ses mots est compris : « envoyer un message vocal
 * programmé » part à l'IA, comme toutes les autres. Si un bouton n'existe pas sur ce téléphone, l'IA prend le relais depuis l'écran
 * affiché ([GuideRunner]).
 *
 * Les noms des boutons viennent des aides officielles de Google et de WhatsApp (docs/DEVELOPPEMENT.md). Logique pure, sans Android ni
 * réseau (GuideLibraryTest).
 */
object GuideLibrary {

    /** Les applis dont les boutons sont connus. Une autre appli du même genre en a d'autres : son trajet vient de l'IA. [rivals] : leur famille ([AppFamily]). */
    internal enum class Place(val rivals: String, vararg val pkgs: String) {
        WHATSAPP("messages", "com.whatsapp", "com.whatsapp.w4b"),
        MESSAGES("", "com.google.android.apps.messaging"),
        CONTACTS("", "com.google.android.contacts"),
        PHONE("", "com.google.android.dialer"),
        PHOTOS("photos", "com.google.android.apps.photos"),
        GMAIL("mails", "com.google.android.gm"),
        PLAY("", "com.android.vending"),
        MAPS("cartes", "com.google.android.apps.maps"),
        YOUTUBE("", "com.google.android.youtube"),
        CHROME("navigateur", "com.android.chrome"),
        CLOCK("", "com.google.android.deskclock"),
        /** La galerie de Xiaomi et celle de Samsung. */
        GALLERY("photos", "com.miui.gallery", "com.sec.android.gallery3d"),
        INSTAGRAM("", "com.instagram.android"),
        FACEBOOK("", "com.facebook.katana")
    }

    /** Un trajet prêt à montrer. [app] : l'appli où il se fait, null s'il n'en demande aucune. */
    class Found(val app: InstalledApp?, val steps: List<GuideStep>)

    /**
     * [asks] : la demande, sans l'appli ni les petits mots. « @ » : « à Marie », facultatif. « & » : « Marie », facultatif.
     * [alone] : la demande suffit, même sans nommer l'appli.
     */
    internal class Way(val place: Place?, val asks: String, val alone: Boolean, val steps: List<GuideStep>) {
        /** Écrits comme dans une phrase, ces mots sont réduits de la même façon que ceux de la demande. */
        private val pattern = Regex(
            asks.replace(Regex("[a-z0-9]+")) { short(it.value) }.replace("(", "(?:").replace("@", "(?: (?:a|avec|pour|vers) (.+))?").replace("&", "(?: (.+))?")
        )

        /** Null : ce n'est pas cette demande. Sinon la personne nommée, ou "". */
        fun match(text: String): String? = pattern.matchEntire(text)?.let { m -> m.groupValues.drop(1).lastOrNull { it.isNotEmpty() }.orEmpty() }

        /** Chaque façon de le demander, sans l'ordre des mots, et si elle peut nommer quelqu'un : pour les langues où cet ordre change ([Gloss]). */
        private val bags: List<Pair<Set<String>, Boolean>> by lazy { expand(asks).map { s -> bag(s.split(' ').map { it.trimEnd('@', '&') }) to s.any { it in "@&" } }.distinct() }

        /** [words] : les mots français de la demande. [someone] : elle nomme une personne. */
        fun asked(words: Set<String>, someone: Boolean): Boolean {
            val said = bag(words)
            return bags.any { (bag, who) -> said.containsAll(bag) && (said - bag).let { it.isEmpty() || who && it.all { w -> SOMEONE.matches(w) } } && (who || !someone) }
        }
    }

    /** Toutes les phrases que décrit une demande : « (a|b) c( d)? » donne « a c », « a c d », « b c » et « b c d ». */
    internal fun expand(asks: String): List<String> {
        fun closing(from: Int): Int { var open = 0; for (i in from until asks.length) { if (asks[i] == '(') open++; if (asks[i] == ')' && --open == 0) return i }; return asks.length }
        var out = listOf("")
        var i = 0
        while (i < asks.length) when (asks[i]) {
            '|' -> return out + expand(asks.substring(i + 1))
            '(' -> {
                val end = closing(i)
                val optional = asks.getOrNull(end + 1) == '?'
                val inner = expand(asks.substring(i + 1, end)).let { if (optional) it + "" else it }
                out = out.flatMap { o -> inner.map { o + it } }
                i = end + if (optional) 2 else 1
            }
            else -> { out = out.map { it + asks[i] }; i++ }
        }
        return out
    }

    /** Les mots qui comptent, réduits de la même façon des deux côtés. */
    private fun bag(words: Collection<String>): Set<String> = words.map { short(it) }.filterTo(LinkedHashSet()) { it.isNotEmpty() && it !in LINKS }
    private val LINKS = setOf("a", "de", "dan", "sur", "par", "en", "pour", "depui", "partir", "et", "qui", "s", "il", "whatsapp", "google", "play", "store", "youtube", "chaine")

    /** Ce que donne une demande reconnue : un trajet, ou les applis entre lesquelles il faut choisir. */
    private class Hit(val found: Found? = null, val which: List<InstalledApp> = emptyList())

    /** Le trajet de cette demande, ou null si elle n'est pas connue mot pour mot. [here] : l'appli que l'utilisateur a sous les yeux. */
    fun find(goal: String, apps: List<InstalledApp>, here: String = ""): Found? {
        install(goal, apps)?.let { return it }
        hit(goal, apps, here)?.let { return it.found }
        return ReadyAnswers.key(goal)?.takeIf { it in AT_ONCE }?.let { answer(it, apps) }
    }

    /** La demande est claire, mais deux applis ou plus la font : « envoyer un mail » avec Gmail et Outlook. Vide s'il n'y a rien à demander. */
    fun which(goal: String, apps: List<InstalledApp>, here: String = ""): List<InstalledApp> = hit(goal, apps, here)?.which.orEmpty()

    /** « Télécharger Doctolib », même « sur internet » : depuis le Play Store. Null si la demande est autre, ou si ce téléphone n'a pas ce magasin. */
    fun install(goal: String, apps: List<InstalledApp>): Found? {
        val name = WebSearch.install(goal) ?: return null
        Helper.takesOver(name)?.let { return Found(null, listOf(end(it))) }
        if (name.isNotEmpty()) AppNames.exact(name, apps)?.let { return Found(it, listOf(GuideStep(Act.OPEN, app = it.label), end(tr("« {0} » est déjà sur ton téléphone.", it.label)))) }
        val store = apps.firstOrNull { it.pkg in Place.PLAY.pkgs } ?: return null
        return found(store, ways.first { w -> w.place == Place.PLAY && w.steps.any { it.say == APP_NAME } }.steps, name)
    }

    private fun hit(goal: String, apps: List<InstalledApp>, here: String): Hit? {
        if (!Lang.french) return elsewhere(goal, apps, here)
        val said = said(goal, apps)
        for (way in ways) {
            val who = person(way.match(said.text) ?: continue, said) ?: continue
            if (way.place == null) return Hit(found(null, way.steps, who)).takeIf { said.app == null }
            return hit(way, who, said.app, apps, here) ?: continue
        }
        return null
    }

    /** La même chose, dans une autre langue : la demande se compare sans l'ordre de ses mots. */
    private fun elsewhere(goal: String, apps: List<InstalledApp>, here: String): Hit? {
        val gloss = Lang.now.book.gloss
        val said = gloss.said(goal, apps)
        val who = if (said.refused) null else gloss.who(said)
        if (who == null) return null
        for (way in ways) {
            if (!way.asked(said.words, who.isNotEmpty())) continue
            if (way.place == null) return Hit(found(null, way.steps, who)).takeIf { said.app == null }
            return hit(way, who, said.app, apps, here) ?: continue
        }
        return null
    }

    private fun hit(way: Way, who: String, named: InstalledApp?, apps: List<InstalledApp>, here: String): Hit? {
        val place = way.place ?: return null
        where(place, way.alone, named, apps, here)?.let { return Hit(found(it, way.steps, who)) }
        val rivals = if (way.alone && named == null && place != Place.WHATSAPP) AppFamily.byKey(place.rivals)?.toOpen(apps).orEmpty() else emptyList()
        return if (rivals.size > 1) Hit(which = rivals) else null
    }

    private fun found(app: InstalledApp?, steps: List<GuideStep>, who: String = "") = Found(app, (if (app == null) emptyList() else listOf(GuideStep(Act.OPEN, app = app.label))) + steps.map { it.told(who) })

    /** L'appli nommée, celle que l'utilisateur regarde, ou la seule où cela se fait. */
    private fun where(place: Place, alone: Boolean, named: InstalledApp?, apps: List<InstalledApp>, here: String): InstalledApp? {
        if (named != null) return named.takeIf { it.pkg in place.pkgs }
        val front = apps.firstOrNull { it.pkg == here }
        if (front != null && front.pkg in place.pkgs) return front
        if (!alone) return null
        val family = AppFamily.byKey(place.rivals)
        // Dit devant Messenger ou Instagram, « envoyer un message vocal » parle de cette appli
        if (family != null && front != null && (family.has(front) || AppCatalog.byPackage(here)?.kind == AppCatalog.Kind.SOCIAL)) return null
        // Deux applis de mail : Guidâge ne devine pas laquelle. Pour les messages vocaux, c'est WhatsApp.
        if (family != null && place != Place.WHATSAPP && family.toOpen(apps).size > 1) return null
        return place.pkgs.firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p } }
    }

    // ------------------------------------------------------------------ comprendre la demande

    /** [text] : la demande réduite à ses mots utiles. [words] et [raw] : tous ses mots, simplifiés et tels qu'ils ont été dits. */
    private class Said(val text: String, val app: InstalledApp?, val words: List<String>, val raw: List<String>)

    private val WORD = Regex("[\\p{L}\\p{N}]+")
    private val SMALL = setOf("un", "une", "des", "du", "de", "d", "la", "le", "les", "l", "mon", "ma", "mes", "ton", "ta", "tes", "ce", "cet", "cette", "ces")
    /** « Comment je peux », « comment s'y prendre pour » : ce qui vient avant l'action. */
    private val LEAD = setOf(
        "on", "je", "j", "tu", "il", "faut", "peut", "peux", "pourrait", "pourrais", "pour", "s", "m", "se", "me", "y", "bien", "veux", "veut", "voudrais", "voudrait", "voulais", "aimerais", "aimerait",
        "dois", "doit", "devrais", "souhaite", "souhaiterais", "ai", "besoin", "envie", "vais", "essaie", "essaye", "aide", "aider", "moi", "est", "ce", "que", "qu", "comment", "savoir", "a", "d", "de"
    )
    private val MANNER = setOf("faire", "fait", "fais", "prendre", "prend", "prends")
    private val POLITE = setOf("merci", "stp", "svp", "maintenant", "facilement", "rapidement", "vite")
    private val PLEASE = listOf(listOf("s", "il", "te", "plait"), listOf("s", "il", "vous", "plait"))
    private val PLACES = setOf("sur", "dans", "avec", "via", "depuis", "par")
    private val APP_WORDS = setOf("appli", "application", "app")
    private val SAME = mapOf("au" to "a", "aux" to "a")
    private val VERBS = mapOf(
        "envoie" to "envoyer", "envoies" to "envoyer", "fait" to "faire", "fais" to "faire", "met" to "mettre", "mets" to "mettre", "prend" to "prendre", "prends" to "prendre",
        "ecrit" to "ecrire", "ecris" to "ecrire", "appelle" to "appeler", "enregistre" to "enregistrer", "retire" to "retirer", "ouvre" to "ouvrir", "agrandis" to "agrandir", "agrandit" to "agrandir"
    )

    /** Sans pluriel : « photos » et « photo » se valent. */
    private fun short(w: String) = if (w.length > 3) w.trimEnd('s', 'x') else w

    private fun said(goal: String, apps: List<InstalledApp>): Said {
        val raw = WORD.findAll(goal).map { it.value }.toMutableList()
        val words = raw.map { w -> TextUtil.norm(w).replace(" ", "").let { SAME[it] ?: it } }.toMutableList()
        fun cut(from: Int, count: Int) = repeat(count) { words.removeAt(from); raw.removeAt(from) }
        for (i in words.indices.reversed()) if (i + 4 <= words.size && words.subList(i, i + 4) in PLEASE) cut(i, 4)
        for (i in words.indices.reversed()) if (words[i] in POLITE) cut(i, 1)
        var app = AppNames.place(goal, apps)
        if (app != null) named(app, words)?.let { cut(it.first, it.count()) }
        // « un WhatsApp » est un message
        else words.indexOf("whatsapp").takeIf { it > 0 && words[it - 1] in SMALL }?.let { i -> app = apps.firstOrNull { it.pkg in Place.WHATSAPP.pkgs }; if (app != null) words[i] = "message" }
        // « Sauvegarder WhatsApp » : l'appli est ce que l'on sauvegarde, et l'endroit où cela se fait
        if (app == null && words.size >= 2 && words.last() == "whatsapp" && words[words.size - 2] in setOf("sauvegarder", "sauvegarde")) { app = apps.firstOrNull { it.pkg in Place.WHATSAPP.pkgs }; if (app != null) cut(words.lastIndex, 1) }
        while (words.isNotEmpty() && (words[0] in LEAD || words[0] in MANNER && words.getOrNull(1) in setOf("pour", "prendre"))) cut(0, 1)
        if (words.isNotEmpty()) words[0] = words[0].let { v -> VERBS[v] ?: if (v.length > 3 && v.endsWith("e") && !v.endsWith("re")) v + "r" else v }
        return Said(words.filter { it !in SMALL }.joinToString(" ") { short(it) }, app, words, raw)
    }

    /** Où l'appli est nommée, avec ce qui l'amène : « sur WhatsApp », « dans l'appli Photos », le dernier mot de « un message WhatsApp ». */
    private fun named(app: InstalledApp, words: List<String>): IntRange? {
        val names = AppNames.names(app)
        val at = words.indices.mapNotNull { i -> (minOf(4, words.size - i) downTo 1).firstOrNull { n -> words.subList(i, i + n).joinToString("") in names }?.let { i until i + it } }
        fun lead(r: IntRange): Int { var k = r.first; while (k > 0 && (words[k - 1] in SMALL || words[k - 1] in APP_WORDS)) k--; return k }
        return at.firstOrNull { r -> words.getOrNull(lead(r) - 1) in PLACES }?.let { lead(it) - 1..it.last } ?: at.lastOrNull()
    }

    // ------------------------------------------------------------------ à qui

    private val SOMEONE = Regex("(?:quelqu|personne|autre personne|ami|amie|contact|autre contact|proche|gen|groupe|groupe discussion|discussion|conversation|destinataire)")
    /** « à Marie demain », « à tous mes contacts » : la demande dit plus que ce que ce trajet sait faire. */
    private val NOT_A_NAME = setOf(
        "que", "qui", "quand", "san", "et", "ou", "depui", "en", "sur", "dan", "avec", "par", "pour", "a", "disant", "demain", "soir", "matin", "tou", "toute", "tout", "plusieur",
        "automatiquement", "tard", "heure", "foi", "meme", "autre", "comme", "programme", "programmer", "direct", "si", "ne", "pas", "deux", "troi"
    )

    /** Le nom donné, tel que l'utilisateur l'a dit ; "" s'il n'a nommé personne ; null si la fin de la phrase demande autre chose. */
    private fun person(short: String, said: Said): String? {
        if (short.isEmpty() || SOMEONE.matches(short)) return ""
        val n = short.split(' ')
        if (n.size > 3 || n.any { it in NOT_A_NAME }) return null
        // Ses mots d'origine : « ma » dans « ma fille », les majuscules et les accents
        val from = said.words.indices.firstOrNull { i -> said.words.drop(i).filter { it !in SMALL }.take(n.size).map { short(it) } == n } ?: return null
        var left = n.size
        // « Appeler Marie en vidéo » : le nom n'est pas toujours à la fin
        return said.raw.subList(from, said.words.size).zip(said.words.drop(from)).takeWhile { (_, w) -> (left > 0).also { if (w !in SMALL) left-- } }.joinToString(" ") { it.first }
    }

    /** La phrase où se dit la personne. */
    private const val WHO = "Touche la discussion de ton choix."
    private val YOURS = mapOf("mon" to "ton", "ma" to "ta", "mes" to "tes")
    /** À qui écrire : si la demande nomme quelqu'un, c'est ce nom qu'il faut écrire. */
    private const val TO_MAIL = "Écris sur la ligne « À » le nom ou l'adresse e-mail de la personne."
    private const val TO_SMS = "Écris le nom ou le numéro de la personne."
    private const val CHOSEN = "Touche la bonne personne dans la liste."
    /** L'appli à installer : si la demande la nomme, c'est ce nom qu'il faut écrire, puis toucher. */
    private const val APP_NAME = "Écris le nom de l'application."
    private const val APP_LINE = "Touche la bonne application. Passe les lignes « Sponsorisé » : ce sont des publicités."

    /** Ce geste, dit à cette personne : « Touche la discussion avec Marie. », dans sa langue, avec les noms que les boutons portent dans celle du téléphone. */
    private fun GuideStep.told(who: String): GuideStep {
        if (say == WHO && who.isNotEmpty()) {
            val first = who.substringBefore(' ')
            return copy(on = listOf(who), say = tr("Touche la discussion avec {0}.", if (Lang.french) YOURS[first.lowercase()]?.let { it + who.drop(first.length) } ?: who else who))
        }
        if ((say == TO_MAIL || say == TO_SMS) && who.isNotEmpty() && !(Lang.french && who.substringBefore(' ').lowercase() in YOURS)) return copy(say = tr("Écris « {0} ».", who))
        if (say == APP_NAME && who.isNotEmpty()) return copy(text = who, say = "")
        if (say == APP_LINE && who.isNotEmpty()) return copy(say = tr("Touche « {0} » dans la liste. Passe les lignes « Sponsorisé » : ce sont des publicités.", who))
        val names = Lang.phone?.book?.let { b -> on.flatMap { b.button(it) } }.orEmpty()
        val name = names.firstOrNull() ?: on.firstOrNull().orEmpty()
        val text = when {
            act == Act.SCROLL -> tr("Fais défiler jusqu'à « {0} ».", name)
            // « Touche Galerie. Sur ton téléphone : « Gallery ». » : Guidâge parle une langue, les applis une autre
            Lang.apart && names.isNotEmpty() && on.any { it in say } -> tr("{0} Sur ton téléphone : « {1} ».", tr(say), name)
            else -> tr(say)
        }
        return copy(on = (names + on).distinct(), say = text)
    }

    // ------------------------------------------------------------------ les gestes, écrits en français : [told] les dit dans la langue choisie

    private fun tap(say: String, vararg on: String, at: String = "") = GuideStep(Act.TAP, on.toList(), at, say = say)
    private fun type(say: String, vararg on: String) = GuideStep(Act.TYPE, on.toList(), say = say)
    /** L'utilisateur choisit lui-même où toucher. */
    private fun pick(say: String) = GuideStep(Act.PICK, say = say)
    private fun hold(say: String) = GuideStep(Act.LONG, say = say)
    /** Rien à faire si c'est déjà visible. */
    private fun scroll(vararg on: String) = GuideStep(Act.SCROLL, on.toList(), say = "Fais défiler.")
    /** Rien à toucher. */
    private fun look(say: String, vararg on: String, at: String = "") = GuideStep(Act.LOOK, on.toList(), at, say = say)
    private fun end(say: String) = GuideStep(Act.END, say = say)
    /** Un menu ou une confirmation que tous les téléphones n'affichent pas. */
    private fun maybe(s: GuideStep) = s.copy(skip = Skip.ABSENT)
    /** Inutile si l'utilisateur en est déjà là. */
    private fun unlessDone(s: GuideStep) = s.copy(skip = Skip.NEXT_HERE)

    /** Sans cette touche, rien ne se cherche. */
    private const val LOOK = "Touche la loupe du clavier."
    private val CHAT = GuideStep(Act.PICK, say = WHO, skip = Skip.IN_CHAT)
    private val LIST = GuideStep(Act.BACK, say = "Reviens en arrière jusqu'à la liste des discussions.", skip = Skip.NO_CHAT)

    // ------------------------------------------------------------------ les trajets

    internal val ways: List<Way> by lazy { ArrayList<Way>().apply { whatsApp(); sms(); people(); photos(); mail(); store(); others() } }

    private fun MutableList<Way>.way(place: Place, asks: String, vararg steps: GuideStep) { add(Way(place, asks, alone = false, steps.toList())) }
    /** Une demande qui ne se fait que là : l'appli n'a pas besoin d'être nommée. */
    private fun MutableList<Way>.only(place: Place, asks: String, vararg steps: GuideStep) { add(Way(place, asks, alone = true, steps.toList())) }

    private const val SEND = "(envoyer|partager|joindre|mettre|transmettre)"
    private const val TALK = "(discussion|conversation|chat)"
    private const val VOICE = "(message vocal|message vocaux|vocal|vocaux|note vocale|message audio|audio|memo vocal)"
    private const val PHOTO = "(photo|image)"

    private fun MutableList<Way>.whatsApp() {
        val app = Place.WHATSAPP
        val clip = tap("Touche le trombone.", "Joindre", "Attach", at = "bas droite")
        val more = tap("Touche les trois points.", "Plus d'options", "More options", at = "haut droite")
        val settings = tap("Touche Paramètres.", "Paramètres", "Settings")
        val chats = tap("Touche Discussions.", "Discussions", "Chats")
        val plus = tap("Touche le bouton des nouvelles discussions.", "Nouvelle discussion", "New chat", at = "bas droite")
        val title = pick("Touche le nom, tout en haut.")
        fun send(what: String) = tap("Touche Envoyer, $what part.", "Envoyer", "Send", at = "bas droite")

        only(app, "(envoyer|faire|enregistrer|laisser|mettre|dicter|ecrire) $VOICE@",
            CHAT, GuideStep(Act.LONG, listOf("Message vocal", "Micro", "Voice message"), "bas droite", say = "Garde le doigt appuyé sur le micro et parle."), end("Ton message vocal est parti."))
        way(app, "$SEND $PHOTO( (depuis |a partir )?(galerie|album|telephone))?@",
            CHAT, clip, tap("Touche Galerie.", "Galerie", "Gallery"), pick("Choisis ta photo."), send("la photo"), end("Ta photo est partie."))
        way(app, "$SEND video( (depuis |a partir )?(galerie|album|telephone))?@",
            CHAT, clip, tap("Touche Galerie.", "Galerie", "Gallery"), pick("Choisis ta vidéo."), send("la vidéo"), end("Ta vidéo est partie."))
        way(app, "prendre( et envoyer)? (photo|selfie)@|prendre photo et envoyer@",
            CHAT, tap("Touche l'appareil photo.", "Appareil photo", "Camera", at = "bas droite"), pick("Prends ta photo avec le bouton rond."), send("la photo"), end("Ta photo est partie."))
        way(app, "$SEND (document|fichier|pdf|document pdf|fichier pdf|piece jointe)@",
            CHAT, clip, tap("Touche Document.", "Document"), pick("Choisis ton document."), send("le document"), end("Ton document est parti."))
        way(app, "(envoyer|partager|donner) (position|localisation|position actuelle|localisation actuelle)@",
            CHAT, clip, tap("Touche Localisation.", "Localisation", "Location"),
            tap("Touche cette ligne pour envoyer ta position.", "Envoyer votre localisation actuelle", "Envoyer votre position actuelle", "Send your current location"), end("Ta position est partie."))
        way(app, "$SEND (contact|numero|fiche contact)@",
            CHAT, clip, tap("Touche Contact.", "Contact"), pick("Choisis le contact, puis touche la flèche."), send("le contact"), end("Le contact est parti."))
        // Et « envoyer un WhatsApp à Marie »
        way(app, "(envoyer|ecrire|faire) message( ecrit| texte)?@|(envoyer|ecrire)@",
            CHAT, type("Touche ici, puis écris ton message.", "Message"), send("ton message"), end("Ton message est parti."))

        val confirm = maybe(tap("Confirme, l'appel part.", "Appeler", "Call"))
        way(app, "(faire|passer|lancer|demarrer) (appel video|appel en video|video|visio|appel visio)@|appeler& en (video|visio)",
            CHAT, tap("Touche la caméra, l'appel part.", "Appel vidéo", "Video call", at = "haut droite"), confirm, end("Ça sonne."))
        way(app, "(faire|passer|lancer|demarrer) (appel|appel vocal|appel audio)@|(appeler|telephoner a)&",
            CHAT, tap("Touche le téléphone, l'appel part.", "Appel vocal", "Voice call", at = "haut droite"), confirm, end("Ça sonne."))

        way(app, "(supprimer|effacer|enlever|retirer|annuler) message( envoye)?( pour tout monde)?",
            CHAT, hold("Garde le doigt appuyé sur le message."), tap("Touche la corbeille pour supprimer.", "Supprimer", "Delete", at = "haut"),
            pick("Choisis de le supprimer pour tout le monde, ou pour toi."), end("Le message est supprimé."))
        way(app, "(transferer|faire suivre) (message|$PHOTO|video|vocal|message vocal)",
            CHAT, hold("Garde le doigt appuyé sur le message."), tap("Touche la flèche Transférer.", "Transférer", "Forward", at = "haut"), pick("Choisis à qui l'envoyer."), send("le message"), end("Le message est transféré."))
        way(app, "(supprimer|effacer) $TALK",
            LIST, hold("Garde le doigt appuyé sur la discussion."), tap("Touche la corbeille pour supprimer.", "Supprimer la discussion", "Supprimer", "Delete chat", at = "haut"),
            maybe(tap("Confirme pour supprimer.", "Supprimer la discussion", "Supprimer", "Delete chat")), end("La discussion est supprimée."))
        way(app, "archiver $TALK",
            LIST, hold("Garde le doigt appuyé sur la discussion."), tap("Touche la boîte avec une flèche.", "Archiver la discussion", "Archiver", "Archive chat", at = "haut"), end("La discussion est archivée."))
        way(app, "epingler $TALK|mettre $TALK en haut",
            LIST, hold("Garde le doigt appuyé sur la discussion."), tap("Touche la punaise.", "Épingler la discussion", "Épingler", "Pin chat", at = "haut"), end("La discussion reste en haut de la liste."))
        way(app, "(enregistrer|telecharger|sauvegarder|garder) ($PHOTO|video)( recue)?( (dans|sur) (galerie|telephone))?",
            CHAT, pick("Ouvre la photo ou la vidéo."), more, tap("Touche Enregistrer.", "Enregistrer", "Save"), end("Elle est dans ta galerie."))
        way(app, "(activer|mettre|envoyer) message (ephemere|qui s efface|qui disparaissent)",
            CHAT, title, scroll("Messages éphémères", "Disappearing messages"), tap("Touche Messages éphémères.", "Messages éphémères", "Disappearing messages"),
            end("Choisis au bout de combien de temps ils s'effacent."))

        way(app, "(creer|faire|ouvrir) (groupe|nouveau groupe|groupe discussion)",
            LIST, plus, tap("Touche Nouveau groupe.", "Nouveau groupe", "New group"), pick("Choisis une première personne."),
            tap("Choisis les autres, puis touche la flèche.", "Suivant", "Next", at = "bas droite"), type("Touche cette ligne, puis écris le nom du groupe, par exemple Famille.", "Nom du groupe", "Group name"),
            tap("Touche la coche, le groupe est créé.", "Créer", "Create", "Terminé", at = "bas droite"), end("Ton groupe est créé."))
        way(app, "(ajouter|inviter|mettre) (quelqu|personne|membre|contact) (a|dans) groupe",
            CHAT, title, scroll("Ajouter des membres", "Add members"), tap("Touche Ajouter des membres.", "Ajouter des membres", "Add members"), pick("Choisis une première personne."),
            tap("Choisis les autres, puis touche la coche.", "OK", "Ajouter", "Terminé", at = "bas droite"), end("C'est fait, le groupe s'agrandit."))
        way(app, "(quitter|sortir) groupe( discussion)?",
            CHAT, title, scroll("Quitter le groupe", "Exit group"), tap("Touche Quitter le groupe.", "Quitter le groupe", "Exit group"), maybe(tap("Confirme pour quitter le groupe.", "Quitter le groupe", "Quitter", "Exit group")), end("Tu as quitté le groupe."))
        way(app, "bloquer (contact|personne|quelqu|numero|inconnu)",
            CHAT, more, maybe(tap("Touche Plus.", "Plus", "More")), tap("Touche Bloquer.", "Bloquer", "Block"), maybe(tap("Confirme pour bloquer.", "Bloquer", "Block")), end("Cette personne ne peut plus t'écrire ni t'appeler."))
        way(app, "(ajouter|creer|enregistrer) (contact|nouveau contact|numero)",
            LIST, plus, tap("Touche Nouveau contact.", "Nouveau contact", "New contact"), type("Touche cette ligne, puis écris son prénom et son nom.", "Prénom", "First name"), type("Touche cette ligne, puis écris son numéro de téléphone.", "Téléphone", "Numéro de téléphone", "Phone"),
            tap("Touche Enregistrer.", "Enregistrer", "Save"), end("Ton contact est enregistré."))

        way(app, "(changer|mettre|modifier|ajouter) (photo profil|photo|avatar|image profil)",
            LIST, more, settings, pick("Touche ton nom, tout en haut."), tap("Touche Modifier.", "Modifier", "Appareil photo", "Edit"), end("Choisis ta photo, puis valide : c'est fini."))
        way(app, "(desactiver|enlever|retirer|cacher|masquer|supprimer) (confirmation lecture|accuse lecture|coche bleue|deux coche bleue|double coche bleue|vu)",
            LIST, more, settings, tap("Touche Confidentialité.", "Confidentialité", "Privacy"), scroll("Confirmations de lecture", "Read receipts"),
            tap("Touche Confirmations de lecture.", "Confirmations de lecture", "Read receipts"), end("Personne ne voit plus quand tu as lu, et toi non plus."))
        way(app, "(sauvegarder|enregistrer) $TALK|faire sauvegarde( $TALK)?|sauvegarder",
            LIST, more, settings, chats, scroll("Sauvegarde des discussions", "Chat backup"), tap("Touche Sauvegarde des discussions.", "Sauvegarde des discussions", "Chat backup"),
            tap("Touche Sauvegarder.", "Sauvegarder", "Back up"), end("La sauvegarde commence."))
        way(app, "(agrandir|grossir|changer|augmenter|modifier) (texte|ecriture|police|taille (texte|police|ecriture))",
            LIST, more, settings, chats, scroll("Taille de la police", "Font size"), tap("Touche Taille de la police.", "Taille de la police", "Font size"), end("Choisis Grande : le texte des discussions grossit."))
        only(app, "(utiliser|ouvrir|avoir|mettre|connecter|installer) whatsapp (sur|a) (ordinateur|ordi|pc|tablette)|(connecter|ouvrir|utiliser) whatsapp web",
            LIST, more, tap("Touche Appareils connectés.", "Appareils connectés", "Linked devices"), tap("Touche Connecter un appareil.", "Connecter un appareil", "Link a device"),
            end("Sur l'ordinateur, ouvre web.whatsapp.com, puis vise le carré affiché."))
    }

    private fun MutableList<Way>.sms() {
        val app = Place.MESSAGES
        val send = tap("Touche Envoyer, ton message part.", "Envoyer", "Envoyer le SMS", "Send", at = "bas droite")
        only(app, "(envoyer|ecrire|faire) (sms|texto|message texte)@",
            LIST, tap("Touche Démarrer une discussion.", "Démarrer une discussion", "Start chat", at = "bas droite"), type(TO_SMS), pick(CHOSEN),
            type("Touche ici, puis écris ton message.", "Message texte", "SMS", "Message"), send, end("Ton message est parti."))
        only(app, "$SEND $PHOTO (par|en) (sms|mms|texto)@",
            CHAT, tap("Touche l'icône de l'image.", "Image", "Galerie", "Joindre", at = "bas"), pick("Choisis ta photo."), tap("Touche Envoyer, la photo part.", "Envoyer", "Envoyer le MMS", "Send", at = "bas droite"), end("Ta photo est partie."))
        val confirm = maybe(tap("Confirme pour supprimer.", "Supprimer", "Delete"))
        val bin = tap("Touche la corbeille pour supprimer.", "Supprimer", "Delete", at = "haut")
        only(app, "(supprimer|effacer) (sms|texto|$TALK (sms|texto))", LIST, hold("Garde le doigt appuyé sur la conversation."), bin, confirm, end("La conversation est supprimée."))
        way(app, "(supprimer|effacer) $TALK", LIST, hold("Garde le doigt appuyé sur la conversation."), bin, confirm, end("La conversation est supprimée."))
        only(app, "bloquer (sms|expediteur|numero qui envoie sms)",
            LIST, hold("Garde le doigt appuyé sur la conversation."), maybe(tap("Touche les trois points.", "Plus d'options", "More options", at = "haut droite")), tap("Touche Bloquer.", "Bloquer", "Block"),
            maybe(tap("Confirme pour bloquer.", "OK", "Bloquer", "Block")), end("Ce numéro ne peut plus t'écrire."))
    }

    private fun MutableList<Way>.people() {
        val save = tap("Touche Enregistrer.", "Enregistrer", "Save", at = "haut droite")
        only(Place.CONTACTS, "(ajouter|creer|enregistrer) (contact|nouveau contact|numero|numero telephone)",
            tap("Touche le bouton plus.", "Créer un contact", "Ajouter un contact", "Ajouter", "Create contact", at = "bas droite"), type("Touche cette ligne, puis écris son prénom et son nom.", "Prénom", "First name"),
            type("Touche cette ligne, puis écris son numéro de téléphone.", "Téléphone", "Phone"), save, end("Ton contact est enregistré."))
        only(Place.CONTACTS, "(modifier|changer|corriger) (contact|numero contact|nom contact)",
            pick("Touche le contact."), tap("Touche le crayon.", "Modifier le contact", "Modifier", "Edit contact", at = "haut droite"), save.copy(say = "Change ce que tu veux, puis touche Enregistrer."), end("Le contact est à jour."))
        only(Place.CONTACTS, "(supprimer|effacer) contact",
            pick("Touche le contact."), tap("Touche les trois points.", "Plus d'options", "Paramètres du contact", "More options", at = "haut droite"), tap("Touche Supprimer.", "Supprimer", "Delete"),
            maybe(tap("Confirme pour supprimer.", "Supprimer", "Placer dans la corbeille", "Delete")), end("Le contact est supprimé."))
        only(Place.PHONE, "bloquer (numero|numero telephone|appel|appelant)",
            maybe(tap("Touche Récents.", "Récents", "Recents", at = "bas")), hold("Garde le doigt appuyé sur l'appel à bloquer."), tap("Touche Bloquer.", "Bloquer/Signaler comme spam", "Bloquer", "Block"),
            maybe(tap("Confirme pour bloquer.", "Bloquer", "Block")), end("Ce numéro ne peut plus t'appeler."))
    }

    private fun MutableList<Way>.photos() {
        val app = Place.PHOTOS
        way(app, "(partager|envoyer) ($PHOTO|video)",
            unlessDone(pick("Touche la photo à partager.")), tap("Touche Partager.", "Partager", "Share", at = "bas"), end("Choisis maintenant la personne ou l'application."))
        way(app, "(supprimer|effacer|jeter) ($PHOTO|video)",
            unlessDone(pick("Touche la photo à supprimer.")), tap("Touche la corbeille pour supprimer.", "Supprimer", "Delete", at = "bas droite"),
            maybe(tap("Confirme pour supprimer.", "Placer dans la corbeille", "Autoriser", "Move to trash")), end("Elle reste quelques semaines dans la corbeille de Photos."))
        way(app, "(creer|faire) (album|album photo|nouvel album)",
            hold("Garde le doigt appuyé sur une première photo."), tap("Choisis les autres, puis touche Ajouter à l'album.", "Ajouter à l'album", "Ajouter à", "Add to"), end("Choisis Album, écris son titre, puis touche OK."))
        way(app, "vider corbeille",
            tap("Touche Collections.", "Collections", at = "bas"), scroll("Corbeille", "Trash"), tap("Touche Corbeille.", "Corbeille", "Trash"), tap("Touche les trois points.", "Plus d'options", "More options", at = "haut droite"),
            tap("Touche Vider la corbeille.", "Vider la corbeille", "Empty trash"), maybe(tap("Confirme pour tout supprimer.", "Supprimer définitivement", "Vider la corbeille", "Delete")), end("La corbeille est vide."))
    }

    private fun MutableList<Way>.mail() {
        val app = Place.GMAIL
        val mails = "(mail|email|e mail|courriel)"
        val new = tap("Touche Nouveau message.", "Nouveau message", "Compose", at = "bas droite")
        val send = tap("Touche Envoyer, le mail part.", "Envoyer", "Send", at = "haut droite")
        val menu = tap("Touche les trois traits.", "Ouvrir le panneau de navigation", "Menu", "Open navigation drawer", at = "haut gauche")
        val to = type(TO_MAIL)
        // Une adresse écrite en entier n'affiche aucune liste : la suite est alors déjà visible
        val chosen = unlessDone(pick(CHOSEN))
        val subject = type("Touche cette ligne, puis écris en deux ou trois mots de quoi parle ton mail.", "Objet", "Subject")
        only(app, "(envoyer|ecrire|faire|rediger|preparer) (nouveau |nouvel )?$mails@",
            new, to, chosen, subject, type("Touche ici, puis écris ton message.", "Rédigez un e-mail", "Rédiger un e-mail", "Compose email"), send, end("Ton mail est parti."))
        only(app, "$SEND ($PHOTO|piece jointe|fichier|document|pdf) (par|en|a|dans) $mails@",
            new, to, chosen, subject, tap("Touche le trombone.", "Joindre un fichier", "Joindre", "Attach file", at = "haut droite"), pick("Touche Photos pour une photo, ou Fichiers pour un document."),
            send.copy(say = "Choisis ce que tu veux joindre, puis touche Envoyer."), end("Ton mail est parti."))
        way(app, "(supprimer|effacer|jeter) ($mails|message)",
            hold("Garde le doigt appuyé sur le mail."), tap("Touche la corbeille pour supprimer.", "Supprimer", "Delete", at = "haut"), end("Le mail est dans la corbeille."))
        way(app, "vider corbeille",
            menu, scroll("Corbeille", "Trash"), tap("Touche Corbeille.", "Corbeille", "Trash"), tap("Touche Vider la corbeille.", "Vider la corbeille maintenant", "Vider la corbeille", "Empty trash now", at = "haut"),
            maybe(tap("Confirme pour tout supprimer.", "Vider", "OK", "Empty")), end("La corbeille est vide."))
        only(app, "(mettre|creer|ajouter|changer|modifier) signature( (de|a|dans|en|sous) $mails| $mails)?",
            menu, scroll("Paramètres", "Settings"), tap("Touche Paramètres.", "Paramètres", "Settings"), pick("Touche ton adresse e-mail."), scroll("Signature mobile", "Mobile Signature"), tap("Touche Signature mobile.", "Signature mobile", "Mobile Signature"),
            type("Écris ce qui doit finir chaque mail : ton nom, par exemple."), tap("Touche OK.", "OK"), end("Ta signature s'ajoutera à tes mails."))
    }

    private fun MutableList<Way>.store() {
        val app = Place.PLAY
        val profile = tap("Touche ton image de profil.", "Compte et paramètres", "Connecté en tant que", "Signed in as", at = "haut droite")
        val apps = "(application|appli|app)"
        only(app, "(mettre a jour|actualiser) (tou |toute )?$apps",
            profile, tap("Touche Gérer les applis et l'appareil.", "Gérer les applis et l'appareil", "Gérer les applications et l'appareil", "Manage apps & device"),
            tap("Touche Tout mettre à jour. Sans ce bouton, tout est à jour.", "Tout mettre à jour", "Update all"), end("Tes applications se mettent à jour."))
        only(app, "(installer|telecharger|ajouter) (application|appli|app|nouvelle application|nouvelle appli|jeu)",
            tap("Touche Rechercher.", "Rechercher", "Search", at = "bas"), type(APP_NAME, "Rechercher des applis et des jeux", "Search apps & games"), GuideStep(Act.ENTER, say = LOOK), pick(APP_LINE),
            tap("Touche Installer.", "Installer", "Install"), end("Elle s'installe."))
        only(app, "(annuler|resilier|arreter|supprimer) (abonnement|abonnement ($apps|google play|play store))",
            profile, tap("Touche Paiements et abonnements.", "Paiements et abonnements", "Payments & subscriptions"), tap("Touche Abonnements.", "Abonnements", "Subscriptions"), pick("Touche l'abonnement à arrêter."),
            tap("Touche Résilier ou Annuler l'abonnement.", "Annuler l'abonnement", "Résilier l'abonnement", "Cancel subscription"), end("Réponds aux questions, puis confirme. Il s'arrête à la fin de la période payée."))
    }

    private fun MutableList<Way>.others() {
        only(Place.MAPS, "(faire|calculer|chercher|lancer|trouver) (itineraire|trajet)@",
            type("Touche ici, puis écris où tu vas : une ville ou une adresse.", "Rechercher ici", "Search here"), pick("Touche la bonne adresse dans la liste."), tap("Touche Itinéraire.", "Itinéraire", "Directions"), tap("Touche Démarrer.", "Démarrer", "Start"), end("Laisse-toi guider."))
        only(Place.MAPS, "(telecharger|enregistrer|garder|utiliser) (carte|plan)( (hors connexion|hors ligne|san internet))?",
            tap("Touche ton image de profil.", "Compte et paramètres", "Connecté en tant que", "Signed in as", at = "haut droite"), tap("Touche Plans hors connexion.", "Plans hors connexion", "Offline maps"),
            tap("Touche ce bouton pour choisir ta région.", "Sélectionner votre propre plan", "Select your own map"), tap("Cadre ta région, puis touche Télécharger.", "Télécharger", "Download"), end("Cette carte marchera sans internet."))

        way(Place.YOUTUBE, "(chercher|trouver|rechercher) (video|chanson|musique)",
            tap("Touche la loupe.", "Rechercher", "Search", at = "haut droite"), type("Écris ce que tu cherches : un titre ou un chanteur, par exemple."), GuideStep(Act.ENTER, say = LOOK), end("Touche la vidéo de ton choix."))
        only(Place.YOUTUBE, "abonner( a chaine)?( youtube)?",
            unlessDone(pick("Ouvre une vidéo de la chaîne.")), tap("Touche S'abonner.", "S'abonner", "Subscribe"), end("Tu es abonné à cette chaîne."))

        val dots = tap("Touche les trois points.", "Personnaliser et contrôler Google Chrome", "Plus d'options", "Customize and control Google Chrome", "Mise à jour disponible. Plus d'options", "Update available. More options", at = "haut droite").copy(own = true)
        way(Place.CHROME, "(effacer|supprimer|vider|nettoyer) (historique|historique (navigation|internet|recherche)|donnee navigation|cookie)",
            dots, unlessDone(tap("Touche Historique.", "Historique", "History")), // un Chrome plus ancien ne l'a pas dans ce menu, seulement dans la page Historique
            tap("Touche Supprimer les données de navigation.", "Supprimer les données de navigation", "Effacer les données de navigation", "Delete browsing data", "Clear browsing data"),
            tap("Choisis la période, puis touche Supprimer les données.", "Supprimer les données", "Effacer les données", "Delete data", "Clear data", at = "bas droite"), end("Ton historique est effacé."))
        way(Place.CHROME, "(ouvrir|faire|utiliser|activer) (navigation privee|onglet prive|onglet navigation privee|fenetre privee)|naviguer en prive",
            dots, tap("Touche Nouvel onglet de navigation privée.", "Nouvel onglet nav. privée", "Nouv. onglet nav. privée", "Nouvel onglet de navigation privée", "New Incognito tab"), end("Ce que tu ouvres ici ne reste pas dans l'historique."))

        only(Place.CLOCK, "(mettre|regler|creer|ajouter|programmer) (reveil|alarme)",
            unlessDone(tap("Touche Alarme.", "Alarme", "Alarm", at = "bas")), tap("Touche le bouton plus.", "Ajouter une alarme", "Add alarm", at = "bas"), end("Règle l'heure, puis touche OK."))

        add(Way(null, "(faire|prendre) (capture|capture ecran|copie ecran|photo ecran|screenshot)|capturer ecran", alone = true, listOf(end("Appuie en même temps sur le bouton Marche et sur Volume moins."))))
    }

    // ------------------------------------------------------------------ les réponses prêtes qui se montrent

    /** [place] null : sur la page que le bouton de la réponse vient d'ouvrir. */
    internal class Shown(val place: Place?, val steps: List<GuideStep>)

    /** Rien à lire avant : demandées à l'accueil, celles-ci se montrent aussitôt. Supprimer un compte se lit d'abord. */
    internal val AT_ONCE = setOf(ReadyAnswers.WHERE, ReadyAnswers.BLOCKED)

    /** Une réponse prête ([ReadyAnswers]) montrée geste par geste, dans la première de ses applis qui est installée. Null : elle se lit, ou se dessine ([Demo]). */
    fun answer(key: String, apps: List<InstalledApp>): Found? = answers[key]?.firstNotNullOfOrNull { s ->
        if (s.place == null) found(null, s.steps) else s.place.pkgs.firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p } }?.let { found(it, s.steps) }
    }

    internal val answers: Map<String, List<Shown>> by lazy {
        val shots = arrayOf("Captures d'écran", "Screenshots")
        val album = listOf(scroll(*shots), tap("Touche Captures d'écran.", *shots), end("Voici tes captures d'écran."))
        // Instagram et Facebook partagent ces pages
        val account = listOf(
            tap("Touche Espace Comptes.", "Espace Comptes", "Accounts Center"), scroll("Informations personnelles", "Personal details"),
            tap("Touche Informations personnelles.", "Informations personnelles", "Personal details"),
            tap("Touche Propriété et contrôle du compte.", "Propriété et contrôle du compte", "Propriété et contrôle des comptes", "Account ownership and control"),
            tap("Touche Désactivation ou suppression.", "Désactivation ou suppression", "Deactivation or deletion"), pick("Touche le compte à supprimer."),
            end("Choisis Supprimer le compte, puis Continuer. Tu as trente jours pour changer d'avis.")
        )
        mapOf(
            ReadyAnswers.WHERE to listOf(
                Shown(Place.PHOTOS, listOf(tap("Touche Collections.", "Collections", at = "bas"), tap("Touche Sur cet appareil.", "Sur cet appareil", "On this device")) + album),
                Shown(Place.GALLERY, listOf(tap("Touche Albums.", "Albums")) + album)
            ),
            ReadyAnswers.BLOCKED to listOf(Shown(Place.WHATSAPP, listOf(
                LIST, GuideStep(Act.PICK, say = "Touche la discussion avec cette personne.", skip = Skip.IN_CHAT),
                look("Regarde tout en haut : plus de « en ligne », plus de photo ?", at = "haut"), look("Regarde tes messages : une seule coche grise à chacun ?", "Envoyé", "Distribué", "Lu", "Sent", "Delivered"),
                end("Les deux à la fois ? Tu es peut-être bloqué. Un seul signe ne prouve rien.")
            ))),
            ReadyAnswers.INSTAGRAM to listOf(Shown(Place.INSTAGRAM, listOf(
                tap("Touche ton image de profil.", "Profil", "Profile", at = "bas droite"), tap("Touche les trois traits.", "Options", "Menu", at = "haut droite")) + account)),
            ReadyAnswers.FACEBOOK to listOf(Shown(Place.FACEBOOK, listOf(
                tap("Touche les trois traits.", "Menu", at = "haut droite"), scroll("Paramètres et confidentialité", "Settings & privacy"),
                tap("Touche Paramètres et confidentialité.", "Paramètres et confidentialité", "Settings & privacy"), tap("Touche Paramètres.", "Paramètres", "Settings")) + account)),
            // Le PDF vient de s'ouvrir dans Word, qui en fait un document
            ReadyAnswers.PDF to listOf(Shown(null, listOf(
                tap("Touche l'icône avec un crayon.", "Modifier", "Convertir en Word", "Convertir", "Edit", "Convert to Word"),
                maybe(tap("Accepte de convertir le PDF.", "Convertir", "Accepter", "Continuer", "OK", "Convert")),
                end("Touche le texte et change-le. À la fin, enregistre-le en PDF.")))),
            // Celui-ci, dans Google Drive
            ReadyAnswers.PDF_FILL to listOf(Shown(null, listOf(
                tap("Touche Modifier.", "Modifier", "Annoter", "Edit", "Annotate", at = "bas droite"), end("Choisis le formulaire, le stylo ou le surligneur. À la fin, touche Enregistrer.")))),
            // La page de Google où se crée une adresse. La suite demande un mot de passe : la personne la fait seule
            ReadyAnswers.MAIL to listOf(Shown(null, listOf(
                tap("Touche Créer un compte.", "Créer un compte", "Create account"), maybe(tap("Touche Pour mon usage personnel.", "Pour mon usage personnel", "For my personal use")),
                type("Touche ici, puis écris ton prénom.", "Prénom", "First name"), tap("Touche Suivant.", "Suivant", "Next"),
                end("Continue page par page : ta date de naissance, ton adresse, puis un mot de passe."))))
        )
    }
}
