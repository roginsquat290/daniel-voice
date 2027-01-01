package com.pasapasdev.guidage

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Montre-moi comment » : la consigne suit l'endroit visé, mesuré à l'écran, et non ce que l'IA croit savoir de lui. */
class GuideTextTest {

    private fun step(act: String, say: String, vararg on: String, at: String = "") =
        GuideStep.of(JSONObject().put("do", act).put("say", say).put("on", JSONArray(on.toList())).put("at", at))!!

    // ------------------------------------------------------------------ où c'est

    private fun place(l: Int, t: Int, r: Int, b: Int, keyboard: Int = 0) = GuideText.place(Zone(l, t, r, b), GuideScreen("x", emptyList(), 1080, 2400, keyboardTop = keyboard))

    @Test
    fun thePlaceIsMeasuredOnTheScreen() {
        assertEquals("En bas à droite", place(932, 2110, 1064, 2242))
        assertEquals("En haut à droite", place(920, 90, 1060, 240))
        assertEquals("En haut à gauche", place(0, 90, 110, 240))
        assertEquals("En bas au milieu", place(440, 2110, 640, 2242))
        assertEquals("À gauche", place(40, 1100, 300, 1300))
        assertEquals("Au milieu de l'écran", place(440, 1100, 640, 1300))
        assertEquals("une ligne entière", "En haut de l'écran", place(0, 400, 1080, 600))
        assertEquals("Au milieu de l'écran", place(0, 1100, 1080, 1300))
        assertEquals("En bas de l'écran", place(0, 1900, 1080, 2100))
        assertEquals("presque toute la page : rien à dire", "", place(0, 200, 1080, 2300))
        assertEquals("le clavier est le meilleur repère", "Juste au-dessus du clavier, à droite", place(932, 1330, 1064, 1462, keyboard = 1478))
        assertEquals("Juste au-dessus du clavier", place(130, 1330, 900, 1462, keyboard = 1478))
        assertEquals("la partie visible compte, pas l'écran entier", "En haut à droite", place(920, 90, 1060, 240, keyboard = 1478))
    }

    @Test
    fun thePlaceAndTheGestureMakeOneSentence() {
        assertEquals("En bas à droite, garde ton doigt appuyé sur le micro pour enregistrer.", GuideText.with("En bas à droite", "Garde ton doigt appuyé sur le micro pour enregistrer."))
        assertEquals("En haut de l'écran, touche « Marie ».", GuideText.with("En haut de l'écran", "Touche « Marie »."))
        assertEquals("En bas, écris « J'arrive ».", GuideText.with("En bas", "Écris « J'arrive »."))
        assertEquals("une phrase qui commence autrement garde son ordre", "Ta photo est prête, touche Envoyer. C'est en bas à droite.", GuideText.with("En bas à droite", "Ta photo est prête, touche Envoyer."))
        assertEquals("Touche ici.", GuideText.with("", "Touche ici."))
    }

    @Test
    fun beforeItIsFoundTheAiMayHelp() {
        assertEquals("En bas à droite", GuideText.expected("bas droite"))
        assertEquals("En haut", GuideText.expected("haut"))
        assertEquals("À gauche", GuideText.expected("gauche"))
        assertEquals("", GuideText.expected(""))
    }

    // ------------------------------------------------------------------ la phrase de l'IA

    /** Ce que l'IA dit de l'endroit quitte la phrase : le téléphone le mesure et le dit lui-même. */
    @Test
    fun whatTheAiSaysOfThePlaceIsTakenOut() {
        fun split(say: String, vararg on: String) = GuideText.placeless(say, on.toList())
        assertEquals("Garde ton doigt appuyé sur le micro pour enregistrer." to "bas droite", split("Garde ton doigt appuyé sur le micro en bas à droite pour enregistrer."))
        assertEquals("Touche les trois points." to "haut droite", split("Touche les trois points, en haut à droite."))
        assertEquals("Touche les trois points." to "haut droite", split("En haut à droite, touche les trois points."))
        assertEquals("Touche le trombone." to "bas", split("Touche le trombone situé en bas de l'écran."))
        assertEquals("Touche ton profil." to "haut gauche", split("Touche ton profil dans le coin supérieur gauche de l'écran."))
        assertEquals("Touche le rond pour filmer." to "", split("Touche le rond au milieu de l'écran pour filmer."))
        assertEquals("Touche la loupe (elle cherche partout)." to "haut", split("Touche la loupe en haut (elle cherche partout)."))
        assertEquals("rien d'autre que l'endroit : la phrase habituelle" , "" to "bas droite", split("Touche en bas à droite."))
        // Par rapport à autre chose : cela aide vraiment, et reste
        listOf("Touche la flèche à droite du champ.", "Touche le bouton au milieu de la vidéo.", "Touche ton nom en haut de la liste.", "Touche « Mettre en haut ».").forEach { assertEquals(it to "", split(it)) }
        assertEquals("le nom du bouton ne change pas", "Touche Épingler en haut." to "", split("Touche Épingler en haut.", "Épingler en haut"))
        assertEquals("Touche + pour ajouter." to "bas droite", split("Touche + en bas à droite pour ajouter."))
    }

