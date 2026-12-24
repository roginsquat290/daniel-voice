package com.daniel.voice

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

/** Les trajets déjà montrés : retenus, retrouvés, oubliés, et visibles dans Mémoire. */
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
        Prefs(app).keepRoutes = false
        assertFalse("coupé dans Mémoire", book.keep("envoyer une photo sur WhatsApp", route))
        assertTrue(book.all().isEmpty())
    }

    @Test
    fun oldOnesGoFirst() {
        repeat(RouteBook.MAX + 5) { book.keep("ouvrir le menu numéro $it", route); Thread.sleep(2) }
        assertEquals(RouteBook.MAX, book.all().size)
        assertNull(book.find("ouvrir le menu numéro 0"))
        assertNotNull(book.find("ouvrir le menu numéro ${RouteBook.MAX + 4}"))
        book.setPinned("ouvrir le menu numéro 10", true)
        Prefs(app).memoryForgetDays = 30
        val later = System.currentTimeMillis() + 40 * 86_400_000L
        assertEquals("ce qui est gardé reste", RouteBook.MAX - 1, book.pruneStale(later))
        assertEquals(listOf("Ouvrir le menu numéro 10"), book.all().map { it.goal })
        book.keep("ouvrir le menu numéro 10", route)
        assertTrue("le rejouer le laisse gardé", book.all().single().run { pinned && uses == 2 })
    }

    /** Dans Mémoire, chaque trajet se voit et s'oublie, au doigt. */
    @Test
    fun theMemoryPageShowsAndForgetsThem() {
        book.keep("envoyer une photo sur WhatsApp", route)
        val c = Robolectric.buildActivity(MemoryActivity::class.java).setup()
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        fun texts(v: View): List<String> = if (v is TextView) listOf(v.text.toString()) else if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else emptyList()
        val all = texts(c.get().window.decorView)
        assertTrue(all.toString(), listOf("Montre-moi comment", "Envoyer une photo sur WhatsApp", "WhatsApp › Joindre › Galerie", "Retenir les gestes que Daniel t'a montrés").all { t -> all.any { it.contains(t) } })
        assertTrue(all.toString(), all.any { it.contains("1 montrée") })
        fun find(v: View): View? = if (v.contentDescription == "Oublier") v else if (v is ViewGroup) (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) } else null
        find(c.get().window.decorView)!!.performClick()
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        (org.robolectric.shadows.ShadowDialog.getLatestDialog() as android.app.AlertDialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
        assertTrue(book.all().isEmpty())
        c.pause().stop().destroy()
    }
}
