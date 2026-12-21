package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpdeskTest {

    private fun key(n: String) = SettingsGuide.find(n)?.key
    private fun issue(n: String) = Troubleshoot.detect(n)?.issue

    @Test
    fun spokenSettingsOpenTheRightScreen() {
        assertEquals("tether", key("ouvre le partage de connexion"))
        assertEquals("tether", key("comment activer le point d acces"))
        assertEquals("tether", key("active le partage de connexion"))
        assertEquals("vpn", key("va dans les reglages du vpn"))
        assertEquals("saver", key("ouvre l economiseur de batterie"))
        assertEquals("saver", key("mode economie de batterie"))
        assertEquals("night", key("ou est le filtre de lumiere bleue"))
        assertEquals("dark", key("mets le mode sombre"))
        assertEquals("keyboard", key("ouvre les reglages du clavier"))
        assertEquals("wifi", key("ouvre les parametres du wifi"))
        assertEquals("dev", key("options pour les developpeurs"))
        assertEquals("textsize", key("comment agrandir le texte"))
        assertEquals("update", key("mise a jour du systeme"))
        assertEquals("sound", key("ouvre les parametres du son"))
        assertEquals("wallpaper", key("comment changer le fond d ecran"))
        assertEquals("textsize", key("reglages de la taille du texte"))
        assertEquals("dns", key("ouvre le dns prive"))
        assertEquals("dns", key("va dans les parametres du dns prive"))
        assertEquals("overlay", key("affichage par dessus les autres applis"))
    }

    @Test
    fun ordinaryCommandsAreNotSettings() {
        assertNull(key("ouvre whatsapp"))
        assertNull(key("ouvre le clavier"))
        assertNull(key("wifi"))
        assertNull(key("ouvre les reglages"))
        assertNull(key("bluetooth"))
        assertNull(key("version d android"))
        assertNull(key("baisse le son"))
    }

    @Test
    fun unknownSettingsAreSearchedNotIgnored() {
        assertEquals("sauvegarde automatique", SettingsGuide.unknownTarget("ouvre les reglages de sauvegarde automatique"))
        assertNull(SettingsGuide.unknownTarget("ouvre les reglages"))
        assertNull(SettingsGuide.unknownTarget("ouvre les reglages rapides"))
        assertNull(SettingsGuide.unknownTarget("ouvre whatsapp"))
    }

    @Test
    fun appSpecificPages() {
        val n = SettingsGuide.appTarget("ouvre les notifications de whatsapp")!!
        assertEquals(SettingsGuide.AppPage.NOTIFICATIONS, n.page); assertEquals("whatsapp", n.app)
        val d = SettingsGuide.appTarget("autorisations de l application google maps")!!
        assertEquals(SettingsGuide.AppPage.DETAILS, d.page); assertEquals("google maps", d.app)
        assertEquals(SettingsGuide.AppPage.BATTERY, SettingsGuide.appTarget("batterie de snapchat")!!.page)
        assertEquals("snapchat", SettingsGuide.appTarget("ouvre les parametres de snapchat")!!.app)
        assertNull(SettingsGuide.appTarget("ouvre les parametres du wifi"))
        assertNull(SettingsGuide.appTarget("ouvre les reglages rapides"))
        assertNull(SettingsGuide.appTarget("ouvre whatsapp"))
    }

    @Test
    fun problemsAreRecognised() {
        assertEquals(Troubleshoot.Issue.RING, issue("je n entends pas mes appels"))
        assertEquals(Troubleshoot.Issue.RING, issue("pourquoi mon telephone ne sonne plus"))
        assertEquals(Troubleshoot.Issue.MEDIA, issue("il n y a plus de son"))
        assertEquals(Troubleshoot.Issue.CALL, issue("j entends mal mon correspondant"))
        assertEquals(Troubleshoot.Issue.BATTERY, issue("ma batterie se vide trop vite"))
        assertEquals(Troubleshoot.Issue.SLOW, issue("pourquoi mon telephone rame"))
        assertEquals(Troubleshoot.Issue.STORAGE, issue("mon telephone est plein"))
        assertEquals(Troubleshoot.Issue.INTERNET, issue("internet ne marche plus"))
        assertEquals(Troubleshoot.Issue.BLUETOOTH, issue("mon casque ne se connecte pas"))
        assertEquals(Troubleshoot.Issue.SCREEN_TIMEOUT, issue("l ecran s eteint trop vite"))
        assertEquals(Troubleshoot.Issue.ROTATION, issue("l ecran ne tourne plus"))
        val nd = Troubleshoot.detect("je ne recois plus les notifications de whatsapp")!!
        assertEquals(Troubleshoot.Issue.NOTIFICATIONS, nd.issue); assertEquals("whatsapp", nd.app)
    }

    @Test
    fun plainCommandsAreNotProblems() {
        assertNull(issue("plus fort"))
        assertNull(issue("baisse le son"))
        assertNull(issue("batterie"))
        assertNull(issue("mode silencieux"))
        assertNull(issue("ouvre whatsapp"))
        assertNull(issue("teste ma connexion"))
        assertNull(issue("supprime les dossiers vides"))
    }

    @Test
    fun silentPhoneExplainsAndOffersFixes() {
        val d = Troubleshoot.sound(Troubleshoot.Issue.RING, Troubleshoot.SoundState(20, 50, 70, ringer = 0, dnd = true, bluetoothAudio = false))
        assertEquals(listOf(Troubleshoot.Fix.DND_OFF, Troubleshoot.Fix.RINGER_NORMAL, Troubleshoot.Fix.RAISE_RING), d.fixes)
        val s = Troubleshoot.speech(d)
        assertTrue(s.startsWith("J'ai trouvé : le mode Ne pas déranger est activé, ton téléphone est en mode silencieux"))
        assertTrue(s.endsWith("Je corrige tout ?"))
    }

    @Test
    fun goodSoundSettingsGiveATipWithoutFix() {
        val d = Troubleshoot.sound(Troubleshoot.Issue.MEDIA, Troubleshoot.SoundState(80, 70, 80, 2, false, false))
        assertTrue(d.fixes.isEmpty()); assertTrue(d.findings.isEmpty()); assertTrue(d.tip.isNotBlank())
        val bt = Troubleshoot.sound(Troubleshoot.Issue.MEDIA, Troubleshoot.SoundState(80, 70, 80, 2, false, true))
        assertTrue(bt.findings.any { it.contains("Bluetooth") })
    }

    @Test
    fun batteryDiagnosis() {
        val d = Troubleshoot.battery(Troubleshoot.BatteryState(35, false, false, 90, false, 300))
        assertEquals(listOf(Troubleshoot.Fix.BATTERY_SAVER, Troubleshoot.Fix.AUTO_BRIGHTNESS, Troubleshoot.Fix.TIMEOUT_SHORT), d.fixes)
        assertTrue(d.findings.last().contains("5 minutes"))
        val ok = Troubleshoot.battery(Troubleshoot.BatteryState(80, true, false, 40, true, 30))
        assertTrue(ok.fixes.isEmpty())
        assertEquals("C'est fait : sonnerie montée, Ne pas déranger coupé.", Troubleshoot.doneText(listOf(Troubleshoot.Fix.RAISE_RING, Troubleshoot.Fix.DND_OFF)))
    }
}
