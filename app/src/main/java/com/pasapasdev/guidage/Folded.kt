package com.pasapasdev.guidage

import java.text.Normalizer

/**
 * Une phrase sans accents, majuscules ni ponctuation ([text]), où l'on sait d'où vient chaque lettre : ce qui est compris dans [text] se relit
 * dans la phrase avec ses vrais mots. « Rappelle-moi d'appeler Hélène » se compare sans accents, mais s'affiche et se dit « appeler Hélène ».
 */
internal class Folded(phrase: String) {
    val raw: String = Normalizer.normalize(phrase, Normalizer.Form.NFC)
    val text: String
    private val from: IntArray

    init {
        val t = StringBuilder()
        val at = ArrayList<Int>()
        raw.forEachIndexed { i, c ->
            val letters = TextUtil.norm(c.toString()).replace("'", "").ifEmpty { if (t.isEmpty() || t.last() == ' ') "" else " " }
            letters.forEach { t.append(it); at += i }
        }
        text = t.toString().trimEnd()
        from = at.take(text.length).toIntArray()
    }

    /** Où sont, dans [raw], les lettres [r] de [text]. */
    fun place(r: IntRange): IntRange = if (r.isEmpty()) IntRange.EMPTY else from[r.first]..from[r.last]

    /** Les mots [r] de [text], tels qu'ils sont écrits. */
    fun words(r: IntRange?): String = if (r == null || r.isEmpty()) "" else raw.substring(place(r)).trim()
}
