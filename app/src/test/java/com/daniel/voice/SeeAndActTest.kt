package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class SeeAndActTest {

    private fun cal(ms: Long) = Calendar.getInstance().apply { timeInMillis = ms }

    @Test
    fun allDayEventEndsNextDay() {
        val p = SeeAndAct.parseJson("""{"type":"event","title":"Brocante","date":"2027-05-01","time":null}""")!!
        assertTrue(p.allDay)
        assertEquals(24 * 3_600_000L, SeeAndAct.endTime(p) - p.start)
        val t = SeeAndAct.parseJson("""{"type":"event","title":"Concert","date":"2027-05-01","time":"20:00"}""")!!
        assertEquals(2 * 3_600_000L, SeeAndAct.endTime(t) - t.start)
    }

    @Test
    fun aiEventWithDateAndTime() {
        val p = SeeAndAct.parseJson("""{"type":"event","title":"Concert de jazz","date":"2027-03-14","time":"20:30","place":"Le Zénith",
            "question":"Je vois un concert le 14 mars à 20 h 30. Je l'ajoute à ton agenda ?"}""")!!
        assertEquals(SeeAndAct.Kind.EVENT, p.kind)
        val c = cal(p.start)
        assertEquals(2027, c.get(Calendar.YEAR)); assertEquals(Calendar.MARCH, c.get(Calendar.MONTH)); assertEquals(14, c.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, c.get(Calendar.HOUR_OF_DAY)); assertEquals(30, c.get(Calendar.MINUTE))
        assertFalse(p.allDay)
        assertEquals("Le Zénith", p.place)
    }

    @Test
    fun aiReminderDefaultsToNineAndContactNeedsDetails() {
        val r = SeeAndAct.parseJson("""{"type":"reminder","title":"Payer la facture EDF","date":"2027-01-05","time":null,"note":"82 euros"}""")!!
        assertEquals(9, cal(r.start).get(Calendar.HOUR_OF_DAY))
        assertTrue(r.question.contains("rappel"))
        assertNull(SeeAndAct.parseJson("""{"type":"contact","title":"Carte"}"""))
        val c = SeeAndAct.parseJson("""{"type":"contact","title":"Paul Martin","name":"Paul Martin","phone":"06 00 00 00 00"}""")!!
        assertEquals("Paul Martin", c.name)
        // Rien à faire, ou événement sans date : pas de proposition
        assertNull(SeeAndAct.parseJson("""{"type":"none"}"""))
        assertNull(SeeAndAct.parseJson("""{"type":"event","title":"Concert","date":null}"""))
        assertNull(SeeAndAct.parseJson("pas du json"))
    }

    @Test
    fun rulesWithoutAi() {
        val now = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 21, 12, 0) }.timeInMillis
        val card = SeeAndAct.fromText("Paul Martin\nArchitecte\n06 12 34 56 78\npaul.martin@exemple.fr", now)!!
        assertEquals(SeeAndAct.Kind.CONTACT, card.kind)
        assertEquals("Paul Martin", card.name); assertEquals("paul.martin@exemple.fr", card.email); assertNotNull(card.phone)
        val poster = SeeAndAct.fromText("Festival d'hiver\nSamedi 14 mars à 20h30\nSalle des fêtes", now)!!
        assertEquals(SeeAndAct.Kind.EVENT, poster.kind)
        val c = cal(poster.start)
        assertEquals(2027, c.get(Calendar.YEAR)) // le 14 mars est passé cette année : l'an prochain
        assertEquals(20, c.get(Calendar.HOUR_OF_DAY)); assertEquals(30, c.get(Calendar.MINUTE))
        assertEquals("Festival d'hiver", poster.title)
        assertNull(SeeAndAct.fromText("Bonjour à tous", now))
    }

    @Test
    fun yesAnswers() {
        assertTrue(SeeAndAct.isYes("Oui"))
        assertTrue(SeeAndAct.isYes("vas-y"))
        assertTrue(SeeAndAct.isYes("d'accord"))
        assertFalse(SeeAndAct.isYes("non merci"))
    }
}
