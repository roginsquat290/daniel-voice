package com.pasapasdev.guidage

import com.pasapasdev.guidage.Demo.Move
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Les gestes dessinés : ceux des réponses prêtes, d'un trajet connu, et ceux que l'on reconnaît dans une phrase de l'IA. */
class DemoTest {

    @Before @After fun reset() { Lang.now = Lang.FRENCH; Lang.phone = Lang.FRENCH; Lang.country = "FR" }

    private fun english() { Lang.now = Lang.ALL.first { it.code == "en" }; Lang.phone = Lang.now }
    private fun ready(key: String, brand: ReadyAnswers.Brand = ReadyAnswers.Brand.OTHER) = Demo.ready(ReadyAnswers.of(key, brand)!!)
    private fun moves(text: String) = Demo.read(text).map { it.move }
    private fun one(text: String) = Demo.read(text).single()

    // ------------------------------------------------------------------ les réponses prêtes

    /** Dans les deux langues, chaque réponse de la liste a son dessin : aucune ne se contente de texte. */
    @Test
    fun everyReadyAnswerIsDrawn() {
        for (l in Lang.ALL) for (b in ReadyAnswers.Brand.entries) for (key in ReadyAnswers.LIST + ReadyAnswers.WHERE - ReadyAnswers.HOTSPOT - ReadyAnswers.NUMBER) {
            Lang.now = l
            val scenes = ready(key, b)
            assertTrue("$key $b", Demo.shows(scenes) && scenes.none { it.move == Move.NONE })
            for (s in scenes) assertTrue("trop long pour une bulle : ${s.say}", s.say.length <= 90 && s.say.last() in ".!")
        }
    }

    /** Trois doigts sur un Xiaomi, la main sur un Samsung : une autre façon, et non la suite. */
    @Test
    fun aCaptureDependsOnThePhone() {
        assertEquals(listOf(Move.KEYS), ready(ReadyAnswers.CAPTURE).map { it.move })
        for ((b, m) in listOf(ReadyAnswers.Brand.XIAOMI to Move.THREE, ReadyAnswers.Brand.SAMSUNG to Move.PALM)) {
            val all = ready(ReadyAnswers.CAPTURE, b)
            assertEquals(listOf(Move.KEYS, m), all.map { it.move }); assertEquals(listOf(false, true), all.map { it.other })
        }
        assertEquals(listOf("Windows", "Maj", "S"), ready(ReadyAnswers.COMPUTER).first().names)
        assertEquals(listOf("Maj", "Commande", "4"), Demo.ready(ReadyAnswers.computer(mac = true)).first().names)
    }

    // ------------------------------------------------------------------ un trajet

    /** Chaque trajet connu se dessine en entier : ce qui n'a pas de dessin est seulement ce qui se regarde. */
    @Test
    fun everyKnownRouteIsDrawn() {
        for ((asks, steps) in Sentences.ROUTES) {
            val scenes = Demo.of(steps)
            if (steps.size == 1) { assertTrue(scenes.isEmpty()); continue }
            assertTrue(asks, Demo.shows(scenes))
            assertEquals(asks, steps.filter { it.act == Act.LOOK }.map { it.say }.size, scenes.count { it.move == Move.NONE })
        }
        // Ce qui n'aura peut-être pas lieu n'est pas dessiné
        val photo = Demo.of(GuideLibrary.find("envoyer une photo sur WhatsApp", listOf(InstalledApp("WhatsApp", "com.whatsapp")))!!.steps)
        assertEquals(listOf(Move.OPEN, Move.PICK, Move.TAP, Move.TAP, Move.PICK, Move.TAP), photo.map { it.move })
        assertEquals("En bas à droite, touche le trombone.", photo[2].say); assertEquals(Demo.Glyph.CLIP, photo[2].glyph)
        assertTrue(photo[4].pictures)
    }

    // ------------------------------------------------------------------ une phrase de l'IA

    @Test
    fun gesturesAreReadInASentence() {
        one("Ouvre Paramètres.").let { assertEquals(Move.OPEN, it.move); assertEquals(listOf("Paramètres"), it.names) }
        one("Touche Réseau et internet, puis Wi-Fi.").let { assertEquals(Move.TAP, it.move); assertEquals(listOf("Réseau et internet", "Wi-Fi"), it.names) }
        one("Garde le doigt appuyé sur la photo.").let { assertEquals(Move.HOLD, it.move) }
        one("Fais défiler vers le bas.").let { assertEquals(Move.SCROLL, it.move); assertEquals("down", it.dir) }
        one("Glisse deux doigts depuis le haut de l'écran.").let { assertEquals(Move.SHADE, it.move); assertTrue(it.two) }
        one("Appuie sur le bouton Marche et Volume plus, et garde-les enfoncés.").let { assertEquals(Move.KEYS, it.move); assertEquals(listOf("Volume plus", "Marche"), it.names); assertTrue(it.long) }
        one("Touche les trois points, en haut à droite.").let { assertEquals(Demo.Glyph.DOTS, it.glyph); assertEquals("haut droite", it.at) }
        assertEquals("deux gestes, deux dessins", listOf(Move.TYPE, Move.TAP), moves("Écris ton mot de passe, puis touche Supprimer."))
        assertTrue("un mot de passe ne se montre pas", Demo.read("Écris ton mot de passe, puis touche Supprimer.").first().hidden)
    }

    @Test
    fun gesturesAreReadInEnglishToo() {
        english()
        one("Open Settings.").let { assertEquals(Move.OPEN, it.move); assertEquals(listOf("Settings"), it.names) }
        one("Tap Network & internet, then Wi-Fi.").let { assertEquals(Move.TAP, it.move); assertEquals(listOf("Network & internet", "Wi-Fi"), it.names) }
        one("Press and hold the photo.").let { assertEquals(Move.HOLD, it.move) }
        one("Scroll down.").let { assertEquals(Move.SCROLL, it.move) }
        one("Swipe down from the top of the screen with two fingers.").let { assertEquals(Move.SHADE, it.move); assertTrue(it.two) }
        assertEquals(listOf(Move.TYPE, Move.TAP), moves("Type your password, then tap Delete."))
    }

    /** Un dessin faux tromperait : une phrase sans geste reconnu reste un texte. */
    @Test
    fun whatIsNotAGestureIsNotDrawn() {
        for (t in listOf("Le paiement sans contact utilise une puce appelée NFC.", "Ton téléphone chauffe parce qu'il travaille beaucoup.", "C'est gratuit, chez tous les opérateurs.", "Attends quelques minutes.", "Relâche : un aperçu apparaît."))
            assertFalse(t, Demo.shows(Demo.read(t)))
        assertFalse(Demo.shows(Demo.readAll(emptyList())))
    }
}
