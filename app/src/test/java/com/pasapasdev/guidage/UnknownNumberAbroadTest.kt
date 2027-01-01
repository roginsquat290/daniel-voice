package com.pasapasdev.guidage

import com.pasapasdev.guidage.UnknownNumber.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * « À qui est ce numéro ? » en anglais, ou dans un autre pays que la France. Les numéros viennent des plages réservées aux films et aux
 * exemples : ils ne sont à personne.
 */
class UnknownNumberAbroadTest {

    @After fun france() { Lang.now = Lang.FRENCH; Lang.phone = Lang.FRENCH; Lang.country = "FR"; Lang.locale = Locale.FRANCE }

    private fun at(country: String, tongue: Lang.Tongue = Lang.ENGLISH) { Lang.now = tongue; Lang.phone = tongue; Lang.country = country; Lang.locale = Locale.forLanguageTag(tongue.tag) }
    private fun kinds(vararg numbers: String) = numbers.map { UnknownNumber.about(it).kind }

    @Test
    fun theFirstDigitsSayWhatTheyMeanInEachCountry() {
        at("US"); assertEquals(listOf(Kind.EMERGENCY, Kind.FREE, Kind.PAID, Kind.FIXED, Kind.SHORT, Kind.UNKNOWN), kinds("911", "800 555 0199", "900-555-0199", "(212) 555-0123", "55512", "5"))
        at("GB"); assertEquals(listOf(Kind.EMERGENCY, Kind.EMERGENCY, Kind.FREE, Kind.PAID, Kind.PAID, Kind.MOBILE, Kind.FIXED), kinds("999", "112", "0808 157 0192", "0909 879 0123", "0845 464 6000", "07400 123456", "020 7946 0018"))
        at("AU"); assertEquals(listOf(Kind.EMERGENCY, Kind.FREE, Kind.PAID, Kind.MOBILE), kinds("000", "1800 975 707", "1900 654 321", "0491 570 006"))
        at("BE", Lang.FRENCH); assertEquals(listOf(Kind.EMERGENCY, Kind.FREE, Kind.MOBILE), kinds("112", "0800 12 345", "0475 12 34 56"))
        // Un pays que le fichier ne connaît pas : rien n'est inventé
        at("XX"); assertEquals(listOf(Kind.FIXED, Kind.SHORT), kinds("5551234567", "911"))
    }

    @Test
    fun theSameNumberIsWrittenTheSameWay() {
        at("US"); assertEquals("2125550123", UnknownNumber.digits("+1 (212) 555-0123")); assertEquals("212 555 0123", UnknownNumber.shown("2125550123"))
        at("GB"); assertEquals("02079460018", UnknownNumber.digits("+44 (0)20 7946 0018")); assertEquals("02079460018", UnknownNumber.digits("0044 20 7946 0018"))
        assertEquals("un chiffre ne reste pas seul", "074 001 234 56", UnknownNumber.shown("07400123456"))
        at("GB"); UnknownNumber.about("+33 6 39 98 12 34").let { assertEquals(Kind.FOREIGN, it.kind); assertEquals("A foreign number: France", it.title) }
        at("FR"); UnknownNumber.about("+44 20 7946 0018").let { assertEquals(Kind.FOREIGN, it.kind); assertEquals("A foreign number: United Kingdom", it.title) }
    }

    @Test
    fun theQuestionIsUnderstoodInEnglish() {
        at("US")
        mapOf(
            "who called me from (212) 555-0123?" to "2125550123", "whose number is 212-555-0123" to "2125550123", "is 212 555 0123 a scam?" to "2125550123", "212-555-0123" to "2125550123", "what country is +44 20 7946 0018" to "+442079460018",
            "who is this number?" to null, "whose phone number is this" to null, "how do I find out who called me" to null
        ).forEach { (q, n) -> assertNotNull("« $q »", UnknownNumber.asked(q)); assertEquals("« $q »", n, UnknownNumber.asked(q)!!.number) }
        for (q in listOf("call 212-555-0123", "send a message to 212-555-0123", "how do I send a photo", "block a number", "save 212 555 0123 in my contacts")) assertNull("« $q »", UnknownNumber.asked(q))
        // Un téléphone réglé en anglais, en France : les numéros sont français
        at("FR"); assertEquals("0756789012", UnknownNumber.asked("who called me from 07 56 78 90 12?")?.number)
        assertEquals("A French cell phone", UnknownNumber.about("0756789012").title)
    }

    /** Le numéro d'une personne ne part jamais à l'IA, où que l'on soit. Celui d'un service, oui. */
    @Test
    fun aPersonsNumberIsHiddenEverywhere() {
        at("US")
        assertEquals("who called me from [hidden number]?", UnknownNumber.hide("who called me from (212) 555-0123?").replace("from[", "from ["))
        assertTrue("800 555 0199" in UnknownNumber.hide("is 800 555 0199 a scam?"))
        for (c in listOf("US", "GB", "AU", "CA", "IE", "IN", "BE", "CH", "DE", "MA", "XX")) { at(c); assertFalse(c, UnknownNumber.about("+33639981234").kind.named); assertFalse(c, "98 12 34" in UnknownNumber.hide("who is +33 6 39 98 12 34")) }
    }

    /** Ce qui est dit l'est dans la langue choisie. */
    @Test
    fun nothingIsSaidInFrench() {
        for (c in listOf("FR", "US", "GB", "CA", "XX")) {
            at(c)
            for (n in listOf("911", "112", "15", "0639981234", "0162000000", "0800555019", "0899000000", "3949", "118218", "+442079460018", "+225 01 23 45 67 89", "+8816 000 0000", "800 555 0199", "900 555 0199", "12345", "1")) {
                val i = UnknownNumber.about(n)
                (listOf(i.title, i.why) + i.tips).forEach { assertFalse("$c $n : $it", Regex("\\b(numéro|le|la|les|une?|appel|gratuit|ne|pas|pays|téléphone)\\b").containsMatchIn(it.lowercase())) }
            }
        }
    }
}
