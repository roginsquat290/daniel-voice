package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MissionsTest {

    private fun n(s: String) = TextUtil.norm(s).replace("'", " ").replace(Regex("\\s+"), " ").trim()

    @Test
    fun explicitMissionRequestsAreRecognised() {
        assertEquals("Retrouver mes factures du mois", Missions.request("occupe-toi de retrouver mes factures du mois"))
        assertEquals("Regarde mes mails puis ajoute les rendez-vous", Missions.request("Mission : regarde mes mails puis ajoute les rendez-vous"))
        assertEquals("Trier mes photos de vacances", Missions.request("prends ton temps pour trier mes photos de vacances"))
        assertEquals("Prépare la liste de courses", Missions.request("en arrière-plan, prépare la liste de courses"))
        assertNull(Missions.request("occupe-toi bien"))
        assertNull(Missions.request("ouvre WhatsApp"))
    }

    @Test
    fun longRequestsBecomeMissionsButNeverRiskyOnes() {
        assertTrue(Missions.looksLikeMission(n("retrouve mes factures du mois et fais-m'en un récapitulatif")))
        assertTrue(Missions.looksLikeMission(n("regarde tous mes mails de la semaine et fais-moi la liste des rendez-vous")))
        assertFalse(Missions.looksLikeMission(n("supprime toutes mes photos floues de la semaine")))
        assertFalse(Missions.looksLikeMission(n("ouvre WhatsApp")))
    }

    @Test
    fun journalAndStatusPhrases() {
        assertTrue(Missions.isJournalRequest(n("journal des missions")))
        assertTrue(Missions.isJournalRequest(n("montre-moi mes missions")))
        assertTrue(Missions.isJournalRequest(n("qu'est-ce que tu as fait ?").trimEnd('?', ' ')))
        assertTrue(Missions.isStatusRequest(n("où en es-tu")))
        assertTrue(Missions.isStatusRequest(n("où en est la mission")))
        assertFalse(Missions.isStatusRequest(n("ouvre le journal")))
    }

    @Test
    fun verdictParsing() {
        val v = Missions.parseVerdict("```json\n{\"ok\": false, \"missing\": \"il reste la facture EDF\", \"report\": \"3 factures\"}\n```")!!
        assertFalse(v.ok); assertEquals("il reste la facture EDF", v.missing); assertEquals("3 factures", v.report)
        assertTrue(Missions.parseVerdict("Voici : {\"ok\":true,\"report\":\"Fait\"}")!!.ok)
        assertNull(Missions.parseVerdict("pas de json"))
    }

    @Test
    fun journalRoundTrip() {
        val m = Missions.Mission(42, "Récapitulatif des factures", true, 1000, 5000, Missions.Status.DONE)
        m.plan += listOf("Ouvrir Gmail", "Noter les montants")
        m.notes += "EDF 84,20 euros"
        m.steps += Missions.Step(2000, "J'ouvre Gmail")
        m.steps += Missions.Step(3000, "Je touche « Rechercher »", ok = false)
        m.report = "Une facture"; m.verified = true
        val back = Missions.decodeAll(Missions.encodeAll(listOf(m))).single()
        assertEquals(m.copy(), back)
        assertNull(Missions.decodeAll(Missions.encodeAll(listOf(m.copy(verified = null)))).single().verified)
        assertTrue(Missions.decodeAll("pas du json").isEmpty())
    }

    /** Ce qui a engagé l'utilisateur se retrouve d'un coup d'œil ; un journal ancien ne prétend rien. */
    @Test
    fun theJournalListsWhatWasAgreed() {
        val m = Missions.Mission(1, "Ranger mes mails", true, 0, 1000, Missions.Status.DONE)
        assertEquals(listOf("Aucun envoi, paiement ni suppression repéré."), Missions.actLines(m))
        assertTrue("trop tôt pour le dire", Missions.actLines(m.copy(status = Missions.Status.RUNNING)).isEmpty())
        m.acts!! += listOf("Suppression, dans Gmail", "Envoi à Paul Martin, dans WhatsApp : « J'arrive »", "Suppression, dans Gmail")
        val back = Missions.decode(Missions.encode(m))
        assertEquals(m, back)
        assertEquals(listOf("Suppression, dans Gmail (2 fois)", "Envoi à Paul Martin, dans WhatsApp : « J'arrive »"), Missions.actLines(back))
        val old = Missions.decode(Missions.encode(m).apply { remove("acts") })
        assertNull(old.acts); assertTrue(Missions.actLines(old).isEmpty())
    }

    @Test
    fun texts() {
        val m = Missions.Mission(1, "Faire le point", true, 0, 125_000, Missions.Status.DONE, verified = true)
        assertEquals("2 min 5 s", Missions.duration(m))
        assertEquals("Relue par Daniel", Missions.checkText(m))
        assertTrue(Missions.statusSpeech(null).startsWith("Aucune mission en cours"))
        val running = Missions.Mission(2, "Trier", true, System.currentTimeMillis())
        running.steps += Missions.Step(0, "J'ouvre Photos")
        assertTrue(Missions.statusSpeech(running).contains("J'ouvre Photos"))
    }

    @Test
    fun durationOmitsZeroSecondsAndMinutes() {
        fun d(seconds: Long) = Missions.duration(Missions.Mission(1, "x y", true, 1_000, 1_000 + seconds * 1_000))
        assertEquals("45 s", d(45))
        assertEquals("5 min", d(300))
        assertEquals("5 min 1 s", d(301))
        assertEquals("1 h", d(3600))
        assertEquals("1 h", d(3659))
        assertEquals("1 h 2 min", d(3720))
    }

    @Test
    fun missionPromptMentionsTheSafetyRules() {
        assertTrue(AiAgent.MISSION_ADDON.contains("ask_user"))
        assertTrue(AiAgent.MISSION_ADDON.contains("\"plan\""))
        assertTrue(Missions.VERIFY_SYSTEM.contains("\"ok\""))
    }

    @Test
    fun notificationIdsDoNotCollideForCloseOrDistantMissions() {
        val t = 1_766_300_000_000L
        // Ancien calcul : id % 1000 identique pour deux missions lancées à 1 s d'écart
        assertTrue(Missions.notificationId(t) != Missions.notificationId(t + 1000))
        // Ancien requestCode : id.toInt() identique pour deux missions à 2^32 ms (environ 49 jours) d'écart
        assertTrue(Missions.notificationId(t) != Missions.notificationId(t + (1L shl 32)))
        assertEquals(Missions.notificationId(t), Missions.notificationId(t))
        val ids = (0 until 2000).map { Missions.notificationId(t + it * 997L) }.toSet()
        assertEquals(2000, ids.size)
    }

    @Test
    fun verifyPromptKeepsTheStartOfLongMissionsAndAllNotes() {
        val history = (1..40).map { "étape $it : action $it" }
        val notes = (1..30).map { "Facture numéro $it, ${it * 3} euros" }
        val p = Missions.verifyPrompt("Retrouver mes factures", emptyList(), history, notes, "Fini")
        // Les 5 premières étapes, les 25 dernières, et le nombre d'étapes omises
        for (i in 1..5) assertTrue("étape $i absente", p.contains("étape $i : action $i\n"))
        for (i in 16..40) assertTrue("étape $i absente", p.contains("étape $i : action $i\n"))
        for (i in 6..15) assertFalse("étape $i aurait dû être omise", p.contains("étape $i : action $i\n"))
        assertTrue(p.contains("10 étapes omises"))
        notes.forEach { assertTrue(p.contains(it)) }
        // Mission courte : tout est envoyé, rien d'omis
        val short = Missions.verifyPrompt("But", emptyList(), history.take(30), emptyList(), "Fini")
        assertTrue(short.contains("étape 1 : action 1\n") && short.contains("étape 30 : action 30\n"))
        assertFalse(short.contains("omise"))
    }
}
