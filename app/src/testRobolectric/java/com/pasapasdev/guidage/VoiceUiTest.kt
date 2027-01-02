package com.pasapasdev.guidage

import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Les voix naturelles : les écouter, les installer, et ce que dit Guidâge avec elles. Ni vrai calcul, ni vrai téléchargement. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [SlowVoice::class])
class VoiceUiTest : Screens() {

    private val fits = VoicePack.fits
    private val files = VoicePack.files
    private val engine = NaturalVoice.engineOf
    private val output = NaturalVoice.outputOf

    /** Ce que la voix naturelle a fait entendre : « PAUL : Bonjour. » */
    private val heard: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private var breaks: (String) -> Boolean = { false }
    /** Durée de chaque calcul, et de chaque phrase entendue. */
    @Volatile private var thinking = 0L
    @Volatile private var speaking = 0L

    private inner class Engine : VoiceEngine {
        override fun say(text: String, reader: Reader, lang: String, speed: Float, going: () -> Boolean): ShortArray? {
            if (breaks(text)) throw IllegalStateException("en panne")
            Thread.sleep(thinking)
            return ShortArray(NaturalVoice.RATE / 100).also { said[it] = "$reader : $text" }
        }
        override fun close() {}
    }
    private val said = Collections.synchronizedMap(java.util.IdentityHashMap<ShortArray, String>())

    private inner class Output : VoiceOutput {
        override fun write(pcm: ShortArray, going: () -> Boolean) {
            heard += said[pcm]!!
            val until = System.nanoTime() + speaking * 1_000_000
            while (going() && System.nanoTime() < until) Thread.sleep(2)
        }
        override fun finish(going: () -> Boolean) {}
        override fun close() {}
    }

    private val folder get() = VoicePack.dir(app)
    private val state get() = shownState()
    private lateinit var screen: VoiceActivity
    private fun shownState() = screen.tagged<TextView>("voix:etat")!!.text.toString()
    private fun shown(tag: String) = screen.tagged<View>(tag)?.isShown == true
    private val downloads get() = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    @Before fun setUp() {
        SlowVoice.reset(); Speaker.hushAll(); idle()
        NaturalVoice.sleep()
        Say.speaker = null
        NaturalVoice.engineOf = { Engine() }; NaturalVoice.outputOf = { Output() }
        VoicePack.fits = { true }
    }

    @After fun tearDown() {
        Speaker.hushAll(); idle(); NaturalVoice.sleep()
        VoicePack.delete(app); VoicePack.fits = fits; VoicePack.files = files; NaturalVoice.engineOf = engine; NaturalVoice.outputOf = output
    }

