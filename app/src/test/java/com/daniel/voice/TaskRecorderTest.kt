package com.daniel.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskRecorderTest {

    private fun s(type: String, label: String = "", text: String = "", pkg: String = "app") = TaskRecorder.Step(type, label, text, pkg)

    @Test
    fun recordingIsCleanedUp() {
        val raw = listOf(
            s("open_app", "Uber Eats", pkg = "launcher"),
            s("tap", "Rechercher"), s("tap", "Rechercher"),
            s("type", "Rechercher", "p"), s("type", "Rechercher", "piz"), s("type", "Rechercher", "pizza"),
            s("tap", "Pizza Napoli"),
            s("tap", "Un très long message que l'utilisateur a touché par erreur et qui ne sert pas de bouton du tout"),
            s("type", "Note", ""),
            s("tap", "Commander"),
        )
        val out = TaskRecorder.compact(raw)
        assertEquals(listOf("open_app", "tap", "type", "tap", "tap"), out.map { it.type })
        assertEquals("pizza", out[2].text)
        val a = TaskRecorder.toActions(out)
        assertEquals("Uber Eats", a.getJSONObject(0).getString("name"))
        assertEquals("Rechercher", a.getJSONObject(2).getString("label"))
        assertTrue(Knacks.replayable(a))
        assertEquals("ouvrir Uber Eats, toucher Rechercher, écrire « pizza », toucher Pizza Napoli, toucher Commander", TaskRecorder.summary(out))
    }

    @Test
    fun secretsTypedInOrdinaryFieldsAreNotKept() {
        // Numéros d'essai publics, jamais ceux d'une personne
        for (x in listOf(
            s("type", "Numéro", "4111 1111 1111 1111"), s("type", "Compte", "FR14 2004 1010 0505 0001 3M02 606"), s("type", "Compte", "fr1420041010050500013m02606"),
            s("type", "Code de vérification", "482913"), s("type", "CVV", "123"), s("type", "Code SMS", "G-48291"), s("type", "", "482 913"), s("type", "", "G-48291"), s("type", "", "7KX2P9"), s("type", "Chiffre 1 sur 6", "4"),
            s("type", "Mot de passe", "Soleil!bleu-de-juin"), s("type", "Password", "abcdefghijklmnop"), s("type", "Code de secours", "4829 1038 5521"),
            s("type", "Montant", "50", "com.boursorama.android.clients"), s("tap", "7", pkg = "com.boursorama.android.clients")
        )) assertTrue("à écarter : $x", TaskRecorder.secret(x))
        for (x in listOf(
            s("type", "Rechercher", "pizza"), s("type", "", "bonjour Marie"), s("type", "", "iphone 15"), s("type", "Code postal", "75001"), s("type", "Message", "rendez-vous à 15 h"),
            s("type", "Quantité", "3"), s("tap", "7", pkg = "com.android.calculator2"), s("tap", "Virements", pkg = "com.boursorama.android.clients")
        )) assertTrue("à garder : $x", !TaskRecorder.secret(x))
    }

    @Test
    fun aCodeTappedOnAKeypadIsNotKept() {
        fun taps(digits: String, pkg: String) = listOf(s("tap", "Ouvrir", pkg = pkg)) + digits.map { s("tap", "$it", pkg = pkg) } + s("tap", "Valider", pkg = pkg)
        for (code in listOf("4829", "1111")) assertEquals(listOf("Ouvrir", "Valider"), TaskRecorder.withoutKeypad(taps(code, "com.exemple.coffre")).map { it.label })
        // Composer un numéro, ou choisir le 3 du mois, reste possible
        assertEquals(6, TaskRecorder.withoutKeypad(taps("3179", "com.google.android.dialer")).size)
        assertEquals(3, TaskRecorder.withoutKeypad(taps("3", "com.exemple.agenda")).size)
    }
}
