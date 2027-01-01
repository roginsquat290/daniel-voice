package com.pasapasdev.guidage

import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** La carte du pas à pas : la flèche « précédent », les réponses à toucher, le choix de l'appli, et la touche du clavier. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = XIAOMI)
class GuideCardButtonsTest : FakePhone() {

    private companion object { const val GMAIL = "com.google.android.gm"; const val OUTLOOK = "com.microsoft.office.outlook" }

    private fun visible(tag: String) = onCard<View>(tag)?.visibility == View.VISIBLE
    private fun press(tag: String) = onCard<View>(tag)!!.performClick()
    private fun changed() = event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
    private fun ask(say: String, vararg on: String) = act("do" to "ask", "say" to say, "on" to JSONArray(on.toList()))

    @Test
    fun theArrowShowsTheInstructionBefore() {
        screen(text("Discussions"), button("Marie"), button("Paul")); changed()
        routes(route(tap("Marie", "Touche Marie."), tap("Joindre", "Touche le trombone."), act("do" to "end", "say" to "Choisis.")))
        show("envoyer un dessin à Marie")
        until("première consigne") { consigne() == "Touche Marie." }
        assertFalse("rien à revoir", visible("guide:precedent"))
        touch("Marie"); screen(text("Marie"), button("Joindre"), button("Appel vidéo"), field("Message")); changed()
        until("deuxième consigne") { consigne() == "Touche le trombone." }
        val arrow = onCard<View>("guide:precedent")!!
        assertTrue(visible("guide:precedent"))
        assertTrue("assez grande pour un doigt : ${arrow.width}", arrow.width >= 48 * app.resources.displayMetrics.density && arrow.height >= 48 * app.resources.displayMetrics.density)
        assertEquals("Revoir la consigne d'avant", arrow.contentDescription)
        press("guide:precedent")
        until("la consigne d'avant") { consigne() == "Touche Marie." }
        assertEquals("Continuer", onCard<TextView>("guide:ouvrir")!!.text.toString())
        assertFalse("il n'y en a pas d'autre avant", visible("guide:precedent"))
        assertFalse(visible("guide:fait"))
        press("guide:ouvrir")
        until("la consigne du moment") { consigne() == "Touche le trombone." }
        assertTrue(visible("guide:fait"))
        touch("Joindre"); end()
        assertEquals("Choisis.", said.last())
        assertEquals("une seule demande à l'IA", 1, seen.size)
    }

    /** « Amélioration image » : une question, de grands boutons, puis le guidage de la réponse. */
    @Test
    fun aVagueRequestIsClarifiedOnTheCard() {
        chat(); changed()
        routes(route(ask("Que veux-tu améliorer ?", "Rendre une photo plus nette", "Agrandir une image")), route(tap("Envoyer", "Touche Envoyer."), act("do" to "end", "say" to "Voilà.")))
        show("amélioration image")
        until("la question") { sentence() == "Que veux-tu améliorer ?" }
        val choices = listOf("guide:choix0", "guide:choix1").map { onCard<TextView>(it)!! }
        assertEquals(listOf("Rendre une photo plus nette", "Agrandir une image"), choices.map { it.text.toString() })
        assertNull(onCard<View>("guide:choix2"))
        choices.forEach { assertTrue("${it.height}", it.height >= 48 * app.resources.displayMetrics.density) }
        assertFalse("« C'est fait » n'a pas de sens ici", visible("guide:fait"))
        assertEquals("lue avec ses réponses", "Que veux-tu améliorer ? Rendre une photo plus nette. Agrandir une image.", said.last())
        press("guide:choix0")
        until("le guidage") { consigne() == "Touche Envoyer." }
        assertTrue(seen[1], "rendre une photo plus nette" in seen[1])
        assertNull("les réponses ont disparu", onCard<View>("guide:choix0"))
        assertTrue(visible("guide:fait"))
        touch("Envoyer"); end()
        assertEquals("Voilà.", said.last())
    }

    @Test
    fun aQuestionCanBeStopped() {
        chat(); changed()
        routes(route(ask("Que veux-tu améliorer ?", "Une photo", "Un texte")))
        show("amélioration")
        until("la question") { sentence() == "Que veux-tu améliorer ?" }
        press("guide:arreter"); end()
        assertEquals(1, seen.size)
        assertEquals("D'accord, j'arrête de te montrer.", said.last())
    }

