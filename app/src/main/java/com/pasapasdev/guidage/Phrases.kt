package com.pasapasdev.guidage

/** Les phrases de l'utilisateur : les comparer, les nettoyer, savoir si elles disent vraiment quelque chose. Logique pure (PhrasesTest). */
object Phrases {
    private val FILLER = setOf("euh", "heu", "bon", "ben", "alors", "hein", "voila", "bah", "ok", "okay", "donc", "et", "puis")
    private val GREETING = Regex("^(bonjour|bonsoir|salut|coucou|hello|bonne nuit|merci|au revoir|ca va|oui|non|d accord)\\b")
    private val QUESTION = Regex(
        "^(qu est ce|quest ce|est ce que|quel|quelle|quels|quelles|comment|pourquoi|combien|quand|ou est|ou sont|c est quoi|qui est|qui a|tu peux me dire|sais tu|tu sais)\\b"
    )
    private val VAGUE_ANYWHERE = setOf("ca", "cela", "ceci", "truc", "machin", "pareil", "idem")
    private val VAGUE_END = setOf("le", "la", "les", "l", "lui", "leur", "y", "en", "encore", "aussi", "celui", "celle", "ici")
    private val META = Regex("^(refais|recommence|repete|continue|annule|stop|arrete)\\b|\\b(comme (tout a l heure|avant|la derniere fois|d habitude))\\b")

    /** Retire les mots de remplissage (euh, bon, alors…) en tête de phrase. */
    private fun stripFiller(k: String): String {
        val w = k.split(' ').filter { it.isNotBlank() }.toMutableList()
        while (w.isNotEmpty() && w.first() in FILLER) w.removeAt(0)
        return w.joinToString(" ")
    }

    /**
     * Demande claire, digne d'être apprise : au moins 2 mots utiles, pas une question, une salutation ni un
     * mot de remplissage, pas de pronom sans référence (« fais ça », « envoie-le »), pas de « refais ».
     */
    fun isClearGoal(goal: String): Boolean {
        if ('?' in goal) return false
        // En anglais, les petits mots, les politesses et « ça » sont marqués dans le fichier de la langue
        if (!Lang.french) return Lang.now.book.gloss.read(goal).let { bits -> bits.none { it.mark == "!" } && bits.count { it.useful } >= 2 }
        val k = stripFiller(key(goal))
        val words = k.split(' ').filter { it.isNotBlank() }
        if (words.size < 2) return false
        if (words.all { it in FILLER }) return false
        if (GREETING.containsMatchIn(k) || QUESTION.containsMatchIn(k) || META.containsMatchIn(k)) return false
        if (words.any { it in VAGUE_ANYWHERE }) return false
        if (words.last() in VAGUE_END) return false
        return true
    }

    /**
     * « Guidâge, comment… » : la personne s'adresse à l'appli. Sans accent, « guidage » est aussi un mot ordinaire (« guidage vocal ») :
     * il faut alors une virgule ou une demande derrière.
     */
    private val CALLED = Regex(
        "^\\s*(?:guidâge(?![\\p{L}\\d])|guid(?:e?[ '’-]?)[âa]ge(?=\\s*[,:!.]|\\s+(?:comment|montre|explique|apprends|aide[- ]moi|dis|peux|est[- ]ce|je|où|quel|quelle|pourquoi|quand|how|show|help|can|when)(?![\\p{L}\\d])|\\s+j['’]))[\\s,:!.]*",
        RegexOption.IGNORE_CASE
    )
    fun unnamed(s: String): String = s.replace(CALLED, "")

    /** Texte de la demande nettoyé pour l'affichage (espaces, remplissage en tête, majuscule, sans ponctuation finale). */
    fun cleanPhrase(goal: String): String {
        var t = goal.trim().replace(Regex("\\s+"), " ")
        if (!Lang.french) return Lang.cap(t.trim(*END, ',', ';'))
        val lead = Regex("(?i)^(euh+|heu+|bon|alors|ben)[ ,.!]+")
        while (true) { val less = unnamed(t).replace(lead, ""); if (less == t) break; t = less }
        t = t.trimEnd('.', '!', ',', ';', ' ')
        return t.replaceFirstChar { it.uppercase() }
    }

    /** Forme comparable d'une phrase (sans accents, ponctuation ni « s'il te plaît »). En anglais, sans les petits mots non plus. */
    fun key(s: String): String = if (Lang.french) plain(s) else Lang.now.book.gloss.key(s)

    /** La même chose, pour un nom : ses mots restent ceux qu'il a. */
    fun plain(s: String): String = TextUtil.norm(unnamed(s))
        .replace("'", " ")
        .replace(Regex("\\b(s il te plait|s il vous plait|stp|svp|merci)\\b"), " ")
        .replace(Regex("\\s+"), " ").trim()

    // ------------------------------------------------------------------ « comment… »

    /** La fin d'une phrase écrite : en français, une espace précède « ? ». */
    private val END = charArrayOf('?', '.', '!', ' ', '\u00A0', '\u202F')
    private val HOW_TO = Regex("^comment\\s+(?:est[- ]ce\\s+qu(?:e\\s+|['’]\\s*))?(.+)$", RegexOption.IGNORE_CASE)
    private val SHOW_ME = Regex("^(?:(?:montre|explique|apprends)[- ]moi (?:comment|à|a)|comment (?:on fait pour|je fais pour|faire pour)|comment)(?:\\s+|$)", RegexOption.IGNORE_CASE)

    /** « Comment envoyer une photo ? » : « envoyer une photo ». Null si ce n'est pas une question en « comment ». */
    fun howTo(question: String): String? = if (!Lang.french) goal(question)?.takeIf { asks(it) } else HOW_TO.find(unnamed(question).trim().trimEnd(*END))?.groupValues?.get(1)?.trim()

    /** Ce que l'utilisateur veut apprendre, écrit à sa façon : « comment envoyer une photo ? » ou « envoyer une photo ». Null si vide. */
    fun goal(input: String): String? = unnamed(input).trim().replace(Regex("\\s+"), " ").let { if (Lang.french) it.replace(SHOW_ME, "").trim().trimEnd(*END) else it.trim(*END) }.takeIf { it.isNotEmpty() }

    /** En anglais, la demande reste telle qu'elle a été écrite : « how do I send a photo ». */
    private fun asks(goal: String) = Lang.now.book.gloss.read(goal).any { it.mark == "?" }

    /** La demande floue, complétée par la réponse : « amélioration image » et « Rendre une photo plus nette ». Une réponse courte garde la demande devant elle. */
    fun precise(goal: String, answer: String): String = answer.trim().trimEnd(*END).let { a -> if (a.count { it == ' ' } >= 2) a.replaceFirstChar { it.lowercaseChar() } else "${goal.trim()} : ${a.replaceFirstChar { it.lowercaseChar() }}" }

    /** Ce qui part à l'IA : « comment envoyer une photo ». */
    fun how(goal: String): String = if (Lang.french) "comment $goal" else goal

    /** Tel que cela s'écrit en haut d'une page : « Comment envoyer une photo ? », « How do I send a photo? », « Send a photo ». */
    fun question(goal: String): String = when {
        Lang.french -> "Comment $goal ?"
        !asks(goal) -> Lang.cap(goal)
        else -> Lang.cap(goal) + "?"
    }
}
