package com.pasapasdev.guidage

import com.pasapasdev.guidage.Automations.Kind
import com.pasapasdev.guidage.ReflexAi.Reply
import com.pasapasdev.guidage.ReflexAi.Said
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Ce que l'IA propose pour un réflexe est relu par le code : un mot de trop, et tout est refusé. */
class ReflexAiTest {

    /** Vendredi 1er janvier 2027, 10 h. */
    private val now = LocalDateTime.of(2027, 1, 1, 10, 0)

    private fun language(l: Lang.Tongue) { Lang.now = l; Lang.phone = l; Lang.locale = java.util.Locale.forLanguageTag(l.tag) }
    @After fun french() = language(Lang.FRENCH)

    private fun read(json: String, phrase: String = "") = ReflexAi.read(json, Said(phrase), now)
    private fun rule(json: String, phrase: String = "") = (read(json, phrase) as? Reply.Draft)?.rule
    private val todo = ""","do":[{"act":"remind","text":"Boire"}]"""

    @Test
    fun everyMomentAndEveryActionIsUnderstood() {
        fun moment(w: String, more: String = "", phrase: String = "") = rule("""{"when":"$w"$more$todo}""", phrase)!!.let { "${it.kind} ${it.param}".trim() }
        assertEquals("TIME 08:00 20:00", moment("time", ""","hours":["20:00","8:00"]"""))
        assertEquals("MESSAGE_FROM Paul", moment("message", ""","who":"Paul"""", "quand Paul m'écrit")); assertEquals("MISSED_CALL", moment("missed_call"))
        assertEquals("KEYWORD colis", moment("word", ""","word":"colis"""", "un message parle d'un colis")); assertEquals("UNKNOWN_LINK", moment("unknown_link"))
        assertEquals("APP_NOTIFICATION Doctolib", moment("notification", ""","app":"Doctolib"""", "une alerte de Doctolib")); assertEquals("APP_OPENED YouTube", moment("app_opened", ""","app":"YouTube"""", "j'ouvre YouTube"))
        assertEquals("BATTERY_LOW 20", moment("battery_low")); assertEquals("BATTERY_ABOVE 90", moment("battery_at", ""","level":90""")); assertEquals("BATTERY_FULL", moment("battery_full"))
        for ((w, k) in mapOf("charger_on" to Kind.CHARGER_ON, "charger_off" to Kind.CHARGER_OFF, "headphones_on" to Kind.HEADPHONES, "headphones_off" to Kind.HEADPHONES_OFF, "wifi_on" to Kind.WIFI_ON, "wifi_off" to Kind.WIFI_OFF, "silent" to Kind.SILENT, "morning" to Kind.UNLOCK))
            assertEquals(k.name, moment(w))
        assertEquals("BLUETOOTH voiture", moment("bluetooth_on")); assertEquals("BLUETOOTH_OFF voiture", moment("bluetooth_off"))

        fun act(a: String, phrase: String = "", w: String = "word") = rule("""{"when":"$w","do":[$a]}""", phrase)!!.actions.single()
        assertEquals("affiche:Boire un verre d'eau", act("""{"act":"remind","text":"boire un verre d'eau"}""")); assertEquals("dis:Bonjour", act("""{"act":"say","text":"Bonjour"}"""))
        assertEquals("montre:appeler Paul en vidéo", act("""{"act":"show_how","text":"appeler Paul en vidéo"}""")); assertEquals("ouvre Spotify", act("""{"act":"open","app":"Spotify"}""", "ouvre Spotify"))
        assertEquals("previens moi", act(""""notify"""")); assertEquals("lis moi le message", act("""{"act":"read"}"""))
        assertEquals("mets le volume a 40", act("""{"act":"volume","level":40}""")); assertEquals("mets la sonnerie a 100", act("""{"act":"ring_volume"}"""))
        // Chaque action que l'IA peut choisir est une action que Guidâge sait faire
        for (a in listOf("notify", "read", "tell_time", "tell_date", "tell_battery", "music_on", "music_off", "sound_on", "sound_off", "vibrate", "quiet_on", "quiet_off", "torch_on", "torch_off"))
            assertTrue(a, RuleActions.parse(act("\"$a\""), { null }, { null }) != null)
    }

    /** La consigne envoyée ne cite que ce que le code sait lire. */
    @Test
    fun thePromptNamesExactlyWhatIsAccepted() {
        for (l in Lang.ALL) {
            language(l)
            val s = ReflexAi.system(now)
            assertTrue("Guidâge" in s); assertTrue(s.length < 6_000)
            for (w in listOf("time", "message", "word", "unknown_link", "missed_call", "notification", "app_opened", "battery_full", "battery_low", "battery_at", "charger_on", "charger_off", "headphones_on", "headphones_off", "bluetooth_on", "bluetooth_off", "wifi_on", "wifi_off", "silent", "morning",
                "remind", "say", "show_how", "notify", "read", "tell_time", "tell_date", "tell_battery", "open", "music_on", "music_off", "sound_on", "sound_off", "vibrate", "quiet_on", "quiet_off", "volume", "ring_volume", "torch_on", "torch_off")) assertTrue("${l.code} $w", Regex("\\b$w\\b").containsMatchIn(s))
            // Son exemple se lit
            val example = Regex("""\{"when":"time","hours":\["10:00"\].*\}""").find(s)!!.value
            assertEquals("${l.code} $example", setOf(1, 4), rule(example)!!.days)
        }
        language(Lang.FRENCH)
        assertTrue("vendredi 2027-01-01, 10:00" in ReflexAi.system(now))
        assertEquals("Phrase : « fais ça »\nTu as demandé : « Quand ? » Réponse : « le soir »", ReflexAi.prompt(Said("fais ça", listOf("Quand ?" to "le soir"))))
    }

    /** Un seul champ inconnu, une adresse ou un numéro inventé : rien n'est gardé. */
    @Test
    fun aDraftOutsideTheFrameIsRefusedWhole() {
        assertNull(read("")); assertNull(read("Bonjour")); assertNull(read("""{"when":"time"""")); assertNull("sans action", read("""{"when":"time"}"""))
        for (bad in listOf(
            """{"when":"time","hours":["08:00"],"repeat":true$todo}""", """{"when":"location"$todo}""", """{"when":"time","hours":["25:00"]$todo}""", """{"when":"time","hours":"08:00"$todo}""", """{"when":"time","days":[0]$todo}""", """{"when":"time","date":"2027-02-30"$todo}""",
            """{"when":"battery_low","level":120$todo}""", """{"when":"time","every":5$todo}""", """{"when":"time","step":90$todo}""", """{"when":"battery_full","do":[]}""", """{"when":"battery_full","do":["sms"]}""", """{"when":"battery_full","do":[{"act":"remind","text":"Boire","to":"Paul"}]}""",
            """{"when":"battery_full","do":["notify","torch_on","torch_off","vibrate"]}""", """{"when":"battery_full","do":["read"]}""", """{"when":"battery_full","do":[{"act":"volume","level":300}]}""",
            """{"when":"battery_full","do":[{"act":"say","text":"Va sur www.exemple.com"}]}""", """{"when":"battery_full","do":[{"act":"say","text":"Appelle le 08 99 12 34 56"}]}""", """{"when":"battery_full","do":[{"act":"remind","text":"${"a".repeat(200)}"}]}""",
            """{"ask":"Quand ?","choices":["1","2","3","4","5"]}""", """{"no":""}"""
        )) assertNull(bad, read(bad))
        // Ce que la personne a écrit elle-même peut revenir
        assertEquals("affiche:Appeler le 06 12 34 56 78", rule("""{"when":"time","do":[{"act":"remind","text":"Appeler le 06 12 34 56 78"}]}""", "rappelle-moi d'appeler le 0612345678")!!.actions.single())
    }

    /** Le numéro d'une personne reste sur le téléphone : il reprend sa place dans le brouillon. Celui d'un service peut partir. */
    @Test
    fun aPrivateNumberStaysOnThePhone() {
        val said = Said("le premier du mois, que je pense à appeler le 06 12 34 56 78", listOf("Quand ?" to "le matin, au 06 12 34 56 78"))
        assertEquals("Phrase : « le premier du mois, que je pense à appeler le [numéro caché] »\nTu as demandé : « Quand ? » Réponse : « le matin, au [numéro caché] »", ReflexAi.prompt(said))
        val draft = """{"when":"time","date":"01","do":[{"act":"remind","text":"Appeler le [numéro caché]"}]}"""
        assertEquals("affiche:Appeler le 06 12 34 56 78", rule(draft, said.phrase)!!.actions.single())
        assertNull("deux numéros : lequel ?", read(draft, "appeler le 06 12 34 56 78 ou le 06 98 76 54 32")); assertNull("aucun", read(draft, "appeler Paul"))
        assertTrue("3639" in ReflexAi.prompt(Said("que je pense à appeler le 3639 le lundi")))
    }

    /** Un nom vient de la phrase. Sinon la place reste vide, et c'est la personne qui choisit. */
    @Test
    fun aNameIsNeverInvented() {
        val asked = """{"when":"message","who":"%s","do":["notify"]}"""
        assertEquals("Hélène", rule(asked.format("Hélène"), "quand helene m'écrit")!!.param); assertEquals("", rule(asked.format("Sophie"), "quand ma fille m'écrit")!!.param)
        assertEquals(listOf(RuleActions.Blank.NAME), rule(asked.format("Sophie"), "quand ma fille m'écrit")!!.blanks)
        assertEquals("un bout de mot n'est pas un nom", "", rule(asked.format("Ann"), "quand Annabelle m'écrit")!!.param)
        assertEquals("Le Bon Coin", rule("""{"when":"app_opened","app":"Le Bon Coin","do":["notify"]}""", "quand j'ouvre leboncoin")!!.param)
        assertEquals(listOf(RuleActions.Blank.OPENED), rule("""{"when":"battery_full","do":[{"act":"open","app":"Spotify"}]}""", "ouvre ma musique")!!.blanks)
    }

    @Test
    fun daysHoursAndDates() {
        fun time(more: String) = rule("""{"when":"time"$more$todo}""")!!.let { "${it.date.ifEmpty { it.days.sorted().joinToString("") }} ${it.param}".trim() }
        assertEquals("14 10:00", time(""","hours":["10:00"],"days":[4,1]""")); assertEquals("tous les jours", "10:00", time(""","hours":["10:00"],"days":[1,2,3,4,5,6,7]"""))
        assertEquals("09:00 11:00 13:00", time(""","every":120,"from":"09:00","to":"13:00"""")); assertEquals("09:00 12:00 15:00 18:00", time(""","every":180"""))
        assertEquals("2027-03-12 10:00", time(""","date":"2027-03-12","hours":["10:00"]""")); assertEquals("03-12 10:00", time(""","date":"03-12","hours":["10:00"]""")); assertEquals("05 10:00", time(""","date":"05","hours":["10:00"]"""))
        assertEquals("un jour passé reste à choisir", "????-??-?? 10:00", time(""","date":"2026-03-12","hours":["10:00"]""")); assertEquals("????-??-?? 09:00", time(""","date":"2027-01-01","hours":["09:00"]"""))
        assertEquals("un jour sur deux, dès demain si l'heure est passée", "2027-01-02+2 08:00", time(""","step":2,"hours":["08:00"]""")); assertEquals("2027-01-01+2 20:00", time(""","step":2,"hours":["20:00"]"""))
        assertEquals("2027-01-04+14 19:00", time(""","step":14,"days":[1],"hours":["19:00"]""")); assertNull(read("""{"when":"time","step":2,"days":[1]$todo}"""))
        // Un réflexe peut se taire la nuit
        rule("""{"when":"message","who":"Paul","days":[6,7],"from":"09:00","to":"20:00","do":["read"]}""", "Paul")!!.let { assertEquals(setOf(6, 7), it.days); assertEquals("09:00" to "20:00", it.from to it.to) }
    }

    @Test
    fun questionsAndRefusals() {
        assertEquals(Reply.Question("Le matin ou le soir ?", listOf("Le matin", "Le soir")), read("Voici : {\"ask\":\"**Le matin** ou le soir ? 🙂\",\"choices\":[\"Le matin\",\"Le soir\",\"Le soir\"]}"))
        assertEquals(Reply.No("Je ne connais pas la météo."), read("""{"no":"Je ne connais pas la météo."}"""))
        // Ce qui s'en approche le plus, avec ce qui manque
        (read("""{"no":"Je ne peux pas répondre à ta place.","when":"message","who":"Paul","do":[{"act":"show_how","text":"répondre à Paul"}]}""", "quand Paul m'écrit, réponds-lui") as Reply.Draft).let {
            assertEquals("Je ne peux pas répondre à ta place.", it.note); assertEquals("montre:répondre à Paul", it.rule.actions.single())
        }
    }

    /** Un médicament ou un soin reste sur le téléphone. */
    @Test
    fun healthIsRecognised() {
        for (s in listOf("rappelle-moi mes cachets", "Ma piqûre du soir", "mes gouttes", "prendre ma tension", "take my pills", "my eye drops", "check my blood pressure")) assertTrue(s, ReflexAi.health(s))
        for (s in listOf("rappelle-moi la gym", "quand la batterie descend", "when the battery drops below 20%", "remind me of the trash")) assertFalse(s, ReflexAi.health(s))
    }
}
