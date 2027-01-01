package com.pasapasdev.guidage

/** Ce qui engage ou doit rester privé, en anglais : ce qui s'ajoute aux mots déjà dans le code ([Book.GUARD]). Logique pure. */
internal class Guard(private val book: Book) {
    private val cache = HashMap<String, Regex?>()

    /** Une expression, mot par mot. */
    private fun one(s: String): String = s.trim().split(Regex("\\s+")).joinToString(" ") { w ->
        AppCatalog.words(w.trimEnd('*')).split(' ').joinToString(" ") { Regex.escape(it) } + if (w.endsWith('*')) "\\p{L}*" else ""
    }

    private fun regex(key: String, build: (String) -> String): Regex? = synchronized(cache) {
        cache.getOrPut(build(key)) { book.part(Book.GUARD)[key]?.joinToString("|") { one(it) }?.let { Regex(build("(?:$it)")) } }
    }

    /** [text], simplifié par [AppCatalog.words], est exactement l'une de ces expressions. */
    fun whole(key: String, text: String) = regex(key) { "^$it$" }?.containsMatchIn(text) == true
    /** … commence par l'une d'elles. */
    fun starts(key: String, text: String) = regex(key) { "^$it(?![\\p{L}\\p{N}])" }?.containsMatchIn(text) == true
    /** … en contient une. */
    fun holds(key: String, text: String) = regex(key) { "(?<![\\p{L}\\p{N}])$it(?![\\p{L}\\p{N}])" }?.containsMatchIn(text) == true
}

/** Les mêmes questions, à toutes les langues qui comptent ici ([Lang.books]). */
internal object Guards {
    fun whole(key: String, text: String) = Lang.books().any { it.guard.whole(key, text) }
    fun starts(key: String, text: String) = Lang.books().any { it.guard.starts(key, text) }
    fun holds(key: String, text: String) = Lang.books().any { it.guard.holds(key, text) }
}
