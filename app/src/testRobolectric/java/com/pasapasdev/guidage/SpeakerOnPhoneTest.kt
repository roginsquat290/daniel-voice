package com.pasapasdev.guidage

import android.app.Application
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration
import java.util.concurrent.TimeUnit

/** Ce que Guidâge dit, et quand on le coupe. */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [SlowVoice::class])
class SpeakerOnPhoneTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = Prefs(app)
    private lateinit var speaker: Speaker

    private val first = "Voici ta facture d'électricité pour les mois d'octobre et de novembre."
    private val second = "Le montant est de quatre-vingt-deux euros, à payer avant le cinq janvier."
    private val third = "Tu peux payer par carte ou par virement, comme la dernière fois."

    @Before fun setUp() {
        SlowVoice.reset()
        // Les tests d'un même lot partagent leur mémoire : une voix laissée ouverte par un autre parlerait encore
        Speaker.hushAll(); idle()
        speaker = Speaker(app, prefs)
    }

    @After fun tearDown() = speaker.shutdown()

    private fun idle() = ShadowLooper.idleMainLooper()

    @Test
    fun nothingAskedBeforeTheVoiceIsReadyIsLost() {
        var a = false; var b = false
        speaker.speak("Guidâge est prêt.") { a = true }
        speaker.speak("Il est dix heures.") { b = true }
        assertTrue("la suite attend son tour", Speaker.talking)
        SlowVoice.ready(); SlowVoice.finish(); idle()
        assertEquals("Guidâge est prêt. Il est dix heures.", SlowVoice.heard.joinToString(" "))
        assertTrue(a && b)
        assertFalse(Speaker.talking)
    }

    @Test
    fun withoutAVoiceNothingIsBlocked() {
        var over = 0
        speaker.speak("Il est dix heures.") { over++ }
        SlowVoice.ready(TextToSpeech.ERROR); idle()
        assertEquals(1, over)
        speaker.speak("Et demie.") { over++ }; idle()
        assertEquals(2, over)
        assertFalse(Speaker.talking)
    }

    /** La synthèse du téléphone est arrêtée ou bloquée : elle ne dit même pas qu'elle a échoué. */
    @Test
    fun aVoiceThatNeverStartsBlocksNothing() {
        var over = 0
        speaker.speak("Il est dix heures.") { over++ }
        ShadowLooper.idleMainLooper(7, TimeUnit.SECONDS)
        assertEquals("elle a encore le temps de démarrer", 0, over)
        ShadowLooper.idleMainLooper(2, TimeUnit.SECONDS)
        assertEquals(1, over)
        assertFalse(Speaker.talking)
        SlowVoice.ready(); idle()
        assertEquals("trop tard pour le dire", emptyList<String>(), SlowVoice.heard)
        speaker.speak("Et demie.")
        assertEquals(listOf("Et demie."), SlowVoice.heard)
    }

    @Test
    fun silencedBeforeItsVoiceIsReadyHeStaysSilent() {
        var over = 0
        speaker.speak(first) { over++ }
        Speaker.hushAll(); idle()
        assertEquals(1, over)
        SlowVoice.ready(); idle()
        assertEquals(emptyList<String>(), SlowVoice.heard)
    }

    /** La voix est coupée dans les paramètres : rien ne se dit, sauf ce que l'on demande à écouter. */
    @Test
    fun aMutedVoiceStillReadsWhatIsAsked() {
        SlowVoice.ready()
        prefs.speakReplies = false
        speaker.speak(first); assertEquals(emptyList<String>(), SlowVoice.heard)
        speaker.speak(second, asked = true); assertEquals(listOf(second), SlowVoice.heard)
        prefs.speakReplies = true
    }
}
