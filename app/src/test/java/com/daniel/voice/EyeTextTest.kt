package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EyeTextTest {

    @Test
    fun commandsAreDetected() {
        for (t in listOf("Appelle maman", "appeler Paul", "Envoie un SMS à Paul disant j'arrive", "Ouvre WhatsApp",
            "Mets de la musique", "Lance YouTube", "Cherche une pharmacie", "Écris à Marie bonjour", "Rappelle Paul",
            "Joue du jazz", "Montre les numéros", "Lis l'écran", "Réponds oui", "Daniel, appelle maman", "allume la lampe")) {
            assertTrue(t, EyeText.looksLikeCommand(t))
        }
    }

    @Test
    fun messagesAreNotCommands() {
        for (t in listOf("Bonjour", "J'arrive", "Rappelle-moi", "Je ne peux pas parler", "Merci beaucoup", "")) {
            assertFalse(t, EyeText.looksLikeCommand(t))
        }
        assertFalse(EyeText.looksLikeCommand("appelleras-tu demain"))
    }

    @Test
    fun shortcutsCountAsCommands() {
        assertFalse(EyeText.looksLikeCommand("Bonne nuit"))
        assertTrue(EyeText.looksLikeCommand("Bonne nuit !", listOf("bonne nuit")))
    }

    @Test
    fun contactQueryStripsVerbs() {
        assertEquals("ma", EyeText.contactQuery("Appelle ma"))
        assertEquals("paul", EyeText.contactQuery("Envoie un message à Paul"))
        assertEquals("", EyeText.contactQuery("Appelle"))
        assertEquals("helene", EyeText.contactQuery("Hélène"))
    }

    private fun c(id: Long, name: String, starred: Boolean = false, times: Int = 0, uses: Int = 0, nums: Int = 1) =
        EyeText.Contact(id, name, List(nums) { EyeText.Number("06000000${id}$it", 2, "Mobile") }, starred, times, 0L, uses)

    @Test
    fun filterIsAccentInsensitiveAndByWordPrefix() {
        val all = listOf(c(1, "Hélène Martin"), c(2, "Maman", starred = true), c(3, "Marc Durand", times = 5), c(4, "Zoé"))
        assertEquals(listOf("Hélène Martin"), EyeText.filterContacts(all, "hel").map { it.name })
        assertEquals(listOf("Hélène Martin"), EyeText.filterContacts(all, "HÉLÈNE mar").map { it.name })
        // « ma » : noms qui commencent par « ma » d'abord, favori en tête
        assertEquals(listOf("Maman", "Marc Durand", "Hélène Martin"), EyeText.filterContacts(all, "ma").map { it.name })
        assertEquals(listOf("Zoé"), EyeText.filterContacts(all, "zoe").map { it.name })
        assertTrue(EyeText.filterContacts(all, "xyz").isEmpty())
    }

    @Test
    fun emptyQueryShowsFavouritesAndFrequentOnly() {
        val all = listOf(c(1, "Albert"), c(2, "Maman", starred = true), c(3, "Marc", times = 5), c(4, "Paul", uses = 3),
            c(5, "Sans numéro", starred = true, nums = 0))
        assertEquals(listOf("Maman", "Paul", "Marc"), EyeText.filterContacts(all, "").map { it.name })
    }

    @Test
    fun mobileFirstAndNoDuplicates() {
        val n = EyeText.orderNumbers(listOf(
            EyeText.Number("01 00 00 00 01", 1, "Domicile"),
            EyeText.Number("06 00 00 00 02", 2, "Mobile"),
            EyeText.Number("0600000002", 2, "Mobile"),
        ))
        assertEquals(listOf("Mobile", "Domicile"), n.map { it.label })
        assertEquals("Mobile … 00 02", EyeText.shortNumber(n[0]))
    }

    @Test
    fun initials() {
        assertEquals("MD", EyeText.initials("Marc Durand"))
        assertEquals("M", EyeText.initials("maman"))
        assertEquals("JP", EyeText.initials("Jean-Pierre"))
        assertEquals("?", EyeText.initials(" "))
    }

    @Test
    fun callCommandsGiveTheName() {
        for (t in listOf("appelle maman", "Appelle Maman", "appeler maman", "appel maman", "téléphone à maman",
            "Daniel, appelle maman s'il te plaît", "passe un appel à maman")) {
            assertEquals(t, "maman", EyeText.callTarget(t))
            assertTrue(t, EyeText.looksLikeCommand(t))
            assertEquals(t, "maman", EyeText.contactQuery(t.replace("Daniel, ", "").replace(" s'il te plaît", "")))
        }
        assertEquals("marie dupont", EyeText.callTarget("Appelle Marie Dupont"))
        for (t in listOf("Rappelle-moi", "appelle-moi demain", "Bonjour maman", "appelle", "appelle le 06 00", "Envoie un SMS à maman")) {
            assertEquals(t, null, EyeText.callTarget(t))
        }
    }

    @Test
    fun singleCallMatchNeedsExactlyOneContact() {
        val all = listOf(c(1, "Maman", starred = true), c(2, "Marc Durand", times = 5), c(3, "Paul Martin"), c(4, "Paul Durand"))
        assertEquals("Maman", EyeText.singleCallMatch(all, "maman")?.name)
        assertEquals("Marc Durand", EyeText.singleCallMatch(all, "marc")?.name)
        assertEquals(null, EyeText.singleCallMatch(all, "paul"))     // deux Paul : on choisit sur la page Contacts
        assertEquals(null, EyeText.singleCallMatch(all, "zoe"))
        // Nom identique prioritaire sur les débuts de nom (« Maman » et « Maman Lucie »)
        assertEquals("Maman", EyeText.singleCallMatch(all + c(5, "Maman Lucie"), "maman")?.name)
        assertEquals("Appel de Maman dans 3 s, cligne pour annuler", EyeText.countdownText("Maman", 3))
    }
}
