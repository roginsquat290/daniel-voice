package com.pasapasdev.guidage

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Guidâge dit et comprend la même chose dans chaque langue. */
class LanguagesTest {

    private companion object {
        val OTHERS = Lang.ALL - Lang.FRENCH
        fun marks(s: String) = Regex("\\{\\d\\}").findAll(s).map { it.value }.sorted().toList()
    }

    @Before @After fun reset() { Lang.now = Lang.FRENCH; Lang.phone = Lang.FRENCH; Lang.country = "FR" }

    /** Ce que [look] trouve à redire, dans chaque langue. */
    private fun everywhere(look: (Lang.Tongue, MutableList<String>) -> Unit) {
        val wrong = ArrayList<String>()
        for (t in OTHERS) { Lang.now = t; Lang.phone = t; look(t, wrong) }
        assertEquals("", wrong.joinToString("\n"))
    }

    // ------------------------------------------------------------------ dire

    @Test
    fun everySentenceIsTranslated() = everywhere { t, wrong ->
        val b = t.book
        (Sentences.all - b.keys).mapTo(wrong) { "${t.code} manque : $it" }
        (b.keys - Sentences.all).mapTo(wrong) { "${t.code} ne sert plus : $it" }
        for (fr in b.keys) b.text(fr).let { if (marks(it) != marks(fr)) wrong += "${t.code} repères : $fr => $it"; if (it.isBlank()) wrong += "${t.code} vide : $fr" }
    }

    /** Chaque bouton que les trajets connus font toucher a son nom dans chaque langue. */
    @Test
    fun everyButtonHasItsName() = everywhere { t, wrong ->
        for (s in Sentences.ROUTES.flatMap { it.second }.distinctBy { it.on }) if (s.on.isNotEmpty() && s.on.none { t.book.button(it).isNotEmpty() }) wrong += "${t.code} : ${s.on}"
    }

    // ------------------------------------------------------------------ comprendre

    /** Les demandes d'une langue, à côté de la même en français ([Book] lit les deux). */
    private class Asked(code: String) {
        val book = Book(File("src/test/resources/demandes/$code.txt").readLines().asSequence().map { if (it.startsWith("= ")) "rien $it" else it })
        val apps = listOf(InstalledApp("Google", "com.google.android.googlequicksearchbox"), InstalledApp("WhatsApp", "com.whatsapp"), InstalledApp("Gmail", "com.google.android.gm", roles = setOf(AppRole.MAIL)),
            InstalledApp("Play Store", "com.android.vending"), InstalledApp("Maps", "com.google.android.apps.maps"), InstalledApp("YouTube", "com.google.android.youtube"),
            InstalledApp("Chrome", "com.android.chrome", roles = setOf(AppRole.BROWSER)), InstalledApp("Instagram", "com.instagram.android"), InstalledApp("Facebook", "com.facebook.katana"), InstalledApp("Spotify", "com.spotify.music")) +
            book.part("applis").map { (place, name) -> GuideLibrary.Place.valueOf(place).let { InstalledApp(name.single(), it.pkgs[0], roles = if (it == GuideLibrary.Place.MESSAGES) setOf(AppRole.SMS) else emptySet()) } }
        fun part(name: String) = book.part(name).also { assertTrue(name, it.isNotEmpty()) }
    }

    /** Ce que Guidâge comprend d'une demande, dit de la même façon dans toutes les langues. Dans l'ordre où [Hand.way] le cherche. */
    private fun understood(raw: String, apps: List<InstalledApp>): String {
        val goal = Phrases.goal(raw) ?: return "rien"
        SettingsGuide.asked(goal)?.let { return "réglage " + it.key.trimEnd('2') }
        UnknownNumber.asked(raw)?.let { return "numéro " + it.number }
        listOf(raw, Phrases.how(goal)).firstNotNullOfOrNull { ReadyAnswers.key(it) }?.let { return "question $it" }
        val found = GuideLibrary.find(goal, apps) ?: return "rien"
        return found.steps.filter { it.act != Act.OPEN }.let { steps ->
            val way = GuideLibrary.ways.withIndex().first { (_, w) -> w.steps.size == steps.size && w.steps.last().let { tr(it.say) } == steps.last().say && w.steps.zip(steps).all { (a, b) -> a.act == b.act && a.skip == b.skip && b.on.containsAll(if (a.say == WHO && b.on.size == 1) emptyList() else a.on) } && w.place?.pkgs?.contains(found.app?.pkg) != false }
            "trajet ${first(way.index)} ${steps.firstOrNull { it.on.size == 1 && it.act == Act.PICK }?.on ?: ""}"
        }
    }

    private val WHO = "Touche la discussion de ton choix."

