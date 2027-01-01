package com.pasapasdev.guidage

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** Les trajets déjà montrés : retenus, retrouvés, oubliés, et effacés sur demande. */
@RunWith(RobolectricTestRunner::class)
class RouteBookTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val book get() = RouteBook(app)

    private fun tap(name: String) = GuideStep(Act.TAP, listOf(name))
    private val open = GuideStep(Act.OPEN, app = "WhatsApp")
    private val route = listOf(open, GuideStep(Act.PICK, say = "Choisis à qui."), tap("Joindre"), tap("Galerie"), GuideStep(Act.END, say = "C'est parti."))

    private fun screen(pkg: String, vararg labels: String) =
        GuideScreen(pkg, labels.mapIndexed { i, l -> Spot(l, Zone(0, 200 + i * 160, 1080, 340 + i * 160), clickable = true, pkg = pkg) }, 1080, 2400)

    @Test
    fun theSameQuestionInOtherWordsFindsIt() {
        assertTrue(book.keep("Envoyer une photo sur WhatsApp", route))
        listOf("envoyer une photo sur WhatsApp", "envoyer des photos avec l'appli WhatsApp", "Envoyer photo sur whatsapp !").forEach { assertNotNull(it, book.find(it)) }
        assertNull(book.find("envoyer une photo sur Instagram"))
        assertEquals("rien ne se perd en route", route, book.find("envoyer une photo sur WhatsApp")!!.steps)
        assertEquals("WhatsApp › Joindre › Galerie", book.all().single().summary)
    }

    @Test
    fun itStartsAgainFromWhereTheUserIs() {
        book.keep("envoyer une photo sur WhatsApp", route)
        val known = book.find("envoyer une photo sur WhatsApp")!!
        val pkg = { name: String -> if (name == "WhatsApp") "com.whatsapp" else null }
        assertEquals("depuis une autre appli : tout le trajet", 5, known.from(screen("com.miui.home", "WhatsApp"), pkg)!!.size)
        assertEquals("déjà dans la conversation", "Joindre", known.from(screen("com.whatsapp", "Appel vidéo", "Joindre"), pkg)!!.first().name)
        assertEquals("dans l'appli, ailleurs", Act.OPEN, known.from(screen("com.whatsapp", "Discussions", "Marie"), pkg)!!.first().act)
        // Un trajet qui commence au milieu d'une appli ne vaut que devant cet écran
        book.keep("joindre une photo", listOf(tap("Joindre"), tap("Galerie")))
        val part = book.find("joindre une photo")!!
        assertNull(part.from(screen("com.miui.home", "WhatsApp"), pkg))
        assertEquals(2, part.from(screen("com.whatsapp", "Joindre"), pkg)!!.size)
    }

    @Test
    fun whatIsNotKept() {
        assertFalse("rien à montrer", book.keep("envoyer une photo", listOf(open, GuideStep(Act.END))))
        assertFalse("demande trop vague", book.keep("photo", route))
        assertFalse("banque", book.keep("faire un virement bancaire à Paul", route))
        assertFalse("un bouton sensible", book.keep("ouvrir le coffre", listOf(tap("Entrer mon code PIN"), tap("Mot de passe"))))
        assertTrue(book.all().isEmpty())
    }

    @Test
    fun oldOnesGoFirst() {
        repeat(RouteBook.MAX + 5) { book.keep("ouvrir le menu numéro $it", route); Thread.sleep(2) }
        assertEquals(RouteBook.MAX, book.all().size)
        assertNull(book.find("ouvrir le menu numéro 0"))
        assertNotNull(book.find("ouvrir le menu numéro ${RouteBook.MAX + 4}"))
        book.forgetAll(); assertTrue(book.all().isEmpty())
    }

}
