package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Garde-fou des textes : ce que Daniel affiche ou dit tutoie, ne contient aucun émoji
 * et écrit « Daniel » avec une majuscule. Lit les sources de app/src/main.
 */
class WordingTest {

    /** Exceptions, volontairement peu nombreuses : des chaînes qui ne sont pas des textes de Daniel. */
    private val excluded = setOf(
        "ScamDetector.kt",    // cite les messages d'arnaque
        "PhotoTranslator.kt", // listes de mots pour reconnaître une langue
        "Shortcuts.kt",       // formules de politesse retirées des phrases de l'utilisateur
    )

    /** Des boutons d'autres applis, écrits comme à l'écran : Daniel les reconnaît, ou les cite. */
    private val buttons = setOf("Envoyer votre localisation actuelle", "Envoyer votre position actuelle", "Sélectionner votre propre plan", "Affichage de votre ID appelant")

    private val vouvoiement = Regex(
        "(?<![\\p{L}-])(vous|votre|vos|veuillez|touchez|dites|ouvrez|appuyez|activez|désactivez|réactivez|installez|autorisez|" +
            "réessayez|essayez|revenez|acceptez|choisissez|vérifiez|cliquez|téléchargez|redémarrez|saisissez|collez)(?![\\p{L}])",
        RegexOption.IGNORE_CASE
    )
    private val emoji = Regex("[\\x{1F000}-\\x{1FAFF}\\x{2600}-\\x{27BF}\\x{25A0}-\\x{25FF}\\x{2B00}-\\x{2BFF}\\x{FE0F}]")
    private val lowercaseDaniel = Regex("(?<![\\w./_-])daniel(?![\\w/_-]|\\.\\w)")

    /** Un motif de reconnaissance (expression régulière) ou un mot seul en minuscules (élément d'une liste de mots), pas un texte. */
    private val pattern = Regex("\\(\\?[:!=]|\\\\[bsd]|\\S\\|\\S|^\\^|^\\p{Ll}+$")

    /** Les défauts d'un texte (liste vide = texte correct). */
    private fun faults(text: String): List<String> {
        if (pattern.containsMatchIn(text) || text in buttons) return emptyList()
        val out = mutableListOf<String>()
        if (vouvoiement.containsMatchIn(text)) out.add("vouvoiement")
        if (emoji.containsMatchIn(text)) out.add("émoji")
        // Sans espace, c'est une clé technique ou un nom de fichier, pas une phrase
        if (text.trim().contains(' ') && lowercaseDaniel.containsMatchIn(text)) out.add("« Daniel » sans majuscule")
        return out
    }

