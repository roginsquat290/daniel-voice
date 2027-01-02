package com.pasapasdev.guidage

import android.app.KeyguardManager
import android.app.Notification
import android.content.Intent
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Les réflexes sur un vrai service : ce qui les déclenche, ce qu'ils taisent, et la grande carte d'un rappel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-rFR-w411dp-h891dp-xxhdpi")
class ReflexOnPhoneTest : FakePhone() {

    private val engine get() = AutomationEngine.instance!!
    private val audio get() = app.getSystemService(AudioManager::class.java)
    private fun rule(phrase: String) = Automations.add(app, Automations.read(phrase)!!).let { Automations.all(app).last() }
    private fun change(r: Automations.Rule) = Automations.keep(app, r)
    private fun look(ms: Long = 400) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun told(): List<String> { look(); return said.toList().also { said.clear() } }
    private fun tell(i: Intent) { app.sendBroadcast(i); look() }
    private fun battery(level: Int) = tell(Intent(Intent.ACTION_BATTERY_CHANGED).putExtra(BatteryManager.EXTRA_LEVEL, level).putExtra(BatteryManager.EXTRA_SCALE, 100))
    private fun lock(on: Boolean) = shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(on)

    /** Une vraie notification, avec son titre et son texte. */
    private fun notice(pkg: String, title: String, body: String, kind: String? = null) = event(AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED, pkg) {
        parcelableData = Notification().apply { category = kind; extras.putCharSequence(Notification.EXTRA_TITLE, title); extras.putCharSequence(Notification.EXTRA_TEXT, body) }
    }

    private val card get() = onCard<TextView>("rappel:texte")?.text?.toString()
    private fun tap(tag: String) { look(700); assertNotNull(tag, onCard<View>(tag)); onCard<View>(tag)!!.performClick(); look() }

    // ------------------------------------------------------------------ ce qui déclenche

    @Test
    fun aMissedCallIsNotAMessage() {
        rule("quand j'ai un appel manqué, préviens-moi")
        notice("com.google.android.dialer", "Appel manqué", "Paul"); assertEquals(1, told().size)
        notice("com.samsung.android.dialer", "Marie", "2 appels en absence"); assertEquals("le téléphone le dit à sa façon", 1, told().size)
        notice("com.google.android.dialer", "Missed call", "Mary"); assertEquals(1, told().size)
        notice(WHATSAPP, "Paul", "Appel vocal", kind = "missed_call"); assertEquals("dit par l'appli", 1, told().size)
        notice(WHATSAPP, "Paul", "j'ai eu un appel manqué de toi"); assertEquals("un message qui en parle", emptyList<String>(), told())
        notice("com.google.android.dialer", "Appel en cours", "Paul"); assertEquals(emptyList<String>(), told())
        Automations.clear(app); rule("quand Paul m'écrit, préviens-moi")
        notice(WHATSAPP, "Paul", "Appel vocal manqué", kind = "missed_call"); assertEquals("un appel n'est pas un message", emptyList<String>(), told())
    }

    @Test
    fun aLinkFromAStrangerRaisesAnAlert() {
        rule("quand un numéro inconnu m'envoie un lien, préviens-moi")
        notice(WHATSAPP, "+33 6 12 34 56 78", "Votre colis est bloqué : colis-suivi.top/x"); assertEquals(1, told().size)
        notice("com.google.android.apps.messaging", "36105", "Cliquez https://exemple.com"); assertEquals(1, told().size)
        notice(WHATSAPP, "+33 6 12 34 56 78", "Bonjour, c'est ta cousine. On se voit à 18.30 ?"); assertEquals("sans lien", emptyList<String>(), told())
        notice(WHATSAPP, "Marie", "regarde https://exemple.com"); assertEquals("une personne enregistrée", emptyList<String>(), told())
        notice(AMAZON, "06 12 34 56 78", "https://exemple.com"); assertEquals("pas une appli de messages", emptyList<String>(), told())
    }

    @Test
    fun aWordIsAWholeWord() {
        rule("quand un message contient « médecin », lis-moi le message")
        notice(WHATSAPP, "Marie", "Rendez-vous chez le MEDECIN demain"); assertTrue(told().single().contains("Rendez-vous chez le MEDECIN demain"))
        notice(WHATSAPP, "Marie", "Les médecins sont en grève"); assertEquals(emptyList<String>(), told())
        // La même notification, mise à jour : dite une seule fois
        repeat(3) { notice(WHATSAPP, "Marie", "le médecin a appelé") }; assertEquals(1, told().size)
    }