    /** Deux demandes différentes peuvent mener aux mêmes gestes : la première compte pour les deux. */
    private fun first(i: Int) = GuideLibrary.ways.let { all -> all.indexOfFirst { it.place == all[i].place && it.steps.map { s -> s.say } == all[i].steps.map { s -> s.say } } }

    /** Le même moment et les mêmes actions, quelle que soit la langue. Un rappel garde les mots de la personne : seule sa forme se compare. */
    private fun rule(raw: String, apps: List<InstalledApp>): String = Automations.read(raw)?.let { r ->
        "${r.kind} ${TextUtil.norm(r.param)} ${r.days} ${r.date} " + r.actions.map { c -> RuleActions.WORDS.firstOrNull { c.startsWith(it) } ?: "${RuleActions.parse(c, { null }, { n -> apps.firstOrNull { TextUtil.norm(it.label) == TextUtil.norm(n) }?.label })}" }
    } ?: "rien"

    private fun same(part: String, read: (String, List<InstalledApp>) -> String) {
        val wrong = ArrayList<String>()
        for (t in OTHERS) {
            val asked = Asked(t.code)
            for ((fr, said) in asked.part(part)) {
                reset()
                val want = if (fr == "rien") "rien" else read(fr, asked.apps).also { if (it == "rien") wrong += "français : « $fr » n'est pas compris" }
                Lang.now = t; Lang.phone = t
                for (s in said) read(s, asked.apps).let { if (it != want) wrong += "${t.code} « $s » : $it, et non $want ($fr)" }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun requestsAreUnderstood() = same("demandes", ::understood)

    @Test fun reflexesAreUnderstood() = same("reflexes", ::rule)

    /** Aucune langue n'oublie un trajet, un réglage, une question, un réflexe ou une action. */
    @Test
    fun everyKindOfRequestIsTried() {
        val apps = Asked("en").apps
        for (t in OTHERS) {
            val asked = Asked(t.code)
            reset()
            val tried = asked.part("demandes").keys.map { understood(it, apps) }
            val want = GuideLibrary.ways.indices.filter { GuideLibrary.ways[it].place != null }.map { "trajet ${first(it)}" }.distinct() + SettingsGuide.ENTRIES.map { "réglage " + it.key.trimEnd('2') }.distinct() +
                (ReadyAnswers.LIST + ReadyAnswers.WHERE - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER - ReadyAnswers.CAPTURE).map { "question $it" } + "numéro"
            assertEquals("${t.code}, jamais demandé", emptyList<String>(), want.filter { w -> tried.none { it == w || it.startsWith("$w ") } })
            val rules = asked.part("reflexes").keys.mapNotNull { Automations.read(it) }
            assertEquals(t.code, emptySet<Any>(), Automations.Kind.entries.toSet() - rules.map { it.kind }.toSet())
            assertEquals(t.code, emptySet<Any>(), Automations.Act.entries.toSet() - rules.map { it.act }.toSet())
        }
    }

    /** Une demande ordinaire d'un proche n'est jamais prise pour une arnaque. */
    @Test
    fun ordinaryRequestsAreNotRisky() {
        val wrong = ArrayList<String>()
        for (t in listOf(Lang.FRENCH) + OTHERS) for ((fr, said) in Asked(if (t === Lang.FRENCH) "en" else t.code).part("demandes")) {
            // Payer sans contact et montrer son écran : mieux vaut en parler de vive voix avec son proche
            if (fr == "rien" || "paiement" in fr || "mon écran" in fr) continue
            for (s in if (t === Lang.FRENCH) listOf(fr) else said) if (Helper.risky(s) && "code" !in TextUtil.norm(s) && "inconnu" !in TextUtil.norm(fr) && "arnaque" !in fr && !s.any { it.isDigit() }) wrong += "${t.code} « $s »"
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    /** Les exemples que l'écran propose marchent sans IA. */
    @Test
    fun examplesWorkInEveryLanguage() = everywhere { t, wrong ->
        val apps = Asked(t.code).apps
        for (fr in listOf("Envoyer une photo sur WhatsApp", "Faire une capture d'écran", "Partager ma connexion internet")) understood(tr(fr), apps).let { if (it == "rien") wrong += "${t.code} « ${tr(fr)} »" }
        for (k in ReadyAnswers.LIST - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER) ReadyAnswers.key(ReadyAnswers.question(k)).let { if (it != k) wrong += "${t.code} « ${ReadyAnswers.question(k)} » : $it" }
        fun rules() = Automations.EXAMPLES.map { e -> rule(e, apps) }
        val said = rules()
        Lang.now = Lang.FRENCH; val want = rules(); Lang.now = t
        if (said != want) wrong += "${t.code} réflexes : $said, et non $want"
    }
}