    /** Les chaînes de caractères d'un fichier Kotlin (commentaires ignorés), avec leur numéro de ligne. */
    private fun literals(src: String): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        var i = 0
        fun line(at: Int) = src.substring(0, at).count { it == '\n' } + 1
        while (i < src.length) {
            when {
                src.startsWith("//", i) -> i = src.indexOf('\n', i).let { if (it < 0) src.length else it }
                src.startsWith("/*", i) -> i = src.indexOf("*/", i + 2).let { if (it < 0) src.length else it + 2 }
                src.startsWith("\"\"\"", i) -> {
                    val end = src.indexOf("\"\"\"", i + 3).let { if (it < 0) src.length else it }
                    out.add(line(i) to src.substring(i + 3, end)); i = end + 3
                }
                src[i] == '\'' -> { // caractère isolé, y compris '"'
                    var j = i + 1
                    while (j < src.length && src[j] != '\'') j += if (src[j] == '\\') 2 else 1
                    i = j + 1
                }
                src[i] == '"' -> {
                    val start = i
                    val s = StringBuilder()
                    var depth = 0 // accolades d'un ${...} : ses guillemets ne ferment pas la chaîne
                    i++
                    while (i < src.length && (src[i] != '"' || depth > 0)) {
                        if (src[i] == '\\') { s.append(src, i, minOf(i + 2, src.length)); i += 2; continue }
                        if (src.startsWith("\${", i)) depth++ else if (src[i] == '}' && depth > 0) depth--
                        s.append(src[i]); i++
                    }
                    out.add(line(start) to s.toString()); i++
                }
                else -> i++
            }
        }
        return out
    }

    private fun resourceStrings(xml: String): List<Pair<String, String>> =
        Regex("<(?:string|item)\\b([^>]*)>(.*?)</(?:string|item)>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
            .map { it.groupValues[1].trim() to it.groupValues[2].replace("\\'", "'") }.toList()

    private fun main(): File = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    @Test
    fun textsOfTheAppAreClean() {
        val bad = mutableListOf<String>()
        val sources = File(main(), "java").walkTopDown().filter { it.extension == "kt" && it.name !in excluded }.toList()
        assertTrue("sources introuvables", sources.size > 30)
        sources.forEach { f ->
            literals(f.readText()).forEach { (line, text) ->
                faults(text).forEach { bad.add("${f.name}:$line $it : ${text.take(120)}") }
            }
        }
        val strings = resourceStrings(File(main(), "res/values/strings.xml").readText())
        assertTrue("strings.xml illisible", strings.size > 5)
        strings.forEach { (name, text) -> faults(text).forEach { bad.add("strings.xml $name $it : ${text.take(120)}") } }
        assertTrue(bad.joinToString("\n", prefix = "Textes à corriger :\n"), bad.isEmpty())
    }

    private fun screens(): List<File> = File(main(), "java").walkTopDown().filter { it.extension == "kt" }.toList()

    /** Sous 13 sp, un texte ne se lit pas sans lunettes. Le PDF et la bulle, dessinés point par point, ont leurs propres tailles. */
    @Test
    fun noTextIsTooSmall() {
        val small = Regex("\\btextSize = (?:\\d|1[0-2])(?:\\.\\d+)?f\\b|\\bpara\\(.*, (?:\\d|1[0-2])(?:\\.\\d+)?f\\)")
        val bad = screens().flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> "${f.name}:${i + 1} ${l.trim().take(120)}".takeIf { small.containsMatchIn(l) } } }
        assertTrue(bad.joinToString("\n", prefix = "Textes trop petits :\n"), bad.isEmpty())
    }

    /** Du blanc sur du cyan ne se lit pas : les fonds qui portent un texte finissent sur DanielScreen.BLUE. */
    @Test
    fun whiteTextNeverSitsOnCyan() {
        val bad = screens().flatMap { f -> f.readLines().mapIndexedNotNull { i, l -> "${f.name}:${i + 1}".takeIf { l.contains("GradientDrawable(") && l.contains("INDIGO, CYAN") } } }
        assertTrue(bad.joinToString("\n", prefix = "Dégradés à corriger :\n"), bad.isEmpty())
    }

    @Test
    fun theDetectorCatchesFaultyTexts() {
        assertEquals(listOf("vouvoiement"), faults("Touchez le bouton."))
        assertEquals(listOf("vouvoiement"), faults("Pour que Daniel vous entende."))
        assertEquals(listOf("vouvoiement"), faults("Vérifiez la connexion."))
        assertEquals(listOf("émoji"), faults("Bravo \uD83D\uDE00"))
        assertEquals(listOf("émoji"), faults("Ouvrir ▼"))
        assertEquals(listOf("« Daniel » sans majuscule"), faults("Demande à daniel."))
        assertEquals(emptyList<String>(), faults("Touche le bouton pour ton rendez-vous avec Daniel."))
        assertEquals(emptyList<String>(), faults("com.daniel.voice"))
        assertEquals(emptyList<String>(), faults("vous"))
        assertEquals(listOf("vouvoiement"), faults("Ouvrez"))
        assertEquals(emptyList<String>(), faults("^(?:s il vous plait|daniel) ?"))
    }

    @Test
    fun theReaderSkipsCommentsAndKeepsTemplates() {
        val src = "// \"vous\"\n/* \"vos\" */\nval q = '\"'\nval a = \"Touchez \${if (x) \"ici\" else \"là\"} \\\"vite\\\"\"\nval b = \"\"\"Ouvrez\"\"\""
        val found = literals(src)
        assertEquals(listOf(4, 5), found.map { it.first })
        assertTrue(found[0].second.startsWith("Touchez "))
        assertEquals("Ouvrez", found[1].second)
    }
}
