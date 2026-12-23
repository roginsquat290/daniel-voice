package com.daniel.voice

import android.app.Application
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** La question de Daniel hors de ses écrans : la carte par-dessus l'appli en cours, et la notification. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class QuestionsUiTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun find(v: View, tag: String): View? = v.findViewWithTag(tag)

    @Test
    fun theCardAnswersByTouch() {
        val got = CopyOnWriteArrayList<String>()
        val card = AskCard(app, onAnswer = { _, a -> got.add(a) }, onSpeak = { got.add("voix") })
        val v = card.build(app, Questions.Question(7, "J'envoie ?", "Un long message"))
        assertNotNull(allTexts(v).firstOrNull { it == "Un long message" })
        (find(v, "question:oui") as Button).performClick()
        assertTrue("un doigt déjà en route ne répond pas", got.isEmpty())
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS)
        (find(v, "question:oui") as Button).performClick()
        assertEquals(listOf("Oui"), got)

        val choice = card.build(app, Questions.Question(8, "Quel créneau ?", choices = listOf("9 h", "14 h")))
        ShadowLooper.idleMainLooper(600, TimeUnit.MILLISECONDS)
        (find(choice, "question:choix1") as Button).performClick(); (find(choice, "question:voix") as Button).performClick()
        assertEquals(listOf("Oui", "14 h", "voix"), got)
    }

    /** Dix minutes après, on ne sait plus de quelle mission il s'agit, ni ce qui se passe si on ne répond pas. */
    @Test
    fun theQuestionSaysWhichMissionAsksAndWhatSilenceMeans() {
        val card = AskCard(app, { _, _ -> }, {})
        val q = Questions.Question(5, "J'envoie à « Paul Martin » ?", mission = "Retrouve mes factures")
        val shown = allTexts(card.build(app, q))
        assertTrue("$shown", "Pour ta mission : Retrouve mes factures" in shown)
        assertTrue("$shown", "Sans réponse, je ne fais rien." in shown)
        assertEquals("Tu peux aussi dire « oui » ou « non ». Sans réponse, je ne fais rien.", q.hint(voice = true))
        val free = Questions.Question(6, "À quel nom ?", choices = emptyList())
        assertEquals("", free.hint(voice = true)); assertEquals("", free.reminder)
        assertTrue(allTexts(card.build(app, free)).none { it.startsWith("Pour ta mission") || it.contains("Sans réponse") })
    }

    private fun allTexts(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is android.view.ViewGroup -> (0 until v.childCount).flatMap { allTexts(v.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun theNotificationOffersTheSameAnswers() {
        val q = Questions.Question(9, "J'envoie à Paul ?")
        AskNotification.show(app, q, onScreen = false)
        val nm = app.getSystemService(NotificationManager::class.java)
        val n = shadowOf(nm).allNotifications.single { it.channelId == "daniel_questions" }
        assertEquals("J'envoie à Paul ?", n.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(listOf("Oui", "Non"), n.actions.map { it.title.toString() })
        // Le bouton répond sans démarrer l'écoute : le micro peut être refusé
        assertTrue(n.actions.all { shadowOf(it.actionIntent).isBroadcastIntent })
        val i = shadowOf(n.actions[1].actionIntent).savedIntent
        assertEquals(AnswerReceiver::class.java.name, i.component?.className)
        assertEquals("Non", i.getStringExtra(AnswerReceiver.EXTRA_ANSWER))
        val got = CopyOnWriteArrayList<String?>()
        val open = Questions.open("J'envoie à Marie ?") { got.add(it) }
        AnswerReceiver().onReceive(app, i)
        assertTrue("une vieille notification ne répond pas à une nouvelle question", got.isEmpty())
        AnswerReceiver().onReceive(app, AnswerReceiver.intent(app, open.id, "Oui"))
        assertEquals(listOf<String?>("Oui"), got.toList())
        AskNotification.cancel(app)
        assertTrue(shadowOf(nm).allNotifications.none { it.channelId == "daniel_questions" })
    }

    /** Avant Android 12, un bouton de notification répond sans déverrouiller : on n'accepte alors qu'un refus. */
    @Test
    fun aLockedPhoneCannotAgree() {
        assertTrue(AskNotification.mayAnswer(app, "Oui"))
        shadowOf(app.getSystemService(KeyguardManager::class.java)).run { setIsDeviceLocked(true); setKeyguardLocked(true) }
        assertFalse(AskNotification.mayAnswer(app, "Oui")); assertFalse(AskNotification.mayAnswer(app, "14 h"))
        assertTrue(AskNotification.mayAnswer(app, "Non"))
        assertFalse("la carte n'est jamais montrée", AskCard(app, { _, _ -> }, {}).show(Questions.Question(1, "J'envoie ?")))
    }
}
