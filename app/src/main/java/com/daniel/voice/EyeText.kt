package com.daniel.voice

/**
 * Logique pure du clavier des yeux (testable sans Android) :
 *  - [looksLikeCommand] : le texte tapé est-il une commande pour Daniel (« appelle maman ») ou un message à écrire ?
 *  - [contactQuery] / [filterContacts] : recherche des contacts par les lettres tapées, sans accents.
 */
object EyeText {

    /** Débuts de commande reconnus (forme normalisée : minuscules, sans accents). */
    private val VERBS = listOf(
        "appelle", "appeler", "appel", "rappelle", "rappeler", "telephone", "telephoner", "compose",
        "envoie", "envoyer", "envoi", "ecris a", "ecrire a", "sms", "message a", "texto",
        "ouvre", "ouvrir", "lance", "lancer", "demarre", "ferme", "fermer", "quitte",
        "mets", "met", "mettre", "joue", "jouer", "lis", "lire", "montre", "montrer", "affiche", "afficher",
        "cherche", "chercher", "recherche", "trouve", "reponds", "repondre", "decroche", "raccroche",
        "allume", "allumer", "eteins", "eteindre", "active", "activer", "desactive", "desactiver",
        "monte", "baisse", "coupe", "retour", "accueil", "descends", "remonte", "clique", "touche",
        "reveil", "alarme", "minuteur", "rappel", "quelle heure", "quel jour", "batterie", "meteo",
        "prends", "photo", "navigue", "itineraire", "emmene", "va a", "aller a", "aide", "arrete", "stop",
        "fais", "decris", "traduis", "scanne", "copie", "partage", "notifications", "parametres", "reglages",
    )

    /** Phrases de message qui commencent comme une commande (« Rappelle-moi »). */
    private val NOT_COMMANDS = listOf("rappelle moi", "appelle moi", "appelle nous", "rappelle nous", "lis moi ca plus tard")

    /** Mots de commande à retirer pour ne garder que le nom cherché dans les contacts. */
    private val CONTACT_PREFIXES = listOf(
        "envoie un message a", "envoie un sms a", "envoyer un message a", "envoyer un sms a", "ecris a",
        "message a", "sms a", "texto a", "passe un appel a", "fais un appel a", "appelle", "appeler", "appel", "rappelle", "rappeler",
        "telephone a", "telephoner a", "telephone", "compose", "envoie a", "contacte", "contacter",
    )

    fun norm(s: String): String = TextUtil.norm(s).replace("'", " ").replace(Regex("\\s+"), " ").trim()

    /**
     * true si [text] commence par un verbe de commande connu, ou s'il correspond exactement à un raccourci
     * personnel ou appris ([shortcutKeys], déjà normalisés).
     */
    fun looksLikeCommand(text: String, shortcutKeys: Collection<String> = emptyList()): Boolean {
        val n = norm(text)
        if (n.isEmpty()) return false
        if (shortcutKeys.any { it.isNotBlank() && norm(it) == n }) return true
        val polite = n.removePrefix("daniel ").removePrefix("s il te plait ").removePrefix("peux tu ")
            .removePrefix("tu peux ").trim()
        if (NOT_COMMANDS.any { polite == it || polite.startsWith("$it ") }) return false
        return VERBS.any { v -> polite == v || polite.startsWith("$v ") } || callTarget(text) != null
    }

    /** « Appelle ma » → « ma » ; « Envoie un message à Paul » → « paul ». */
    fun contactQuery(typed: String): String {
        var n = norm(typed)
        for (p in CONTACT_PREFIXES.sortedByDescending { it.length }) {
            if (n == p) return ""
            if (n.startsWith("$p ")) { n = n.substring(p.length + 1); break }
        }
        return n.trim()
    }

    /** Débuts d'une demande d'appel (forme normalisée). */
    private val CALL_PREFIXES = listOf(
        "passe un appel a", "fais un appel a", "telephoner a", "telephone a", "telephoner au", "telephone au",
        "appelle", "appeler", "appel", "rappelle", "rappeler", "telephoner", "telephone", "contacte", "contacter",
    )

    /** Fins de phrase polies retirées du nom (« appelle maman s'il te plaît »). */
    private val CALL_SUFFIXES = listOf(" s il te plait", " s il vous plait", " stp", " svp", " maintenant", " tout de suite", " daniel")

