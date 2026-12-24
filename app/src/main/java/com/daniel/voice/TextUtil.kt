package com.daniel.voice

import java.text.Normalizer

object TextUtil {
    private val diacritics = "\\p{InCombiningDiacriticalMarks}+".toRegex()

    /** minuscules, sans accents, ponctuation remplacée par des espaces. */
    fun norm(s: CharSequence?): String {
        if (s == null) return ""
        val n = Normalizer.normalize(s.toString().lowercase().replace("œ", "oe").replace("æ", "ae"), Normalizer.Form.NFD)
            .replace(diacritics, "")
            .replace("’", "'")
            .replace("[^a-z0-9' ]".toRegex(), " ")
            .replace("\\s+".toRegex(), " ")
        return n.trim()
    }

    /** [text] en entier s'il tient en [max] caractères ; sinon coupé à la fin d'une phrase, et Daniel dit qu'il en reste. */
    fun upTo(text: String, max: Int): String {
        if (text.length <= max) return text
        val cut = text.take(max)
        val end = cut.indexOfLast { it in ".!?\n" }.takeIf { it > max / 2 } ?: cut.lastIndexOf(' ').takeIf { it > 0 } ?: (max - 1)
        return cut.take(end + 1).trim() + " Il y a encore du texte : je m'arrête là."
    }

    /** Des paragraphes à lire à voix haute : un titre ou une adresse sans point à la fin marque quand même une pause. */
    fun aloud(paragraphs: String): String =
        paragraphs.split(Regex("\n{2,}")).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            .joinToString(" ") { if (it.last() in ".!?:;,…") it else "$it." }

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

    private val numberWords = mapOf(
        "zero" to 0, "un" to 1, "une" to 1, "deux" to 2, "trois" to 3, "quatre" to 4, "cinq" to 5,
        "six" to 6, "sept" to 7, "huit" to 8, "neuf" to 9, "dix" to 10, "onze" to 11, "douze" to 12,
        "treize" to 13, "quatorze" to 14, "quinze" to 15, "seize" to 16, "vingt" to 20,
        "trente" to 30, "quarante" to 40, "cinquante" to 50, "soixante" to 60, "cent" to 100
    )

    /** "12", "douze", "vingt-trois" (simplifié) → nombre. */
    fun parseNumber(s: String): Int? {
        val t = norm(s).replace("-", " ")
        t.toIntOrNull()?.let { return it }
        val parts = t.split(' ').filter { it.isNotBlank() && it != "et" }
        if (parts.isEmpty()) return null
        var total = 0
        for (p in parts) {
            val v = numberWords[p] ?: return null
            total += v
        }
        return total
    }

    private val triggers = setOf(
        "sur", "numero", "a", "au", "de", "pour", "heures", "heure", "h", "volume", "luminosite", "le", "minuteur"
    )

    /**
     * Convertit les nombres dits en toutes lettres (écoute hors ligne) en chiffres, après certains mots :
     * « appuie sur douze » → « appuie sur 12 », « réveil à sept heures trente » → « reveil a 7 heures 30 ».
     * Une phrase composée uniquement d'un nombre est aussi convertie.
     */
    fun wordsToDigits(n: String): String {
        val words = n.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return n
        val out = mutableListOf<String>()
        var i = 0
        while (i < words.size) {
            val prev = out.lastOrNull()
            val canStart = i == 0 || (prev != null && prev in triggers)
            if (canStart && words[i] in numberWords && !(words[i] in setOf("un", "une") && i + 1 < words.size && words[i + 1] !in numberWords && prev !in setOf("sur", "numero"))) {
                var j = i
                var total = 0
                while (j < words.size && (words[j] in numberWords || (words[j] == "et" && j + 1 < words.size && words[j + 1] in numberWords))) {
                    total += numberWords[words[j]] ?: 0
                    j++
                }
                out.add(total.toString())
                i = j
            } else {
                out.add(words[i]); i++
            }
        }
        return out.joinToString(" ")
    }
}
