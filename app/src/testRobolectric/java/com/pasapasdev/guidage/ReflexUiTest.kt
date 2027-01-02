package com.pasapasdev.guidage

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.widget.EditText
import android.widget.TextView
import com.pasapasdev.guidage.Automations.Kind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.util.concurrent.CopyOnWriteArrayList

/** Un réflexe, de la phrase à « Terminé » : rien ne marche avant que la personne l'ait relu, et l'IA ne voit que ce qu'il faut. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w360dp-h720dp-xhdpi")
class ReflexUiTest : Screens() {

    /** Ce que l'IA a reçu. */
    private val asked = CopyOnWriteArrayList<String>()

    @Before fun setUp() { prefs.accessConsent = true; control(true) }
    @After fun quiet() { ReflexAi.brain = null }

    private fun control(on: Boolean) = Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (on) "com.pasapasdev.guidage/com.pasapasdev.guidage.ControlService" else "")
    private fun ai(vararg replies: String) { ReflexAi.brain = { system, prompt -> asked += "$system\n$prompt"; replies[asked.size - 1] }; prefs.apiKey = "cle" }
    private fun say(phrase: String) = launch(ReflexActivity::class.java, ReflexActivity.said(app, phrase)).also { settle(it) }
    /** L'IA répond sur un autre fil. */
    private fun settle(a: Activity) = repeat(200) { if (a.tagged<View>("reflexe:attente") != null) { Thread.sleep(10); idle(20) } }
    private val Activity.shown get() = tagged<TextView>("reflexe:texte")!!.text.toString().replace('\u00A0', ' ')
    private val Activity.next get() = tagged<TextView>("reflexe:activer")!!.text.toString()
    private fun rules() = Automations.all(app)
    /** Touche cette ligne de la liste ouverte. */
    private fun pick(name: String) {
        val l = dialog()!!.listView
        val i = (0 until l.adapter.count).first { l.adapter.getItem(it).toString().replace('\u00A0', ' ') == name }
        l.performItemClick(null, i, l.adapter.getItemId(i)); idle()
    }
    private fun clock(h: Int, m: Int) = (ShadowDialog.getLatestDialog() as TimePickerDialog).let { it.updateTime(h, m); it.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle() }
    private fun calendar(y: Int, m: Int, d: Int) = (ShadowDialog.getLatestDialog() as DatePickerDialog).let { it.updateDate(y, m - 1, d); it.getButton(DialogInterface.BUTTON_POSITIVE).performClick(); idle() }

    // ------------------------------------------------------------------ de la phrase à l'activation

    @Test
    fun nothingWorksBeforeItIsReadAgain() {
        val home = launch(MainActivity::class.java); started()
        home.write("reflexe", "Tous les jours à 8 h et à 20 h, rappelle-moi de prendre mes gouttes")
        val i = started().single(); assertEquals(ReflexActivity::class.java.name, i.component!!.className); assertEquals("", home.tagged<EditText>("reflexe:champ")!!.text.toString())
        val a = launch(ReflexActivity::class.java, i)
        assertEquals("Tous les jours à 8 h et 20 h, je te le rappelle en grand : « Prendre mes gouttes ».", a.shown)
        assertTrue("un rappel de santé peut manquer", a.texts().any { it.startsWith("Ce rappel peut avoir quelques minutes de retard") }); assertEquals("Oui, l'activer", a.next)
        assertTrue("rien n'est enregistré", rules().isEmpty())
        a.touch("reflexe:activer")
        rules().single().let { assertEquals("08:00 20:00", it.param); assertTrue(it.enabled); assertEquals("Tous les jours à 8 h et à 20 h, rappelle-moi de prendre mes gouttes", it.phrase) }
        assertNotNull(a.tagged<View>("reflexe:fait")); assertFalse(a.isFinishing)
        a.touch("reflexe:termine"); assertTrue(a.isFinishing)
        assertTrue("Mes réflexes (1)" in launch(MainActivity::class.java).texts())
    }

    /** « Comment… » reçoit aussi un rappel : il mène au même écran. Une vraie question, non. */
    @Test
    fun aReminderWrittenInTheOtherFieldIsUnderstood() {
        val a = launch(MainActivity::class.java); started()
        a.write("pas", "Rappelle-moi d'arroser les plantes demain à 10 h"); assertEquals(ReflexActivity::class.java.name, started().single().component!!.className)
        a.write("pas", "Rappelle-moi comment envoyer une photo sur WhatsApp"); assertTrue(started().none { it.component?.className == ReflexActivity::class.java.name })
    }

    @Test
    fun whatIsMissingAfterwardsIsSaid() {
        control(false)
        say("Tous les jours à 22 h, active Ne pas déranger").let { a ->
            a.touch("reflexe:activer"); assertNotNull(a.tagged<View>("reflexe:ecran")); assertNotNull(a.tagged<View>("reflexe:sonnerie")); started()
            a.all().filterIsInstance<TextView>().first { it.text == "Ouvrir la liste" }.performClick(); assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, started().single().action)
        }
        control(true)
        say("Quand la batterie est pleine, préviens-moi").let { a -> a.touch("reflexe:activer"); assertFalse("reflexe:ecran", a.tagged<View>("reflexe:ecran")!!.isShown); assertTrue(a.texts().any { it.startsWith("Il marche dès maintenant") }) }
    }

    /** « Ma fille » : ses messages arrivent sous son nom. */
    @Test
    fun aRelativeIsNamed() {
        val a = say("Quand ma fille m'écrit, lis-moi son message"); assertEquals("Quand ta fille t'écrit, je te lis le message.", a.shown); assertEquals("Ma fille", a.tagged<EditText>("reflexe:nom")!!.text.toString())
        a.touch("reflexe:activer"); assertTrue("« Ma fille »" in dialog()!!.message().replace('\u00A0', ' ')); dialog()!!.no(); assertTrue(rules().isEmpty())
        a.tagged<EditText>("reflexe:nom")!!.setText("Sophie"); assertEquals("la phrase suit", "Quand Sophie t'écrit, je te lis le message.", a.shown)
        a.touch("reflexe:activer"); assertEquals("Sophie", rules().single().param)
    }

    // ------------------------------------------------------------------ sans IA

    @Test
    fun whatIsNotUnderstoodIsSaidAndCanBeChosen() {
        val a = say("Bonjour tout le monde")
        assertNotNull(a.tagged<View>("reflexe:perdu")); assertTrue("Je n'ai pas compris cette phrase." in a.texts()); assertNotNull("l'IA est proposée", a.tagged<View>("reflexe:ajouter_ia"))
        assertEquals("le texte reste", "Bonjour tout le monde", a.tagged<EditText>("reflexe:champ")!!.text.toString())
        a.write("reflexe", "Quand je branche mon casque, mets de la musique"); assertEquals("Quand tu branches un casque ou des écouteurs, je mets de la musique.", a.shown)
        say("Bonjour").let { b -> b.touch("reflexe:exemple0"); assertEquals("Quand la batterie est pleine, je te préviens.", b.shown) }
        // Le moment est compris, pas ce qu'il faut faire
        say("Quand Paul m'écrit, réponds-lui que j'arrive").let { c ->
            assertEquals("J'ai compris la condition, pas l'action « réponds-lui que j'arrive ».", c.tagged<TextView>("reflexe:note")!!.text.toString().replace('\u00A0', ' ')); assertEquals("Choisir ce que je fais", c.next)
            c.touch("reflexe:activer"); pick("Me lire le message"); assertEquals("Quand Paul t'écrit, je te lis le message.", c.shown)
        }
        assertTrue(rules().isEmpty())
    }

    /** Un réveil manqué est pire qu'un rappel manqué : l'horloge du téléphone fait mieux, et Guidâge montre comment. */
    @Test
    fun anAlarmIsShownInTheClock() {
        FakeApps(app).install("Horloge", "com.google.android.deskclock")
        val a = say("Réveille-moi à 7 h")
        assertTrue(a.texts().any { it.startsWith("Pour te réveiller") }); started(); control(false)
        a.touch("reflexe:montrer"); assertEquals("les étapes se lisent", AnswerActivity::class.java.name, started().single().component!!.className); assertTrue(rules().isEmpty())
    }

    /** « Tous les jours à 8 h, mes gouttes » : sans verbe, c'est à rappeler. */
    @Test
    fun plainWordsAreAReminder() {
        say("Demain à 15 h, rendez-vous chez le dentiste").let { a -> assertEquals("Une seule fois, demain à 15 h, je te le rappelle en grand : « Rendez-vous chez le dentiste ».", a.shown); assertNull(a.tagged<View>("reflexe:note")) }
        // « Les débuts de semaine » n'a pas été compris : mieux vaut le dire
        say("À 10 h, le sport les débuts de semaine").let { a -> assertTrue(a.tagged<TextView>("reflexe:note")!!.text.startsWith("Vérifie bien le jour")) }
    }

    @Test
    fun everythingCanBeChosenByTouch() {
        val a = launch(ReflexActivity::class.java, ReflexActivity.blank(app))
        assertEquals("Tous les jours à …, je ….".replace("je …", "…"), a.shown); assertEquals("Choisir l'heure", a.next)
        a.touch("reflexe:activer"); clock(8, 30); assertEquals("Choisir ce que je fais", a.next)
        a.touch("reflexe:activer"); pick("Me le rappeler en grand"); assertEquals("Écrire le texte", a.next)
        a.tagged<EditText>("reflexe:dire0")!!.setText("Fermer le gaz"); assertEquals("Tous les jours à 8 h 30, je te le rappelle en grand : « Fermer le gaz ».", a.shown); assertEquals("Oui, l'activer", a.next)
        assertTrue("un minuteur est conseillé", a.texts().any { "minuteur" in it })
        // Le lundi et le jeudi, deux fois par jour
        a.touch("reflexe:jour0"); a.touch("reflexe:jour3"); a.touch("reflexe:heure+"); clock(20, 0); assertEquals("Le lundi et le jeudi à 8 h 30 et 20 h, je te le rappelle en grand : « Fermer le gaz ».", a.shown)
        // Une heure se retire
        a.touch("reflexe:heure0_1"); (ShadowDialog.getLatestDialog() as TimePickerDialog).getButton(DialogInterface.BUTTON_NEUTRAL).performClick(); idle(); assertEquals("08:30", ReflexTime.hours("08:30").single().toString()); assertTrue(a.shown.startsWith("Le lundi et le jeudi à 8 h 30,"))
        // Une deuxième action, puis plus
        a.touch("reflexe:ajouter"); pick("Allumer la lampe"); assertTrue(a.shown.endsWith("« Fermer le gaz » et j'allume la lampe.")); a.touch("reflexe:retirer0"); assertTrue(a.shown.endsWith(", j'allume la lampe."))
        // Autrement que certains jours
        a.touch("reflexe:une_fois"); pick("Chaque mois, le même jour"); pick("5"); assertTrue(a.shown, a.shown.startsWith("Le 5 de chaque mois à 8 h 30")); a.touch("reflexe:semaine"); assertTrue(a.shown.startsWith("Tous les jours"))
        a.touch("reflexe:une_fois"); pick("Une seule fois, à une date"); calendar(2030, 3, 12); assertTrue(a.shown, a.shown.startsWith("Une seule fois, mardi 12 mars à 8 h 30")); a.touch("reflexe:semaine")
        a.touch("reflexe:une_fois"); pick("Un jour sur deux"); calendar(2030, 3, 12); assertTrue(a.shown, a.shown.startsWith("Un jour sur deux à 8 h 30, à partir du mardi 12 mars"))
        a.touch("reflexe:activer"); rules().single().let { assertEquals("2030-03-12+2", it.date); assertEquals(listOf("allume la lampe"), it.actions) }
    }

    /** Un autre moment garde ce qui peut l'être : il n'y a plus de message à lire quand la batterie est faible. */
    @Test
    fun anotherMomentKeepsWhatItCan() {
        FakeApps(app).youtube()
        val a = say("Quand Paul m'écrit, lis-moi son message")
        a.touch("reflexe:moment"); pick("Quand la batterie est faible"); assertEquals("Quand la batterie passe sous 20 %, je te préviens.", a.shown)
        a.touch("reflexe:niveau"); pick("30 %"); assertEquals("Quand la batterie passe sous 30 %, je te préviens.", a.shown)
        a.touch("reflexe:moment"); pick("Quand j'ouvre une appli"); pick("YouTube"); assertEquals("Quand tu ouvres YouTube, je te préviens.", a.shown)
        // Seulement à certaines heures
        a.touch("reflexe:limites"); a.touch("reflexe:entre"); clock(20, 0); clock(7, 0); assertEquals("Quand tu ouvres YouTube, entre 20 h et 7 h, je te préviens.", a.shown)
        a.touch("reflexe:jour5"); a.touch("reflexe:jour6"); assertEquals("Quand tu ouvres YouTube, seulement le samedi et le dimanche, entre 20 h et 7 h, je te préviens.", a.shown)
        a.touch("reflexe:activer"); rules().single().let { assertEquals(Kind.APP_OPENED, it.kind); assertEquals(setOf(6, 7), it.days); assertEquals("20:00" to "07:00", it.from to it.to) }
    }

    /** Un réflexe qui existe se change sans en créer un autre. */
    @Test
    fun aKnownReflexIsChanged() {
        val r = Automations.add(app, Automations.read("Tous les jours à 8 h, rappelle-moi la gym")!!)
        val list = launch(AutomationsActivity::class.java); started(); list.touch("reflexe:changer${r.id}")
        val a = launch(ReflexActivity::class.java, started().single())
        assertTrue("Changer ce réflexe" in a.texts()); assertEquals("Enregistrer", a.next)
        a.touch("reflexe:heure0_0"); clock(9, 0); assertEquals("avant d'enregistrer, rien ne change", "08:00", rules().single().param)
        a.touch("reflexe:activer"); assertTrue(a.isFinishing); rules().single().let { assertEquals("09:00", it.param); assertEquals(r.id, it.id) }
    }

    @Test
    fun everyIdeaOpensAndSaysWhatIsLeft() {
        val left = ArrayList<String>()
        for (theme in ReflexIdeas.ALL) for (idea in theme.ideas) {
            val a = launch(ReflexActivity::class.java, ReflexActivity.edit(app, idea.rule))
            assertTrue(idea.name, a.shown.length > 20); assertFalse(idea.name, "je fais :" in a.shown)
            if (idea.rule.blanks.isEmpty()) assertEquals(idea.name, "Oui, l'activer", a.next) else left += a.next
        }
        assertEquals(setOf("Choisir la date", "Écrire le texte", "Choisir la personne", "Choisir l'appli"), left.toSet())
        assertTrue(rules().isEmpty())
        // Un appel se propose avec un trajet que Guidâge connaît
        val call = ReflexIdeas.ALL.flatMap { it.ideas }.flatMap { it.rule.actions }.single { it.startsWith(RuleActions.GUIDANCE) }.removePrefix(RuleActions.GUIDANCE).replace(RuleActions.HOLE, "Paul")
        assertNotNull(call, GuideLibrary.find(call, listOf(InstalledApp("WhatsApp", "com.whatsapp"))))
    }

    // ------------------------------------------------------------------ avec l'IA

    private val gym = """{"when":"time","hours":["10:00"],"days":[1,4],"do":[{"act":"remind","text":"Aller à la gym"}]}"""

    /** La première fois, rien ne part avant un oui. L'IA reçoit la phrase, la langue et la date ; rien du téléphone. */
    @Test
    fun theAiIsAskedOnlyWithAYes() {
        ai(gym, gym)
        val a = say("Faut que je pense à la gym les débuts et milieux de semaine vers 10 heures")
        assertNotNull(a.tagged<View>("reflexe:accord")); assertTrue(asked.isEmpty())
        a.touch("reflexe:ia_oui"); settle(a)
        assertEquals("Le lundi et le jeudi à 10 h, je te le rappelle en grand : « Aller à la gym ».", a.shown); assertTrue("écrit par l'IA", a.tagged<View>("reflexe:signaler") != null || a.tagged<View>("reflexe:auteur") != null)
        asked.single().let { p -> assertTrue("« Faut que je pense à la gym" in p); assertFalse("le téléphone", android.os.Build.MODEL in p || "WhatsApp" in p) }
        assertTrue("rien n'est encore enregistré", rules().isEmpty()); a.touch("reflexe:activer"); assertEquals(setOf(1, 4), rules().single().days)
        // La fois d'après, le oui est connu
        assertEquals(2, say("Pense à ma gym deux fois la semaine").let { assertTrue(it.shown.startsWith("Le lundi")); asked.size })
    }

    /** Ce que Guidâge comprend seul ne part jamais ; ce qui touche à la santé ou à l'argent non plus. */
    @Test
    fun whatIsPrivateStaysHere() {
        ai(gym); prefs.reflexAi = true
        say("Tous les jours à 8 h, rappelle-moi de sortir le chien"); assertTrue(asked.isEmpty())
        for (p in listOf("Deux fois par semaine, mes cachets pour le cœur", "Quand ma banque a un souci, fais ce qu'il faut")) {
            val a = say(p); assertTrue(p, a.texts().any { it.startsWith("Ta phrase parle de santé") }); assertNotNull(a.tagged<View>("reflexe:choisir"))
        }
        assertTrue(asked.isEmpty())
    }

    @Test
    fun theAiCanAskOneThing() {
        ai("""{"ask":"Le matin ou le soir ?","choices":["Le matin","Le soir"]}""", gym); prefs.reflexAi = true
        val a = say("Fais-moi penser deux fois la semaine au sport")
        assertTrue("Le matin ou le soir ?" in a.texts())
        a.touch("reflexe:choix0"); settle(a); assertTrue(a.shown.startsWith("Le lundi et le jeudi"))
        assertTrue("sa réponse est jointe à la question", "Tu as demandé : « Le matin ou le soir ? » Réponse : « Le matin »" in asked.last())
    }

    /** Ce que le téléphone ne sait pas faire : l'IA le dit, avec ce qui s'en approche le plus. Une réponse hors cadre est refusée. */
    @Test
    fun whatTheAiCannotDoIsSaid() {
        prefs.reflexAi = true
        ai("""{"no":"Je ne peux pas répondre à ta place, mais je peux te montrer.","when":"message","who":"Sophie","do":[{"act":"show_how","text":"répondre à Paul"}]}""")
        say("Quand Paul m'écrit, réponds-lui que j'arrive").let { a ->
            assertEquals("Je ne peux pas répondre à ta place, mais je peux te montrer.", a.tagged<TextView>("reflexe:note")!!.text.toString()); assertEquals("un nom inventé n'est pas gardé", "Choisir la personne", a.next)
            // « Ce n'est pas ça » : la phrase se réécrit
            a.touch("reflexe:non"); assertTrue(a.texts().any { it.startsWith("D'accord.") })
        }
        asked.clear(); ai("""{"no":"Je ne connais pas la météo."}"""); say("Quand il pleut, rappelle-moi le parapluie").let { a -> assertTrue("Je ne connais pas la météo." in a.texts()) }
        asked.clear(); ai("""{"when":"time","url":"https://exemple.com","do":["notify"]}"""); say("Quand il neige, mets mes chansons").let { a -> assertTrue(a.texts().toString(), a.texts().any { it == "L'IA n'a pas répondu : réponse illisible." }) }
        asked.clear(); ReflexAi.brain = { _, _ -> throw IllegalStateException("pas de connexion internet") }; say("Quand il gèle, mets mes chansons").let { a -> assertTrue(a.texts().toString(), a.texts().any { "pas de connexion internet" in it }) }
        assertTrue(rules().isEmpty())
    }

    /** L'écran tourne, ou le téléphone manque de mémoire : rien n'est perdu. */
    @Test
    fun turningTheScreenLosesNothing() {
        ai(gym); prefs.reflexAi = true
        fun again(a: ReflexActivity, same: (ReflexActivity) -> Any?) { val before = same(a); controller<ReflexActivity>().recreate(); idle(); assertEquals(before, same(controller<ReflexActivity>().get() as ReflexActivity)) }
        say("Quand Paul m'écrit, lis-moi son message").let { a -> a.tagged<EditText>("reflexe:nom")!!.setText("Léa"); again(a) { it.shown + it.next } }
        say("Faut que je pense à la gym les débuts et milieux de semaine").let { a -> again(a) { it.shown }; assertEquals("l'IA n'est pas redemandée", 1, asked.size) }
        say("Mes cachets deux fois par semaine").let { a -> again(a) { it.texts() } }
    }

    // ------------------------------------------------------------------ la liste

    @Test
    fun theListPausesResumesAndGivesIdeas() {
        val a = launch(AutomationsActivity::class.java)
        assertNotNull(a.tagged<View>("reflexe:idees")); assertNull("rien à mettre en pause", a.tagged<View>("reflexes:pause")); started()
        a.touch("reflexe:idee0.1"); assertEquals(ReflexActivity::class.java.name, started().single().component!!.className)
        for (p in listOf("Tous les jours à 8 h, rappelle-moi la gym", "Quand la batterie est pleine, préviens-moi")) Automations.add(app, Automations.read(p)!!)
        val b = launch(AutomationsActivity::class.java)
        assertEquals("seul un moment précis a une prochaine fois", 1, b.texts().count { it.startsWith("Prochaine fois :") })
        b.touch("reflexes:pause"); assertTrue(rules().none { it.enabled }); assertTrue("Tout remettre en marche" in b.texts())
        b.touch("reflexes:pause"); assertTrue(rules().all { it.enabled })
    }

    // ------------------------------------------------------------------ en anglais

    @Test @Config(qualifiers = "en-rUS-w360dp-h720dp-xhdpi")
    fun theSameInEnglish() {
        prefs.tongue = "en"; Lang.load(app)
        say("Every day at 8 am and 8 pm, remind me to take my drops").let { a ->
            assertEquals("Every day at 8:00 AM and 8:00 PM, I remind you in large letters: “Take my drops”.", a.shown.replace('\u202F', ' ')); assertEquals("Yes, turn it on", a.next)
            a.touch("reflexe:activer"); assertEquals("08:00 20:00", rules().single().param); assertTrue("It's saved" in a.texts())
        }
        say("When Paul texts me, tell him I'm coming").let { a -> assertTrue(a.texts().toString(), a.tagged<View>("reflexe:note") != null || a.tagged<View>("reflexe:perdu") != null) }
        ai("""{"when":"time","hours":["10:00"],"days":[1,4],"do":[{"act":"remind","text":"Go to the gym"}]}"""); prefs.reflexAi = true
        say("Don't let me miss the gym early in the week around ten").let { a -> assertEquals("Every Monday and Thursday at 10:00 AM, I remind you in large letters: “Go to the gym”.", a.shown.replace('\u202F', ' ')); assertTrue("Always write in English" in asked.single()) }
        say("Twice a week, my heart pills").let { a -> assertTrue(a.texts().any { it.startsWith("Your sentence mentions health") }); assertEquals(1, asked.size) }
        for (theme in ReflexIdeas.ALL) for (idea in theme.ideas) launch(ReflexActivity::class.java, ReflexActivity.edit(app, idea.rule)).let { assertFalse(idea.name, "I do:" in it.shown) }
        val call = ReflexIdeas.ALL.flatMap { it.ideas }.flatMap { it.rule.actions }.single { it.startsWith(RuleActions.GUIDANCE) }.removePrefix(RuleActions.GUIDANCE).replace(RuleActions.HOLE, "Paul")
        assertNotNull(call, GuideLibrary.find(call, listOf(InstalledApp("WhatsApp", "com.whatsapp"))))
    }
}
