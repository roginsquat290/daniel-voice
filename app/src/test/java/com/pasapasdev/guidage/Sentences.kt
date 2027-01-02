package com.pasapasdev.guidage

import java.io.File

/**
 * Tout ce que Guidâge peut afficher ou dire, en français : ce que chaque langue doit traduire (LanguagesTest). Les phrases écrites
 * entre les parenthèses de tr(), sys() ou say() se lisent dans les sources des deux éditions ; les autres viennent des listes.
 */
internal object Sentences {

    private val SAID = Regex("""(?:\btr|\bsys|\.say)\(\s*"((?:[^"\\]|\\.)*)"""")
    // Un type de fichier, comme « toutes les images », n'ouvre pas un commentaire
    private val COMMENT = Regex("""(?<![\w*])/\*[\s\S]*?\*/|(?m)^\s*//[^\n]*""")

    /** Avec le premier fichier qui la dit. */
    val written: Map<String, String> by lazy {
        val out = LinkedHashMap<String, String>()
        listOf("main", "complet", "play").flatMap { File("src/$it/java").walk().filter { f -> f.extension == "kt" }.sortedBy { f -> f.name } }.forEach { f ->
            for (m in SAID.findAll(COMMENT.replace(f.readText(), ""))) out.getOrPut(plain(m.groupValues[1])) { f.name }
        }
        out
    }

    private fun plain(s: String) = s.replace("\$NBSP", "\u00A0").replace("\\n", "\n").replace("\\\"", "\"").replace("\\$", "$").replace(Regex("""\\u([0-9a-fA-F]{4})""")) { it.groupValues[1].toInt(16).toChar().toString() }

    val composed: Set<String> by lazy {
        val out = LinkedHashSet<String>()
        ROUTES.flatMap { it.second }.filter { it.act != Act.SCROLL }.mapTo(out) { it.say }
        out += GuideText.PLACES
        GuideField.entries.mapTo(out) { it.text }
        SettingsGuide.ENTRIES.forEach { out += it.label; out += it.tip }
        out += UnknownNumber.EMERGENCY.values; out += UnknownNumber.REGIONS.values; out += Rehearsal.RESTRICTED
        // Les réponses changent avec la marque et le pays : les dire toutes, dans une langue qui note ce qu'on lui demande
        val before = Lang.now to Lang.country
        try {
            Lang.now = Lang.Tongue("xx", "", "en-US", "").apply { test = Book(emptySequence()) { out += it } }
            for (c in listOf("FR", "US", "GB", "DE")) for (b in ReadyAnswers.Brand.entries) for (key in ReadyAnswers.LIST + ReadyAnswers.WHERE) { Lang.country = c; ReadyAnswers.question(key); ReadyAnswers.of(key, b) }
            ReadyAnswers.computer(mac = true)
        } finally { Lang.now = before.first; Lang.country = before.second }
        out - ""
    }

    val all: Set<String> by lazy { written.keys + composed }

    /** Les trajets connus d'avance, et de quoi les nommer : ceux d'une demande, et ceux d'une réponse prête. */
    val ROUTES: List<Pair<String, List<GuideStep>>> get() = GuideLibrary.ways.map { "${it.asks}" to it.steps } + GuideLibrary.answers.flatMap { (key, all) -> all.map { key to it.steps } }
}
