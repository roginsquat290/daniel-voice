package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class LetterExplainerTest {

    /** Les numéros ne servent pas à expliquer : ils ne partent jamais. Les montants et les dates restent. */
    @Test
    fun personalNumbersAreHidden() {
        val t = "IBAN FR76 3000 6000 0112 3456 7890 189, carte 4970 1234 5678 9012, sécurité sociale 1 85 05 78 006 084 36, " +
            "tél. 06 12 34 56 78, client 1234567890, paul@exemple.fr. Payez 82,40 € avant le 12/03/2027."
        val r = LetterExplainer.redact(t)
        listOf("3000 6000", "4970", "006 084", "12 34 56", "1234567890", "paul@").forEach { assertTrue("$it dans $r", it !in r) }
        assertTrue(r, "82,40 €" in r && "12/03/2027" in r)
    }

    private fun ms(y: Int, m: Int, d: Int, h: Int = 12) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis

    @Test
    fun explanationIsSpokenSimply() {
        val e = LetterExplainer.parse("""{"from":"Les impôts","summary":"Tu dois encore 82 euros d'impôt sur le revenu.","todo":"Payer en ligne sur impots.gouv.fr","deadline":"2027-02-15","amount":"82 euros","scam":false}""")!!
        val s = LetterExplainer.speech(e)
        assertTrue(s.startsWith("Ce courrier vient de Les impôts. Tu dois encore 82 euros"))
        assertTrue(s.contains("Ce que tu dois faire : Payer en ligne sur impots.gouv.fr, avant le lundi 15 février."))
        assertTrue(s.endsWith("Montant : 82 euros."))
    }

    @Test
    fun reminderThreeDaysBeforeDeadline() {
        val e = LetterExplainer.parse("""{"from":"EDF","summary":"Facture de janvier.","todo":"Payer la facture","deadline":"2027-02-15","amount":null,"scam":false}""")!!
        val p = LetterExplainer.reminder(e, now = ms(2027, 1, 1))!!
        val c = Calendar.getInstance().apply { timeInMillis = p.start }
        assertEquals(12, c.get(Calendar.DAY_OF_MONTH)); assertEquals(9, c.get(Calendar.HOUR_OF_DAY))
        assertEquals("Payer la facture (EDF)", p.title)
        // Échéance passée, rien à faire ou arnaque : pas de rappel
        assertNull(LetterExplainer.reminder(e, now = ms(2027, 3, 1)))
        assertNull(LetterExplainer.reminder(e.copy(todo = ""), now = ms(2027, 1, 1)))
        assertNull(LetterExplainer.reminder(e.copy(scam = true), now = ms(2027, 1, 1)))
    }

    @Test
    fun badJsonIsIgnored() {
        assertNull(LetterExplainer.parse("pas de json"))
        assertNull(LetterExplainer.parse("""{"from":"x"}"""))
    }
}
