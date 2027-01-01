package com.pasapasdev.guidage

/**
 * Le fichier d'une langue, `langues/xx.txt`. Chaque partie commence par son nom entre crochets :
 *  - `[textes]` : une ligne en français, puis « = » et sa traduction ;
 *  - `[boutons]` : le nom français d'un bouton, puis « = » et ceux qu'il porte dans cette langue, séparés par « | » ;
 *  - `[mots]` : des mots français de [GuideLibrary], [ReadyAnswers] ou [Automations], et les expressions qui les disent ([Gloss]) ;
 *  - `[reglages]` : une page de réglages ([SettingsGuide]), et comment on la nomme ;
 *  - `[garde]` : ce qui engage ou doit rester privé ([ConsentGuard], [AiRouter], [Helper]).
 * « # » en début de ligne : une remarque. Une étoile finit un mot dont la fin change : « envi* ». Logique pure (LanguagesTest).
 */
internal class Book(lines: Sequence<String>, val code: String = "", private val missing: (String) -> Unit = {}) {

    private val texts = HashMap<String, String>()
    private val lists = HashMap<String, LinkedHashMap<String, List<String>>>()

    init {
        var part = ""
        var fr = ""
        for (raw in lines) {
            val line = raw.trim()
            when {
                line.isEmpty() || line.startsWith("# ") || line == "#" -> {}
                line.startsWith("[") && line.endsWith("]") -> part = line.trim('[', ']')
                part == TEXTS -> if (line.startsWith("= ")) texts[fr] = line.drop(2).replace("\\n", "\n") else fr = line.replace("\\n", "\n")
                else -> {
                    val (key, said) = line.split(" = ", limit = 2).let { it[0].trim() to it.getOrElse(1) { "" } }
                    // Une même clé peut s'écrire sur plusieurs lignes
                    lists.getOrPut(part) { LinkedHashMap() }.merge(key, said.split('|').map { it.trim() }.filter { it.isNotEmpty() }) { a, b -> a + b }
                }
            }
        }
    }

    /** La traduction de [fr], ou [fr] s'il n'y en a pas : LanguagesTest vérifie qu'aucune ne manque. */
    fun text(fr: String): String = texts[fr] ?: fr.also(missing)
    fun has(fr: String) = fr in texts
    val keys: Set<String> get() = texts.keys

    /** Les mots d'une partie, tels qu'ils sont écrits. */
    fun part(name: String): Map<String, List<String>> = lists[name].orEmpty()

    /** Les noms que porte ce bouton dans cette langue, le plus courant d'abord. */
    fun button(fr: String): List<String> = part(BUTTONS)[fr].orEmpty()

    val gloss: Gloss by lazy { Gloss(this) }
    /** Le même, qui connaît aussi le nom des réglages. */
    val settings: Gloss by lazy { Gloss(this, settings = true) }
    val guard: Guard by lazy { Guard(this) }

    companion object {
        const val TEXTS = "textes"
        const val BUTTONS = "boutons"
        const val WORDS = "mots"
        const val SETTINGS = "reglages"
        const val GUARD = "garde"

        /** Le français est écrit dans le code : son livre est vide. */
        fun of(code: String): Book {
            if (code == "fr") return Book(emptySequence())
            val file = Book::class.java.getResourceAsStream("/langues/$code.txt") ?: return Book(emptySequence())
            return file.bufferedReader().useLines { Book(it, code) }
        }
    }
}