    @Test
    fun aRouteAlreadySavedIsImprovedToo() {
        val s = step("long", "Garde ton doigt appuyé sur le micro en bas à droite pour enregistrer.")
        assertEquals(listOf("micro"), s.on)
        assertEquals("bas droite", s.at)
        assertEquals("Garde ton doigt appuyé sur le micro pour enregistrer.", s.say)
        assertTrue("il y a un endroit à entourer", s.located && s.talks)
        assertEquals("relue, elle ne change plus", s, GuideStep.of(s.toJson()))
        assertEquals("l'endroit le plus précis gagne", "bas droite", step("tap", "Touche le trombone en bas à droite.", "Joindre", at = "bas").at)
        assertEquals("un choix de l'utilisateur garde sa phrase", "Choisis une photo en bas.", step("pick", "Choisis une photo en bas.").say)
    }

    /** L'IA oublie parfois de nommer le bouton à part. */
    @Test
    fun theButtonIsFoundInTheSentence() {
        mapOf(
            "Garde ton doigt appuyé sur le micro pour enregistrer." to "micro", "Maintiens le micro, puis parle." to "micro", "Reste appuyé longuement sur l'icône du micro." to "micro",
            "Appuie longuement sur le bouton micro vert." to "micro", "Touche et garde appuyé le micro pour parler." to "micro",
            "Touche le trombone." to "trombone", "Touche les trois points pour ouvrir le menu." to "trois points", "Touche la petite loupe." to "loupe",
            "Touche la loupe." to "loupe", "Appuie sur l'icône en forme de trombone." to "trombone", "Touche « Nouveau groupe » pour commencer." to "Nouveau groupe",
            "Touche Galerie." to "Galerie", "Touche Nouvelle discussion pour écrire." to "Nouvelle discussion", "Touche l'onglet Appels." to "Appels", "Touche la flèche verte." to "flèche verte",
            // L'utilisateur choisit
            "Garde le doigt appuyé sur le message." to "", "Touche la photo de ton choix." to "", "Touche ta conversation avec Marie." to "", "Touche le contact à appeler." to "", "Garde le doigt appuyé sur la photo à supprimer." to "",
            // Rien de clair
            "Touche le bouton vert." to "", "Touche ici." to "", "Voilà la suite." to "", "" to ""
        ).forEach { (say, name) -> assertEquals(say, name, GuideText.named(say)) }
        listOf("micro", "trombone", "loupe", "trois points", "flèche verte").zip(listOf("Message vocal", "Joindre", "Rechercher", "Plus d'options", "Envoyer")).forEach { (drawn, read) ->
            assertTrue("« $drawn » est « $read » : ${GuideMatch.name(drawn, read)}", GuideMatch.name(drawn, read) >= GuideMatch.SURE)
        }
        assertTrue("suivi de son mode d'emploi", GuideMatch.name("micro", "Message vocal, appuyez deux fois et maintenez pour enregistrer") >= GuideMatch.ENOUGH)
    }

    // ------------------------------------------------------------------ parler dans un micro

    @Test
    fun releasingIsNotAnotherGesture() {
        val r = Route()
        listOf(step("long", "Garde ton doigt sur le micro.", "Micro"), step("tap", "Relâche pour envoyer.", "Envoyer"), step("end", "C'est envoyé.")).forEach { r.add(it) }
        assertEquals(listOf(Act.LONG, Act.END), r.steps().map { it.act })
        assertEquals("pareil pour un trajet retenu", 2, Route(listOf(step("long", "Garde ton doigt sur le micro.", "Micro"), step("swipe", "Lâche le micro."), step("end", "Fini.")), closed = true).steps().size)
        assertTrue(step("tap", "Touche le micro.", "Message vocal").talks)
        assertFalse(step("tap", "Touche Envoyer.", "Envoyer").talks)
        assertFalse("seulement après un appui", GuideText.releases("Touche Relâcher."))
    }
}
