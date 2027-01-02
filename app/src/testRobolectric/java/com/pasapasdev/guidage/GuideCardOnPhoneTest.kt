package com.pasapasdev.guidage

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.TextView
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/**
 * « Pas à pas » par-dessus des écrans dessinés comme les vrais : WhatsApp, un album, les réglages, un clavier ouvert. La vraie
 * carte ne doit jamais rester sur ce que l'utilisateur doit toucher, y compris quand Guidâge ne l'a pas encore reconnu. Les noms et les
 * messages sont inventés.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = XIAOMI)
class GuideCardOnPhoneTest : FakePhone() {

    private class El(val label: String, val l: Int, val t: Int, val r: Int, val b: Int, val kind: Char = 'b')

    private val d get() = app.resources.displayMetrics.density
    private val w get() = (app.resources.displayMetrics.widthPixels / d).toInt()
    private val h get() = (app.resources.displayMetrics.heightPixels / d).toInt()
    private val low get() = h - 48
    private fun El.rect() = Rect((l * d).toInt(), (t * d).toInt(), (r * d).toInt(), (b * d).toInt())

    private var shown = emptyList<El>()
    /** Le vrai bouton du geste en cours, que Guidâge l'ait reconnu ou non. */
    private var goal: El? = null

    /** 'b' bouton, 'f' champ, 'm' message (appui long), 't' texte. */
    private fun show(els: List<El>, keyboard: Int = 0, window: Boolean = true) {
        shown = els
        fun node(e: El) = AccessibilityNodeInfo().apply {
            packageName = WHATSAPP; isVisibleToUser = true; isEnabled = true
            when (e.kind) { 'f' -> { hintText = e.label; isEditable = true; isClickable = true }; 'b' -> { contentDescription = e.label; isClickable = true }; 'm' -> { text = e.label; isLongClickable = true }; else -> text = e.label }
            setBoundsInScreen(e.rect())
        }
        val root = AccessibilityNodeInfo().apply { packageName = WHATSAPP; isVisibleToUser = true; setBoundsInScreen(Rect(0, 0, (w * d).toInt(), (h * d).toInt())) }
        els.forEach { shadowOf(root).addChild(node(it)) }
        val app = AccessibilityWindowInfo().also { shadowOf(it).setRoot(root); shadowOf(it).setType(AccessibilityWindowInfo.TYPE_APPLICATION) }
        val ime = if (keyboard == 0) null else AccessibilityWindowInfo().also { shadowOf(it).setType(AccessibilityWindowInfo.TYPE_INPUT_METHOD); shadowOf(it).setBoundsInScreen(Rect(0, (keyboard * d).toInt(), (w * d).toInt(), (h * d).toInt())) }
        shadowOf(service.get()).setWindows(listOfNotNull(app, ime))
        event(if (window) AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED else AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    // ------------------------------------------------------------------ les écrans

    private fun discussions() = listOf(
        El("WhatsApp", 16, 36, 160, 88, 't'), El("Appareil photo", w - 104, 36, w - 56, 88), El("Plus d'options", w - 52, 36, w - 4, 88), El("Rechercher", 16, 92, w - 16, 140),
    ) + listOf("Marie", "Paul Martin", "Famille", "Karaté du mardi", "Léa", "Voisins", "Garage", "Club photo", "Docteur Petit").mapIndexedNotNull { k, n -> El(n, 0, 148 + 72 * k, w, 220 + 72 * k).takeIf { it.b < low - 80 } } + listOf(
        El("Nouvelle discussion", w - 72, low - 152, w - 16, low - 96)
    ) + listOf("Discussions", "Actus", "Communautés", "Appels").mapIndexed { k, n -> El(n, w / 4 * k, low - 80, w / 4 * (k + 1), low) }

    private fun top() = listOf(El("Retour", 0, 36, 48, 92), El("Marie", 48, 36, w - 150, 92), El("Appel vidéo", w - 144, 36, w - 96, 92), El("Appel vocal", w - 96, 36, w - 48, 92), El("Plus d'options", w - 48, 36, w, 92))
    private fun talk(under: Int = low) = listOf("On mange ensemble dimanche ?", "Avec plaisir", "Parfait, vers midi", "J'apporte le dessert", "À dimanche").mapIndexedNotNull { k, t -> El(t, if (k % 2 == 0) 8 else w - 240, under - 380 + 62 * k, if (k % 2 == 0) 240 else w - 8, under - 330 + 62 * k, 'm').takeIf { it.t > 96 } }
    private fun bar(under: Int = low, mic: String = "Message vocal") = listOf(El("Émoji", 8, under - 52, 48, under - 4), El("Message", 48, under - 52, w - 160, under - 4, 'f'), El("Joindre", w - 160, under - 52, w - 112, under - 4), El("Appareil photo", w - 112, under - 52, w - 64, under - 4), El(mic, w - 56, under - 52, w - 8, under - 4))
    private fun conversation(under: Int = low, mic: String = "Message vocal") = top() + talk(under) + bar(under, mic)
    private fun recording() = top() + talk() + listOf(El("0:01", 56, low - 40, 100, low - 16, 't'), El("Faites glisser pour annuler", 120, low - 40, w - 80, low - 16, 't'), El("Message vocal", w - 80, low - 76, w - 4, low))
    private fun locked() = top() + talk() + listOf(El("0:04", 24, low - 96, 80, low - 72, 't'), El("Supprimer", 8, low - 56, 56, low - 8), El("Pause", w / 2 - 24, low - 56, w / 2 + 24, low - 8), El("Envoyer", w - 60, low - 60, w - 8, low - 8))
    private fun menu() = top() + bar() + listOf("Galerie", "Appareil photo", "Lieu", "Contact", "Document", "Audio", "Sondage", "Événement").mapIndexed { k, n -> El(n, w / 4 * (k % 4), low - 260 + 100 * (k / 4), w / 4 * (k % 4 + 1), low - 165 + 100 * (k / 4)) }
    private fun album() = listOf(El("Fermer", 0, 36, 48, 92), El("Récents", 56, 36, 200, 92, 't')) + (0 until 30).map { k -> El("Photo $k", w / 3 * (k % 3), 96 + w / 3 * (k / 3), w / 3 * (k % 3 + 1) - 2, 94 + w / 3 * (k / 3 + 1)) }.filter { it.b < h }
    private fun preview() = listOf(El("Fermer", 8, 40, 56, 88), El("Recadrer", w - 200, 40, w - 152, 88), El("Texte", w - 104, 40, w - 56, 88), El("Dessiner", w - 56, 40, w - 8, 88), El("Ajouter une légende", 12, low - 132, w - 12, low - 84, 'f'), El("Envoyer", w - 68, low - 68, w - 12, low - 12))
    private fun settings() = listOf(El("Paramètres", 16, 40, 200, 90, 't'), El("Rechercher", 16, 96, w - 16, 144)) + listOf("Wi-Fi", "Bluetooth", "Réseau mobile", "Partage de connexion", "Écran verrouillé", "Affichage", "Son et vibration", "Notifications", "Écran d'accueil", "Fond d'écran").mapIndexed { k, n -> El(n, 0, 152 + 60 * k, w, 212 + 60 * k) }.filter { it.b < low }

    // ------------------------------------------------------------------ ce que l'on regarde

    private fun window(): WindowManager.LayoutParams? = windows().firstOrNull { it.findViewWithTag<View>("guide:consigne") != null }?.layoutParams as? WindowManager.LayoutParams
    private fun rect(): Rect? = window()?.let { Rect(it.x, it.y, it.x + it.width, it.y + it.height) }
    private fun on(e: El) = rect()?.let { Rect(it).intersect(e.rect()) } == true
    private fun el(label: String) = shown.last { it.label == label }

    private fun idle(ms: Long) { var t = 0L; while (t < ms) { ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); Thread.sleep(8); t += 50 } }

    /** Une fois la carte posée : le bouton du geste est libre, la carte tient dans l'écran, et le reste quand rien ne change. */
    private fun free(what: String) {
        idle(1500)
        val g = goal ?: return
        val r = rect()!!
        assertFalse("$what : « ${sentence()} » en $r couvre « ${g.label} » ${g.rect()} (${w}x$h dp)", on(g))
        assertTrue("$what : $r dans l'écran", r.left >= 0 && r.top >= 24 * d && r.right <= w * d && r.bottom <= h * d)
        idle(1500)
        assertEquals("$what : elle ne bouge plus", r, rect())
    }

    private fun begin(ask: String, vararg steps: org.json.JSONObject) { routes(route(*steps)); show(ask) }
    private fun finger() { val t = SystemClock.uptimeMillis(); windows().filter { it.findViewWithTag<View>("guide:consigne") != null }.forEach { it.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_OUTSIDE, 0f, 0f, 0)) } }
    private fun long(say: String, vararg on: String) = act("do" to "long", "say" to say).apply { if (on.isNotEmpty()) put("on", JSONArray(on.toList())) }

    // ------------------------------------------------------------------ WhatsApp

    /** Le cas signalé, mot pour mot : l'IA parle du micro sans le nommer à part, et la carte s'était posée dessus. */
    private fun voiceMessage() {
        show(conversation()); goal = el("Message vocal")
        begin("répondre à Marie de vive voix", long("Garde ton doigt appuyé sur le micro en bas à droite pour enregistrer."), tap("Envoyer", "Relâche pour envoyer."), act("do" to "end", "say" to "Ton message vocal est parti."))
        until("consigne") { sentence() == "En bas à droite, garde ton doigt appuyé sur le micro pour enregistrer." }
        free("avant de toucher")
        finger(); show(recording(), window = false)
        until("il a vu que l'on parle") { sentence() == GuideText.TALK }
        val before = said.size
        free("pendant qu'on parle")
        assertEquals("pas un mot dans l'enregistrement", before, said.size)
        show(conversation(), window = false)
        end()
        assertEquals("Ton message vocal est parti.", said.last())
        assertEquals(1, seen.size)
    }

    @Test fun voiceMessageOnAXiaomi() = voiceMessage()
    @Test @Config(qualifiers = "fr-rFR-w360dp-h640dp-xhdpi") fun voiceMessageOnASmallPhone() = voiceMessage()
    @Test @Config(qualifiers = "fr-rFR-w448dp-h998dp-xxxhdpi") fun voiceMessageOnALargePhone() = voiceMessage()
    @Test @Config(qualifiers = XIAOMI, fontScale = 1.6f) fun voiceMessageInLargeText() = voiceMessage()
    @Test @Config(qualifiers = "fr-rFR-w800dp-h1280dp-xhdpi") fun voiceMessageOnATablet() = voiceMessage()

    /** Le clavier est ouvert : la barre du message est juste au-dessus. */
    @Test
    fun voiceMessageWithTheKeyboardOpen() {
        val top = low - 270
        show(conversation(under = top), keyboard = top); goal = el("Message vocal")
        begin("répondre à Marie de vive voix", long("Garde ton doigt appuyé sur le micro.", "Micro"), act("do" to "end"))
        until("consigne") { sentence() == "Juste au-dessus du clavier, à droite, garde ton doigt appuyé sur le micro." }
        free("clavier ouvert")
        show(conversation()); goal = el("Message vocal")
        until("le clavier se ferme") { sentence().startsWith("En bas à droite") }
        free("clavier fermé")
        Hand.stop(); end()
    }

    /** L'enregistrement tourne sans le doigt : Envoyer est entouré, et libre. */
    @Test
    fun aLockedRecording() {
        show(conversation()); goal = el("Message vocal")
        begin("répondre à Marie de vive voix", tap("Micro", "Touche le micro."), tap("Envoyer", "Touche Envoyer."), act("do" to "end", "say" to "C'est parti."))
        until("consigne") { sentence() == "En bas à droite, touche le micro." }
        finger(); show(locked(), window = false); goal = el("Envoyer")
        until("Envoyer") { sentence() == "En bas à droite, touche Envoyer quand tu as fini de parler." }
        free("enregistrement verrouillé")
        finger(); show(conversation(), window = false)
        end()
        assertEquals("C'est parti.", said.last())
    }

    /** Le bouton n'a pas de nom, et l'IA ne le désigne pas : la carte le laisse libre quand même, puis l'IA regarde l'écran. */
    @Test
    fun aButtonWithoutAName() {
        show(conversation(mic = "")); goal = shown.last()
        routes(route(long("Garde ton doigt appuyé sur le micro en bas à droite."), act("do" to "end")), route(act("do" to "long", "n" to 15, "say" to "Garde ton doigt appuyé sur le micro."), act("do" to "end")))
        show("répondre à Marie de vive voix")
        until("première consigne") { sentence() == "En bas à droite, garde ton doigt appuyé sur le micro." }
        assertFalse("pas encore reconnu, mais libre", on(goal!!))
        until("l'IA a regardé") { seen.size == 2 }
        assertTrue(seen[1], seen[1].contains("15 bouton sans nom bas droite"))
        free("après l'aide de l'IA")
        assertEquals("En bas à droite, garde ton doigt appuyé sur le micro.", sentence())
        Hand.stop(); end()
    }

    /** Envoyer une photo, du choix de la discussion à l'envoi : à chaque écran, ce qu'il faut toucher reste libre. */
    private fun photo() {
        show(discussions()); goal = el("Marie")
        begin("envoyer un dessin à Marie", tap("Marie", "Touche Marie."), tap("Pièce jointe", "Touche le trombone."), tap("Galerie", "Touche Galerie."), act("do" to "pick", "say" to "Choisis ta photo."),
            tap("Envoyer", "Touche Envoyer, la photo part."), act("do" to "end", "say" to "Ta photo est partie."))
        fun then(label: String, next: List<El>, target: String?) { touch(label); show(next); goal = target?.let { el(it) } }
        until("Marie") { consigne() == "Touche Marie." }; free("discussions")
        then("Marie", conversation(), "Joindre")
        until("trombone") { sentence() == "En bas à droite, touche le trombone." }; free("conversation")
        then("Joindre", menu(), "Galerie")
        until("Galerie") { consigne() == "Touche Galerie." }; free("menu")
        then("Galerie", album(), "Photo 1")
        until("choix") { sentence() == "Choisis ta photo." }; free("album")
        then("Photo 1", preview(), "Envoyer")
        until("Envoyer") { sentence() == "En bas à droite, touche Envoyer, la photo part." }; free("aperçu")
        then("Envoyer", conversation(), null)
        end()
        assertEquals("Ta photo est partie.", said.last())
        assertEquals(1, seen.size)
    }

    @Test fun aPhotoOnAXiaomi() = photo()
    @Test @Config(qualifiers = "fr-rFR-w360dp-h640dp-xhdpi") fun aPhotoOnASmallPhone() = photo()
    @Test @Config(qualifiers = XIAOMI, fontScale = 1.6f) fun aPhotoInLargeText() = photo()

    // ------------------------------------------------------------------ les demandes que Guidâge connaît d'avance

    /** Le même exemple sans aucune IA, de la liste des discussions à l'envoi : à chaque écran, ce qu'il faut toucher reste libre. */
    private fun byHeart(ask: String, vararg screens: Triple<List<El>, String, String>, after: () -> Unit) {
        Hand.brain = null; Prefs(app).apiKey = ""
        for ((k, s) in screens.withIndex()) {
            show(s.first); goal = el(s.second)
            if (k == 0) show(ask)
            until(s.second) { sentence() == s.third }
            free(s.second)
            if (k < screens.lastIndex) touch(s.second)
        }
        after()
        assertTrue("aucune IA n'a été interrogée : $said", !Hand.busy && RouteBook(app).all().isEmpty())
    }

    private fun voiceMessageByHeart() = byHeart("envoyer un message vocal à Marie", Triple(discussions(), "Marie", "En haut de l'écran, touche la discussion avec Marie."),
        Triple(conversation(), "Message vocal", "En bas à droite, garde le doigt appuyé sur le micro et parle.")) {
        finger(); show(recording(), window = false)
        until("il a vu que l'on parle") { sentence() == GuideText.TALK }
        free("pendant qu'on parle")
        show(conversation(), window = false)
        end()
        assertEquals("Ton message vocal est parti.", said.last())
    }

    @Test fun voiceMessageByHeartOnAXiaomi() = voiceMessageByHeart()
    @Test @Config(qualifiers = "fr-rFR-w360dp-h640dp-xhdpi") fun voiceMessageByHeartOnASmallPhone() = voiceMessageByHeart()
    @Test @Config(qualifiers = XIAOMI, fontScale = 1.6f) fun voiceMessageByHeartInLargeText() = voiceMessageByHeart()

    @Test
    fun aPhotoByHeart() = byHeart("envoyer une photo à Marie", Triple(discussions(), "Marie", "En haut de l'écran, touche la discussion avec Marie."),
        Triple(conversation(), "Joindre", "En bas à droite, touche le trombone."), Triple(menu(), "Galerie", "En bas à gauche, touche Galerie."),
        Triple(album(), "Photo 1", "Choisis ta photo."), Triple(preview(), "Envoyer", "En bas à droite, touche Envoyer, la photo part.")) {
        touch("Envoyer"); show(conversation())
        end()
        assertEquals("Ta photo est partie.", said.last())
    }

    /** « Ne donne ce code à personne » est au milieu d'une longue consigne : elle doit tenir en entier, même en grandes lettres. */
    private fun wholeWarning() {
        // Avec les vraies lettres (NATIVE), dans les deux langues
        for (tongue in listOf(Lang.ENGLISH, Lang.FRENCH)) for (text in Lang.let { it.now = tongue; listOf(GuideText.LOCK, GuideText.OPENING) }) {
            val card = GuideOverlay(app, {}, {}).build()
            val told = card.findViewWithTag<TextView>("guide:consigne").apply { this.text = text }
            card.measure(View.MeasureSpec.makeMeasureSpec(minOf(w - 24, 400).let { (it * d).toInt() }, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
            card.layout(0, 0, card.measuredWidth, card.measuredHeight)
            assertEquals("${told.lineCount} lignes : $text", 0, (0 until told.lineCount).sumOf { told.layout.getEllipsisCount(it) })
        }
    }
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) fun theWarningIsWhole() = wholeWarning()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = XIAOMI, fontScale = 1.3f) fun theWarningIsWholeInBiggerText() = wholeWarning()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = XIAOMI, fontScale = 1.6f) fun theWarningIsWholeInLargeText() = wholeWarning()
    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = "fr-rFR-w320dp-h568dp-xhdpi", fontScale = 1.3f) fun theWarningIsWholeOnASmallPhone() = wholeWarning()

    // ------------------------------------------------------------------ d'autres applis

    /** Chaque ligne des réglages, l'une après l'autre : la carte est toujours ailleurs, et dit où regarder. */
    @Test
    fun everyLineOfTheSettings() {
        val all = settings()
        val places = LinkedHashSet<String>()
        for (e in all.filter { it.kind == 'b' }) {
            show(all); goal = e
            begin("toucher ${e.label}", tap(e.label), act("do" to "end"))
            until(e.label) { consigne() == "Touche « ${e.label} »." }
            free(e.label)
            places.add(sentence().substringBefore(","))
            Hand.stop(); end()
        }
        assertEquals(setOf("En haut de l'écran", "Au milieu de l'écran", "En bas de l'écran"), places)
    }

    /** L'IA ne nomme rien du tout : chaque bouton de l'écran est peut-être le bon, aucun n'est caché. */
    @Test
    fun whenNothingIsNamed() {
        show(conversation())
        begin("faire quelque chose", act("do" to "tap", "say" to "Touche le bouton rond."), act("do" to "end"))
        until("consigne") { sentence() == "Touche le bouton rond." }
        for (e in shown.filter { it.kind == 'b' || it.kind == 'f' }) { goal = e; assertFalse("« ${e.label} »", on(e)) }
        free("rien de nommé")
        Hand.stop(); end()
    }

    /** Un doigt déplace la carte ; elle revient seulement si elle cache le bouton suivant. */
    @Test
    fun theCardCanBeMoved() {
        show(conversation()); goal = el("Message vocal")
        begin("joindre une facture", tap("Joindre"), tap("Document"), act("do" to "end"))
        until("consigne") { consigne() == "Touche « Joindre »." }
        idle(500)
        val card = windows().first { it.findViewWithTag<View>("guide:consigne") != null }
        val from = rect()!!
        fun move(action: Int, dy: Float) { val t = SystemClock.uptimeMillis(); card.dispatchTouchEvent(MotionEvent.obtain(t, t, action, 40f, 20f + dy, 0).apply { offsetLocation(0f, 0f) }) }
        move(MotionEvent.ACTION_DOWN, 0f); move(MotionEvent.ACTION_MOVE, -200 * d); move(MotionEvent.ACTION_UP, -200 * d)
        val his = rect()!!
        assertTrue("$from puis $his", from.top - his.top > 150 * d)
        idle(1500)
        assertEquals("elle reste où on l'a mise", his, rect())
        Hand.stop(); end()
    }

}

internal const val XIAOMI = "fr-rFR-w393dp-h873dp-440dpi"
