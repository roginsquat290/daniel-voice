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

    @Test
    fun texts() {
        val m = Missions.Mission(1, "Faire le point", true, 0, 125_000, Missions.Status.DONE, verified = true)
        assertEquals("2 min 5 s", Missions.duration(m))
        assertEquals("Relue et vérifiée", Missions.checkText(m))
        assertTrue(Missions.statusSpeech(null).startsWith("Aucune mission en cours"))
        val running = Missions.Mission(2, "Trier", true, System.currentTimeMillis())
        running.steps += Missions.Step(0, "J'ouvre Photos")
        assertTrue(Missions.statusSpeech(running).contains("J'ouvre Photos"))
    }

    @Test
    fun missionPromptMentionsTheSafetyRules() {
        assertTrue(AiAgent.MISSION_ADDON.contains("ask_user"))
        assertTrue(AiAgent.MISSION_ADDON.contains("\"plan\""))
        assertTrue(Missions.VERIFY_SYSTEM.contains("\"ok\""))
    }
}
