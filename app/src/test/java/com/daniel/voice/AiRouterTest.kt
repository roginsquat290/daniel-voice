package com.daniel.voice

import android.os.Build
import com.daniel.voice.testutil.FakeContext
import com.daniel.voice.testutil.JvmHacks
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AiRouterTest {

    private lateinit var ctx: FakeContext
    private lateinit var prefs: Prefs

    @Before
    fun setUp() {
        ctx = FakeContext()
        prefs = Prefs(ctx)
        JvmHacks.setStatic(Build::class.java, "SUPPORTED_ABIS", arrayOf("arm64-v8a"))
    }

    @After
    fun tearDown() {
        JvmHacks.setStatic(Build::class.java, "SUPPORTED_ABIS", null)
    }

    private fun installLocal(vision: Boolean) {
        val m = LocalAi.CATALOG.first { it.vision == vision }
        prefs.localModelId = m.id
        JvmHacks.sparseFile(LocalAi.file(ctx, m), 2_000_000)
    }

    private fun sens(goal: String = "", pkg: String = "", screen: String = "", pwd: Boolean = false) =
        AiRouter.isSensitive(ctx, goal, pkg, screen, pwd)

    private fun ids(sensitive: Boolean = false, vision: Boolean = false, usage: String = "tasks") =
        AiRouter.order(ctx, sensitive, vision, usage).map { it.id }

    // ------------------------------------------------------------------ détection du sensible

    @Test
    fun medicationTextStaysLocal() {
        assertTrue(sens("Texte lu :\nDoliprane 1000 mg, 8 comprimés"))
        assertTrue(sens("Posologie : 1 gélule matin et soir"))
        assertFalse(sens("Concert de jazz le 14 mars à 20 h 30"))
    }

    @Test
    fun bankingAppsAreSensitive() {
        assertTrue(sens(pkg = "fr.creditagricole.androidapp"))
        assertTrue(sens(pkg = "com.boursorama.android.clients"))
        assertTrue(sens(pkg = "net.bnpparibas.mescomptes"))
        assertTrue(sens(pkg = "com.cic_prod.bad"))
        assertTrue(sens(pkg = "fr.lcl.android.customerarea"))
    }

    @Test
    fun passwordFieldIsSensitive() {
        assertTrue(sens(goal = "remplis le formulaire", pwd = true))
    }

    @Test
    fun ibanAndCardNumbersAreSensitive() {
        assertTrue(sens(screen = "Bénéficiaire FR76 3000 6000 0112 3456 7890 189"))
        assertTrue(sens(screen = "Carte 4970 1012 3456 7893"))
        assertTrue(sens(screen = "4970101234567893"))
        // Somme de Luhn fausse : pas une carte.
        assertFalse(sens(screen = "4970 1012 3456 7890"))
    }

    @Test
    fun sensitiveWords() {
        assertTrue(sens(goal = "change mon mot de passe"))
        assertTrue(sens(goal = "fais un virement à Paul"))
        assertTrue(sens(goal = "montre mon solde"))
        assertTrue(sens(goal = "envoie mon RIB"))
    }

    @Test
    fun ordinaryRequestsAreNotSensitive() {
        assertFalse(sens(goal = "ouvre youtube"))
        assertFalse(sens(goal = "mets de la musique", pkg = "com.spotify.music"))
        assertFalse(sens(pkg = "com.google.android.apps.youtube.music"))
        assertFalse(sens(pkg = "com.whatsapp"))
        assertFalse(sens(pkg = "com.instagram.android"))
        assertFalse(sens(goal = "les soldes de janvier chez Zara"))
    }

    @Test
    fun phoneNumberIsNotACardNumber() {
        assertFalse(sens(goal = "appelle le 06 12 34 56 78"))
        assertFalse(sens(goal = "appelle le 0612345678"))
        assertFalse(sens(goal = "appelle le +33 6 12 34 56 78"))
    }

    /**
     * BUG ouvert (QA-02) : le motif CARD prend tout nombre de 13 à 16 chiffres (ISBN d'un manuel scanné,
     * code-barres EAN-13), sans contrôle de Luhn. La page passe alors en « sensible ».
     */
    @Test
    fun bug_QA02_isbnEtCodeBarresNeSontPasDesCartes() {
        assertFalse(sens(screen = "ISBN 9782070612758"))
        assertFalse(sens(screen = "EAN 3017620422003"))
    }

    @Test
    fun userExtraWordsAreSensitive() {
        prefs.sensitiveExtra = "journal intime, com.monappli"
        assertTrue(sens(goal = "ouvre mon journal intime"))
        assertTrue(sens(pkg = "com.monappli.android"))
        assertFalse(sens(goal = "ouvre la météo"))
    }

    /**
     * BUG ouvert (QA-01) : « diagnostic » seul est dans SENSITIVE_WORDS, donc toute demande sur le diagnostic
     * du téléphone est traitée comme une donnée de santé (IA locale seulement, ou refus sans IA locale).
     */
    @Test
    fun bug_QA01_diagnosticDuTelephoneNestPasUneDonneeDeSante() {
        assertFalse(sens(goal = "fais un diagnostic du téléphone"))
    }

    // ------------------------------------------------------------------ ordre des IA

    @Test
    fun noAiAtAll() {
        assertEquals(emptyList<String>(), ids())
        assertFalse(AiRouter.anyReady(ctx))
    }

    @Test
    fun aiDisabledGivesNothing() {
        prefs.apiKey = "AIzaTEST"
        installLocal(vision = false)
        prefs.aiEnabled = false
        assertEquals(emptyList<String>(), ids())
    }

    @Test
    fun autoModeOrder() {
        prefs.apiKey = "AIzaTEST"
        prefs.setPaidKey("claude", "sk-ant-test")
        installLocal(vision = false)
        assertEquals(listOf("gemini", "claude", "local"), ids())
    }

    @Test
    fun sensitiveStaysLocal() {
        prefs.apiKey = "AIzaTEST"
        prefs.setPaidKey("claude", "sk-ant-test")
        installLocal(vision = false)
        for (mode in listOf("auto", "gemini", "paid", "local")) {
            prefs.aiMode = mode
            assertEquals("mode $mode", listOf("local"), ids(sensitive = true))
        }
    }

    @Test
    fun sensitiveWithoutLocalAiIsBlocked() {
        prefs.apiKey = "AIzaTEST"
        assertEquals(emptyList<String>(), ids(sensitive = true))
    }

    @Test
    fun protectSensitiveOffAllowsCloud() {
        prefs.apiKey = "AIzaTEST"
        prefs.protectSensitive = false
        assertEquals(listOf("gemini"), ids(sensitive = true))
    }

    @Test
    fun paidModeAndFallbacks() {
        prefs.apiKey = "AIzaTEST"
        prefs.paidProvider = "mistral"
        prefs.setPaidKey("mistral", "key")
        prefs.aiMode = "paid"
        assertEquals(listOf("mistral", "gemini"), ids())
        prefs.aiMode = "gemini"
        assertEquals(listOf("gemini"), ids())
        prefs.aiMode = "local"
        assertEquals(emptyList<String>(), ids())
    }

    @Test
    fun perUsageModeOverridesGeneralMode() {
        prefs.apiKey = "AIzaTEST"
        prefs.setPaidKey("claude", "k")
        installLocal(vision = false)
        prefs.aiMode = "auto"
        prefs.setAiModeFor("pdf", "local")
        prefs.setAiModeFor("chat", "paid")
        assertEquals(listOf("local"), ids(usage = "pdf"))
        assertEquals(listOf("claude", "gemini", "local"), ids(usage = "chat"))
        assertEquals(listOf("gemini", "claude", "local"), ids(usage = "tasks"))
        prefs.setAiModeFor("pdf", "default")
        assertEquals(listOf("gemini", "claude", "local"), ids(usage = "pdf"))
    }

    @Test
    fun visionNeedsAVisionLocalModel() {
        prefs.apiKey = "AIzaTEST"
        installLocal(vision = false)
        assertEquals(listOf("gemini"), ids(vision = true))
        installLocal(vision = true)
        assertEquals(listOf("gemini", "local"), ids(vision = true))
    }

    @Test
    fun localModelOn32BitPhoneIsIgnored() {
        installLocal(vision = false)
        JvmHacks.setStatic(Build::class.java, "SUPPORTED_ABIS", arrayOf("armeabi-v7a"))
        assertEquals(emptyList<String>(), ids())
    }

    @Test
    fun unknownModeFallsBackToAuto() {
        prefs.apiKey = "AIzaTEST"
        prefs.aiMode = "n_importe_quoi"
        assertEquals(listOf("gemini"), ids())
    }
}