    /** Un code reçu, une banque : Guidâge prévient, mais ne le lit pas et ne l'affiche pas. */
    @Test
    fun whatIsPrivateIsNeverReadAloud() {
        rule("quand Paul m'écrit, lis-moi son message")
        for (t in listOf("ton code est 482 913", "Code de vérification : 4829", "le code de la porte, c'est 1290", "mon mot de passe est 12345678", "voilà mon code de carte bancaire", "Utilise 482913 pour te connecter", "482913 : ne le donne à personne", "Use 482913 to sign in", "G-482913 to verify your account")) {
            notice(WHATSAPP, "Paul", t); val s = told().single()
            assertTrue(s, "peut-être un code" in s); assertFalse(s, Regex("\\d").containsMatchIn(s))
        }
        notice(WHATSAPP, "Paul", "on se voit à 18 h au 12 rue des Lilas"); assertTrue("un message ordinaire se lit", told().single().contains("12 rue des Lilas"))
    }

    @Test
    fun anAppIsOpenedOnce() {
        rule("quand j'ouvre WhatsApp, dis-moi d'appeler Marie")
        fun front(pkg: String) { event(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, pkg) { className = "$pkg.Main" }; look() }
        front(WHATSAPP); assertEquals(1, told().size)
        front(WHATSAPP); front("com.google.android.inputmethod.latin"); front(WHATSAPP); assertEquals("le clavier n'est pas une appli", emptyList<String>(), told())
        front(AMAZON); assertEquals(emptyList<String>(), told())
        front(WHATSAPP); assertEquals(1, told().size)
    }

    @Test
    fun theBatterySpeaksWhenItCrossesALine() {
        rule("quand la batterie arrive à 80 %, préviens-moi"); rule("quand la batterie passe sous 15 %, préviens-moi"); rule("quand la batterie est pleine, préviens-moi")
        battery(50); assertEquals("le premier niveau sert de départ", emptyList<String>(), told())
        battery(79); assertEquals(emptyList<String>(), told()); battery(81); assertEquals(1, told().size); battery(85); assertEquals(emptyList<String>(), told())
        battery(100); assertEquals(1, told().size); battery(100); assertEquals(emptyList<String>(), told())
        battery(15); assertEquals(emptyList<String>(), told()); battery(14); assertEquals(1, told().size); battery(13); assertEquals(emptyList<String>(), told())
    }

    /** La première fois de la journée, pas à chaque fois. Un regard avant l'heure choisie ne compte pas. */
    @Test
    fun theFirstUnlockOfTheDay() {
        val r = rule("quand je déverrouille mon téléphone, dis-moi bonjour")
        val now = LocalDateTime.now(); fun hm(d: LocalDateTime) = ReflexTime.HHMM.format(d)
        change(r.copy(from = hm(now.plusHours(1)), to = hm(now.plusHours(2))))
        tell(Intent(Intent.ACTION_USER_PRESENT)); assertEquals("trop tôt", emptyList<String>(), told())
        change(r.copy(from = hm(now.minusHours(1)), to = hm(now.plusHours(2))))
        tell(Intent(Intent.ACTION_USER_PRESENT)); assertEquals(listOf("Bonjour."), told())
        tell(Intent(Intent.ACTION_USER_PRESENT)); assertEquals(emptyList<String>(), told())
    }

