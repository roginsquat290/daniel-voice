package com.daniel.voice

import android.graphics.Rect
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * « Montre-moi comment », du début à la fin : le vrai suivi, la vraie carte et la vraie mémoire, sur un écran simulé. Le test tient le
 * rôle de l'utilisateur, et l'IA ne doit répondre qu'une fois.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ShowMeOnPhoneTest : AgentOnFakePhone() {

    private fun AccessibilityNodeInfo.at(left: Int, top: Int, right: Int, bottom: Int) = apply { setBoundsInScreen(Rect(left, top, right, bottom)) }
    private fun conversation() = screen(
        text("Paul Martin").at(200, 90, 700, 190), text("Tu viens ce soir ?").at(40, 700, 600, 800), field("Message").at(20, 2400, 800, 2520), button("Joindre").at(820, 2400, 960, 2520)
    )
    private fun menu() = screen(button("Galerie"), button("Document"), button("Contact"))
    private fun photo() = screen(text("Aperçu"), button("Recadrer"), button("Envoyer"))
    private val photoRoute = route(tap("Joindre", "Touche le trombone."), tap("Galerie", "Touche Galerie."), tap("Envoyer", "Touche la flèche verte."), act("do" to "end", "say" to "Ta photo est partie."))

    /** L'utilisateur suit les trois consignes. */
    private fun sendsThePhoto(told: Boolean = true) {
        fun app(change: () -> Unit) { change(); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED); event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) }
        until("premier geste") { consigne() == "Touche le trombone." && onRing("Joindre") }
        touch("Joindre", told); app(::menu)
        until("deuxième geste") { consigne() == "Touche Galerie." && onRing("Galerie") }
        touch("Galerie", told); app(::photo)
        until("troisième geste") { consigne() == "Touche la flèche verte. Attention, ça part tout de suite." }
        touch("Envoyer", told); app(::conversation)
        end()
    }

    /** La carte est placée : l'endroit entouré est trouvé. */
    private fun onRing(label: String) = said.isNotEmpty() && TaskStatus.steps.isNotEmpty() && card()?.let { it.height > 1 } == true && label.isNotEmpty()

    private fun card(): WindowManager.LayoutParams? = windows().firstOrNull { it.findViewWithTag<View>("guide:consigne") != null }?.layoutParams as? WindowManager.LayoutParams

    @Test
    fun oneAnswerIsEnoughForTheWholeRoute() {
        routes(photoRoute)
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        sendsThePhoto()
        assertEquals("Je te montre.", said.first())
        assertEquals("Ta photo est partie.", said.last())
        assertEquals("une seule demande à l'IA : $seen", 1, seen.size)
        assertTrue("Daniel n'a rien touché : $done", done.isEmpty())
        assertTrue("la carte est rangée", consigne().isEmpty())
        assertFalse(TaskStatus.active)
        assertFalse("ce que Paul a écrit ne part pas : ${seen[0]}", seen[0].contains("ce soir"))
        assertTrue(seen[0], seen[0].contains("envoyer une photo à Paul") && seen[0].contains("« Joindre »"))
    }

    /** Compose, Flutter, jeux : l'appli ne dit pas qu'on l'a touchée. La carte l'apprend quand même, et l'écran confirme. */
    @Test
    fun appsThatHideTheirTouchesAreFollowedToo() {
        routes(photoRoute)
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        sendsThePhoto(told = false)
        assertEquals("Ta photo est partie.", said.last())
        assertEquals(1, seen.size)
    }

    @Test
    fun askedAgainItNeedsNoAi() {
        routes(photoRoute)
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        sendsThePhoto()
        val known = RouteBook(app).find("envoyer une photo à paul")
        assertEquals(listOf(Act.TAP, Act.TAP, Act.TAP, Act.END), known!!.steps.map { it.act })
        // Plus d'IA du tout
        cp.agent.brain = null
        Prefs(app).apiKey = ""
        said.clear(); seen.clear()
        cp.handle("montre-moi comment envoyer une photo à Paul")
        sendsThePhoto()
        assertEquals("tout de suite la première consigne", "En bas à droite, touche le trombone.", said.first())
        assertEquals("Ta photo est partie.", said.last())
        assertEquals(2, RouteBook(app).find("envoyer une photo à Paul")!!.uses)
        // Un autre trajet a toujours besoin d'une IA
        said.clear()
        cp.handle("montre-moi comment bloquer un numéro")
        assertTrue(said.single(), said.single().contains("il me faut une IA"))
    }

    /** « … sur WhatsApp » : l'appli s'ouvre pendant que l'IA réfléchit encore. */
    @Test
    fun theNamedAppOpensAtOnce() {
        val answer = CountDownLatch(1)
        cp.agent.brain = { p -> seen.add(p); answer.await(20, TimeUnit.SECONDS); route(tap("Nouveau groupe"), act("do" to "end", "say" to "Ton groupe est créé.")) }
        screen(button("Appareil photo", HOME), button("WhatsApp", HOME))
        cp.handle("Montre-moi comment créer un groupe sur WhatsApp")
        until("WhatsApp s'ouvre") { shadowOf(app).peekNextStartedActivity()?.component?.packageName == WHATSAPP }
        assertTrue("la réponse n'est pas encore là", answer.count == 1L && cp.agent.guiding)
        screen(text("Discussions"), button("Nouveau groupe"), button("Marie"))
        event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        answer.countDown()
        until("consigne") { consigne() == "Touche « Nouveau groupe »." }
        assertTrue("l'IA sait que l'appli est ouverte : ${seen[0]}", seen[0].contains("WhatsApp vient de s'ouvrir"))
        touch("Nouveau groupe"); screen(text("Nouveau groupe"), field("Rechercher")); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        end()
        assertEquals("Ton groupe est créé.", said.last())
        assertEquals("l'appli fait partie de ce qui est retenu", Act.OPEN, RouteBook(app).find("créer un groupe sur WhatsApp")!!.steps.first().act)
    }

    /** Bouton d'alimentation : plus personne ne regarde, Daniel range tout et n'ajoute rien. */
    @Test
    fun turningTheScreenOffEndsItQuietly() {
        routes(photoRoute)
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        until("consigne dite") { "En bas à droite, touche le trombone." in said }
        val heard = said.toList()
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).turnScreenOn(false)
        end()
        assertEquals(heard, said)
        assertTrue("la carte est rangée", consigne().isEmpty())
        assertNull("un trajet interrompu n'est pas retenu", RouteBook(app).find("envoyer une photo à Paul"))
    }

    /** La carte ne couvre ni l'endroit entouré ni le clavier, et l'anneau laisse passer les doigts. */
    @Test
    fun theCardStaysOutOfTheWay() {
        routes(route(tap("Joindre"), act("do" to "end")))
        conversation()
        cp.handle("Montre-moi comment joindre un document")
        until("consigne") { consigne() == "Touche « Joindre »." }
        val p = card()!!
        val place = Rect(820, 2400, 960, 2520)
        assertFalse("carte en ${p.x}, ${p.y}, ${p.width} x ${p.height}", Rect(p.x, p.y, p.x + p.width, p.y + p.height).intersect(place))
        assertTrue("l'écran ne s'éteint pas pendant qu'on lit la consigne", p.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
        val all = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
        assertEquals("le reste de l'écran reste à l'utilisateur, et ses touchers se voient", all, p.flags and all)
        val ring = windows().map { it.layoutParams as WindowManager.LayoutParams }.first { it.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0 }
        assertEquals(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, ring.type)
        cp.cancelAgent(); end()
        assertTrue("tout est rangé", windows().none { (it.layoutParams as? WindowManager.LayoutParams)?.title == "Daniel" })
    }

    @Test
    fun wordsWorkWhileShowing() {
        routes(route(tap("Joindre", "Touche le trombone."), tap("Document", "Touche Document."), act("do" to "end", "say" to "Voilà.")))
        screen(text("Paul Martin"), button("Joindre"), button("Document"))
        cp.handle("Montre-moi comment joindre un document")
        until("consigne") { said.lastOrNull() == "En haut à gauche, touche le trombone." }
        said.clear()
        cp.handle("répète")
        until("répétée") { said.lastOrNull() == "En haut à gauche, touche le trombone." }
        cp.handle("où en es-tu")
        until("où il en est") { said.last() == "Je te montre où toucher. En haut à gauche, touche le trombone." }
        assertFalse("un mot entendu sans « Daniel » : seulement les plus sûrs", cp.guideWord("ok", named = false) || cp.guideWord("continue", named = false))
        cp.handle("suivant")
        until("la suite") { consigne() == "Touche Document." }
        assertTrue(cp.guideWord("c est fait", named = false))
        end()
        assertFalse("après le guidage, ces mots redeviennent ordinaires", cp.guideWord("suivant"))
        assertNull("passé à la main : pas assez sûr pour être retenu", RouteBook(app).find("joindre un document"))
    }

    @Test
    fun theButtonsOfTheCardWork() {
        routes(route(tap("Joindre"), tap("Document"), act("do" to "end")))
        screen(text("Paul Martin"), button("Joindre"), button("Document"))
        cp.handle("Montre-moi comment joindre un document")
        until("consigne") { consigne() == "Touche « Joindre »." }
        assertEquals("1 sur 2", onCard<android.widget.TextView>("guide:compteur")!!.text.toString())
        onCard<View>("guide:fait")!!.performClick()
        until("la suite") { consigne() == "Touche « Document »." }
        onCard<View>("guide:arreter")!!.performClick()
        end()
        assertEquals(GuideText.STOPPED, said.last())
        assertEquals("rien n'est retenu", emptyList<RouteBook.Known>(), RouteBook(app).all())
    }

    /** « Stop » : celui qui arrête Daniel le dit déjà, le guidage n'ajoute rien. */
    @Test
    fun stoppedByVoiceItSaysNothingMore() {
        routes(photoRoute)
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        until("consigne") { said.lastOrNull() == "En bas à droite, touche le trombone." }
        said.clear()
        cp.cancelAgent(); end()
        assertTrue(said.toString(), said.isEmpty())
    }

    /** Une nouvelle demande remplace ce que Daniel est en train de montrer. */
    @Test
    fun anotherQuestionReplacesTheFirst() {
        routes(photoRoute, route(tap("Paul Martin", "Touche son nom."), act("do" to "end")))
        screen(button("Paul Martin"), field("Message"), button("Joindre"))
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        until("consigne") { consigne() == "Touche le trombone." }
        cp.handle("montre-moi comment voir le numéro de Paul")
        until("l'autre trajet") { consigne() == "Touche son nom." }
        assertEquals(2, seen.size)
    }

    /** L'écran n'est pas celui que l'IA imaginait : elle le regarde, une fois, et donne la suite. */
    @Test
    fun anUnexpectedScreenIsLookedAtOnce() {
        routes(route(tap("Joindre"), tap("Galerie"), act("do" to "end")), route(tap("Parcourir", "Touche Parcourir."), act("do" to "end", "say" to "Choisis ta photo.")))
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        until("consigne") { consigne() == "Touche « Joindre »." }
        touch("Joindre"); screen(text("Partager"), button("Parcourir"), button("Lieu")); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        until("la suite") { consigne() == "Touche Parcourir." }
        touch("Parcourir"); screen(text("Récentes"), button("Photo 1")); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        end()
        assertEquals("Choisis ta photo.", said.last())
        assertEquals(2, seen.size)
        assertTrue(seen[1], seen[1].contains("Déjà fait : Touche « Joindre ».") && seen[1].contains("« Galerie » n'est pas sur cet écran") && seen[1].contains("« Parcourir »"))
        // La fois suivante, ce téléphone est connu : le détour n'existe plus
        assertEquals(listOf("Joindre", "Parcourir", ""), RouteBook(app).find("envoyer une photo à Paul")!!.steps.map { it.name })
    }

    /** L'autre nom d'un bouton suffit : l'IA dit « Galerie », cette version de l'appli écrit « Photos et vidéos ». */
    @Test
    fun anotherNameForTheSameButtonNeedsNoAi() {
        routes(route(tap("Joindre"), tap("Galerie"), act("do" to "end")))
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        until("consigne") { consigne() == "Touche « Joindre »." }
        touch("Joindre"); screen(text("Partager"), button("Photos et vidéos"), button("Lieu")); event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
        until("reconnu") { consigne() == "Touche « Photos et vidéos »." }
        assertEquals(1, seen.size)
    }

    /** Un texte connu : l'édition complète l'écrit dans le champ vide, l'édition Google Play laisse l'utilisateur l'écrire. */
    @Test
    fun aTextIsWrittenOnlyByTheFullEdition() {
        routes(route(act("do" to "type", "on" to JSONArray(listOf("Message")), "text" to "J'arrive"), tap("Envoyer"), act("do" to "end", "say" to "C'est envoyé.")))
        val message = field("Message")
        screen(text("Paul Martin"), message, button("Envoyer"))
        cp.handle("Montre-moi comment écrire à Paul que j'arrive")
        if (!Edition.AUTONOMOUS_AI) {
            until("consigne") { consigne() == "Écris « J'arrive »." }
            assertTrue("Daniel n'écrit pas", done.isEmpty())
            message.text = "J'arrive"
            touch("Message", told = false); event(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)
        }
        until("envoi montré") { consigne().startsWith("Touche « Envoyer »") }
        assertEquals(if (Edition.AUTONOMOUS_AI) listOf("écrit J'arrive") else emptyList<String>(), done)
        touch("Envoyer"); screen(text("Paul Martin"), text("J'arrive"), field("Message")); event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        end()
        assertEquals("C'est envoyé.", said.last())
        assertFalse("jamais envoyé par Daniel : $done", done.any { it.startsWith("touche") })
    }

    /** « Montre-moi comment » attend le geste demandé, pas la première chose qui bouge à l'écran. */
    @Test
    fun scrollingWaitsForTheUser() {
        routes(route(act("do" to "scroll", "dir" to "bas", "on" to JSONArray(listOf("Mentions légales"))), tap("Mentions légales"), act("do" to "end")))
        screen(text("Actualités"), text("Paul a publié une photo"))
        cp.handle("Montre-moi comment lire les mentions légales")
        until("consigne") { consigne().contains("Fais défiler vers le bas") }
        repeat(12) { // une vidéo, une publicité, une notification
            event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED); event(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED)
            org.robolectric.shadows.ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS); Thread.sleep(20)
        }
        assertTrue("l'étape attend encore", cp.agent.guiding); assertEquals(1, seen.size)
        touch("", told = false); event(AccessibilityEvent.TYPE_VIEW_SCROLLED)
        screen(text("Actualités"), button("Mentions légales"))
        until("trouvé") { consigne() == "Touche « Mentions légales »." }
        cp.cancelAgent(); end()
    }

    /** Une question d'arrivée sans geste : l'IA répond, et rien ne reste à l'écran. */
    @Test
    fun aQuestionGetsItsAnswer() {
        routes(route(act("do" to "end", "say" to "Ton téléphone le fait déjà tout seul.")))
        conversation()
        cp.handle("Montre-moi comment économiser la batterie")
        end()
        assertEquals("Ton téléphone le fait déjà tout seul.", said.last())
        assertTrue(consigne().isEmpty() && RouteBook(app).all().isEmpty())
    }

    @Test
    fun withoutInternetItSaysSoAtOnce() {
        cp.agent.brain = { throw IllegalStateException("pas de connexion internet") }
        conversation()
        cp.handle("Montre-moi comment envoyer une photo à Paul")
        end()
        assertEquals("Je n'ai pas pu chercher le chemin : pas de connexion internet.", said.last())
        assertTrue(consigne().isEmpty())
    }

    private companion object { const val HOME = "com.android.launcher3" }
}
