package com.pasapasdev.guidage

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

    /** « Tous les soirs à 8 heures » est à 20 heures. « À 1 heure » reste la nuit. */
    @Test
    fun theEveningIsTheEvening() {
        for ((s, hour) in listOf(
            "tous les soirs à 8 heures, active Ne pas déranger" to "20:00", "chaque soir à 10 h 30, coupe le son" to "22:30", "tous les jours à 8 heures du soir, coupe le son" to "20:00", "tous les matins à 8 heures, remets le son" to "08:00",
            "tous les soirs à 1 heure, coupe le son" to "01:00", "tous les soirs à 21 h, coupe le son" to "21:00", "tous les jours à 8 heures, remets le son" to "08:00"
        )) assertEquals(s, hour, p(s)?.param)
    }

    /** Un message arrive sous un nom : « ma fille » n'en est pas un. */
    @Test
    fun aRelativeHasANameInThePhone() {
        for ((s, unnamed) in listOf("quand ma fille m'écrit, lis-moi son message" to true, "quand mon petit-fils m'écrit, préviens-moi" to true, "quand quelqu'un m'écrit, préviens-moi" to true, "quand Marie m'écrit, préviens-moi" to false, "quand la batterie est pleine, préviens-moi" to false))
            assertEquals(s, unnamed, Automations.unnamed(p(s)!!))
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
        assertEquals("Tous les jours à 8\u00A0h\u00A030", Automations.whenText(p("tous les jours à 8h30 dis moi la date")!!))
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

    /** « Mon petit-fils » compte trois mots, avec ou sans virgule. */
    @Test
    fun familyNamesAreLong() {
        fun said(s: String) = Automations.read(s)?.let { "${it.param} ${it.act} ${it.command}".trim() }
        for (s in listOf("Quand mon petit-fils m'écrit, lis-moi son message", "Quand je reçois un message de mon petit-fils, lis-moi le message", "quand je reçois un message de mon petit-fils lis-moi le message", "Quand mon petit-fils m'envoie un message, lis-moi le message"))
            assertEquals(s, "mon petit fils READ", said(s))
        assertEquals("ma petite fille NOTIFY", said("Quand ma petite-fille m'envoie une photo, préviens-moi"))
        assertEquals("mon arriere petit fils NOTIFY", said("quand j'ai un SMS de mon arrière-petit-fils préviens-moi"))
        assertEquals("jean pierre martin NOTIFY", said("Quand Jean-Pierre Martin m'écrit, préviens-moi"))
        assertEquals("la virgule finit le nom", "paul COMMAND vibre", said("Quand je reçois un message de Paul, vibre"))
        assertEquals("paul COMMAND remets le son", said("quand je reçois un message de Paul remets le son"))
        assertEquals("мария NOTIFY", said("Quand Мария m'écrit, préviens-moi"))
    }

    @Test
    fun idsNeverRepeat() {
        assertEquals(1000L, Automations.nextId(1000L, emptyList()))
        assertEquals(1001L, Automations.nextId(1000L, listOf(1000L)))
        assertEquals(1006L, Automations.nextId(1000L, listOf(5L, 1005L)))
        assertEquals(2000L, Automations.nextId(2000L, listOf(1005L)))
    }
}
