package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun said(s: String) = Automations.read(s)?.let { r -> (listOf(r.kind.name, r.param, r.act.name) + if (r.act == Automations.Act.COMMAND) r.actions else emptyList()).filter { it.isNotEmpty() }.joinToString(" ") }

    @Test
    fun theOtherTriggers() {
        for ((s, want) in listOf(
            "Quand la batterie arrive à 80 %, préviens-moi" to "BATTERY_ABOVE 80 NOTIFY", "Quand la batterie est à 15 %, préviens-moi" to "BATTERY_LOW 15 NOTIFY", "Quand je débranche mon casque, coupe la musique" to "HEADPHONES_OFF COMMAND coupe la musique",
            "Quand je débranche le téléphone, dis-moi l'heure" to "CHARGER_OFF COMMAND dis moi l heure", "Quand je sors de la voiture, remets le son" to "BLUETOOTH_OFF voiture COMMAND remets le son", "Quand j'ai un appel manqué de Paul, préviens-moi" to "MISSED_CALL paul NOTIFY",
            "Préviens-moi quand j'ai un appel manqué" to "MISSED_CALL NOTIFY", "Quand un inconnu m'envoie un lien, préviens-moi" to "UNKNOWN_LINK NOTIFY", "Quand un message contient urgent, lis-moi le message" to "KEYWORD urgent READ",
            "Quand j'ouvre WhatsApp, mets le volume à 80" to "APP_OPENED whatsapp COMMAND mets le volume a 80", "Quand le téléphone est en silencieux, préviens-moi" to "SILENT NOTIFY", "Quand je déverrouille mon téléphone le matin, dis-moi la date" to "UNLOCK COMMAND dis moi la date",
            "Tous les dimanches à 18 h, montre-moi comment appeler Paul en vidéo" to "TIME 18:00 COMMAND montre:appeler Paul en vidéo", "Tous les matins à 8 h, mets la sonnerie à fond" to "TIME 08:00 COMMAND mets la sonnerie a fond",
            "Tous les jours à 8 h, préviens-moi de prendre mes gouttes" to "TIME 08:00 COMMAND affiche:Prendre mes gouttes",
            "Quand un message parle d'un colis, dis-moi de ne pas toucher au lien" to "KEYWORD colis COMMAND dis:Ne pas toucher au lien", "Quand un message parle de la livraison, préviens-moi" to "KEYWORD livraison NOTIFY", "Quand un SMS contient le mot urgent, préviens-moi" to "KEYWORD urgent NOTIFY",
            "Quand la sonnerie est coupée, préviens-moi" to "SILENT NOTIFY", "Si mon téléphone ne sonne plus, préviens-moi" to "SILENT NOTIFY", "Quand le son est coupé, préviens-moi" to "SILENT NOTIFY",
            "Préviens-moi si un inconnu m'envoie un lien" to "UNKNOWN_LINK NOTIFY", "Dis-moi si la batterie est faible" to "BATTERY_LOW 20 NOTIFY", "Lis-moi le message si Paul m'écrit" to "MESSAGE_FROM paul READ", "Préviens-moi s'il y a un appel manqué de Marie" to "MISSED_CALL marie NOTIFY",
            "Dès qu'un inconnu m'envoie un lien, préviens-moi" to "UNKNOWN_LINK NOTIFY", "Rappelle-moi de fermer la porte si je quitte la maison" to "WIFI_OFF COMMAND affiche:Fermer la porte"
        )) assertEquals(s, want, said(s))
    }

    /** Ce qui se dit ou s'affiche garde ses accents et ses majuscules. */
    @Test
    fun theWordsStayAsWritten() {
        assertEquals("TIME 09:00 COMMAND affiche:Appeler Hélène à l'hôpital", said("Rappelle-moi d'appeler Hélène à l'hôpital tous les lundis à 9 h"))
        assertEquals("HEADPHONES COMMAND dis:Ton casque est prêt", said("Quand je branche mon casque, dis-moi que ton casque est prêt")); assertEquals("HEADPHONES COMMAND ouvre Spotify", said("Quand je branche mon casque, ouvre Spotify"))
        val r = Automations.read("Tous les jours à 8 h et 20 h, rappelle-moi de prendre mes gouttes")!!
        assertEquals("Tous les jours à 8\u00A0h et 20\u00A0h, je te le rappelle en grand : « Prendre mes gouttes ».", Automations.describe(r))
    }

    /** Plusieurs actions se suivent, mais un texte à rappeler ne se coupe pas. */
    @Test
    fun severalActions() {
        assertEquals(listOf("coupe la musique", "allume la lampe"), Automations.read("Quand je débranche mon casque, coupe la musique puis allume la lampe")!!.actions)
        assertEquals(listOf("mets le silencieux", "eteins la lampe"), Automations.read("Tous les soirs à 22 h, mets le silencieux et éteins la lampe")!!.actions)
        assertEquals(listOf("affiche:Prendre mes clés et ouvre la fenêtre"), Automations.read("Tous les jours à 8 h, rappelle-moi de prendre mes clés et ouvre la fenêtre")!!.actions)
    }

    /** Un rappel peut manquer : pour se réveiller, c'est l'horloge du téléphone que Guidâge montre. */
    @Test
    fun anAlarmClockIsSafer() {
        for (s in listOf("Réveille-moi à 7 h", "Tous les matins, peux-tu me réveiller à 7 h ?", "Mets un réveil à 7 h", "Wake me up at 7", "Set an alarm for 7 am")) assertTrue(s, Automations.wakes(s))
        for (s in listOf("Quand je me réveille, dis-moi la date", "Rappelle-moi d'acheter un réveil demain à 10 h", "When I wake up, tell me the date")) assertFalse(s, Automations.wakes(s))
    }

    @Test
    fun itIsKeptWhole() {
        val r = Automations.Rule(5, "…", Automations.Kind.APP_OPENED, "WhatsApp", Automations.Act.COMMAND, "mets le volume a 80", days = setOf(6, 7), from = "22:00", to = "07:00", more = listOf("dis:Bonjour"))
        assertEquals(r, Automations.fromJson(Automations.toJson(r)))
        assertEquals("Quand tu ouvres WhatsApp, seulement le samedi et le dimanche, entre 22\u00A0h et 7\u00A0h, je mets le volume à 80\u00A0% et je dis : « Bonjour ».", Automations.describe(r))
        // Un réflexe d'avant la 2.3
        Automations.fromJson(org.json.JSONObject("""{"id":1,"phrase":"p","kind":"TIME","param":"08:30","act":"COMMAND","command":"dis moi la date","enabled":true}"""))!!.let { assertEquals("Tous les jours à 8\u00A0h\u00A030, je te dis la date.", Automations.describe(it)) }
    }

    @Test
    fun idsNeverRepeat() {
        assertEquals(1000L, Automations.nextId(1000L, emptyList()))
        assertEquals(1001L, Automations.nextId(1000L, listOf(1000L)))
        assertEquals(1006L, Automations.nextId(1000L, listOf(5L, 1005L)))
        assertEquals(2000L, Automations.nextId(2000L, listOf(1005L)))
    }
}
