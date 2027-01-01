package com.daniel.voice

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.EditText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.util.ReflectionHelpers

/** Un proche aide de loin : ce qu'il envoie, et ce que la personne voit avant de dire oui. */
@RunWith(RobolectricTestRunner::class)
class RelativeUiTest : Screens() {

    private val key = "AQ." + "a1B2c3D4e5".repeat(4)

    @Before fun setUp() { prefs.accessConsent = true; prefs.speakReplies = false }
    @After fun tearDown() { IncludedAi.address = BuildConfig.RELAY_URL }

    private fun received(l: String): RelativeActivity = launch(RelativeActivity::class.java, Intent(Intent.ACTION_VIEW, Uri.parse(l)).setClass(app, RelativeActivity::class.java))
    private fun received(l: HelpLink) = received("guidoigt://aide?" + l.query())
    private fun shared(): String = started().single().let { assertEquals(Intent.ACTION_CHOOSER, it.action); @Suppress("DEPRECATION") it.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!.getStringExtra(Intent.EXTRA_TEXT)!! }

    /** Rien ne change avant le « oui » ; ensuite tout est réglé, et il reste ce qu'Android demande à la personne elle-même. */
    @Test
    fun theLinkSetsEverythingAfterAYes() {
        val a = received(HelpLink("Claire", letters = true, voice = true, remote = true, key = key, ask = "envoyer une photo sur WhatsApp"))
        val t = a.texts()
        assertTrue("$t", "Claire veut t'aider" in t && t.any { "envoyer une photo sur WhatsApp" in it })
        assertTrue("le proche peut voir les questions", t.any { "Il peut voir les questions" in it })
        assertFalse(prefs.bigLetters || prefs.speakReplies || prefs.remoteHelp); assertEquals("", prefs.apiKey)
        a.touch("proche:oui")
        assertTrue(prefs.bigLetters && prefs.speakReplies && prefs.remoteHelp); assertEquals(key, prefs.apiKey)
        val next = started().single(); assertEquals(WelcomeActivity::class.java.name, next.component!!.className)
        // À la fin des premiers pas, ce que le proche voulait montrer
        val w = launch(WelcomeActivity::class.java, next)
        w.touch("pas1:plus_tard"); assertTrue(w.texts().any { it == "Claire veut te montrer : « envoyer une photo sur WhatsApp »." })
        w.touch("pas1:montrer"); assertNull(prefs.pendingAsk)
    }

    /** Le proche propose l'IA incluse : ce qu'elle reçoit est écrit avant le « oui ». Une version sans relais n'en parle pas. */
    @Test
    fun theLinkCanBringTheAi() {
        IncludedAi.address = ""
        assertNotNull("rien d'autre à régler", received(HelpLink(ai = true)).tagged<View>("proche:casse"))
        received(HelpLink(letters = true, ai = true)).let { assertNull(it.tagged<View>("proche:ia")); it.touch("proche:oui") }; assertFalse(prefs.includedAi)
        IncludedAi.address = "https://relais.test"
        val h = launch(HelpActivity::class.java); prefs.apiKey = ""; started(); h.touch("aider:envoyer_lien")
        val l = HelpLink.of(Regex("https://\\S+").find(shared())!!.value)!!; assertTrue(l.ai)
        val a = received(l); assertTrue(a.tagged<View>("proche:ia")!!.isShown); assertTrue(IncludedAi.PRIVACY.all { it in a.texts() }); assertFalse(AiRouter.ready(app))
        a.touch("proche:oui"); assertTrue(AiRouter.ready(app))
        prefs.apiKey = key; assertNull("plus besoin de prêter sa clé", launch(HelpActivity::class.java).tagged<View>("aider:cle"))
    }

    /** La page d'installation a copié le lien : au premier lancement, Guidoigt le retrouve seul. Une autre fois, il ne regarde rien. */
    @Test
    fun theFirstLaunchFindsTheLink() {
        val clip = app.getSystemService(android.content.ClipboardManager::class.java)
        val l = HelpLink("Claire", letters = true)
        fun copied() = clip.setPrimaryClip(android.content.ClipData.newPlainText("", "Voici Guidoigt : ${l.url()} à bientôt"))
        copied(); val w = launch(WelcomeActivity::class.java, WelcomeActivity.first(app)); controller<Activity>().windowFocusChanged(true); idle()
        val next = started().single(); assertEquals(RelativeActivity::class.java.name, next.component!!.className); assertEquals(l.url(), next.dataString)
        assertFalse("il ne reste pas dans le presse-papiers", clip.hasPrimaryClip())
        val a = launch(RelativeActivity::class.java, next); assertTrue("Claire veut t'aider" in a.texts())
        a.touch("proche:non"); assertTrue("retour aux premiers pas", a.isFinishing && started().isEmpty() && !w.isFinishing)
        copied(); launch(WelcomeActivity::class.java); controller<Activity>().windowFocusChanged(true); idle(); assertTrue(started().isEmpty() && clip.hasPrimaryClip())
    }

