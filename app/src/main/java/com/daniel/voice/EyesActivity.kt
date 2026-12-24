package com.daniel.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.MediaActionSound
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * Les yeux de Daniel : la caméra arrière en plein écran pour décrire ce qu'il voit, lire un texte
 * à voix haute ou chercher un objet. Remplace l'ancien écran « visage » (retiré en 1.8.5).
 */
class EyesActivity : ComponentActivity() {

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_QUERY = "query"
        const val ACT_DESCRIBE = "describe"
        const val ACT_READ = "read"
        const val ACT_FIND = "find"
        const val ACT_ACT = "act"
        const val ACT_TRANSLATE = "translate"
        const val ACT_LETTER = "letter"
        /** Raccourci de l'icône : décrire tout de suite. */
        const val ACTION_DESCRIBE = "com.daniel.voice.DESCRIBE"
        private const val REQ_CAMERA = 9
        /** Où part la photo : dit à voix haute la première fois, affiché ensuite. */
        private var routeTold = false
        private val READY = Regex("^(?:(?:allez )?vas? y|c est bon|(?:je suis )?prete?|maintenant|(?:prends|fais)(?: la| une)? photo|photo)$")

        @Volatile
        var instance: EyesActivity? = null
            private set

        /**
         * Ouvre la caméra de Daniel et lance l'analyse demandée. Marche aussi depuis l'arrière-plan.
         * [action] null : la caméra s'ouvre et attend qu'on touche un bouton, aucune photo n'est prise toute seule.
         */
        fun open(ctx: Context, action: String? = null, query: String? = null) {
            val cur = instance
            if (cur != null) {
                cur.runOnUiThread { cur.begin(action, query) }
                return
            }
            val i = Intent(ctx, EyesActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            action?.let { i.putExtra(EXTRA_ACTION, it) }
            query?.let { i.putExtra(EXTRA_QUERY, it) }
            PhoneActions(ctx).start(i)
        }

        fun stopScanIfRunning(): Boolean {
            val f = instance ?: return false
            if (f.aim != null) { f.runOnUiThread { f.stopAiming() }; return true }
            if (!f.busy) return false
            f.cancelScan = true
            return true
        }

        /** « Daniel, vas-y » pendant le cadrage : la photo tout de suite. */
        fun shootIfAiming(n: String): Boolean {
            val f = instance ?: return false
            val a = f.aim?.takeIf { READY.matches(n) } ?: return false
            f.runOnUiThread { f.perform(a.action, null) }
            return true
        }
    }

    private lateinit var prefs: Prefs
    private lateinit var preview: PreviewView
    private lateinit var status: TextView
    private lateinit var caption: TextView
    private lateinit var captionScroll: ScrollView
    private lateinit var proposalCard: LinearLayout
    private lateinit var proposalText: TextView
    private lateinit var aiButton: TextView
    private lateinit var cameraButton: TextView
    private lateinit var reportBtn: TextView
    /** Question affichée avec « Oui » et « Non », et ce qu'on fait de la réponse. */
    private var choice: ((Boolean) -> Unit)? = null
    private lateinit var frozen: ImageView
    private lateinit var translateBar: LinearLayout
    private lateinit var originalBtn: TextView
    private var translation: PhotoTranslator.Result? = null
    private var showingOriginal = false
    private val main = Handler(Looper.getMainLooper())
    private val camExec = Executors.newSingleThreadExecutor()
    private val work = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var localSpeaker: Speaker? = null
    private var pending: Pair<String, String?>? = null
    private val ocr by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    @Volatile
    var busy = false
        private set

