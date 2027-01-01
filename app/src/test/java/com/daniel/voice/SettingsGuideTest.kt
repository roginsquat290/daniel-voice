package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsGuideTest {

    private fun key(n: String) = SettingsGuide.find(n)?.key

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
        assertEquals("ringtone", key("comment changer la sonnerie"))
        assertEquals("wifi", key("comment activer le wifi"))
        assertEquals("bluetooth", key("comment desactiver le bluetooth"))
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
        assertNull("une vraie batterie, pas un réglage", key("comment changer la batterie"))
    }
}