    /** La sonnerie coupée par erreur. Coupée par un réflexe, il n'y a rien à dire. */
    @Test
    fun aSilentPhoneIsNoticed() {
        rule("quand mon téléphone est en silencieux, préviens-moi")
        fun ring(mode: Int) { audio.ringerMode = mode; tell(Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)) }
        ring(AudioManager.RINGER_MODE_SILENT); assertEquals(1, told().size)
        ring(AudioManager.RINGER_MODE_VIBRATE); assertEquals("il l'était déjà", emptyList<String>(), told())
        ring(AudioManager.RINGER_MODE_NORMAL); assertEquals(emptyList<String>(), told())
        RuleActions.run(app, RuleActions.Do.Ring(AudioManager.RINGER_MODE_SILENT)); tell(Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)); assertEquals(emptyList<String>(), told())
    }

    /** Un réflexe limité à certaines heures se tait le reste du temps. */
    @Test
    fun outsideItsHoursItStaysQuiet() {
        val r = rule("quand Paul m'écrit, préviens-moi")
        val now = LocalDateTime.now(); fun hm(d: LocalDateTime) = ReflexTime.HHMM.format(d)
        change(r.copy(from = hm(now.minusHours(2)), to = hm(now.minusHours(1)))); notice(WHATSAPP, "Paul", "coucou"); assertEquals(emptyList<String>(), told())
        change(r.copy(from = hm(now.minusHours(2)), to = hm(now.plusHours(1)))); notice(WHATSAPP, "Paul", "es-tu là"); assertEquals(1, told().size)
        change(r.copy(days = setOf(now.dayOfWeek.value % 7 + 1))); notice(WHATSAPP, "Paul", "alors"); assertEquals("un autre jour", emptyList<String>(), told())
    }

    // ------------------------------------------------------------------ l'heure

    /** Les deux alarmes posées pour la même heure ne font qu'un rappel, et « une seule fois » s'efface ensuite. */
    @Test
    fun theHourComesOnce() {
        val r = rule("dans 2 heures, rappelle-moi de sortir le gâteau")
        engine.alarm(r.id); look(); assertNull("pas avant l'heure", card)
        ReflectionHelpers.getField<HashMap<Long, Long>>(engine, "due")[r.id] = System.currentTimeMillis() - 1_000
        val first = ReflexTime.next(r, LocalDateTime.now()); assertNotNull(first)
        change(r.copy(date = LocalDateTime.now().minusMinutes(1).toLocalDate().toString(), param = ReflexTime.HHMM.format(LocalDateTime.now().minusMinutes(1))))
        ReflectionHelpers.getField<HashMap<Long, Long>>(engine, "due")[r.id] = System.currentTimeMillis() - 1_000
        engine.alarm(r.id); engine.alarm(r.id); look()
        assertEquals("Sortir le gâteau", card); assertEquals(1, Reminders.all(app).size)
        assertEquals("fait une seule fois", emptyList<Automations.Rule>(), Automations.all(app))
    }

    /** Le téléphone était éteint à l'heure dite : le rappel s'affiche au redémarrage, avec son heure. Le lendemain, il n'a plus de sens. */
    @Test
    fun aReminderMissedWhileOffStillShows() {
        val r = rule("tous les jours à 8 h, rappelle-moi d'arroser les fleurs")
        val sp = app.getSharedPreferences("automations", 0)
        fun restart(ago: Long) {
            service.get().onUnbind(Intent())
            sp.edit().putString("dus", "{\"${r.id}\":${System.currentTimeMillis() - ago}}").putString("rappels", "[]").commit()
            ControlService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service.get()); look()
        }
        restart(40 * 60_000L); assertEquals("Arroser les fleurs", card); tap("rappel:fait")
        restart(5 * 3_600_000L); assertNull(card)
    }

    // ------------------------------------------------------------------ la grande carte

    private fun remind() { rule("quand la batterie est pleine, rappelle-moi de débrancher le téléphone"); battery(90); battery(100) }

    @Test
    fun aReminderStaysUntilItIsDone() {
        remind(); assertEquals("Débrancher le téléphone", card); assertEquals(listOf("Débrancher le téléphone"), told())
        look(60_000); assertEquals("Débrancher le téléphone", card); assertEquals(emptyList<String>(), told())
        look(10 * 60_000); assertEquals("sans réponse, il se répète", listOf("Débrancher le téléphone"), told())
        look(30 * 60_000); assertEquals("une seule fois", emptyList<String>(), told())
        tap("rappel:fait"); assertNull(card); assertEquals(emptyList<Reminders.Reminder>(), Reminders.all(app))
        // Le même rappel, resté sans réponse, ne s'empile pas
        repeat(3) { Reminders.add(app, "Boire un verre d'eau") }; look(); assertEquals(1, Reminders.all(app).size)
    }

    @Test
    fun tenMinutesLaterIsARealAlarm() {
        remind(); Automations.clear(app); tap("rappel:tard"); assertNull(card)
        val r = Automations.all(app).single()
        assertEquals(Automations.Kind.TIME, r.kind); assertTrue("une seule fois", r.date.isNotEmpty())
        val next = ReflexTime.next(r, LocalDateTime.now())!!
        assertTrue("$next", next.isAfter(LocalDateTime.now().plusMinutes(8)) && next.isBefore(LocalDateTime.now().plusMinutes(11)))
        assertEquals(RuleActions.Do.Show("Débrancher le téléphone"), RuleActions.parse(app, r.actions.single()))
    }

    /** « Montre-moi » lance le pas à pas : c'est toujours la personne qui touche « Envoyer ». */
    @Test
    fun theCardCanShowHow() {
        chat(); rule("quand la batterie est pleine, montre-moi comment écrire à Paul sur WhatsApp"); battery(90); battery(100)
        assertNotNull(card); assertNull("rien n'a bougé", shadowOf(app).peekNextStartedActivity())
        tap("rappel:montrer"); until("le pas à pas") { Hand.guiding || Hand.busy }
        assertNull(card); assertEquals("rien n'est touché à sa place", emptyList<String>(), done.toList())
    }

    /** Banque, mot de passe, paiement, demande d'Android, appel, téléphone verrouillé : la carte attend, et revient ensuite. */
    @Test
    fun theCardNeverCoversWhatMatters() {
        chat(); remind(); assertNotNull(card)
        fun hides(why: String, set: () -> Unit, undo: () -> Unit = { chat() }) {
            set(); look(4_000); assertNull(why, card); assertEquals("le rappel reste", 1, Reminders.all(app).size)
            undo(); look(4_000); assertNotNull("après : $why", card)
        }
        hides("la banque", { screen(button("Mes comptes", "fr.creditagricole.androidapp")) })
        hides("un mot de passe", { screen(field("Mot de passe", AMAZON).apply { isPassword = true }) })
        hides("un code de carte", { screen(field("Numéro de carte bancaire", AMAZON)) })
        hides("un paiement", { screen(text("Total 42 €", AMAZON), button("Payer 42 €", AMAZON)) })
        hides("une page trop longue pour être lue en entier", { screen(*Array(900) { text("Ligne $it", AMAZON) }, button("Payer 42 €", AMAZON)) })
        hides("une demande d'Android", { screen(button("Autoriser", "com.google.android.permissioncontroller")) })
        hides("une installation", { screen(button("Installer", "com.miui.packageinstaller")) })
        hides("un appel", { audio.mode = AudioManager.MODE_IN_COMMUNICATION }, { audio.mode = AudioManager.MODE_NORMAL })
        // Verrouillé, l'écran ne se surveille plus : le déverrouillage ramène la carte
        hides("verrouillé", { lock(true); Reminders.look() }, { lock(false); tell(Intent(Intent.ACTION_USER_PRESENT)) })
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        hides("écran éteint", { power.turnScreenOn(false); Reminders.look() }, { power.turnScreenOn(true); tell(Intent(Intent.ACTION_USER_PRESENT)) })
    }

    /** Sur un téléphone verrouillé, rien ne s'ouvre : une carte le propose une fois déverrouillé. */
    @Test
    fun nothingOpensOnALockedPhone() {
        chat(); rule("quand la batterie est pleine, ouvre Amazon"); battery(90); lock(true); battery(100)
        assertNull("rien ne s'ouvre", shadowOf(app).nextStartedActivity); assertEquals("rien ne se dit", emptyList<String>(), told()); assertNull(card)
        lock(false); tell(Intent(Intent.ACTION_USER_PRESENT))
        assertEquals("Tu veux ouvrir Amazon ?", card?.replace('\u00A0', ' ')); assertNull(shadowOf(app).nextStartedActivity)
        tap("rappel:oui"); assertEquals(AMAZON, shadowOf(app).nextStartedActivity?.component?.packageName); assertNull(card)
        // « Non » range la carte, et rien ne s'ouvre
        battery(90); lock(true); battery(100); lock(false); tell(Intent(Intent.ACTION_USER_PRESENT)); tap("rappel:non")
        assertNull(shadowOf(app).nextStartedActivity); assertEquals(emptyList<Reminders.Reminder>(), Reminders.all(app))
    }

    /** Le contrôle de l'écran s'arrête : la carte part, le rappel reste pour la prochaine fois. */
    @Test
    fun theCardLeavesWithTheService() {
        remind(); assertNotNull(card)
        service.get().onUnbind(Intent()); look(); assertNull(card); assertEquals(1, Reminders.all(app).size)
    }
}
