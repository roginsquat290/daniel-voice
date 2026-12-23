package com.daniel.voice

import com.daniel.voice.MagnifierSearch.Item
import com.daniel.voice.MagnifierSearch.Result
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La règle « trouver la loupe, toucher, écrire, valider », essayée sur de faux écrans. */
class MagnifierSearchTest {

    /**
     * Fausse appli : des écrans nommés, et l'écran où mène chaque libellé touché. Le temps n'avance que lorsqu'on attend.
     * [ime] : le clavier accepte la touche « Rechercher ».
     */
    private class Fake(
        val screens: Map<String, List<Item>>, var at: String = "accueil", val moves: Map<String, String> = emptyMap(),
        val ime: Boolean = true, val opensAfter: Long = 0
    ) : MagnifierSearch.Screen {
        var clock = 0L
        val done = ArrayList<String>()
        override fun items() = if (clock < opensAfter) emptyList() else screens[at].orEmpty()
        override fun tap(i: Item): Boolean { done += "touche ${i.label.ifEmpty { i.viewId }}"; moves[i.label.ifEmpty { i.viewId }]?.let { at = it }; return true }
        override fun type(i: Item, text: String): Boolean { done += "écrit $text dans ${i.label.ifEmpty { i.viewId }}"; moves["écrit"]?.let { at = it }; return true }
        override fun submit(i: Item): Boolean { if (ime) done += "valide"; return ime }
        override fun settle(maxMs: Long) { clock += maxMs }
        override fun now() = clock
    }

    private fun b(label: String, id: String = "") = Item(label, id, clickable = true)
    private fun text(label: String) = Item(label)
    private fun f(label: String, id: String = "", password: Boolean = false) = Item(label, id, editable = true, clickable = true, password = password)

    private val home = listOf(b("Accueil"), b("Rechercher"), b("Messenger"), f("Quoi de neuf, Paul ?", "status_text"), text("Paul recherche un canapé d'occasion dans le quartier"), b("J'aime"))

    @Test
    fun touchesTheMagnifierThenTypesAndValidates() {
        val s = Fake(mapOf("accueil" to home, "recherche" to listOf(b("Retour"), f("Rechercher sur Facebook"), b("Marie, recherche récente"))), moves = mapOf("Rechercher" to "recherche"))
        assertEquals(Result.DONE, MagnifierSearch.run(s, "Marie Dupont"))
        assertEquals(listOf("touche Rechercher", "écrit Marie Dupont dans Rechercher sur Facebook", "valide"), s.done)
    }

    @Test
    fun aVisibleSearchFieldIsUsedDirectly() {
        val s = Fake(mapOf("accueil" to listOf(b("Menu"), f("Rechercher un produit", "search_bar"), b("Panier"))))
        assertEquals(Result.DONE, MagnifierSearch.run(s, "cafetière"))
        assertEquals(listOf("écrit cafetière dans Rechercher un produit", "valide"), s.done)
    }

    @Test
    fun unlabelledFieldIsAcceptedOnlyAfterTheMagnifier() {
        assertNull(MagnifierSearch.field(listOf(f("", "edit")), opened = false))
        assertEquals("edit", MagnifierSearch.field(listOf(f("", "edit")), opened = true)?.viewId)
        // Deux champs inconnus : aucun n'est sûr
        assertNull(MagnifierSearch.field(listOf(f("Champ un"), f("Champ deux")), opened = true))
    }

    @Test
    fun neverWritesInAMessageACommentOrAPassword() {
        listOf(
            f("Message"), f("Écrire un commentaire…"), f("Répondre à Paul"), f("Quoi de neuf ?"), f("Exprimez-vous"), f("", "message_composer"), f("", "comment_box"),
            f("", "caption_input"), f("Rechercher", "search", password = true), f("Adresse e-mail"), f("À quoi pensez-vous ?")
        ).forEach { assertNull(it.toString(), MagnifierSearch.field(listOf(it), opened = true)) }
        val s = Fake(mapOf("accueil" to listOf(f("Message", "composer"), b("Envoyer"))))
        assertEquals(Result.NOT_FOUND, MagnifierSearch.run(s, "bonjour"))
        assertTrue(s.done.toString(), s.done.isEmpty())
    }