    private fun installed(reader: Reader = Reader.PAUL) { folder.mkdirs(); prefs.reader = reader.name; prefs.speakReplies = true }
    private fun until(what: String, ok: () -> Boolean) { repeat(300) { if (!ok()) { Thread.sleep(10); idle(20) } }; assertTrue("$what ($heard, ${SlowVoice.heard})", ok()) }
    private fun paid(yes: Boolean) = shadowOf(app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).setActiveNetworkInfo(
        org.robolectric.shadows.ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, if (yes) ConnectivityManager.TYPE_MOBILE else ConnectivityManager.TYPE_WIFI, 0, true, android.net.NetworkInfo.State.CONNECTED))

    // ------------------------------------------------------------------ parler

    @Test
    fun theNaturalVoiceSaysEachSentenceThenHandsBack() {
        installed()
        val speaker = Speaker(app, prefs)
        var over = 0
        speaker.speak("C'est fini. Bravo !") { over++ }
        assertTrue(Speaker.talking)
        until("tout est dit") { over == 1 }
        assertEquals(listOf("PAUL : C'est fini.", "PAUL : Bravo !"), heard.toList())
        assertFalse(Speaker.talking)
        assertEquals("elle n'a pas besoin de la voix du téléphone", emptyList<String>(), SlowVoice.heard)
        speaker.shutdown()
    }

    @Test
    fun aNewSentenceCutsTheOldOneAndSilenceIsImmediate() {
        installed(); speaking = 400
        val speaker = Speaker(app, prefs)
        var first = 0; var second = 0
        speaker.speak("Touche la photo. Puis envoie-la.") { first++ }
        until("la première phrase commence") { heard.size == 1 }
        speaker.speak("C'est bien.") { second++ }
        until("la nouvelle commence") { heard.size == 2 }
        assertEquals("PAUL : C'est bien.", heard[1])
        speaker.hush(); idle()
        assertEquals("se taire rend la main", 1, second)
        assertFalse(Speaker.talking)
        Thread.sleep(100); idle()
        assertEquals("rien ne reprend", 2, heard.size); assertEquals(0, first)
        speaker.shutdown()
    }

    @Test
    fun whenItBreaksThePhoneSaysTheRest() {
        installed(); breaks = { "envoie" in it }
        val speaker = Speaker(app, prefs); SlowVoice.ready(); idle()
        var over = 0
        speaker.speak("Touche la photo. Puis envoie-la.") { over++ }
        until("le téléphone prend la suite") { SlowVoice.heard.isNotEmpty() }
        assertEquals(listOf("PAUL : Touche la photo."), heard.toList())
        assertEquals(listOf("Puis envoie-la."), SlowVoice.heard)
        SlowVoice.finish(); idle(); assertEquals(1, over)
        speaker.shutdown()
    }

    /** La voix arrête Guidâge tout entier : au deuxième essai manqué, il ne la reprend plus. */
    @Test
    fun aVoiceThatStopsGuidageIsNotTriedForever() {
        installed()
        assertEquals(Reader.PAUL, VoicePack.reader(app, prefs))
        VoicePack.trying(app); assertEquals(Reader.PAUL, VoicePack.reader(app, prefs))
        VoicePack.trying(app); assertNull(VoicePack.reader(app, prefs))
        screen = launch(VoiceActivity::class.java)
        assertTrue(state, state.startsWith("Cette voix s'est arrêtée"))
        screen.touch("voix:PAUL"); assertEquals("choisie à nouveau, elle a une nouvelle chance", Reader.PAUL, VoicePack.reader(app, prefs))
        until("elle parle") { heard.isNotEmpty() }
    }

    @Test
    fun aRepeatedSentenceIsNotComputedAgain() {
        installed(Reader.CLAIRE)
        val speaker = Speaker(app, prefs)
        var computed = 0
        breaks = { computed++; false }
        repeat(3) { n -> speaker.speak("Touche la photo."); until("dite") { heard.size == n + 1 } }
        speaker.prepare("Et la suite."); until("préparée") { computed == 2 }
        speaker.speak("Et la suite."); until("dite") { heard.size == 4 }
        assertEquals(2, computed)
        speaker.shutdown()
    }

    // ------------------------------------------------------------------ installer

    @Test
    fun aWeakPhoneIsNotOfferedTheseVoices() {
        VoicePack.fits = { false }
        screen = launch(VoiceActivity::class.java)
        assertNull(screen.tagged<View>("voix:installer")); assertNull(screen.tagged<View>("voix:PAUL"))
        assertNotNull(screen.tagged<View>("voix:telephone"))
    }

    @Test
    fun onWifiOneTouchDownloadsThem() {
        paid(false)
        screen = launch(VoiceActivity::class.java)
        assertTrue(shown("voix:installer")); assertFalse(shown("voix:annuler")); assertFalse(shown("voix:supprimer"))
        screen.touch("voix:CLAIRE"); assertTrue(state, state.startsWith("Tu as choisi Claire."))
        assertNull("rien n'est installé : le téléphone parle encore", VoicePack.reader(app, prefs))
        screen.touch("voix:installer"); assertNull(dialog())
        assertEquals(VoicePack.URLS, prefs.voiceDownloads.map { shadowOf(downloads).getRequest(it).let { r -> shadowOf(r).uri.toString() } })
        assertFalse(shown("voix:installer")); assertTrue(shown("voix:annuler"))
        screen.touch("voix:annuler")
        assertTrue(prefs.voiceDownloads.isEmpty()); assertTrue(shown("voix:installer")); assertEquals(0, shadowOf(downloads).requestCount)
    }

    @Test
    fun withoutWifiThePersonDecides() {
        paid(true)
        screen = launch(VoiceActivity::class.java)
        screen.touch("voix:installer")
        assertTrue(dialog()!!.message(), "124 Mo" in dialog()!!.message()); assertTrue("rien avant sa réponse", prefs.voiceDownloads.isEmpty())
        dialog()!!.no()
        assertEquals("Le téléchargement attend le Wi-Fi.", state); assertTrue(shown("voix:sans_wifi"))
        val waiting = prefs.voiceDownloads
        screen.touch("voix:sans_wifi")
        assertEquals("il repart de zéro, avec le forfait", 2, prefs.voiceDownloads.size); assertTrue(prefs.voiceDownloads.none { it in waiting })
        assertEquals(Reader.PAUL.name, prefs.reader)
    }

    /** Ce que GitHub aurait donné. */
    private fun arrive(content: String = "voix") {
        VoicePack.files = mapOf("a.bin" to VoicePack.Item(4, MessageDigest.getInstance("SHA-256").digest("voix".toByteArray()).joinToString("") { "%02x".format(it) }))
        for ((i, id) in prefs.voiceDownloads.withIndex()) shadowOf(downloads).getRequest(id).let { r ->
            ZipOutputStream(File(shadowOf(r).destination.path!!).outputStream()).use { z -> if (i == 0) { z.putNextEntry(ZipEntry("a.bin")); z.write(content.toByteArray()) } else z.putNextEntry(ZipEntry("LICENCE.txt")) }
            shadowOf(r).status = DownloadManager.STATUS_SUCCESSFUL
        }
    }

    @Test
    fun onceArrivedTheChosenVoiceSaysHello() {
        paid(false)
        screen = launch(VoiceActivity::class.java)
        screen.touch("voix:installer"); arrive()
        until("installées") { VoicePack.ready(app) && shown("voix:supprimer") }
        until("elle se présente") { heard.size == 2 }
        assertEquals("PAUL : Bonjour, je suis Guidâge.", heard[0])
        assertEquals("Les voix sont installées.", state)
        assertTrue("le paquet ne prend plus de place", prefs.voiceDownloads.isEmpty() && File(app.getExternalFilesDir("voix")!!.path).list()!!.isEmpty())
        screen.touch("voix:LOUIS"); until("Louis parle aussitôt") { heard.size == 4 }; assertEquals("LOUIS : Bonjour, je suis Guidâge.", heard[2])
        screen.touch("voix:telephone"); SlowVoice.ready(); idle()
        assertEquals("", prefs.reader); assertEquals(1, SlowVoice.heard.size)
        screen.touch("voix:supprimer"); assertFalse(VoicePack.ready(app)); assertTrue(shown("voix:installer"))
    }

    /** La personne est partie ailleurs dans Guidâge : les voix s'installent quand même. */
    @Test
    fun theyAreInstalledFromAnyScreen() {
        paid(false); VoicePack.download(app, anyNetwork = false); prefs.reader = Reader.ROSE.name; arrive()
        launch(SettingsActivity::class.java)
        until("installées") { VoicePack.reader(app, prefs) == Reader.ROSE }
    }

    @Test
    fun aDamagedPackIsRefused() {
        paid(false)
        screen = launch(VoiceActivity::class.java)
        screen.touch("voix:installer"); arrive("voiX")
        until("refusé") { state.startsWith("Le téléchargement n'a pas marché") }
        assertFalse(VoicePack.ready(app)); assertTrue(shown("voix:installer"))
    }

    @Test
    fun aPhoneThatIsTooSlowKeepsItsOwnVoice() {
        paid(false); thinking = 60
        screen = launch(VoiceActivity::class.java)
        screen.touch("voix:installer"); arrive()
        until("le téléphone garde sa voix") { VoicePack.ready(app) && prefs.reader.isEmpty() }
        until("il dit pourquoi") { state.startsWith("Ce téléphone est trop lent") }
        screen.touch("voix:CLAIRE"); until("choisie quand même") { heard.any { it.startsWith("CLAIRE") } && !Speaker.talking }
        assertEquals("elle reste", Reader.CLAIRE, VoicePack.reader(app, prefs))
    }

    @Test
    fun theSpeedIsHeardAtOnce() {
        installed()
        screen = launch(VoiceActivity::class.java)
        prefs.speechRate = 1f
        screen.touch("voix:plus_vite"); assertEquals(1.1f, prefs.speechRate, 0.001f)
        repeat(9) { screen.touch("voix:moins_vite") }; assertEquals("pas plus lent", 0.7f, prefs.speechRate, 0.001f)
        until("il le dit") { heard.isNotEmpty() }
    }
}