    /** Deux applis de mail : Guidâge demande laquelle, une fois, puis s'en souvient. */
    @Test
    fun whichMailAppIsAskedOnce() {
        FakeApps(app).run { install("Gmail", GMAIL); install("Outlook", OUTLOOK) }
        Hand.brain = null; Prefs(app).apiKey = ""
        assertEquals("connu sans IA", Hand.Way.Show, Hand.way(app, "envoyer un mail", "envoyer un mail"))
        chat(); changed()
        show("envoyer un mail")
        until("la question") { sentence() == "Avec quelle application ?" }
        assertEquals(setOf("Gmail", "Outlook"), listOf("guide:choix0", "guide:choix1").map { onCard<TextView>(it)!!.text.toString() }.toSet())
        press(if (onCard<TextView>("guide:choix0")!!.text.toString() == "Gmail") "guide:choix0" else "guide:choix1")
        until("Gmail s'ouvre") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == GMAIL }
        screen(button("Nouveau message", GMAIL), button("Rechercher dans les messages", GMAIL), text("Principale", GMAIL)); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, GMAIL)
        until("le premier geste") { consigne() == "Touche Nouveau message." }
        Hand.stop(); end()
        chat(); changed()
        show("envoyer un mail")
        until("sans question") { sentence() == "J'ouvre Gmail." || consigne() == "Touche Nouveau message." }
        Hand.stop(); end()
        RouteBook(app).forgetAll()
        assertEquals("« Oublier les chemins retenus » oublie aussi ce choix", "", Prefs(app).usualApp("mails"))
    }

    // ------------------------------------------------------------------ le clavier et la barre de navigation

    private val d get() = app.resources.displayMetrics.density
    private val size get() = Rect(0, 0, app.resources.displayMetrics.widthPixels, app.resources.displayMetrics.heightPixels)
    private fun phone() = GuidePhone(service.get(), AppLauncher(app), speak = {}, onButton = {}, onLost = {})

    private fun key(name: String, l: Int, t: Int, r: Int, b: Int, id: String = "") = AccessibilityNodeInfo().apply {
        packageName = "com.google.android.inputmethod.latin"; isVisibleToUser = true; isClickable = true; contentDescription = name; if (id.isNotEmpty()) viewIdResourceName = id
        setBoundsInScreen(Rect(l, t, r, b))
    }

    private fun keyboard(vararg keys: AccessibilityNodeInfo) {
        val s = size
        fun window(type: Int, r: Rect, vararg nodes: AccessibilityNodeInfo) = AccessibilityWindowInfo().also { w ->
            val root = AccessibilityNodeInfo().apply { packageName = nodes.firstOrNull()?.packageName ?: "clavier"; isVisibleToUser = true; setBoundsInScreen(r) }
            nodes.forEach { shadowOf(root).addChild(it) }
            shadowOf(w).setRoot(root); shadowOf(w).setType(type); shadowOf(w).setBoundsInScreen(r)
        }
        shadowOf(service.get()).setWindows(listOf(window(AccessibilityWindowInfo.TYPE_APPLICATION, s, field("Rechercher")), window(AccessibilityWindowInfo.TYPE_INPUT_METHOD, Rect(0, s.height() * 2 / 3, s.width(), s.height()), *keys)))
    }

    @Test
    fun theKeyIsReadOnTheKeyboard() {
        val s = size
        val (w, h) = s.width() to s.height()
        val ring = Zone(w - 160, h - 260, w - 10, h - 140)
        keyboard(key("a", 20, h - 600, 120, h - 480), key("Espace", 300, h - 260, 700, h - 140), key("Rechercher", ring.left, ring.top, ring.right, ring.bottom, "com.google.android.inputmethod.latin:id/key_pos_ime_action"))
        phone().enterKey().let { assertEquals("Rechercher", it?.name); assertEquals(ring, it?.zone) }
        // Un clavier qui ne nomme pas ses touches de la même façon : son nom et sa place suffisent
        keyboard(key("Rechercher des émojis", 20, h - 700, 200, h - 620), key("Entrée", ring.left, ring.top, ring.right, ring.bottom))
        phone().enterKey().let { assertEquals("Entrée", it?.name); assertEquals(ring, it?.zone) }
        // Les mots proposés au-dessus des lettres montrent ce que la personne écrit : ils ne sont même pas lus
        val read = ArrayList<String>()
        fun word(s: String, l: Int) = object : CharSequence by s { override fun toString(): String { read.add(s); return s } }.let { name -> key("", l, h * 2 / 3 + 10, l + 300, h * 2 / 3 + 100).apply { text = name } }
        keyboard(word("envoyer", 20), word("rechercher", 700))
        assertNotNull("le clavier est ouvert", phone().enterKey())
        assertNull("mais sa touche n'est pas sûre", phone().enterKey()!!.zone)
        assertEquals("rien de ce qui est proposé n'a été lu", emptyList<String>(), read)
        screen(field("Rechercher"))
        assertNull("aucun clavier", phone().enterKey())
    }

    @After fun noBar() { GuidePhone.bar = null }

    /** Une barre à trois boutons, comme sur le téléphone de Florian : les applis dessinent dessous, mais rien ne s'y voit ni ne s'y touche. */
    @Test
    fun whatTheNavigationBarHidesIsNotShown() {
        fun labels() = phone().screen().spots.map { it.label }
        val (w, h) = size.width() to size.height()
        fun at(label: String, t: Int, b: Int) = button(label).apply { setBoundsInScreen(Rect(20, t, w - 20, b)) }
        screen(at("Marie", h - 400, h - 260), at("Paul", h - 250, h - 110), at("Léa", h - 140, h - 10), at("Garage", h - 100, h))
        assertEquals("avec les gestes, tout se touche", listOf("Marie", "Paul", "Léa", "Garage"), labels())
        GuidePhone.bar = 132
        assertEquals("Léa n'en laisse voir qu'un trait, Garage rien", listOf("Marie", "Paul"), labels())
        assertEquals("l'anneau s'arrête à la barre", h - 132, phone().screen().spots.last().zone.bottom)
        // Un clavier qui ne dit rien de ses touches : sous la barre, leur place est la même partout
        keyboard()
        val key = phone().enterKey()!!
        assertEquals("", key.name)
        assertTrue("${key.zone}", key.zone!!.let { it.right > w - 40 && it.left > w * 3 / 4 && it.bottom < h - 132 && it.top > h - 132 - h / 12 })
    }
}
