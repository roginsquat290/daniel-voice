package com.daniel.voice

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

/** Ce que Daniel dit, quand on le coupe, et ce qu'il lui restait à dire. */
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
        Speaker.takeRest()
        speaker = Speaker(app, prefs)
    }

    @After fun tearDown() = speaker.shutdown()

    private fun idle() = ShadowLooper.idleMainLooper()

    @Test
    fun aReadingStartsAgainAtTheSentenceThatWasCut() {
        SlowVoice.ready()
        var over = 0
        speaker.speak("$first $second $third") { over++ }
        SlowVoice.next()
        assertEquals(listOf(first, second), SlowVoice.heard)
        assertTrue(Speaker.talking)
        Speaker.hushAll(); idle()
        assertFalse(Speaker.talking)
        assertEquals("le micro se rouvre, une seule fois", 1, over)
        assertTrue(Speaker.cutSince(0))
        assertEquals("$second $third", Speaker.takeRest())
        assertNull("la suite n'est rendue qu'une fois", Speaker.takeRest())
    }

    @Test
    fun repeatDuringAReadingGoesBackOneSentence() {
        SlowVoice.ready()
        speaker.speak("$first $second $third")
        SlowVoice.next(); SlowVoice.next()
        speaker.hush(handBack = false)
        assertEquals("$second $third", Speaker.takeRest(back = 1))
        speaker.speak("$first $second $third")
        speaker.hush(handBack = false)
        assertEquals("déjà au début", "$first $second $third", Speaker.takeRest(back = 1))
    }

    @Test
    fun theRestIsForgottenAfterTenMinutes() {
        SlowVoice.ready()
        speaker.speak("$first $second $third")
        Speaker.hushAll()
        ShadowLooper.idleMainLooper(61, TimeUnit.SECONDS)
        assertNull("« reprends » relance la musique au bout d'une minute", Speaker.takeRest(within = 60_000L))
        org.robolectric.shadows.ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        assertNull(Speaker.takeRest())
        assertFalse(Speaker.cutSince(0))
    }

    @Test
    fun nothingAskedBeforeTheVoiceIsReadyIsLost() {
        var a = false; var b = false
        speaker.speak("Daniel est prêt.") { a = true }
        speaker.speak("Il est dix heures.") { b = true }
        assertTrue("la suite attend son tour", Speaker.talking)
        SlowVoice.ready(); SlowVoice.finish(); idle()
        assertEquals("Daniel est prêt. Il est dix heures.", SlowVoice.heard.joinToString(" "))
        assertTrue(a && b)
        assertFalse(Speaker.talking)
    }

    @Test
    fun withoutAVoiceTheMicrophoneStillOpensAgain() {
        var over = 0
        speaker.speak("Il est dix heures.") { over++ }
        SlowVoice.ready(TextToSpeech.ERROR); idle()
        assertEquals(1, over)
        speaker.speak("Et demie.") { over++ }; idle()
        assertEquals(2, over)
        assertFalse(Speaker.talking)
        assertEquals("« répète » reste possible, à l'écran", "Et demie.", Speaker.said)
    }

    /** La synthèse du téléphone est arrêtée ou bloquée : elle ne dit même pas qu'elle a échoué. */
    @Test
    fun aVoiceThatNeverStartsDoesNotKeepTheMicrophoneClosed() {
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

    @Test
    fun smallWordsAreNotWhatHeRepeats() {
        SlowVoice.ready()
        speaker.speak("Il est dix heures.")
        listOf("Oui ?", "Annulé.", Speaker.CALLED).forEach { speaker.speak(it) }
        assertEquals("Il est dix heures.", Speaker.said)
    }

    private val said = mutableListOf<String>()
    private val commands by lazy {
        CommandProcessor(app, prefs, object : CommandProcessor.Listener {
            override fun say(text: String) { said.add(text) }
            override fun status(text: String) {}
            override fun stopListening() {}
            override fun needAccessibility() {}
            override fun expectFollowUp(prompt: String, handler: (String) -> Unit) {}
        })
    }
    private val music get() = shadowOf(app.getSystemService(AudioManager::class.java))

    /** Ce que Daniel répond à [o], dit ou écrit. */
    private fun order(o: String): String? { said.clear(); commands.handle(o) { said.add("PAS COMPRIS") }; idle(); return said.singleOrNull() }

    /** Les mêmes ordres, dits ou écrits : « continue », « répète », « plus lentement ». */
    @Test
    fun readingOrdersAreUnderstood() {
        SlowVoice.ready()
        listOf("continue", "lis la suite", "reprends la lecture", "reprends").forEach {
            speaker.speak("$first $second $third"); SlowVoice.next(); Speaker.hushAll()
            assertEquals(it, "$second $third", order(it))
        }
        assertEquals("aucune touche de musique", 0, music.dispatchedMediaKeyEvents.size)
        assertNull("rien n'a été coupé : c'est la musique", order("reprends"))
        assertTrue(music.dispatchedMediaKeyEvents.isNotEmpty())

        speaker.speak("Il est dix heures.")
        listOf("répète", "tu peux répéter", "qu'est-ce que tu as dit ?", "je n'ai pas entendu").forEach { assertEquals(it, "Il est dix heures.", order(it)) }

        val usual = prefs.speechRate
        assertEquals("D'accord, je parle plus lentement.", order("parle plus lentement"))
        assertTrue(prefs.speechRate < usual)
        assertEquals("D'accord, je parle plus vite.", order("plus vite"))
        order("parle plus vite")
        order("parle normalement")
        assertEquals(Prefs.DEFAULT_RATE, prefs.speechRate)
        assertEquals("Je n'ai rien à reprendre.", order("continue"))
    }

    /** « Stop » est toujours compris : il fait taire Daniel, sinon la musique, et sinon il ne dérange rien. */
    @Test
    fun stopAlwaysMakesSense() {
        SlowVoice.ready()
        speaker.speak("$first $second $third"); SlowVoice.next()
        assertNull("il se tait sans rien ajouter", order("Daniel, stop"))
        assertFalse(Speaker.talking)
        assertEquals("$second $third", order("continue"))
        assertEquals("aucune touche de musique", 0, music.dispatchedMediaKeyEvents.size)

        music.setIsMusicActive(true)
        assertEquals("D'accord.", order("laisse tomber"))
        assertEquals("« laisse tomber » ne coupe pas la musique", 0, music.dispatchedMediaKeyEvents.size)
        assertNull(order("stop"))
        assertEquals(KeyEvent.KEYCODE_MEDIA_PAUSE, music.dispatchedMediaKeyEvents.first().keyCode)

        music.setIsMusicActive(false)
        listOf("stop", "Daniel, arrête", "annule").forEach { assertEquals(it, "D'accord.", order(it)) }
    }

    @Test
    fun hisPaceHasLimitsAndAWayBack() {
        val p = prefs
        val usual = p.speechRate
        assertTrue(Speaker.pace(p, -1))
        assertTrue(p.speechRate < usual)
        while (Speaker.pace(p, -1)) Unit
        assertEquals("il reste compréhensible", 0.7f, p.speechRate)
        while (Speaker.pace(p, 1)) Unit
        assertEquals(1.75f, p.speechRate)
        Speaker.pace(p, 0)
        assertEquals(Prefs.DEFAULT_RATE, p.speechRate)
    }
}
