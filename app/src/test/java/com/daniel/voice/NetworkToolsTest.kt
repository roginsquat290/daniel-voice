package com.daniel.voice

import com.daniel.voice.NetworkTools.Band
import com.daniel.voice.NetworkTools.Kind
import com.daniel.voice.NetworkTools.Level
import com.daniel.voice.NetworkTools.Panel
import com.daniel.voice.NetworkTools.Snapshot
import com.daniel.voice.NetworkTools.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class NetworkToolsTest {

    @Test
    fun bandFromFrequency() {
        assertEquals(Band.B24, NetworkTools.bandFromFrequency(2412))
        assertEquals(Band.B24, NetworkTools.bandFromFrequency(2484))
        assertEquals(Band.B5, NetworkTools.bandFromFrequency(5180))
        assertEquals(Band.B5, NetworkTools.bandFromFrequency(5825))
        assertEquals(Band.B6, NetworkTools.bandFromFrequency(5955))
        assertEquals(Band.B6, NetworkTools.bandFromFrequency(7115))
        assertNull(NetworkTools.bandFromFrequency(0))
        assertNull(NetworkTools.bandFromFrequency(60480))
    }

    @Test
    fun channels() {
        assertEquals(1, NetworkTools.channel(2412))
        assertEquals(13, NetworkTools.channel(2472))
        assertEquals(14, NetworkTools.channel(2484))
        assertEquals(36, NetworkTools.channel(5180))
        assertEquals(165, NetworkTools.channel(5825))
        assertEquals(1, NetworkTools.channel(5955))
    }

    @Test
    fun rssi() {
        assertEquals("Excellent", NetworkTools.rssiLabel(-50))
        assertEquals("Bon", NetworkTools.rssiLabel(-60))
        assertEquals("Moyen", NetworkTools.rssiLabel(-72))
        assertEquals("Faible", NetworkTools.rssiLabel(-80))
        assertEquals("Très faible", NetworkTools.rssiLabel(-90))
        assertEquals(4, NetworkTools.rssiLevel(-40))
        assertEquals(0, NetworkTools.rssiLevel(-95))
    }

    @Test
    fun throughput() {
        // 10 Mo en 1 s = 80 Mbit/s
        assertEquals(80.0, NetworkTools.throughputMbps(10_000_000, 1_000_000_000), 1e-9)
        assertEquals(8.0, NetworkTools.throughputMbps(2_000_000, 2_000_000_000), 1e-9)
        assertEquals(0.0, NetworkTools.throughputMbps(1000, 0), 0.0)
        assertEquals(0.0, NetworkTools.throughputMbps(0, 1000), 0.0)
        assertEquals("80,0 Mbit/s", NetworkTools.formatMbps(80.0))
        assertEquals("250 Mbit/s", NetworkTools.formatMbps(250.4))
        assertEquals("2,50 Mbit/s", NetworkTools.formatMbps(2.5))
    }

    @Test
    fun formats() {
        assertEquals("999 o", NetworkTools.formatBytes(999))
        assertEquals("1,5 ko", NetworkTools.formatBytes(1500))
        assertEquals("2,3 Go", NetworkTools.formatBytes(2_300_000_000))
        assertEquals("Maison", NetworkTools.cleanSsid("\"Maison\""))
        assertNull(NetworkTools.cleanSsid("<unknown ssid>"))
        assertNull(NetworkTools.cleanSsid(null))
    }

    @Test
    fun monthStart() {
        val tz = TimeZone.getTimeZone("UTC")
        // 21 décembre 2026 15:30 UTC -> 1er décembre 2026 00:00 UTC
        assertEquals(1796083200000L, NetworkTools.monthStart(1797867000000L, tz))
    }

    @Test
    fun diagnosisRules() {
        val none = NetworkTools.diagnose(Snapshot(Kind.NONE))
        assertEquals(Level.BAD, none.single().level)

        val weak = NetworkTools.diagnose(Snapshot(Kind.WIFI, wifiRssi = -80, band = Band.B24, privateDns = true))
        assertTrue(weak.any { it.title == "Wi-Fi faible" && it.text.contains("5 GHz") && it.panel == Panel.WIFI })
        assertFalse(weak.any { it.level == Level.OK })

        val good24 = NetworkTools.diagnose(Snapshot(Kind.WIFI, wifiRssi = -50, band = Band.B24, privateDns = true))
        assertEquals(Level.OK, good24.first().level)
        assertTrue(good24.any { it.title.contains("2,4 GHz") })

        val slowDns = NetworkTools.diagnose(Snapshot(Kind.WIFI, wifiRssi = -50, band = Band.B5, dnsMs = 300))
        val t = slowDns.first { it.panel == Panel.PRIVATE_DNS }
        assertEquals(Level.WARN, t.level)
        assertTrue(t.text.contains("dns.google") && t.text.contains("one.one.one.one"))
        // DNS privé déjà actif : pas de conseil DNS
        assertFalse(NetworkTools.diagnose(Snapshot(Kind.WIFI, dnsMs = 300, privateDns = true)).any { it.panel == Panel.PRIVATE_DNS })

        val vpnSlow = NetworkTools.diagnose(Snapshot(Kind.MOBILE, mobileLevel = 1, latencyMs = 400, vpn = true, privateDns = true))
        assertTrue(vpnSlow.any { it.title == "Signal mobile faible" })
        assertTrue(vpnSlow.any { it.title.startsWith("Latence") && it.panel == Panel.VPN })
        assertEquals(1, vpnSlow.count { it.panel == Panel.VPN })

        assertTrue(NetworkTools.diagnose(Snapshot(Kind.WIFI, validated = false, privateDns = true)).first().level == Level.BAD)
        assertTrue(NetworkTools.diagnose(Snapshot(Kind.WIFI, downMbps = 2.0, privateDns = true)).any { it.title.startsWith("Débit faible") })
    }

    private fun v(s: String) = NetworkTools.voiceIntent(TextUtil.norm(s).replace("'", " "))

    @Test
    fun voiceCommands() {
        assertEquals(Voice.OPEN, v("gestionnaire de réseau"))
        assertEquals(Voice.OPEN, v("ouvre le gestionnaire de réseau"))
        assertEquals(Voice.STATUS, v("état du réseau"))
        assertEquals(Voice.STATUS, v("état de la connexion"))
        assertEquals(Voice.TEST, v("teste ma connexion"))
        assertEquals(Voice.SPEED, v("quelle est ma vitesse internet"))
        assertEquals(Voice.SPEED, v("test de débit"))
        assertEquals(Voice.WIFI, v("quel wifi"))
        assertEquals(Voice.WIFI, v("à quel wifi suis-je connecté"))
        assertEquals(Voice.DATA, v("consommation de données"))
        assertNull(v("active le wifi"))
        assertNull(v("wifi"))
        assertNull(v("internet"))
        assertNull(v("état du téléphone"))
    }

    @Test
    fun plainVerdict() {
        assertEquals(Level.BAD, NetworkTools.verdict(Snapshot(Kind.NONE), false, false).level)
        val noNet = NetworkTools.verdict(Snapshot(Kind.WIFI, wifiRssi = -50), false, false)
        assertEquals(Level.BAD, noNet.level)
        assertTrue(noNet.sentence.startsWith("Wi-Fi connecté, mais sans accès"))
        assertEquals(Level.BAD, NetworkTools.verdict(Snapshot(Kind.WIFI, wifiRssi = -50), true, false).level)
        val ok = NetworkTools.verdict(Snapshot(Kind.WIFI, wifiRssi = -50, latencyMs = 20, dnsMs = 15), true, true)
        assertEquals(Level.OK, ok.level)
        assertEquals("Connexion Wi-Fi active : internet fonctionne normalement.", ok.sentence)
        assertEquals(Level.WARN, NetworkTools.verdict(Snapshot(Kind.WIFI, wifiRssi = -85), true, true).level)
        assertEquals(Level.WARN, NetworkTools.verdict(Snapshot(Kind.MOBILE, latencyMs = 400), true, true).level)
        listOf(noNet, ok).forEach { assertFalse(Regex("DNS|latence|ms\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.sentence)) }
    }
}
