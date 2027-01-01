package com.pasapasdev.guidage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Le catalogue des grands services. */
class AppCatalogTest {

    // ------------------------------------------------------------------ catalogue

    @Test
    fun everyRequestedServiceIsThere() {
        val asked = listOf(
            "YouTube", "Facebook", "Leboncoin", "Instagram", "TikTok", "WhatsApp", "Messenger", "Snapchat", "X", "Pinterest", "LinkedIn", "Amazon",
            "Vinted", "eBay", "AliExpress", "Temu", "Spotify", "Deezer", "YouTube Music", "Netflix", "Google Maps", "Waze", "Play Store", "Booking",
            "Airbnb", "Doctolib", "SNCF Connect", "Uber Eats", "Wikipédia", "Reddit", "Twitch"
        )
        asked.forEach { assertEquals(it, AppCatalog.byName(it)?.name) }
    }

    @Test
    fun catalogIsCoherent() {
        val s = AppCatalog.SERVICES
        assertEquals("clés", s.size, s.map { it.key }.toSet().size)
        val pkgs = s.flatMap { it.pkgs }
        assertEquals("paquets", pkgs.size, pkgs.toSet().size)
        // Un nom ne désigne qu'un seul service
        val names = s.flatMap { x -> (x.spoken + x.name).map { AppCatalog.compact(it) }.toSet().map { it to x.key } }
        names.groupBy { it.first }.forEach { (n, l) -> assertEquals("nom partagé : $n", 1, l.size) }
        s.forEach { x ->
            assertTrue(x.key, x.pkgs.isNotEmpty() && x.pkgs.all { Regex("[a-zA-Z][\\w]*(\\.[a-zA-Z][\\w]*)+").matches(it) })
        }
    }

    @Test
    fun namesAreFoundHoweverTheyAreSaid() {
        mapOf(
            "le bon coin" to "leboncoin", "Le Bon Coin" to "leboncoin", "bon coin" to "leboncoin", "leboncoin" to "leboncoin",
            "you tube" to "youtube", "YouTube" to "youtube", "whats app" to "whatsapp", "What's App" to "whatsapp", "watsap" to "whatsapp",
            "tik tok" to "tiktok", "insta" to "instagram", "fb" to "facebook", "snap" to "snapchat", "messenger" to "messenger", "twitter" to "x",
            "l'appli Vinted" to "vinted", "l'application Facebook" to "facebook", "mon appli de SNCF Connect" to "sncf", "la SNCF" to "sncf",
            "you tube music" to "youtube_music", "air bnb" to "airbnb", "Wikipedia" to "wikipedia", "google maps" to "maps", "maps" to "maps",
            "le Play Store" to "play_store", "uber eats" to "uber_eats",
            // Ce que la dictée écrit parfois
            "watts app" to "whatsapp", "What's up" to "whatsapp", "insta gramme" to "instagram", "docto libre" to "doctolib", "Uber it" to "uber_eats",
            // Une lettre de travers dans un nom assez long
            "pinterst" to "pinterest", "facebouk" to "facebook", "instagrame" to "instagram"
        ).forEach { (said, key) -> assertEquals(said, key, AppCatalog.byName(said)?.key) }
    }

    @Test
    fun aSentenceIsNotAName() {
        listOf(
            "", "le coin", "bon", "coin", "tube", "ma facture facebook", "j'ai vu une vidéo sur youtube hier soir", "google pay", "google photos", "wave", "temps",
            "la maison", "music", "messages", "ma banque", "Amazonie", "spot", "le mail"
        ).forEach { assertNull(it, AppCatalog.byName(it)) }
    }
}
