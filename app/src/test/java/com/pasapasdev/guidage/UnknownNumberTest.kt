package com.pasapasdev.guidage

import com.pasapasdev.guidage.UnknownNumber.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Les numéros de ces essais sont ceux que l'Arcep réserve aux films (01 99 00, 06 39 98), ou des débuts sans suite réelle. */
class UnknownNumberTest {

    private fun kind(n: String) = UnknownNumber.about(n).kind
    private fun title(n: String) = UnknownNumber.about(n).title

    @Test
    fun theQuestionWithoutANumber() {
        for (q in listOf(
            "à qui est ce numéro", "À qui est ce numéro ?", "à qui appartient ce numéro", "a qui appartient ce numero de telephone", "à qui est ce numéro de téléphone", "a qui appartient ce numero de telephone gratuit", "à qui est le numéro",
            "c'est à qui ce numéro ?", "c'est qui ce numéro", "qui est ce numéro", "qui appelle avec ce numéro", "qui m'appelle avec ce numéro", "qui m'a appelé avec ce numéro", "d'où vient ce numéro", "d'où vient ce numéro de téléphone",
            "comment savoir à qui appartient un numéro", "comment savoir à qui est un numéro de téléphone", "comment savoir à qui appartient un numéro de portable gratuitement", "dis-moi à qui est ce numéro", "je veux savoir à qui appartient ce numéro",
            "identifier un numéro", "comment identifier un numéro inconnu", "annuaire inversé", "annuaire inversé gratuit", "l'annuaire inversé", "numéro inconnu", "un numéro inconnu m'a appelé", "propriétaire de ce numéro", "trouver le propriétaire d'un numéro"
        )) {
            assertNotNull("« $q »", UnknownNumber.asked(q))
            assertNull("« $q »", UnknownNumber.asked(q)!!.number)
        }
    }

    @Test
    fun theQuestionWithItsNumber() {
        fun asks(q: String, n: String) { assertNotNull("« $q »", UnknownNumber.asked(q)); assertEquals("« $q »", n, UnknownNumber.asked(q)!!.number) }
        asks("à qui est le 06 39 98 12 34", "0639981234")
        asks("À qui est le numéro 06.39.98.12.34 ?", "0639981234")
        asks("à qui appartient le 0199001234", "0199001234")
        asks("06 39 98 12 34", "0639981234")
        asks("+33 6 39 98 12 34", "0639981234")
        asks("0033639981234", "0639981234")
        asks("+33 (0)6 39 98 12 34", "0639981234")
        asks("c'est qui le 06-39-98-12-34 ?", "0639981234")
        asks("le 01 62 00 00 00 c'est du démarchage ?", "0162000000")
        asks("est-ce que le 0162000000 est une arnaque", "0162000000")
        asks("le numéro 3949 est surtaxé ?", "3949")
        asks("combien coûte un appel au 0899 00 00 00", "0899000000")
        asks("c'est quel pays l'indicatif +225 ?", "+225")
        asks("qui m'appelle du +44 20 7946 0018", "+442079460018")
        asks("c'est quoi le pays qui commence par +225", "+225")
        asks("qui est le 112", "112")
        asks("à qui est le 06 39 98 12", "06399812")
    }

    /** Un appel, un message, un code postal ou une date ne demandent pas à qui est un numéro. */
    @Test
    fun otherSentences() {
        for (q in listOf(
            "appelle le 06 39 98 12 34", "bloque le 06 39 98 12 34", "envoie un SMS au 06 39 98 12 34", "ajoute le 06 39 98 12 34 à mes contacts", "qui m'a appelé", "qui a appelé", "mes derniers appels", "qui a gagné en 1998", "météo à 75001",
            "où est le 75001 Paris", "qui est né le 24 12 1980", "qui est le numéro un mondial du tennis", "quel est mon numéro", "c'est quoi mon numéro", "change mon numéro", "numéro de la mairie", "le numéro du plombier", "appelle ce numéro", "bloque ce numéro",
            "réveil à 7 heures 30", "combien font 1234 fois 5678", "appelle le 112", "ouvre ce lien", ""
        )) assertNull("« $q »", UnknownNumber.asked(q))
    }

    @Test
    fun frenchNumbers() {
        assertEquals(Kind.MOBILE, kind("06 00 00 00 00"))
        assertEquals(Kind.MOBILE, kind("07 56 78 90 12"))
        assertEquals(Kind.MACHINE, kind("07 00 12 34 56"))
        assertEquals(Kind.FIXED, kind("01 99 00 12 34"))
        assertTrue(UnknownNumber.about("0199001234").why.contains("Île-de-France"))
        assertEquals(Kind.BOX, kind("09 72 00 12 34"))
        for (n in listOf("0162", "0163", "0270", "0271", "0377", "0378", "0424", "0425", "0568", "0569", "0948", "0949")) assertEquals(n, Kind.AUTOMATIC, kind(n + "123456"))
        // Leurs voisins sont des numéros ordinaires
        for (n in listOf("0161", "0164", "0269", "0272", "0376", "0379", "0423", "0426", "0567", "0570", "0947", "0950")) assertFalse(n, kind(n + "123456") == Kind.AUTOMATIC)
        assertTrue(UnknownNumber.about("0162123456").why.contains("01 62"))
        assertEquals("Un téléphone portable de La Réunion", title("0692 12 34 56"))
        assertEquals("Un téléphone fixe de Martinique", title("0596 12 34 56"))
        assertEquals("Un téléphone portable de La Réunion", title("+262 692 12 34 56"))
    }