    @Test
    fun theRightMagnifier() {
        fun t(vararg i: Item) = MagnifierSearch.trigger(i.toList())?.let { it.label.ifEmpty { it.viewId } }
        assertEquals("Rechercher", t(b("Recherche vocale"), b("Rechercher"), b("Rechercher des amis")))
        assertEquals("action_search", t(b("Panier"), b("", "action_search")))
        assertEquals("Rechercher dans Vinted", t(text("Rechercher dans Vinted"), b("Profil")))
        assertNull(t(b("Recherche vocale"), b("Effacer l'historique de recherche"), b("Recherche par image"), b("Filtres de recherche"), b("Annuler la recherche")))
        assertNull(t(text("Je recherche une table basse en bois clair, faire offre par message, merci d'avance à tous")))
        assertNull(t(b("Envoyer"), b("Publier"), b("J'aime")))
        // « Explorer » mène à la recherche d'Instagram, faute de mieux
        assertEquals("Explorer", t(b("Accueil"), b("Explorer")))
    }

    @Test
    fun goesBackFromAnInnerPage() {
        val s = Fake(
            mapOf("accueil" to listOf(b("Retour"), f("Message"), b("Envoyer")), "liste" to listOf(b("Rechercher"), text("Paul")), "recherche" to listOf(f("Rechercher"))),
            moves = mapOf("Retour" to "liste", "Rechercher" to "recherche")
        )
        assertEquals(Result.DONE, MagnifierSearch.run(s, "anniversaire"))
        assertEquals(listOf("touche Retour", "touche Rechercher", "écrit anniversaire dans Rechercher", "valide"), s.done)
    }

    @Test
    fun withoutKeyboardKeyTheSuggestionIsTouched() {
        val results = listOf(f("Rechercher"), text("vélo électrique"), b("vélo"), b("Rechercher"))
        val s = Fake(mapOf("accueil" to listOf(f("Rechercher")), "tapé" to results), moves = mapOf("écrit" to "tapé"), ime = false)
        assertEquals(Result.DONE, MagnifierSearch.run(s, "Vélo"))
        assertEquals("touche vélo", s.done.last())
        // Jamais « Envoyer » ni « Publier »
        assertNull(MagnifierSearch.validate(listOf(b("Envoyer"), b("Publier"), b("OK")), "vélo"))
    }

    @Test
    fun waitsForTheAppThenGivesUp() {
        val slow = Fake(mapOf("accueil" to listOf(f("Rechercher"))), opensAfter = 3_000)
        assertEquals(Result.DONE, MagnifierSearch.run(slow, "vélo"))
        val never = Fake(mapOf("accueil" to listOf(f("Rechercher"))), opensAfter = Long.MAX_VALUE)
        assertEquals(Result.NOT_FOUND, MagnifierSearch.run(never, "vélo"))
        assertTrue("${never.clock} ms", never.clock < 8_000)
    }

    @Test
    fun alwaysEnds() {
        // Une loupe qui ne mène nulle part
        val s = Fake(mapOf("accueil" to listOf(b("Rechercher"), b("Chercher des amis"), b("", "search_icon"))))
        assertEquals(Result.NOT_FOUND, MagnifierSearch.run(s, "vélo"))
        assertTrue("${s.clock} ms", s.clock <= 22_000)
        assertEquals("chaque bouton une seule fois", s.done.size, s.done.toSet().size)
    }

    /** Messagerie : les résultats viennent pendant la frappe, rien n'est validé (la phrase pourrait partir vers un assistant). */
    @Test
    fun nothingIsValidatedInAChat() {
        val s = Fake(
            mapOf("accueil" to listOf(b("Demander à Meta AI ou rechercher"), b("Paul"), b("Nouvelle discussion")), "recherche" to listOf(b("Retour"), f("Rechercher…"), b("Envoyer"))),
            moves = mapOf("Demander à Meta AI ou rechercher" to "recherche")
        )
        assertEquals(Result.DONE, MagnifierSearch.run(s, "anniversaire", submit = false))
        assertEquals(listOf("touche Demander à Meta AI ou rechercher", "écrit anniversaire dans Rechercher…"), s.done)
    }

    @Test
    fun stopsWhenTheUserLeaves() {
        val s = Fake(mapOf("accueil" to listOf(b("Rechercher"))), moves = mapOf("Rechercher" to "autre appli"))
        assertEquals(Result.LEFT, MagnifierSearch.run(s, "vélo"))
        assertEquals(listOf("touche Rechercher"), s.done)
    }

    @Test
    fun canBeCancelled() {
        val s = Fake(mapOf("accueil" to home))
        assertEquals(Result.CANCELLED, MagnifierSearch.run(s, "vélo") { true })
        assertTrue(s.done.isEmpty())
    }
}
