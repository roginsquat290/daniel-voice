package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomationsTest {

    private fun p(s: String) = Automations.parse(TextUtil.norm(s).replace("'", " "))

    @Test
    fun conditionsAreUnderstood() {
        p("quand la batterie est pleine, préviens-moi")!!.let {
            assertEquals(Automations.Kind.BATTERY_FULL, it.kind); assertEquals(Automations.Act.NOTIFY, it.act)
        }
        p("quand la batterie passe sous 15 %, active l'économiseur de batterie")!!.let {
            assertEquals(Automations.Kind.BATTERY_LOW, it.kind); assertEquals("15", it.param)
            assertEquals(Automations.Act.COMMAND, it.act); assertEquals("active l economiseur de batterie", it.command)
        }
        p("quand Paul m'écrit, lis-moi son message")!!.let {
            assertEquals(Automations.Kind.MESSAGE_FROM, it.kind); assertEquals("paul", it.param); assertEquals(Automations.Act.READ, it.act)
        }
        p("quand je branche mon casque mets de la musique puis monte le son")!!.let {
            assertEquals(Automations.Kind.HEADPHONES, it.kind); assertEquals("mets de la musique puis monte le son", it.command)
        }
        p("dès que je monte dans la voiture, lance Waze")!!.let { assertEquals(Automations.Kind.BLUETOOTH, it.kind) }
        p("quand je débranche le téléphone, dis-moi")!!.let { assertEquals(Automations.Kind.CHARGER_OFF, it.kind) }
        p("tous les jours à 8 heures 30, dis-moi la date")!!.let {
            assertEquals(Automations.Kind.TIME, it.kind); assertEquals("08:30", it.param); assertEquals("dis moi la date", it.command)
        }
    }

    @Test
    fun notAutomations() {
        assertNull(p("quelle heure est-il"))
        assertNull(p("quand la batterie est pleine"))
        assertNull(p("ouvre whatsapp"))
        assertNull(p("quand je branche mon casque, lis-moi son message"))
    }

    @Test
    fun wordingAndSender() {
        val r = p("quand la batterie est pleine, préviens-moi")!!
        assertEquals("Quand la batterie est pleine, je te préviens.", Automations.describe(r))
        assertEquals("tous les jours à 8\u00A0h\u00A030", Automations.whenText(p("tous les jours à 8h30 dis moi la date")!!))
        assertEquals("Il est 7\u00A0heures.", Automations.notifyText(p("chaque matin à 7 heures, préviens-moi")!!))
        assertTrue(Automations.matchesSender("paul", "Paul Martin : tu viens ce soir ?"))
        assertTrue(!Automations.matchesSender("paul", "Pauline : coucou"))
    }

    @Test
    fun senderNameStopsBeforeTheAction() {
        p("quand je reçois un sms de Paul lis moi le message")!!.let {
            assertEquals(Automations.Kind.MESSAGE_FROM, it.kind); assertEquals("paul", it.param); assertEquals(Automations.Act.READ, it.act)
        }
        p("quand je reçois un message de Marie Claire préviens moi")!!.let { assertEquals("marie claire", it.param) }
        p("quand j'ai un sms de maman dis moi qui écrit")!!.let { assertEquals("maman", it.param) }
        p("quand je reçois une notification de whatsapp lis la moi")!!.let { assertEquals("whatsapp", it.param) }
    }

    @Test
    fun idsNeverRepeat() {
        assertEquals(1000L, Automations.nextId(1000L, emptyList()))
        assertEquals(1001L, Automations.nextId(1000L, listOf(1000L)))
        assertEquals(1006L, Automations.nextId(1000L, listOf(5L, 1005L)))
        assertEquals(2000L, Automations.nextId(2000L, listOf(1005L)))
    }
}
