package com.daniel.voice

import com.daniel.voice.BargeIn.Companion.grammar
import com.daniel.voice.BargeIn.Companion.worth
import com.daniel.voice.BargeIn.Heard
import com.daniel.voice.BargeIn.Judge
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Couper la parole à Daniel : quand il se tait, ce qu'il comprend ensuite, et quand il reprend tout seul. */
class BargeInTest {

    private val his = 1000f
    private val room = 50f

    /** Daniel lit depuis deux secondes, avec une petite pause entre deux phrases ; personne n'a parlé. */
    private fun reading() = Judge("daniel").apply { repeat(20) { assertNull(next("vous avez déposé", false, if (it in 8..11) room else his)) } }

    private fun Judge.hear(text: String, times: Int, level: Float): Heard? {
        repeat(times) { next(text, false, level)?.let { return it } }
        return null
    }

    @Test
    fun theNameMustLastThreeTenthsOfASecond() {
        val j = reading()
        assertNull(j.next("vous avez daniel", false, his))
        assertNull(j.next("vous avez daniel", false, his))
        assertNull("la reconnaissance s'est corrigée", j.next("vous avez déposé", false, his))
        assertTrue(j.idle)
        assertNull(j.hear("vous avez daniel", 2, his))
        assertEquals(Heard.NAME, j.next("vous avez daniel", false, his))
        assertFalse(j.idle)
    }

    @Test
    fun anOrderSaidInOneBreathStopsHim() {
        assertEquals(Heard.STOP, reading().hear("déposé votre daniel stop", 3, 2 * his))
        assertEquals("un mot du texte, avant le nom, n'est pas un ordre", Heard.NAME, reading().hear("il faut arrête daniel", 3, his))
        val j = reading()
        assertEquals(Heard.NAME, j.hear("déposé daniel", 3, 2 * his))
        assertNull(j.hear("déposé daniel", 3, 2 * his))
        assertEquals("l'ordre arrive une fois Daniel silencieux", Heard.STOP, j.hear("déposé daniel tais toi", 1, 2 * his))
    }

    @Test
    fun onceSilentTheOrderMayComeAlone() {
        val j = reading()
        assertEquals(Heard.NAME, j.hear("daniel", 3, his))
        assertNull(j.next("daniel", true, room))
        assertEquals(Heard.SLOWER, j.next("plus lentement", false, 2 * his))
        assertEquals(Heard.LOUDER, reading().hear("vous daniel plus fort", 3, his))
        assertEquals(Heard.AGAIN, reading().hear("daniel répète", 3, his))
    }

    @Test
    fun aFalseAlarmLetsHimGoOn() {
        val j = reading()
        assertEquals(Heard.NAME, j.hear("la danielle daniel", 3, his))
        assertEquals("personne n'a parlé : il reprend sa phrase", Heard.NOBODY, j.hear("la danielle daniel", 20, room))
    }

    @Test
    fun aCallWithoutAnOrderIsACall() {
        val spoke = reading()
        assertEquals(Heard.NAME, spoke.hear("daniel", 3, his))
        assertEquals("une voix continue après le silence", Heard.CALL, spoke.hear("daniel quelle heure est il", 20, his))
        val shouted = reading()
        assertEquals("le nom seul, dit bien plus fort que Daniel", Heard.NAME, shouted.hear("daniel", 3, 3 * his))
        assertEquals(Heard.CALL, shouted.hear("daniel", 20, room))
    }

    @Test
    fun whatHeIsSayingIsNotTakenForAnOrder() {
        val g = JSONArray(grammar("daniel", "Madame, il reste 340 euros. N’arrêtez pas !")).let { a -> List(a.length()) { a.getString(it) } }
        assertTrue("$g", listOf("madame", "il reste euros", "n'arrêtez pas", "trois", "daniel", "daniel stop", "daniel plus lentement", "[unk]").all { it in g })
        assertTrue("les ordres pèsent plus que le texte", g.count { it == "daniel stop" } > g.count { it == "madame" })
        assertTrue(g.none { it.isBlank() || it.contains(Regex("[0-9.,!]")) })
        assertFalse("pas de nombre écrit : pas de mots en trop", "trois" in grammar("daniel", "Madame, bonjour."))
    }

    @Test
    fun onlyLongTextsThatDoNotSayTheName() {
        val long = "Vous avez déposé votre déclaration de revenus et il reste à payer une petite somme. ".repeat(3)
        assertTrue(worth(long, "daniel"))
        assertFalse("trop court pour en avoir le temps", worth("Il est dix heures.", "daniel"))
        assertFalse("il se couperait lui-même", worth("$long Bonjour Daniel.", "daniel"))
        assertFalse(worth("$long Danièle a appelé.", "danièle"))
        assertFalse(worth(long, ""))
    }

    // ------------------------------------------------------------------ le texte lu

    @Test
    fun aLongTextIsCutAtASentenceAndSaysSo() {
        assertEquals("Court.", TextUtil.upTo("Court.", 100))
        val t = "Une phrase entière. ".repeat(20).trim()
        val cut = TextUtil.upTo(t, 210)
        assertTrue(cut, cut.endsWith("Une phrase entière. Il y a encore du texte : je m'arrête là."))
        assertTrue(cut.length < 280)
        assertTrue("sans ponctuation, on coupe entre deux mots", TextUtil.upTo("mot ".repeat(100), 50).startsWith("mot mot"))
        assertEquals("Mairie de Lyon. 12 rue des Lilas. Bonjour, voici la suite.", TextUtil.aloud("Mairie de Lyon\n\n12 rue\ndes Lilas\n\n\nBonjour, voici\nla suite."))
        assertEquals("", TextUtil.aloud(" \n\n "))
    }
}
