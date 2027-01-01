package com.pasapasdev.guidage

import java.text.Normalizer
import java.util.Locale

object TextUtil {
    private val diacritics = "\\p{Mn}+".toRegex()
    private val notWord = "[^\\p{L}\\p{N}' ]".toRegex()
    private val spaces = "\\s+".toRegex()
    /** Des lettres qu'aucun accent n'explique : on les écrit souvent avec leur voisine. */
    private val LETTERS = mapOf('œ' to "oe", 'æ' to "ae", 'ß' to "ss", 'ø' to "o", 'ł' to "l", 'đ' to "d", '’' to "'", 'ʼ' to "'")

    /** minuscules, sans accents, ponctuation remplacée par des espaces. Le nom d'une personne garde ses lettres, quelle que soit son écriture. */
    fun norm(s: CharSequence?): String {
        if (s == null) return ""
        val t = buildString {
            for (c in s.toString().lowercase(Locale.ROOT)) if (c < '\u0080') append(c) else append(LETTERS[c] ?: c.toString())
        }
        return Normalizer.normalize(t, Normalizer.Form.NFD).replace(diacritics, "").replace(notWord, " ").replace(spaces, " ").trim()
    }

    /** Des paragraphes à lire à voix haute : un titre ou une adresse sans point à la fin marque quand même une pause. */
    fun aloud(paragraphs: String): String =
        paragraphs.split(Regex("\n{2,}")).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            .joinToString(" ") { if (it.last() in ENDS) it else "$it." }

    /** Ce qui finit une phrase ou marque une pause. */
    const val ENDS = ".!?:;,…"

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /**
     * Score de ressemblance entre ce qui a été dit et un libellé à l'écran (0 = aucun, 100 = identique).
     */
    fun matchScore(spoken: String, label: String): Int {
        val q = norm(spoken)
        val l = norm(label)
        if (q.isEmpty() || l.isEmpty()) return 0
        if (q == l) return 100
        if (l.startsWith("$q ") || l.endsWith(" $q")) return 90
        if (l.split(' ').contains(q)) return 85
        if (l.startsWith(q)) return 80
        if (l.contains(q)) return 70
        if (q.contains(l) && l.length >= 3) return 60
        val d = levenshtein(q, l)
        val maxLen = maxOf(q.length, l.length)
        val sim = 100 - d * 100 / maxLen
        return if (sim >= 70) sim - 15 else 0
    }

}