    /** Android 8 ne sait pas vider le presse-papiers : un texte vide y prend la place du lien, et de la clé qu'il contient. */
    @Test
    fun theLinkIsErasedOnOldPhonesToo() {
        val clip = app.getSystemService(android.content.ClipboardManager::class.java)
        clip.setPrimaryClip(android.content.ClipData.newPlainText("", HelpLink("Claire", letters = true, key = key).url()))
        launch(WelcomeActivity::class.java, WelcomeActivity.first(app))
        val real = android.os.Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", 26)
        try { controller<Activity>().windowFocusChanged(true) } finally { ReflectionHelpers.setStaticField(android.os.Build.VERSION::class.java, "SDK_INT", real) }
        assertEquals(RelativeActivity::class.java.name, started().single().component!!.className)
        assertEquals("", clip.primaryClip!!.getItemAt(0).text.toString())
    }

    /** « J'ai déjà Guidoigt », sur la page web, sans réglages à passer. */
    @Test
    fun thePageOpensTheApp() {
        received("guidoigt://aide?ouvrir=1"); assertEquals(MainActivity::class.java.name, started().single().component!!.className)
    }

    @Test
    fun aNoChangesNothing() {
        received(HelpLink("Claire", letters = true, voice = true, remote = true, key = key)).touch("proche:non")
        assertFalse(prefs.bigLetters || prefs.speakReplies || prefs.remoteHelp); assertEquals("", prefs.apiKey)
        assertEquals(MainActivity::class.java.name, started().single().component!!.className)
    }

    @Test
    fun aLinkWithOnlyAGesture() {
        FakeApps(app).install("WhatsApp", "com.whatsapp")
        val a = received(HelpLink(ask = "envoyer une photo sur WhatsApp"))
        assertTrue("« envoyer une photo sur WhatsApp »" in a.texts())
        a.touch("proche:montrer"); assertEquals("comment envoyer une photo sur WhatsApp", started().single().getStringExtra(Intent.EXTRA_TEXT))
    }

    /** N'importe qui peut fabriquer un lien : ce qu'un escroc voudrait n'est pas montré, et un lien abîmé ne fait rien. */
    @Test
    fun aDangerousOrBrokenLink() {
        for (bad in listOf("installer AnyDesk", "faire un virement", "envoyer le code reçu par SMS")) {
            val a = received(HelpLink("Claire", letters = true, ask = bad))
            assertNotNull(bad, a.tagged<View>("proche:risque")); assertNull(bad, a.tagged<View>("proche:oui")); assertNull(bad, a.tagged<View>("proche:montrer"))
        }
        for (l in listOf("guidoigt://aide", "guidoigt://aide?", "guidoigt://aide?cle=abc", "guidoigt://aide?de=Claire")) assertNotNull(l, received(l).tagged<View>("proche:casse"))
    }

    // ------------------------------------------------------------------ du côté du proche

    @Test
    fun theRelativePreparesAMessage() {
        val a = launch(HelpActivity::class.java)
        a.write("aider:pas", "Comment envoyer une photo sur WhatsApp ?")
        assertEquals("Guidoigt : envoyer une photo sur WhatsApp", shared())
        a.write("aider:pas", "installer TeamViewer"); assertTrue(started().isEmpty()); assertTrue(dialog()!!.message().contains("escrocs")); dialog()!!.dismiss()
    }

    /** Le lien dit exactement ce qui est coché. La clé n'y est que si la personne choisit de la prêter. */
    @Test
    fun theRelativePreparesALink() {
        prefs.apiKey = key
        val a = launch(HelpActivity::class.java)
        a.tagged<EditText>("aider:prenom")!!.setText("  Claire ")
        a.touch("aider:voix"); a.touch("aider:envoyer_lien")
        val url = Regex("https://\\S+").find(shared())!!.value
        assertEquals(HelpLink("Claire", letters = true, voice = false, remote = true), HelpLink.of(url))
        a.touch("aider:cle"); a.touch("aider:envoyer_lien")
        assertEquals(key, HelpLink.of(Regex("https://\\S+").find(shared())!!.value)!!.key)
        prefs.apiKey = ""; assertNull("rien à prêter", launch(HelpActivity::class.java).tagged<View>("aider:cle"))
    }
}
