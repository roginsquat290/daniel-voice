package com.daniel.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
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
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
        private const val REQ_CAMERA = 9

        @Volatile
        var instance: EyesActivity? = null
            private set

        /** Ouvre la caméra de Daniel et lance l'analyse demandée. Marche aussi depuis l'arrière-plan. */
        fun open(ctx: Context, action: String = ACT_DESCRIBE, query: String? = null) {
            val cur = instance
            if (cur != null) {
                cur.runOnUiThread { cur.perform(action, query) }
                return
            }
            val i = Intent(ctx, EyesActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_ACTION, action)
            query?.let { i.putExtra(EXTRA_QUERY, it) }
            PhoneActions(ctx).start(i)
        }

        fun stopScanIfRunning(): Boolean {
            val f = instance ?: return false
            if (!f.busy) return false
            f.cancelScan = true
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
    private var proposal: SeeAndAct.Proposal? = null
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
            text = "Vise ce que tu veux me montrer"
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
        fun choice(label: String, primary: Boolean, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(10), dp(12), dp(10), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(if (primary) Color.rgb(91, 91, 247) else Color.argb(90, 255, 255, 255))
            }
            setOnClickListener { onClick() }
        }
        yesNo.addView(choice("Non", false) { answerProposal(false) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
        yesNo.addView(choice("Oui", true) { answerProposal(true) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        proposalCard.addView(yesNo)
        bottom.addView(proposalCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pill(label: String, icon: Int, onClick: () -> Unit) = TextView(this).apply {
            text = label; setTextColor(Color.WHITE); textSize = 14f
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(6), dp(14), dp(6), dp(14))
            background = glass()
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
            compoundDrawablePadding = dp(8)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(Color.rgb(34, 211, 238))
            setOnClickListener { onClick() }
        }
        buttons.addView(pill("Décrire", R.drawable.ic_eye) { perform(ACT_DESCRIBE, null) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        buttons.addView(pill("Traduire", R.drawable.ic_translate) { perform(ACT_TRANSLATE, null) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        buttons.addView(pill("Lire", R.drawable.ic_volume) { perform(ACT_READ, null) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(6) })
        buttons.addView(pill("Agir", R.drawable.ic_bolt) { perform(ACT_ACT, null) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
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

        pending = (intent?.getStringExtra(EXTRA_ACTION) ?: ACT_DESCRIBE) to intent?.getStringExtra(EXTRA_QUERY)
        ensureCamera()
        // Bulles d'aide (une seule fois) : après l'ouverture de la caméra et la première réponse
        if (savedInstanceState == null) TutorialBubbles.autoStart(this, Tours.EYES, delayMs = 2500)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        perform(intent.getStringExtra(EXTRA_ACTION) ?: ACT_DESCRIBE, intent.getStringExtra(EXTRA_QUERY))
    }

    override fun onResume() {
        super.onResume()
        instance = this
        if (provider != null && capture == null) bindRear()
    }

    override fun onPause() {
        super.onPause()
        cancelScan = true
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
        camExec.shutdown()
        work.shutdown()
    }

    // ------------------------------------------------------------------ voix et affichage

    private fun say(text: String) {
        showCaption(text)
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

    // ------------------------------------------------------------------ voir puis agir

    private fun showProposal(p: SeeAndAct.Proposal) {
        proposal = p
        proposalText.text = p.question
        proposalCard.visibility = View.VISIBLE
        val vs = VoiceService.instance
        if (vs != null) {
            // On peut répondre à la voix (« oui », « non ») ou avec les boutons
            vs.expectFollowUp(p.question) { answer ->
                runOnUiThread { if (proposal === p) answerProposal(SeeAndAct.isYes(answer)) }
            }
        } else say(p.question)
    }

    private fun answerProposal(yes: Boolean) {
        val p = proposal ?: return
        proposal = null
        proposalCard.visibility = View.GONE
        if (!yes) {
            showCaption("D'accord, je ne fais rien."); return
        }
        val ok = PhoneActions(this).start(SeeAndAct.intent(p))
        if (!ok) say(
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

    private fun ensureCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
            return
        }
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            provider = f.get()
            if (!bindRear()) {
                say("Je n'arrive pas à utiliser la caméra arrière."); return@addListener
            }
            pending?.let { (a, q) -> pending = null; main.postDelayed({ perform(a, q) }, 700) }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) ensureCamera()
            else say("Sans la caméra, je ne peux pas voir. Tu peux l'autoriser dans les réglages du téléphone.")
        }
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
                    .setResolutionStrategy(ResolutionStrategy(Size(1600, 1200), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
            )
            .build()
        return try {
            p.unbindAll()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, cap)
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
                try {
                    val bmp = image.toBitmap()
                    val rot = image.imageInfo.rotationDegrees
                    out = if (rot != 0) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot.toFloat()) }, true) else bmp
                } catch (_: Exception) {
                }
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

    private fun jpeg(b: Bitmap, maxSide: Int = 1024): ByteArray =
        ByteArrayOutputStream().also { scaled(b, maxSide).compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

    private fun scaled(b: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / maxOf(b.width, b.height)
        return if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true) else b
    }

    // ------------------------------------------------------------------ analyses

    fun perform(action: String, query: String?) {
        if (busy) return
        if (provider == null || capture == null) {
            pending = action to query; ensureCamera(); return
        }
        if ((action == ACT_DESCRIBE || action == ACT_FIND) && AiVision.provider(this) == null) {
            say(AiVision.unavailableMessage(this)); return
        }
        busy = true
        cancelScan = false
        clearTranslation()
        showCaption("")
        proposal = null
        proposalCard.visibility = View.GONE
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
        work.execute {
            try {
                Thread.sleep(700) // laisse la caméra régler l'exposition
                when (action) {
                    ACT_READ -> doRead()
                    ACT_FIND -> doFind(query ?: "")
                    ACT_ACT -> doAct()
                    ACT_TRANSLATE -> doTranslate()
                    ACT_LETTER -> doLetter(PhotoTranslator.read(snap() ?: throw RuntimeException("photo impossible")))
                    else -> doDescribe()
                }
            } catch (e: Throwable) {
                main.post { say("Je n'ai pas réussi : ${e.message ?: "erreur inconnue"}") }
            } finally {
                main.post {
                    TaskStatus.finish()
                    busy = false
                    status.text = "Vise ce que tu veux me montrer"
                }
            }
        }
    }

    private fun doDescribe() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        setStatus("J'analyse…")
        TaskStatus.step("Photo prise, je vérifie qu'elle ne montre rien de sensible (sans internet)")
        // Avant tout envoi : texte lu sur le téléphone (carte, RIB, ordonnance -> IA locale seulement, ou rien n'est envoyé).
        val small = scaled(b, 768)
        val seenText = localOcr(small, 2500)
        if (cancelScan) return
        TaskStatus.step("Photo prise, j'analyse l'image")
        // Deux temps : réponse rapide dite tout de suite, puis identification approfondie (recherche web si possible).
        val done = java.util.concurrent.CountDownLatch(1)
        var quickEnd = 0L
        var quickText = ""
        AiVision.describeDeep(
            this, jpeg(small, 768), jpeg(b, 1280),
            sensitiveHint = seenText,
            onRoute = { r ->
                if (r.isNotBlank() && !cancelScan) {
                    status.text = r
                    TaskStatus.step(r)
                }
            },
            onQuick = { t ->
                if (!cancelScan) say(t)
                quickText = t
                quickEnd = System.currentTimeMillis() + t.length * 70L // durée de parole estimée
            },
            onDeep = { d ->
                if (!cancelScan) {
                    val refs = d.screenText()
                    val show = {
                        val head = "Précision, référence ${d.confidence} : "
                        if (d.addsReference) say(head + d.speech)
                        if (refs.isNotBlank()) showCaption((if (d.addsReference) head + d.speech else quickText) + "\n\n" + refs)
                    }
                    if (d.addsReference) main.postDelayed(show, maxOf(0L, quickEnd - System.currentTimeMillis())) else show()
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
        val text = localOcr(b, 6000)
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
        // Une arnaque par courrier (faux avis, fausse facture) est signalée avant tout
        val scam = ScamDetector.analyze(text)
        if (!AiText.ready(this, "chat")) {
            main.post { say("Pour t'expliquer un courrier, il me faut une IA : Gemini gratuit ou l'IA intégrée, dans les paramètres.") }
            proposeFrom(text, sayIfNone = false); return
        }
        setStatus("Je lis le courrier et je te l'explique…")
        TaskStatus.step("Je résume le courrier en mots simples")
        val e = try { LetterExplainer.explain(this, text) } catch (ex: Exception) {
            main.post { say("Je n'ai pas pu l'expliquer : ${ex.message ?: "erreur inconnue"}") }; return
        }
        if (cancelScan) return
        if (e == null) { proposeFrom(text, sayIfNone = true); return }
        val spoken = (if (scam.level == 2 && !e.scam) ScamDetector.speech(scam, asked = false) + " " else "") + LetterExplainer.speech(e)
        main.post { say(spoken) }
        val p = LetterExplainer.reminder(e)
        if (p != null) main.postDelayed({ if (!cancelScan) showProposal(p) }, 400)
    }

    // ------------------------------------------------------------------ traduction en mode photo

    private fun doTranslate() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        main.post { frozen.setImageBitmap(b); frozen.visibility = View.VISIBLE }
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
        speakOnly(shownTranslationText(r).replace(Regex("\\s+"), " ").take(3000))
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
        val t = localOcr(b, 10_000).replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        if (!cancelScan) main.post { say(if (t.isEmpty()) "Je ne vois pas de texte. Rapproche le téléphone et réessaie." else t.take(1500)) }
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