    @Volatile
    private var cancelScan = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun glass() = GradientDrawable().apply {
        cornerRadius = dp(18).toFloat()
        setColor(Color.argb(200, 14, 17, 51))
    }

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.rgb(14, 17, 51)

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        preview = PreviewView(this).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
        root.addView(preview, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        // Traduction en mode photo : la photo reste affichée derrière le texte traduit
        frozen = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = View.GONE }
        root.addView(frozen, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), 0)
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = glass()
            text = idleHint()
        }
        top.addView(status, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            contentDescription = "Fermer"
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = glass()
            setOnClickListener { if (busy) cancelScan = true else finish() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(10) })
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), dp(16))
        }
        caption = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        captionScroll = ScrollView(this).apply {
            background = glass()
            visibility = View.GONE
            addView(caption)
        }
        bottom.addView(captionScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
        bottom.addView(TalkButton(this, wanted = { captionScroll.visibility == View.VISIBLE && caption.text.length > DanielScreen.LONG_REPLY }, read = ::speakOnly).apply {
            setPadding(dp(6), dp(12), dp(6), dp(12)); background = glass()
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        reportBtn = TextView(this).apply {
            text = "Réponse d'une IA. La signaler"; setTextColor(Color.WHITE); textSize = 13f; gravity = Gravity.CENTER
            setPadding(dp(6), dp(10), dp(6), dp(10)); background = glass(); visibility = View.GONE; tag = "camera_signaler"
            setOnClickListener { AiReportActivity.open(this@EyesActivity, caption.text.toString()) }
        }
        bottom.addView(reportBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        // Actions sur la traduction : lire, voir l'original, copier, partager
        translateBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        fun small(label: String, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 14f; gravity = Gravity.CENTER
            setPadding(dp(6), dp(10), dp(6), dp(10))
            background = glass()
            setOnClickListener { onClick() }
        }
        translateBar.addView(small("Lire") { readTranslation() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        originalBtn = small("Original") { toggleOriginal() }
        translateBar.addView(originalBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        translateBar.addView(small("Copier") { copyTranslation() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        translateBar.addView(small("Partager") { translation?.let { PhoneActions(this).shareText(shownTranslationText(it)) } },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        bottom.addView(translateBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
        // Voir puis agir : la proposition d'action, avec Oui / Non
        proposalCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glass()
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
        }
        proposalText = TextView(this).apply { setTextColor(Color.WHITE); textSize = 16f }
        proposalCard.addView(proposalText)
        val yesNo = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, 0) }
        fun big(label: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (primary) Color.rgb(91, 91, 247) else Color.argb(90, 255, 255, 255))
            }
            setOnClickListener { onClick() }
        }
        yesNo.addView(big("Non", false) { answer(false) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        yesNo.addView(big("Oui", true) { answer(true) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        proposalCard.addView(yesNo)
        bottom.addView(proposalCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
        // Sans IA, on le dit avant la photo, et ce bouton mène au guide
        aiButton = big("Ajouter l'IA gratuite", true) {
            PhoneActions(this).start(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true))
        }.apply { visibility = View.GONE; tag = "camera_ia" }
        bottom.addView(aiButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        cameraButton = big("Autoriser la caméra", true) { ensureCamera() }.apply { visibility = View.GONE; tag = "camera_autoriser" }
        bottom.addView(cameraButton, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pill(label: String, icon: Int, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 13f
            gravity = Gravity.CENTER
            maxLines = 1
            // Les cinq boutons tiennent sur une ligne, même avec une grande police : le texte rétrécit au besoin
            setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            setPadding(dp(2), dp(10), dp(2), dp(8))
            background = glass()
            setCompoundDrawablesRelativeWithIntrinsicBounds(0, icon, 0, 0)
            compoundDrawablePadding = dp(4)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(Color.rgb(34, 211, 238))
            setOnClickListener { onClick() }
        }
        listOf(
            Triple("Lire", R.drawable.ic_volume, ACT_READ), Triple("Traduire", R.drawable.ic_translate, ACT_TRANSLATE),
            Triple("Courrier", R.drawable.ic_document, ACT_LETTER), Triple("Décrire", R.drawable.ic_eye, ACT_DESCRIBE), Triple("Que faire ?", R.drawable.ic_bolt, ACT_ACT)
        ).forEachIndexed { i, (label, icon, action) ->
            // Au doigt, on a déjà visé : la photo part tout de suite. Avec un lecteur d'écran, Daniel aide d'abord à viser
            buttons.addView(pill(label, icon) { if (aim == null && screenReader()) begin(action, null) else perform(action, null) }.apply { contentDescription = told(action) },
                LinearLayout.LayoutParams(0, dp(66), 1f).apply { if (i < 4) rightMargin = dp(5) })
        }
        bottom.addView(buttons)
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)

        // Écran bord à bord : les boutons restent hors des barres système
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        asked(intent)?.let {
            // Sans IA pour cette demande : on le dit tout de suite, avant même la caméra
            if (missingAi(it) != null) main.post { perform(it, null) } else pending = it to intent?.getStringExtra(EXTRA_QUERY)
        }
        ensureCamera()
        // Bulles d'aide (une seule fois), si on est venu découvrir l'écran et pas pour une demande précise
        if (savedInstanceState == null && asked(intent) == null) TutorialBubbles.autoStart(this, Tours.EYES, delayMs = 2500)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        begin(asked(intent), intent.getStringExtra(EXTRA_QUERY))
    }

    /** Ce que fait chaque bouton, en entier, pour qui l'entend au lieu de le voir. */
    private fun told(action: String) = when (action) {
        ACT_READ -> "Lire : je lis à voix haute le texte que tu vises"
        ACT_TRANSLATE -> "Traduire : je traduis en français le texte que tu vises"
        ACT_LETTER -> "Courrier : je t'explique la lettre que tu vises, avec une IA"
        ACT_ACT -> "Que faire : je propose d'ajouter ce que tu vises à ton agenda ou à tes contacts"
        else -> "Décrire : je te dis ce que voit la caméra, avec une IA"
    }

    private fun screenReader() = getSystemService(android.view.accessibility.AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

    private fun idleHint() = if (VoiceService.isRunning) "Vise, puis touche ce que tu veux, ou dis « Daniel, lis ce texte »" else "Vise, puis touche ce que tu veux"

    private fun asked(i: Intent?) = i?.getStringExtra(EXTRA_ACTION) ?: ACT_DESCRIBE.takeIf { i?.action == ACTION_DESCRIBE }

    override fun onResume() {
        super.onResume()
        instance = this
        // Au retour des réglages, où la caméra vient peut-être d'être autorisée
        if (provider == null) { if (cameraAllowed()) ensureCamera() } else if (capture == null) bindRear()
    }

    override fun onPause() {
        super.onPause()
        cancelScan = true
        stopAiming()
        if (isFinishing) Speaker.hushAll()   // fermer l'écran arrête aussi la lecture ; en revenir à l'accueil du téléphone, non
        provider?.unbindAll()
        capture = null
        if (instance === this) instance = null
    }

    /** Tablette tournée : l'écran reste en place, la photo suit le sens de l'écran. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        preview.display?.let { capture?.targetRotation = it.rotation }
    }

    override fun onDestroy() {
        super.onDestroy()
        localSpeaker?.shutdown()
        shutter?.release()
        camExec.shutdown()
        work.shutdown()
    }

    // ------------------------------------------------------------------ voix et affichage

    /** [ai] : le texte vient d'une IA, on peut le signaler (édition Google Play). */
    private fun say(text: String, ai: Boolean = false) {
        if (ai) Replies.fromAi(text)
        showCaption(text)
        reportBtn.visibility = if (ai && AiReportActivity.available) View.VISIBLE else View.GONE
        val vs = VoiceService.instance
        if (vs != null) {
            vs.say(text); return
        }
        val sp = localSpeaker ?: Speaker(this, prefs).also { localSpeaker = it }
        sp.speak(text) {}
    }

    private fun showCaption(text: String) {
        caption.text = text
        captionScroll.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
        captionScroll.post { captionScroll.scrollTo(0, 0) }
    }

    private fun setStatus(text: String) = main.post { status.text = text }

    /** Ce qui attend que Daniel ait fini de parler, dans l'ordre : une parole ne coupe jamais la précédente. */
    private val afterwards = ArrayDeque<() -> Unit>()
    private val listenForSilence = object : Runnable {
        override fun run() {
            if (cancelScan) afterwards.clear()
            if (afterwards.isEmpty()) return
            if (!Speaker.talking) afterwards.removeFirst()()
            main.postDelayed(this, 200)
        }
    }

    /** [then] reçoit true si on a fait taire Daniel entre-temps : la suite s'affiche alors sans être dite. */
    private fun afterSpeech(then: (hushed: Boolean) -> Unit) {
        val since = SystemClock.elapsedRealtime()
        afterwards.add { then(Speaker.cutSince(since)) }
        main.removeCallbacks(listenForSilence)
        main.postDelayed(listenForSilence, 200)
    }

    // ------------------------------------------------------------------ voir puis agir

    /** Question à l'écran : on répond avec les boutons ou, si Daniel écoute, à la voix (« oui », « non »). */
    private fun askHere(question: String, then: (Boolean) -> Unit) {
        choice = then
        proposalText.text = question
        proposalCard.visibility = View.VISIBLE
        afterSpeech { hushed ->
            if (hushed || choice !== then) return@afterSpeech
            val vs = VoiceService.instance
            if (vs != null) vs.expectFollowUp(question) { a -> runOnUiThread { if (choice === then) answer(SeeAndAct.isYes(a)) } }
            else speakOnly(question)
        }
    }

    private fun answer(yes: Boolean) {
        val then = choice ?: return
        choice = null
        proposalCard.visibility = View.GONE
        then(yes)
    }

    private fun showProposal(p: SeeAndAct.Proposal) = askHere(p.question) { yes ->
        if (!yes) showCaption("D'accord, je ne fais rien.")
        else if (!PhoneActions(this).start(SeeAndAct.intent(p))) say(
            if (p.kind == SeeAndAct.Kind.CONTACT) "Je n'ai pas pu ouvrir les contacts."
            else "Je n'ai pas trouvé d'agenda sur ce téléphone."
        )
    }

    /** Cherche une action utile dans le texte lu (bloquant, hors fil principal). */
    private fun proposeFrom(text: String, sayIfNone: Boolean) {
        if (cancelScan) return
        val p = try { SeeAndAct.propose(this, text) } catch (_: Exception) { null }
        if (cancelScan) return
        main.post {
            if (p != null) showProposal(p)
            else if (sayIfNone) say(
                if (text.isBlank()) "Je ne vois pas de texte. Vise une affiche, une carte de visite ou une facture."
                else "Je ne vois rien à ajouter à ton agenda ou à tes contacts."
            )
        }
    }

    // ------------------------------------------------------------------ caméra

    private fun cameraAllowed() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private var opening = false

    private fun ensureCamera() {
        if (!cameraAllowed()) {
            Permissions.ask(this, arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
            return
        }
        cameraButton.visibility = View.GONE
        if (opening) return
        opening = true
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            // Une fois l'aperçu posé à l'écran : sans sa taille, la photo ne serait pas coupée à ce qu'il montre
            preview.post {
                opening = false
                if (isDestroyed) return@post
                provider = try { f.get() } catch (_: Exception) { null }   // caméra interdite par une règle du téléphone
                if (!bindRear()) { say("Je n'arrive pas à utiliser la caméra arrière."); return@post }
                pending?.let { (a, q) -> pending = null; main.postDelayed({ begin(a, q) }, 700) }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CAMERA) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) { ensureCamera(); return }
        cameraButton.visibility = View.VISIBLE
        if (permissions.isNotEmpty() && !Permissions.openIfNotAsked(this, permissions, grantResults))
            say("Sans la caméra, je ne peux pas voir. Touche « Autoriser la caméra » quand tu veux.")
    }

    /** Caméra arrière : aperçu plein écran + prise de photo. */
    private fun bindRear(): Boolean {
        val p = provider ?: return false
        if (!p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) return false
        val pv = Preview.Builder().build()
        pv.setSurfaceProvider(preview.surfaceProvider)
        val cap = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    // L'écran, plus étroit que la photo, n'en montre qu'un peu plus de la moitié : une page A4 qui le remplit n'aurait que
                    // 700 points de large en 1600 × 1200, et ses lettres seraient trop petites pour être lues
                    .setResolutionStrategy(ResolutionStrategy(Size(3264, 2448), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
            )
            .build()
        return try {
            p.unbindAll()
            // La photo est coupée à ce que montre l'écran : Daniel ne lit pas l'étiquette d'à côté, et n'envoie rien qu'on n'ait vu
            val both = UseCaseGroup.Builder().addUseCase(pv).addUseCase(cap).apply { preview.viewPort?.let { setViewPort(it) } }.build()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, both)
            capture = cap
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Prend une photo (appel bloquant, hors thread principal). */
    private fun snap(): Bitmap? {
        val cap = capture ?: return null
        val lock = Object()
        var out: Bitmap? = null
        var done = false
        cap.takePicture(camExec, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                try { out = upright(image) } catch (_: Throwable) {}
                image.close()
                synchronized(lock) { done = true; lock.notifyAll() }
            }

            override fun onError(exception: ImageCaptureException) {
                synchronized(lock) { done = true; lock.notifyAll() }
            }
        })
        synchronized(lock) { if (!done) lock.wait(6000) }
        return out
    }

    /** La photo dans le bon sens, coupée à ce que montrait l'écran. Si la mémoire manque, la même en deux fois plus petit. */
    private fun upright(image: ImageProxy): Bitmap? {
        // Avec un lecteur d'écran, l'aperçu ne compte pas : autant garder tout ce que voit la caméra
        val crop = if (screenReader()) null else image.cropRect
        fun turn(b: Bitmap, scale: Int): Bitmap {
            val all = Rect(0, 0, b.width, b.height)
            val r = crop?.let { Rect(it.left / scale, it.top / scale, it.right / scale, it.bottom / scale) }?.takeIf { it.intersect(all) && !it.isEmpty } ?: all
            return Bitmap.createBitmap(b, r.left, r.top, r.width(), r.height(), Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true)
        }
        return try {
            turn(image.toBitmap(), 1)
        } catch (_: OutOfMemoryError) {
            val data = image.planes[0].buffer.apply { rewind() }.let { buf -> ByteArray(buf.remaining()).also { buf.get(it) } }
            BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = 2 })?.let { turn(it, 2) }
        }
    }

    private fun jpeg(b: Bitmap, maxSide: Int = 1024): ByteArray =
        ByteArrayOutputStream().also { scaled(b, maxSide).compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

    private fun scaled(b: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / maxOf(b.width, b.height)
        return if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true) else b
    }

    // ------------------------------------------------------------------ analyses

    /**
     * Demande venue d'ailleurs (voix, tuile, raccourci) : le téléphone n'est pas encore devant ce qu'il faut voir. Daniel aide à viser et
     * prend la photo tout seul.
     */
    private fun begin(action: String?, query: String?) {
        if (action == null) return
        if (busy) { speakOnly("Je finis d'abord ce que j'ai commencé."); return }
        // Chercher un objet se fait en bougeant le téléphone, avec ses propres photos
        if (action == ACT_FIND || missingAi(action) != null) { perform(action, query); return }
        if (provider == null || capture == null) { pending = action to query; ensureCamera(); return }
        clearResults()
        val text = action != ACT_DESCRIBE
        status.text = if (text) "Vise le texte : la photo se prend toute seule" else "Vise : la photo se prend toute seule"
        when (action) {
            ACT_DESCRIBE -> {}
            ACT_LETTER -> speakOnly("Pose la lettre à plat et vise-la en entier. Je prends la photo tout seul.")
            else -> speakOnly("Vise le texte, je prends la photo tout seul.")
        }
        // Un menu en japonais ne se voit pas dans l'aperçu, lu en lettres latines : pour traduire, on n'attend pas aussi longtemps
        val guide = AimGuide(SystemClock.uptimeMillis(), wholePage = action == ACT_LETTER, maxMs = if (action == ACT_TRANSLATE) 8_000L else AimGuide.MAX_MS)
        look(Aim(action, guide).also { aim = it })
    }

    private class Aim(val action: String, val guide: AimGuide)

    /** Le cadrage en cours, ou null. Il s'arrête dès qu'on touche un bouton, qu'on dit « stop » ou qu'on quitte l'écran. */
    @Volatile
    private var aim: Aim? = null
    private var shutter: MediaActionSound? = null

    private fun stopAiming() { if (aim != null) { aim = null; status.text = idleHint() } }

    /** Un coup d'œil à l'aperçu, puis un conseil, la photo, ou un autre coup d'œil. */
    private fun look(a: Aim) {
        if (aim !== a) return
        val b = try { preview.bitmap } catch (_: Exception) { null }
        work.execute {
            val step = try {
                val now = SystemClock.uptimeMillis()
                if (a.action == ACT_DESCRIBE) a.guide.nextScene(b?.let(::gray) ?: IntArray(0), now) else a.guide.next(b?.let(::lines).orEmpty(), now)
            } catch (_: Throwable) {
                AimGuide.Step(shoot = true)   // sans aide au cadrage, on revient à la photo immédiate
            }
            main.post {
                if (aim !== a) return@post
                if (step.shoot) {
                    (shutter ?: MediaActionSound().also { shutter = it }).play(MediaActionSound.SHUTTER_CLICK)
                    perform(a.action, null)
                    return@post
                }
                step.say?.let { status.text = it; speakOnly(it) }
                main.postDelayed({ look(a) }, 350)
            }
        }
    }

    private fun lines(b: Bitmap): List<AimGuide.Line> {
        val w = b.width.toFloat(); val h = b.height.toFloat()
        val seen = Tasks.await(ocr.process(InputImage.fromBitmap(b, 0)), 3, java.util.concurrent.TimeUnit.SECONDS)
        return seen.textBlocks.flatMap { it.lines }.filter { it.text.trim().length >= 2 }
            .mapNotNull { l -> l.boundingBox?.let { AimGuide.Line(it.left / w, it.top / h, it.right / w, it.bottom / h) } }
    }

    private fun gray(b: Bitmap): IntArray {
        val px = IntArray(256)
        Bitmap.createScaledBitmap(b, 16, 16, true).getPixels(px, 0, 16, 0, 0, 16, 16)
        return IntArray(256) { i -> (Color.red(px[i]) + Color.green(px[i]) + Color.blue(px[i])) / 3 }
    }

    /** Ce qui manque pour cette action, dit avant de prendre la photo. null : on peut y aller. */
    private fun missingAi(action: String): String? = when (action) {
        ACT_DESCRIBE, ACT_FIND -> AiVision.unavailableMessage(this).takeIf { AiVision.provider(this) == null }
        ACT_LETTER -> "Pour t'expliquer un courrier, il me faut une IA : Gemini est gratuit. Sans elle, je peux déjà te le lire : touche « Lire »."
            .takeIf { !AiText.ready(this, "chat") }
        else -> null
    }

    /** Efface le résultat précédent. */
    private fun clearResults() {
        cancelScan = false
        aiButton.visibility = View.GONE
        clearTranslation()
        showCaption("")
        reportBtn.visibility = View.GONE
        choice = null
        afterwards.clear()
        proposalCard.visibility = View.GONE
    }

    fun perform(action: String, query: String?) {
        if (busy) return
        val aimed = aim?.action == action
        aim = null
        missingAi(action)?.let { say(it); aiButton.visibility = View.VISIBLE; return }
        if (provider == null || capture == null) {
            pending = action to query; ensureCamera(); return
        }
        clearResults()
        val online = AiVision.provider(this).let { it != null && it != "local" }
        TaskStatus.start(
            when (action) {
                ACT_READ -> "Lire le texte devant moi"
                ACT_FIND -> "Trouver ${query ?: "l'objet"}"
                ACT_ACT -> "Trouver quoi faire de ce que je vois"
                ACT_TRANSLATE -> "Traduire le texte devant moi"
                ACT_LETTER -> "Expliquer ce courrier"
                else -> "Décrire ce que je vois"
            },
            TaskStatus.Mode.CAMERA,
            when (action) {
                ACT_READ -> 3000L
                ACT_TRANSLATE -> 6000L
                ACT_LETTER -> 8000L
                ACT_FIND -> 0L
                else -> if (online) 5000L else 18000L
            }
        )
        status.text = when (action) {
            ACT_READ -> "Vise le texte…"
            ACT_FIND -> "Je cherche : ${query ?: "l'objet"}…"
            ACT_ACT -> "Vise l'affiche, la carte ou la facture…"
            ACT_TRANSLATE -> "Vise le texte à traduire…"
            ACT_LETTER -> "Vise le courrier en entier…"
            else -> "Je regarde…"
        }
        inBackground {
            if (!aimed) Thread.sleep(700) // laisse la caméra régler l'exposition
            when (action) {
                ACT_READ -> doRead()
                ACT_FIND -> doFind(query ?: "")
                ACT_ACT -> doAct()
                ACT_TRANSLATE -> doTranslate()
                ACT_LETTER -> doLetter(PhotoTranslator.read(snap() ?: throw RuntimeException("photo impossible")))
                else -> doDescribe()
            }
        }
    }

    /** Une analyse à la fois, hors du fil principal. */
    private fun inBackground(job: () -> Unit) {
        busy = true
        work.execute {
            try {
                job()
            } catch (e: Throwable) {
                main.post { say("Je n'ai pas réussi : ${e.message ?: "erreur inconnue"}") }
            } finally {
                main.post {
                    TaskStatus.finish()
                    busy = false
                    status.text = idleHint()
                }
            }
        }
    }

    private fun doDescribe() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        setStatus("J'analyse…")
        TaskStatus.step("Photo prise, je vérifie qu'elle ne montre rien de sensible (sans internet)")
        // Avant tout envoi : texte lu sur le téléphone (carte, RIB, ordonnance -> IA du téléphone seulement, ou rien n'est envoyé).
        val small = scaled(b, 768)
        val seenText = localOcr(small, 2500)
        if (cancelScan) return
        TaskStatus.step("Photo prise, j'analyse l'image")
        // Deux temps : réponse rapide dite tout de suite, puis identification approfondie (recherche web si possible).
        val done = java.util.concurrent.CountDownLatch(1)
        var quickText = ""
        AiVision.describeDeep(
            this, jpeg(small, 768), jpeg(b, 1280),
            sensitiveHint = seenText,
            onRoute = { r ->
                if (r.isNotBlank() && !cancelScan) {
                    status.text = r
                    TaskStatus.step(r)
                    if (!routeTold) { routeTold = true; speakOnly("$r.") }
                }
            },
            onQuick = { t ->
                if (!cancelScan) say(t, ai = true)
                quickText = t
            },
            onDeep = { d ->
                if (!cancelScan) {
                    val refs = d.screenText().let { if (it.isBlank()) "" else "\n\n" + it }
                    val more = "Précision, référence ${d.confidence} : " + d.speech
                    if (d.addsReference) afterSpeech { hushed ->
                        if (!hushed) say(more, ai = true)
                        showCaption(more + refs)
                    } else if (refs.isNotEmpty()) showCaption(quickText + refs)
                }
            },
            onError = { m -> if (!cancelScan) say("Je n'ai pas réussi : $m") },
            onFinished = { done.countDown() }
        )
        done.await(60, java.util.concurrent.TimeUnit.SECONDS)
        // Voir puis agir : s'il y a une date ou des coordonnées, Daniel propose l'action suivante
        if (seenText.trim().length >= 15) proposeFrom(seenText, sayIfNone = false)
    }

    private fun doAct() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        setStatus("Je lis et je cherche quoi faire…")
        TaskStatus.step("Photo prise, je lis le texte (sans internet)")
        val text = localOcr(b, 10_000)
        // Un long texte (lettre, facture, avis) : Daniel l'explique d'abord, puis propose le rappel
        if (text.length > 350 && AiText.ready(this, "chat")) { doLetter(text); return }
        TaskStatus.step("Je cherche une action utile (agenda, contact, rappel)")
        proposeFrom(text, sayIfNone = true)
    }

    /** Lecture du texte sur le téléphone (ML Kit, sans internet), attente plafonnée ; "" si rien n'est lu. */
    private fun localOcr(b: Bitmap, timeoutMs: Long): String {
        val lock = Object()
        var result: String? = null
        var done = false
        try {
            ocr.process(InputImage.fromBitmap(b, 0))
                .addOnSuccessListener { result = it.text }
                .addOnCompleteListener { synchronized(lock) { done = true; lock.notifyAll() } }
            val until = System.currentTimeMillis() + timeoutMs
            synchronized(lock) {
                while (!done) {
                    val left = until - System.currentTimeMillis()
                    if (left <= 0) break
                    lock.wait(left)
                }
            }
        } catch (_: Exception) {
            return ""
        }
        return result.orEmpty()
    }

    // ------------------------------------------------------------------ courrier expliqué

    private fun doLetter(text: String) {
        if (cancelScan) return
        if (text.isBlank()) { main.post { say("Je ne vois pas de texte. Vise le courrier en entier, bien à plat.") }; return }
        // Banque, santé, impôts : sans IA sur le téléphone, le texte ne part sur internet qu'avec un « oui », numéros cachés
        val private = AiRouter.isSensitive(this, text) && AiRouter.order(this, sensitive = true, needVision = false, usage = "chat").isEmpty()
        if (!private) { explainLetter(text, agreed = false); return }
        val who = AiRouter.order(this, sensitive = false, needVision = false, usage = "chat").first().label
        main.post {
            if (!cancelScan) askHere("Ce courrier parle d'argent ou de santé. Pour te l'expliquer, j'envoie son texte à $who, sur internet, sans les numéros de compte, de carte ou de téléphone. D'accord ?") { yes ->
                if (!yes) say("D'accord, rien n'est envoyé. Touche « Lire » si tu veux que je te le lise.")
                else {
                    TaskStatus.start("Expliquer ce courrier", TaskStatus.Mode.CAMERA, 8000L)
                    inBackground { explainLetter(text, agreed = true) }
                }
            }
        }
    }

    private fun explainLetter(text: String, agreed: Boolean) {
        // Une arnaque par courrier (faux avis, fausse facture) est signalée avant tout
        val scam = ScamDetector.analyze(text)
        val ai = AiText.first(this, text, agreed = agreed)
        if (ai == null || ai.local || agreed) setStatus("Je lis le courrier et je te l'explique…")
        else "J'envoie le texte à ${ai.label}, sans les numéros de compte ni de téléphone, pour te l'expliquer.".let { t -> main.post { status.text = t; speakOnly(t) } }
        TaskStatus.step("Je résume le courrier en mots simples")
        val e = try { LetterExplainer.explain(this, text, agreed) } catch (ex: Exception) {
            main.post { say("Je n'ai pas pu l'expliquer : ${ex.message ?: "erreur inconnue"}") }; return
        }
        if (cancelScan) return
        if (e == null) { proposeFrom(text, sayIfNone = true); return }
        main.post { if (!cancelScan) showLetter(e, scam) }
    }

    internal fun showLetter(e: LetterExplainer.Explanation, scam: ScamDetector.Verdict) {
        say((if (scam.level == 2 && !e.scam) ScamDetector.speech(scam, asked = false) + " " else "") + LetterExplainer.speech(e), ai = true)
        LetterExplainer.reminder(e)?.let(::showProposal)
    }

    // ------------------------------------------------------------------ traduction en mode photo

    private fun doTranslate() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        val shown = scaled(b, 2048)
        main.post { frozen.setImageBitmap(shown); frozen.visibility = View.VISIBLE }
        try {
            translateFrozen(b)
        } catch (e: Throwable) {
            hideFrozen() // erreur de lecture ou de traduction : on rend la caméra
            throw e
        }
    }

    private fun translateFrozen(b: Bitmap) {
        setStatus("Je lis le texte…")
        TaskStatus.step("Photo prise, je lis le texte (sans internet)")
        val text = PhotoTranslator.read(b)
        if (cancelScan) { hideFrozen(); return }
        if (text.isBlank()) {
            main.post {
                frozen.visibility = View.GONE
                say("Je ne vois pas de texte. Rapproche le téléphone et réessaie.")
            }
            return
        }
        setStatus("Je traduis…")
        TaskStatus.step("Je traduis en français")
        val r = PhotoTranslator.translate(this, text) { m -> setStatus(m); TaskStatus.step(m) }
        if (cancelScan) { hideFrozen(); return }
        main.post { showTranslation(r) }
        // Voir puis agir : une date, un contact ou une échéance dans le texte traduit
        if (r.french.trim().length >= 15) proposeFrom(r.french, sayIfNone = false)
    }

    /** Retire la photo figée (annulation pendant la lecture ou la traduction). */
    private fun hideFrozen() {
        main.post { frozen.visibility = View.GONE; frozen.setImageDrawable(null) }
    }

    private fun shownTranslationText(r: PhotoTranslator.Result) = if (showingOriginal) r.original else r.french

    private fun showTranslation(r: PhotoTranslator.Result) {
        translation = r
        showingOriginal = false
        renderTranslation()
        translateBar.visibility = View.VISIBLE
        originalBtn.visibility = if (r.alreadyFrench) View.GONE else View.VISIBLE
        captionScroll.layoutParams = captionScroll.layoutParams.apply { height = (resources.displayMetrics.heightPixels * 0.42f).toInt() }
        speakOnly(if (r.alreadyFrench) "Le texte est déjà en français. Touche Lire pour l'entendre." else "Voici la traduction. Touche Lire pour l'entendre.")
    }

    private fun renderTranslation() {
        val r = translation ?: return
        val head = when {
            r.alreadyFrench -> "Texte en français"
            showingOriginal -> "Texte original (${r.langName})"
            else -> "Traduit " + PhotoTranslator.fromLanguage(r.langName)
        }
        caption.text = head + "\n\n" + shownTranslationText(r)
        captionScroll.visibility = View.VISIBLE
        captionScroll.post { captionScroll.scrollTo(0, 0) }
        originalBtn.text = if (showingOriginal) "Traduction" else "Original"
    }

    private fun toggleOriginal() {
        showingOriginal = !showingOriginal
        renderTranslation()
    }

    private fun readTranslation() {
        val r = translation ?: return
        speakOnly(TextUtil.upTo(TextUtil.aloud(shownTranslationText(r)), 12_000))
    }

    private fun copyTranslation() {
        val r = translation ?: return
        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("Traduction", shownTranslationText(r)))
        android.widget.Toast.makeText(this, "Texte copié", android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun clearTranslation() {
        translation = null
        frozen.visibility = View.GONE
        frozen.setImageDrawable(null)
        translateBar.visibility = View.GONE
        captionScroll.layoutParams = captionScroll.layoutParams.apply { height = LinearLayout.LayoutParams.WRAP_CONTENT }
    }

    /** Parole sans remplacer le texte affiché. */
    private fun speakOnly(text: String) {
        val vs = VoiceService.instance
        if (vs != null) {
            vs.say(text); return
        }
        val sp = localSpeaker ?: Speaker(this, prefs).also { localSpeaker = it }
        sp.speak(text) {}
    }

    private fun doRead() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        setStatus("Je lis…")
        TaskStatus.step("Photo prise, je lis le texte (sans internet)")
        val t = TextUtil.upTo(PhotoTranslator.read(b, latinOnly = true), 12_000)
        if (cancelScan) return
        main.post {
            if (t.isBlank()) say("Je ne vois pas de texte. Rapproche le téléphone et réessaie.")
            else { speakOnly(TextUtil.aloud(t)); showCaption(t) }
        }
    }

    private fun doFind(what: String) {
        val until = System.currentTimeMillis() + 60_000
        main.post { say("D'accord, montre-moi les alentours, je cherche $what.") }
        Thread.sleep(2500)
        var tries = 0
        while (!cancelScan && System.currentTimeMillis() < until) {
            val b = snap() ?: break
            tries++
            TaskStatus.step("Je regarde (essai $tries)… bouge doucement le téléphone", until - System.currentTimeMillis())
            val r = AiVision.ask(
                this, jpeg(b, 768),
                "Y a-t-il « $what » sur cette image ? Réponds uniquement en JSON : {\"found\": true/false, \"where\": \"position courte, ex. en bas à gauche, sur la table\"}"
            )
            val obj = try {
                JSONObject(r.substring(r.indexOf('{'), r.lastIndexOf('}') + 1))
            } catch (_: Exception) {
                null
            }
            if (obj?.optBoolean("found") == true) {
                val where = obj.optString("where")
                main.post { say("Je vois $what" + if (where.isNotBlank()) ", $where." else ".") }
                return
            }
            Thread.sleep(1200)
        }
        if (!cancelScan) main.post { say("Je n'ai pas trouvé $what.") }
    }
}