    /**
     * Nom à appeler si [text] est une demande d'appel (« appelle maman », « appeler maman », « appel maman »,
     * « téléphone à maman ») ; null sinon (message, « appelle-moi », numéro composé à la main).
     * Le résultat est normalisé (minuscules, sans accents).
     */
    fun callTarget(text: String): String? {
        val n = norm(text)
        val polite = n.removePrefix("daniel ").removePrefix("s il te plait ").removePrefix("peux tu ")
            .removePrefix("tu peux ").trim()
        if (NOT_COMMANDS.any { polite == it || polite.startsWith("$it ") }) return null
        val p = CALL_PREFIXES.sortedByDescending { it.length }.firstOrNull { polite.startsWith("$it ") } ?: return null
        var name = polite.substring(p.length + 1).trim()
        var changed = true
        while (changed) {
            changed = false
            for (suf in CALL_SUFFIXES) if (name.endsWith(suf)) { name = name.removeSuffix(suf).trim(); changed = true }
        }
        name = name.removePrefix("a ").trim()
        if (name.isEmpty() || name in setOf("moi", "nous") || name.any { it.isDigit() }) return null
        return name
    }

    /**
     * Le contact à appeler sans choisir : un seul nom identique à [name], sinon un seul contact trouvé par la recherche.
     * null s'il y en a zéro ou plusieurs (la page Contacts filtrée laisse alors choisir).
     */
    fun singleCallMatch(all: List<Contact>, name: String): Contact? {
        val q = norm(name)
        if (q.isEmpty()) return null
        val found = filterContacts(all, q)
        val exact = found.filter { norm(it.name) == q }
        return when {
            exact.size == 1 -> exact[0]
            found.size == 1 -> found[0]
            else -> null
        }
    }

    /** Texte du compte à rebours avant l'appel. */
    fun countdownText(name: String, seconds: Int): String = "Appel de $name dans $seconds s, cligne pour annuler"

    data class Number(val number: String, val type: Int, val label: String)

    data class Contact(
        val id: Long, val name: String, val numbers: List<Number>,
        val starred: Boolean = false, val timesContacted: Int = 0, val lastContacted: Long = 0L, val localUses: Int = 0,
    )

    /** Initiales affichées à la place de la photo (« Marie Dupont » → « MD »). */
    fun initials(name: String): String {
        val words = name.trim().split(Regex("[\\s\\-]+")).filter { it.isNotEmpty() && it[0].isLetterOrDigit() }
        return when {
            words.isEmpty() -> "?"
            words.size == 1 -> words[0].take(1).uppercase()
            else -> (words[0].take(1) + words[1].take(1)).uppercase()
        }
    }

    /** Chaque mot de la recherche doit commencer un mot du nom (sans accents ni majuscules). */
    fun matches(name: String, query: String): Boolean {
        val q = norm(query).split(' ').filter { it.isNotEmpty() }
        if (q.isEmpty()) return true
        val words = norm(name).split(' ').filter { it.isNotEmpty() }
        val joined = norm(name).replace(" ", "")
        return q.all { t -> words.any { it.startsWith(t) } } || joined.startsWith(q.joinToString(""))
    }

    /**
     * Contacts filtrés par la recherche puis classés : favoris, puis les plus utilisés (par Daniel et par le téléphone),
     * puis les plus récents, puis par nom. Sans recherche, seuls les favoris et les contacts déjà joints sont gardés.
     */
    fun filterContacts(all: List<Contact>, query: String): List<Contact> {
        val q = norm(query)
        val kept = all.filter { it.numbers.isNotEmpty() && matches(it.name, q) }
            .filter { q.isNotEmpty() || it.starred || it.timesContacted > 0 || it.lastContacted > 0 || it.localUses > 0 }
        return kept.sortedWith(
            compareByDescending<Contact> { q.isNotEmpty() && norm(it.name).startsWith(q) }
                .thenByDescending { it.starred }
                .thenByDescending { it.localUses * 3 + it.timesContacted }
                .thenByDescending { it.lastContacted }
                .thenBy { norm(it.name) }
        )
    }

    /** Numéros dans l'ordre de préférence : mobile d'abord, puis les autres (sans doublon). */
    fun orderNumbers(numbers: List<Number>, mobileType: Int = 2): List<Number> {
        val seen = HashSet<String>()
        return numbers.sortedBy { if (it.type == mobileType) 0 else 1 }
            .filter { seen.add(it.number.filter { c -> c.isDigit() || c == '+' }) }
    }

    /** Numéro abrégé pour une tuile : « Mobile … 45 67 » (jamais le numéro complet à l'écran). */
    fun shortNumber(n: Number): String {
        val d = n.number.filter { it.isDigit() }
        val tail = if (d.length >= 4) d.takeLast(4).chunked(2).joinToString(" ") else d
        return "${n.label} … $tail"
    }
}
