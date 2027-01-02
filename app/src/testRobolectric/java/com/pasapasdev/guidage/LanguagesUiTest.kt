package com.pasapasdev.guidage

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Chaque écran, dans chaque langue. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS-w411dp-h891dp-xxhdpi")
class LanguagesUiTest : Screens() {

    @Before fun setUp() {
        prefs.accessConsent = true; prefs.lastUpdateCheck = System.currentTimeMillis()
        FakeApps(app).run { install("WhatsApp", "com.whatsapp"); dictation() }
    }

    @After fun back() {
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", null)
        IncludedAi.address = BuildConfig.RELAY_URL; Gestures.seen = null; Lang.ENGLISH.test = null; Lang.load(app)
    }

    /** Le contrôle de l'écran : absent, coupé par Android, ou en marche. */
    private fun control(on: Boolean, running: Boolean = on) {
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (on) ComponentName(app, ControlService::class.java).flattenToString() else "")
        ReflectionHelpers.setStaticField(ControlService::class.java, "instance", if (running) Robolectric.buildService(ControlService::class.java).get() else null)
    }

    /** Ouvre chaque écran, dans chacun de ses états, et le montre à [look]. */
    private fun everyScreen(look: (String, Activity) -> Unit) {
        fun <A : Activity> see(name: String, cls: Class<A>, i: Intent = Intent(app, cls), then: (A) -> Unit = {}) { val a = launch(cls, i); then(a); look(name, a); started() }
        fun welcome(name: String, step: WelcomeActivity.Step) = see(name, WelcomeActivity::class.java, WelcomeActivity.intent(app).putExtra("etape", step.ordinal))
        fun link(l: HelpLink) = Intent(Intent.ACTION_VIEW, Uri.parse("guidage://aide?" + l.query())).setClass(app, RelativeActivity::class.java)

        control(false)
        see("accueil, au début", MainActivity::class.java)
        for (s in WelcomeActivity.Step.entries) welcome("premiers pas, ${s.name}", s)
        see("langue", LanguageActivity::class.java)
        for (n in 0..3) see("réglage, essai $n", ScreenSetupActivity::class.java) { a -> repeat(n) { a.touch("essai:toucher") } }
        if (!Edition.PLAY) see("réglage refusé", ScreenSetupActivity::class.java) { it.touch("reglage:grise") }
        android.os.Build.MANUFACTURER.let { maker ->
            org.robolectric.shadows.ShadowBuild.setManufacturer("Xiaomi")
            for (n in 3..4) see("réglage, Xiaomi, essai $n", ScreenSetupActivity::class.java) { a -> repeat(n) { a.touch("essai:toucher") } }
            org.robolectric.shadows.ShadowBuild.setManufacturer(maker)
        }
        see("ma clé", AiSetupActivity::class.java, AiSetupActivity.ownKey(app)) { it.touch("ia:etapes"); it.touch("ia:deja") }
        see("accord", ConsentActivity::class.java)

        IncludedAi.address = "https://relais.test"
        see("ajouter l'IA", AiSetupActivity::class.java); welcome("premiers pas, IA incluse", WelcomeActivity.Step.AI)
        prefs.lentKey = "Claire" to "cle"; welcome("premiers pas, clé prêtée", WelcomeActivity.Step.AI); prefs.lentKey = null
        see("lien d'un proche", RelativeActivity::class.java, link(HelpLink("Claire", letters = true, voice = true, remote = true, ai = true, ask = "ajouter un contact")))
        see("lien sans prénom", RelativeActivity::class.java, link(HelpLink(letters = true)))
        see("geste d'un proche", RelativeActivity::class.java, link(HelpLink("Claire", ask = "ajouter un contact")))
        see("lien risqué", RelativeActivity::class.java, link(HelpLink("Claire", ask = "AnyDesk"))); see("lien cassé", RelativeActivity::class.java, link(HelpLink()))
        see("IA incluse, prête", AiSetupActivity::class.java) { it.touch("ia:incluse") }; prefs.includedAi = false

        control(true, running = false)
        see("accueil, en pause", MainActivity::class.java); see("réglage, à relancer", ScreenSetupActivity::class.java)

        control(true)
        see("tours de main, vide", KnacksActivity::class.java); see("réflexes, vide", AutomationsActivity::class.java)
        Knacks(app).keep("Claire", listOf(TaskStep(TaskStep.Kind.TAP, "Claire")))
        for (r in listOf("Quand Paul m'écrit, lis-moi son message", "Tous les jours à 22 h, mets le silencieux", "Quand la batterie est pleine, préviens-moi")) Automations.add(app, parsed(r))
        prefs.apiKey = "cle-d-essai"; prefs.remoteHelp = true; prefs.relatives = setOf("Claire")
        see("accueil", MainActivity::class.java); see("tours de main", KnacksActivity::class.java); see("réflexes", AutomationsActivity::class.java)
        for (r in Automations.all(app)) see("un réflexe à changer, ${r.kind}", ReflexActivity::class.java, ReflexActivity.edit(app, r))
        for (p in Automations.PICKS) see("un réflexe à remplir, ${p.kind}", ReflexActivity::class.java, ReflexActivity.edit(app, Automations.Rule(0, "", p.kind, p.param, Automations.Act.NOTIFY, "", days = setOf(1, 6))))
        for (t in ReflexIdeas.ALL) for (i in t.ideas) see("une idée, ${i.rule.actions}", ReflexActivity::class.java, ReflexActivity.edit(app, i.rule))
        for (d in listOf("2027-03-12", "2030-03-12+2", "03-12", "05", "31", ReflexTime.SOME_DAY)) see("un réflexe, le $d", ReflexActivity::class.java, ReflexActivity.edit(app, Automations.someday(listOf("dis:${tr("Mon téléphone")}", "allume la lampe")).copy(param = "08:00 20:00", date = d)))
        see("réflexe incompris", ReflexActivity::class.java, ReflexActivity.said(app, "?")); see("réflexe enregistré", ReflexActivity::class.java, ReflexActivity.edit(app, ReflexIdeas.ALL[0].ideas[0].rule)) { it.touch("reflexe:activer") }
        Gestures.seen = Gestures.Seen(emptyList(), false); see("nommer une tâche", KnacksActivity::class.java); Gestures.seen = null
        see("aider", HelpActivity::class.java); see("paramètres", SettingsActivity::class.java); see("voix, téléphone modeste", VoiceActivity::class.java)
        VoicePack.fits.let { f -> VoicePack.fits = { true }; try { see("voix", VoiceActivity::class.java) } finally { VoicePack.fits = f } }; prefs.apiKey = ""; see("paramètres, sans IA", SettingsActivity::class.java)
        see("signaler", AiReportActivity::class.java)
        see("questions", AnswerActivity::class.java)
        for (k in ReadyAnswers.LIST) see("réponse, $k", AnswerActivity::class.java, AnswerActivity.intent(app, ReadyAnswers.question(k)))
        for (n in listOf("06 12 34 56 78", "0162", "0899 70 00 00", "3949", "+44 20 7946 0000", "112", "38008")) see("numéro $n", AnswerActivity::class.java, AnswerActivity.intent(app, n))
    }

    /** Un réflexe écrit en français, quelle que soit la langue de l'écran. */
    private fun parsed(r: String) = Lang.now.let { t -> Lang.now = Lang.FRENCH; try { Automations.parse(TextUtil.norm(r))!! } finally { Lang.now = t } }

    /** Ce qui se lit à l'écran, ou s'entend avec un lecteur d'écran. */
    private fun Activity.words(): List<String> = all().filter { it.isShown }.flatMap { v -> listOfNotNull(v.contentDescription, (v as? TextView)?.text, (v as? TextView)?.hint) }.map { it.toString() }.filter { it.isNotBlank() }.distinct()

    /** Un guillemet ou un deux-points seul au bout d'une ligne se lit mal : ce qui s'affiche le garde avec son mot, le texte ne change pas. */
    @Test
    fun theQuotesHoldTogether() {
        prefs.tongue = "fr"; Lang.load(app)
        val loose = Regex("« | [»:;?!]")
        val left = LinkedHashSet<String>()
        var seen = 0
        everyScreen { name, a ->
            a.all().filterIsInstance<TextView>().filter { it.isShown && it !is android.widget.EditText && loose.containsMatchIn(it.text) }.forEach { v ->
                seen++
                if (loose.containsMatchIn(v.layout.text)) left += "$name : ${v.text}"
            }
        }
        assertEquals("", left.joinToString("\n")); org.junit.Assert.assertTrue("$seen", seen > 100)
    }

    /** Dans une langue inventée où chaque texte traduit est entre crochets, ce qui reste dehors a été oublié. */
    @Test
    fun nothingStaysInFrench() {
        Lang.ENGLISH.test = Book(sequenceOf("[textes]") + Sentences.all.asSequence().flatMap { sequenceOf(it.replace("\n", "\\n"), "= ⟦${it.replace("\n", "\\n")}⟧") }, "en")
        prefs.tongue = "en"; Lang.load(app)
        val inside = Regex("⟦[^⟦⟧]*⟧")
        // Les noms propres, et ce que l'anglais compose lui-même : les heures, les jours et les dates
        val free = Regex("\\bOK\\b|Guidâge|Gemini|Claire|[Pp]aul|WhatsApp|AnyDesk|\\b[AP]M\\b|\\b(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)\\b|Every (?:Saturday|Sunday)|Every year on March|On the 5th of every month|\\bEvery\\b|only on|[\\d.,]+|${Lang.ALL.joinToString("|") { it.name }}|ajouter un contact")
        val left = LinkedHashSet<String>()
        everyScreen { name, a ->
            for (w in a.words()) {
                var t = w
                while (inside.containsMatchIn(t)) t = inside.replace(t, "")
                if (free.replace(t, "").any { it.isLetter() }) left += "$name : $w"
            }
        }
        assertEquals("", left.joinToString("\n"))
    }
}