    @Test
    fun servicesAndTheirPrice() {
        assertEquals(Kind.FREE, kind("0800 12 34 56"))
        assertEquals(Kind.FREE, kind("0805 12 34 56"))
        assertEquals(Kind.NORMAL, kind("0806 12 34 56"))
        assertEquals(Kind.NORMAL, kind("0809 12 34 56"))
        assertEquals(Kind.PAID, kind("0810 12 34 56"))
        assertEquals(Kind.PAID, kind("0826 12 34 56"))
        assertEquals(Kind.PAID, kind("0899 12 34 56"))
        assertTrue(UnknownNumber.about("0899123456").why.contains("80 centimes la minute"))
        assertTrue(UnknownNumber.about("0826123456").why.contains("20 centimes la minute"))
        assertEquals(Kind.SHORT, kind("3949"))
        assertEquals(Kind.SHORT_FREE, kind("3018"))
        assertEquals(Kind.OPERATOR, kind("1023"))
        assertEquals(Kind.DIRECTORY, kind("118 218"))
        assertEquals(Kind.OPERATOR, kind("33700"))
        assertEquals(Kind.SMS, kind("36179"))
        assertEquals(Kind.EMERGENCY, kind("112"))
        assertEquals(Kind.UNKNOWN, kind("06399812"))
    }

    @Test
    fun foreignNumbers() {
        assertEquals("Un numéro étranger : Royaume-Uni", title("+44 20 7946 0018"))
        assertEquals("Un numéro étranger : Belgique", title("0032 470 12 34 56"))
        assertEquals("Un numéro étranger : Côte d’Ivoire", title("+225 01 23 45 67 89").replace('\'', '’'))
        assertEquals("Un numéro étranger : États-Unis, Canada ou Caraïbes", title("+1 202 555 0123"))
        assertEquals("Un numéro international", title("+882 16 12 34 56 78"))
        // L'indicatif seul suffit à connaître le pays
        assertEquals(Kind.FOREIGN, kind("+225"))
        assertTrue(UnknownNumber.about("+442079460018").said.contains("+44"))
    }

    @Test
    fun aContactComesFirst() {
        val i = UnknownNumber.about("0162123456", "Marie")
        assertEquals(Kind.CONTACT, i.kind)
        assertEquals("C'est Marie. Ce numéro est dans tes contacts.", i.said)
    }

    @Test
    fun writing() {
        assertEquals("06 39 98 12 34", UnknownNumber.shown("0639981234"))
        assertEquals("39 49", UnknownNumber.shown("3949"))
        assertEquals("118 218", UnknownNumber.shown("118218"))
        assertEquals("+44 207 946 001 8", UnknownNumber.shown("+442079460018"))
        assertEquals("0639981234", UnknownNumber.only(" 06 39 98 12 34 "))
        assertNull(UnknownNumber.only("Rappelez le 06 39 98 12 34"))
        assertEquals("0639981234", UnknownNumber.first("Rappelez vite le 06 39 98 12 34, urgent"))
        assertNull(UnknownNumber.first("Aucun numéro ici"))
    }

    /** Dans une question posée à une IA, le numéro d'une personne est caché. Celui d'un service aide à répondre. */
    @Test
    fun aPersonsNumberIsHidden() {
        assertEquals("comment enregistrer le [numéro caché] ?", UnknownNumber.hide("comment enregistrer le 06 39 98 12 34 ?"))
        assertEquals("pourquoi le [numéro caché] et le [numéro caché] m'appellent", UnknownNumber.hide("pourquoi le +44 20 7946 0018 et le 0162123456 m'appellent"))
        for (q in listOf("pourquoi le 0899 12 34 56 est cher", "comment joindre le 36 46", "qui a gagné en 1998", "combien font 12 fois 12")) assertEquals(q, UnknownNumber.hide(q))
    }

    /** Ce que Guidâge dit tient en trois phrases, sans jamais promettre un nom. */
    @Test
    fun saidShortly() {
        for (n in listOf("0639981234", "0199001234", "0972001234", "0162123456", "0899123456", "0800123456", "3949", "+442079460018", "0692123456", "06399812", "36179")) {
            val i = UnknownNumber.about(n)
            assertTrue(i.said, i.said.length <= 330)
            assertTrue(i.said, i.said.endsWith("."))
        }
    }
}
