package com.daniel.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/**
 * L'interface « visage » : Daniel vous regarde par la caméra avant (ses yeux suivent votre visage),
 * et regarde le monde par la caméra arrière quand vous lui demandez (décrire, lire, chercher un objet).
 */
class FaceActivity : ComponentActivity(), Bubble.Mirror {

    companion object {
        const val EXTRA_ACTION = "action"
        const val EXTRA_QUERY = "query"
        const val ACT_DESCRIBE = "describe"
        const val ACT_READ = "read"
        const val ACT_FIND = "find"

        @Volatile
        var instance: FaceActivity? = null
            private set

        /** Ouvre le visage (et lance éventuellement une analyse). Marche aussi depuis l'arrière-plan. */
        fun open(ctx: Context, action: String? = null, query: String? = null) {
            val cur = instance
            if (cur != null && action != null) {
                cur.runOnUiThread { cur.perform(action, query) }
                return
            }
            val i = Intent(ctx, FaceActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            action?.let { i.putExtra(EXTRA_ACTION, it) }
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

    private lateinit var face: FaceView
    private lateinit var preview: PreviewView
    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private val camExec = Executors.newSingleThreadExecutor()
    private val work = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var capture: ImageCapture? = null
    private var localSpeaker: Speaker? = null

    @Volatile
    var busy = false
        private set

    @Volatile
    private var cancelScan = false
    private var pending: Pair<String, String?>? = null

    private val detector by lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.12f)
                .enableTracking()
                .build()
        )
    }
    private val ocr by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.rgb(20, 24, 70)
        window.navigationBarColor = Color.rgb(14, 17, 51)

        val root = FrameLayout(this)
        preview = PreviewView(this).apply {
            visibility = View.GONE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
            }
            clipToOutline = true
        }
        root.addView(preview, FrameLayout.LayoutParams(1, 1))
        face = FaceView(this)
        root.addView(face, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        shortcuts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(shortcuts, FrameLayout.LayoutParams(1, 1))
        closeBtn = roundButton(R.drawable.ic_close, "Fermer", dp(40), dp(20)) { if (busy) cancelScan = true else finish() }
        root.addView(closeBtn, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP or Gravity.END))
        setContentView(root)

        // Écran bord à bord (Android 15) : on garde les boutons hors de la barre de navigation et de l'encoche
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
                sysInsets.set(b.left, b.top, b.right, b.bottom)
            } else {
                @Suppress("DEPRECATION")
                sysInsets.set(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            v.requestLayout()
            insets
        }

        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            layoutScreen(r - l, b - t)
        }

        face.hint = FaceCaption.hintText(prefs.wakeWordEnabled)
        face.setOnClickListener { VoiceService.instance?.listenNow() ?: VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }

        intent?.getStringExtra(EXTRA_ACTION)?.let { pending = it to intent.getStringExtra(EXTRA_QUERY) }
        if (intent?.action == "com.daniel.voice.DESCRIBE") pending = ACT_DESCRIBE to null
        if (!VoiceService.isRunning && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            VoiceService.start(this)
        }
        ensureCamera()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ACTION)?.let { perform(it, intent.getStringExtra(EXTRA_QUERY)) }
        if (intent.action == "com.daniel.voice.DESCRIBE") perform(ACT_DESCRIBE, null)
    }

    override fun onResume() {
        super.onResume()
        instance = this
        Bubble.mirror = this
        VoiceService.instance?.setBubbleVisible(false)
        face.speechRate = prefs.speechRate
        if (provider != null && !busy) bindFront()
    }

    override fun onPause() {
        super.onPause()
        VoiceService.gazeActive = false
        if (Bubble.mirror === this) Bubble.mirror = null
        VoiceService.instance?.setBubbleVisible(true)
        cancelScan = true
        provider?.unbindAll()
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        super.onDestroy()
        localSpeaker?.shutdown()
        camExec.shutdown()
        work.shutdown()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------ raccourcis

    private lateinit var shortcuts: LinearLayout
    private lateinit var closeBtn: View
    private val sysInsets = android.graphics.Rect()
    private var gridKey = ""

    private class Shortcut(val label: String, val icon: Int, val action: () -> Unit)

    private fun shortcutList(): List<Shortcut> = listOf(
        Shortcut("Parler", R.drawable.ic_mic) { VoiceService.instance?.listenNow() ?: VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) },
        Shortcut("Visionneuse", R.drawable.ic_translate) { ViewerActivity.open(this, "translate") },
        Shortcut("Scanner PDF", R.drawable.ic_pdf) { ViewerActivity.open(this, "pdf") },
        Shortcut("Décrire", R.drawable.ic_camera) { perform(ACT_DESCRIBE, null) },
        Shortcut("Lire le texte", R.drawable.ic_document) { perform(ACT_READ, null) },
        Shortcut("Santé", R.drawable.ic_pulse) { openByName("com.daniel.voice.HealthActivity", "La santé du téléphone") },
        Shortcut("Paramètres", R.drawable.ic_settings) { openByName("com.daniel.voice.SettingsActivity", "Les paramètres") },
        Shortcut("Guide", R.drawable.ic_guide) { startActivity(Intent(this, GuideActivity::class.java)) }
    )

    /** Ouvre un écran de Daniel par son nom (il peut ne pas exister dans une ancienne version). */
    private fun openByName(cls: String, what: String) {
        try {
            startActivity(Intent().setClassName(packageName, cls))
        } catch (_: Exception) {
            if (cls.endsWith("SettingsActivity")) {
                try {
                    startActivity(Intent(this, MainActivity::class.java)); return
                } catch (_: Exception) {
                }
            }
            android.widget.Toast.makeText(this, "$what : bientôt disponible", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    private fun roundButton(icon: Int, label: String, size: Int, iconSize: Int, onClick: () -> Unit): android.widget.ImageView =
        android.widget.ImageView(this).apply {
            setImageResource(icon)
            setColorFilter(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            val pad = ((size - iconSize) / 2).coerceAtLeast(0)
            setPadding(pad, pad, pad, pad)
            contentDescription = label
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(55, 255, 255, 255))
                setStroke(dp(1), Color.argb(110, 34, 211, 238))
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

    /**
     * Place les raccourcis : grille 5 x 2 en bas en portrait, 2 x 5 à droite en paysage.
     * Les tailles sont calculées pour que tout tienne dans l'écran, sans bouton coupé.
     * Le visage, le texte et la carte de tâche se dessinent dans la place restante.
     */
    private fun layoutScreen(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val ins = sysInsets
        val landscape = w > h
        val items = shortcutList()
        val cols = if (landscape) 2 else 5
        val rows = (items.size + cols - 1) / cols
        val margin = dp(8)
        val labelH = dp(16)

        val gridW: Int
        val gridH: Int
        val icon: Int
        if (landscape) {
            val availH = h - ins.top - ins.bottom - dp(56) - margin   // sous le bouton Fermer
            val cellH = availH / rows
            icon = (cellH - labelH - dp(10)).coerceIn(dp(28), dp(46))
            val cellW = (icon + dp(34)).coerceAtLeast(dp(74))
            gridW = cellW * cols
            gridH = cellH * rows
        } else {
            val availW = w - ins.left - ins.right - 2 * margin
            val cellW = availW / cols
            icon = (cellW - dp(18)).coerceIn(dp(28), dp(48))
            gridW = availW
            gridH = (icon + labelH + dp(14)) * rows
        }

        val key = "$landscape/$gridW/$gridH/$icon"
        if (key != gridKey) {
            gridKey = key
            shortcuts.removeAllViews()
            for (r in 0 until rows) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until cols) {
                    val it = items.getOrNull(r * cols + c)
                    val cell = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                    }
                    if (it != null) {
                        cell.addView(roundButton(it.icon, it.label, icon, (icon * 0.5f).toInt(), it.action), LinearLayout.LayoutParams(icon, icon))
                        cell.addView(TextView(this).apply {
                            text = it.label
                            setTextColor(Color.argb(225, 230, 233, 255))
                            gravity = Gravity.CENTER
                            maxLines = 1
                            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11f)
                            setAutoSizeTextTypeUniformWithConfiguration(7, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                            setOnClickListener { _ -> it.action() }
                        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, labelH).apply { topMargin = dp(3) })
                    }
                    row.addView(cell, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
                }
                shortcuts.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            }
        }

        val slp = shortcuts.layoutParams as FrameLayout.LayoutParams
        val newSlp = if (landscape) FrameLayout.LayoutParams(gridW, gridH, Gravity.TOP or Gravity.END).apply {
            topMargin = ins.top + dp(56); rightMargin = ins.right + margin
        } else FrameLayout.LayoutParams(gridW, gridH, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = ins.bottom + margin
        }
        if (slp.width != newSlp.width || slp.height != newSlp.height || slp.gravity != newSlp.gravity ||
            slp.topMargin != newSlp.topMargin || slp.bottomMargin != newSlp.bottomMargin || slp.rightMargin != newSlp.rightMargin
        ) main.post { shortcuts.layoutParams = newSlp }

        val clp = closeBtn.layoutParams as FrameLayout.LayoutParams
        if (clp.topMargin != ins.top + margin || clp.rightMargin != ins.right + margin) {
            main.post {
                closeBtn.layoutParams = (closeBtn.layoutParams as FrameLayout.LayoutParams).apply {
                    topMargin = ins.top + margin; rightMargin = ins.right + margin
                }
            }
        }

        // Le visage se dessine au-dessus (portrait) ou à gauche (paysage) des raccourcis
        face.insetBottom = if (landscape) ins.bottom.toFloat() else (gridH + margin + ins.bottom).toFloat()
        face.insetRight = if (landscape) (gridW + margin * 2 + ins.right).toFloat() else 0f

        // Lentille de la caméra arrière, dans la même zone
        val fw = w - face.insetRight.toInt()
        val fh = h - face.insetBottom.toInt()
        val size = (minOf(fw, fh) * 0.72f).toInt()
        val lp = preview.layoutParams as FrameLayout.LayoutParams
        val left = (fw - size) / 2
        val top = (fh * 0.44f - size / 2f).toInt().coerceAtLeast(ins.top + dp(8))
        if (lp.width != size || lp.leftMargin != left || lp.topMargin != top) {
            main.post {
                preview.layoutParams = (preview.layoutParams as FrameLayout.LayoutParams).apply {
                    width = size; height = size; leftMargin = left; topMargin = top
                }
            }
        }
        face.lensRect.set(left.toFloat(), top.toFloat(), (left + size).toFloat(), (top + size).toFloat())
    }

    // ------------------------------------------------------------------ voix

    private fun say(text: String) {
        val vs = VoiceService.instance
        if (vs != null) {
            vs.say(text); return
        }
        face.caption = text
        face.mood = FaceView.Mood.SPEAKING
        face.speechStarted()
        val sp = localSpeaker ?: Speaker(this, prefs).also { localSpeaker = it }
        sp.speak(text) { face.speechEnded(); face.mood = FaceView.Mood.IDLE }
    }

    private var lastVoiceState = Bubble.State.WAITING

    // Bubble.Mirror : ce que fait le service vocal se reflète sur le visage
    override fun onState(s: Bubble.State) = runOnUiThread {
        // Le texte affiché défile au rythme de la voix : on suit le début et la fin de la parole
        if (s == Bubble.State.SPEAKING) face.speechStarted() else if (lastVoiceState == Bubble.State.SPEAKING) face.speechEnded()
        lastVoiceState = s
        if (busy && s != Bubble.State.SPEAKING) return@runOnUiThread
        face.mood = when (s) {
            Bubble.State.LISTENING -> FaceView.Mood.LISTENING
            Bubble.State.THINKING -> FaceView.Mood.THINKING
            Bubble.State.SPEAKING -> FaceView.Mood.SPEAKING
            Bubble.State.PAUSED -> FaceView.Mood.SLEEPY
            Bubble.State.WAITING -> FaceView.Mood.IDLE
        }
        if (s == Bubble.State.LISTENING) face.level = 0f
    }

    override fun onMessage(text: String) = runOnUiThread { face.caption = text }

    override fun onLevel(level: Float) {
        face.level = level
    }

    // ------------------------------------------------------------------ caméras

    private fun ensureCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 9)
            return
        }
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            provider = f.get()
            bindFront()
            pending?.let { (a, q) -> pending = null; main.postDelayed({ perform(a, q) }, 600) }
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 9) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) ensureCamera()
            else {
                face.cameraOk = false
                face.hint = "Sans la caméra, je ne peux pas te voir. Touche-moi pour parler."
            }
        }
    }

    private fun smallRes() = ResolutionSelector.Builder()
        .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
        .build()

    /** Caméra avant : suivi du visage (rien n'est enregistré ni envoyé). */
    @SuppressLint("UnsafeOptInUsageError")
    private fun bindFront() {
        val p = provider ?: return
        if (!p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
            face.cameraOk = false; return
        }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(smallRes())
            .build()
        analysis.setAnalyzer(camExec) { proxy -> analyzeFace(proxy) }
        try {
            p.unbindAll()
            p.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            face.cameraOk = true
        } catch (_: Exception) {
            face.cameraOk = false
        }
        preview.visibility = View.GONE
        face.scanMode = false
    }

    // Suivi du visage : ML Kit si disponible, sinon le détecteur intégré à Android (marche sur tous les téléphones).
    @Volatile
    private var mlkitRetryAt = 0L

    @Volatile
    private var mlkitFailures = 0
    private var legacyAt = 0L
    private var smoothX = 0f
    private var smoothY = 0f
    private var lastSeenAt = 0L

    @ExperimentalGetImage
    private fun analyzeFace(proxy: ImageProxy) {
        if (System.currentTimeMillis() < mlkitRetryAt) {
            analyzeLegacy(proxy); return
        }
        val img = proxy.image ?: run { proxy.close(); return }
        val rot = proxy.imageInfo.rotationDegrees
        val uw = if (rot % 180 == 0) proxy.width else proxy.height
        val uh = if (rot % 180 == 0) proxy.height else proxy.width
        detector.process(InputImage.fromMediaImage(img, rot))
            .addOnSuccessListener { faces ->
                val f = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                mlkitFailures = 0
                if (f == null) onNoFace()
                else {
                    val looking = kotlin.math.abs(f.headEulerAngleY) < 20f && kotlin.math.abs(f.headEulerAngleX) < 20f
                    onFace(f.boundingBox.exactCenterX() / uw, f.boundingBox.exactCenterY() / uh, (f.smilingProbability ?: 0f) > 0.7f, looking)
                }
            }
            .addOnFailureListener {
                // Modèle pas encore téléchargé par Google Play, ou ML Kit absent : on passe au détecteur d'Android,
                // qui suit le visage mais ne voit pas les yeux. On réessaie ML Kit régulièrement.
                mlkitFailures++
                mlkitRetryAt = System.currentTimeMillis() + if (mlkitFailures < 4) 8_000 else 30_000
            }
            .addOnCompleteListener { proxy.close() }
    }

    /** Détecteur de visages intégré à Android depuis toujours (android.media.FaceDetector). */
    private fun analyzeLegacy(proxy: ImageProxy) {
        try {
            val now = System.currentTimeMillis()
            if (now - legacyAt < 110) return // ~9 analyses par seconde suffisent
            legacyAt = now
            val src = proxy.toBitmap()
            val rot = proxy.imageInfo.rotationDegrees
            val scale = 240f / maxOf(src.width, src.height)
            val m = Matrix().apply { postScale(scale, scale); if (rot != 0) postRotate(rot.toFloat()) }
            val small = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
            val evenW = small.width and 1.inv()
            val rgb = Bitmap.createBitmap(evenW, small.height, Bitmap.Config.RGB_565)
            android.graphics.Canvas(rgb).drawBitmap(small, 0f, 0f, null)
            val found = arrayOfNulls<android.media.FaceDetector.Face>(1)
            val n = android.media.FaceDetector(rgb.width, rgb.height, 1).findFaces(rgb, found)
            val f = found[0]
            if (n > 0 && f != null && f.confidence() > 0.3f) {
                val pt = android.graphics.PointF()
                f.getMidPoint(pt)
                onFace(pt.x / rgb.width, (pt.y + f.eyesDistance() * 0.4f) / rgb.height, false, true)
            } else onNoFace()
        } catch (_: Throwable) {
            onNoFace()
        } finally {
            proxy.close()
        }
    }

    private fun onFace(nx: Float, ny: Float, smiling: Boolean, looking: Boolean) {
        lastSeenAt = System.currentTimeMillis()
        // L'image de la caméra avant n'est pas en miroir : un visage à votre droite apparaît à gauche de l'image.
        // On amplifie pour que le regard se voie bien, et on lisse pour éviter les tremblements.
        val tx = ((0.5f - nx) * 3.4f).coerceIn(-1f, 1f)
        val ty = ((ny - 0.42f) * 3.0f).coerceIn(-1f, 1f)
        smoothX += (tx - smoothX) * 0.5f
        smoothY += (ty - smoothY) * 0.5f
        face.lookAt(smoothX, smoothY)
        face.userSmiling = smiling
        setGaze(looking)
    }

    private fun onNoFace() {
        // On tolère une courte perte (cligne, mouvement rapide) avant de dire « personne »
        if (System.currentTimeMillis() - lastSeenAt < 700) return
        face.noFace(); face.userSmiling = false; setGaze(false)
    }

    /**
     * Regarder Daniel ne déclenche pas l'écoute : le regard sert seulement à animer le visage.
     */
    private fun setGaze(looking: Boolean) {
        face.userLooking = looking
        VoiceService.gazeActive = false
    }

    /** Caméra arrière : aperçu dans la lentille + prise de photo. */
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
            preview.visibility = View.VISIBLE
            face.scanMode = true
            VoiceService.gazeActive = false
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

    private fun jpeg(b: Bitmap, maxSide: Int = 1024): ByteArray {
        val s = maxSide.toFloat() / maxOf(b.width, b.height)
        val scaled = if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true) else b
        return ByteArrayOutputStream().also { scaled.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    // ------------------------------------------------------------------ analyses

    fun perform(action: String, query: String?) {
        if (busy) return
        if (provider == null) {
            pending = action to query; ensureCamera(); return
        }
        if ((action == ACT_DESCRIBE || action == ACT_FIND) && AiVision.provider(this) == null) {
            say(AiVision.unavailableMessage(this)); return
        }
        if (!bindRear()) {
            say("Je n'arrive pas à utiliser la caméra arrière."); return
        }
        busy = true
        cancelScan = false
        val gemini = AiVision.provider(this).let { it != null && it != "local" }
        TaskStatus.start(
            when (action) {
                ACT_READ -> "Lire le texte devant moi"
                ACT_FIND -> "Trouver ${query ?: "l'objet"}"
                else -> "Décrire ce que je vois"
            },
            TaskStatus.Mode.CAMERA,
            when (action) {
                ACT_READ -> 3000L
                ACT_FIND -> 0L
                else -> if (gemini) 5000L else 18000L
            }
        )
        TaskStatus.step("J'ouvre la caméra arrière")
        face.mood = FaceView.Mood.THINKING
        face.scanLabel = when (action) {
            ACT_READ -> "Vise le texte…"
            ACT_FIND -> "Je cherche : ${query ?: "l'objet"}…"
            else -> "Je regarde autour de moi…"
        }
        work.execute {
            try {
                Thread.sleep(900) // laisse la caméra régler l'exposition
                when (action) {
                    ACT_READ -> doRead()
                    ACT_FIND -> doFind(query ?: "")
                    else -> doDescribe()
                }
            } catch (e: Throwable) {
                main.post { say("Je n'ai pas réussi : ${e.message ?: "erreur inconnue"}") }
            } finally {
                main.post {
                    TaskStatus.finish()
                    busy = false
                    // La réponse peut encore être en train d'être dite : on garde la bouche qui parle
                    if (face.mood != FaceView.Mood.SPEAKING) face.mood = FaceView.Mood.IDLE
                    bindFront()
                }
            }
        }
    }

    private fun doDescribe() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        main.post { face.scanLabel = "J'analyse…" }
        TaskStatus.step("Photo prise, je vérifie qu'elle ne montre rien de sensible (sans internet)")
        // Avant tout envoi : texte lu par l'OCR du téléphone (carte, RIB, ordonnance -> IA locale seulement, ou rien n'est envoyé).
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
                    face.scanLabel = r
                    face.caption = r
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
                        if (refs.isNotBlank()) face.caption = (if (d.addsReference) head + d.speech else quickText) + "\n\n" + refs
                    }
                    if (d.addsReference) main.postDelayed(show, maxOf(0L, quickEnd - System.currentTimeMillis())) else show()
                }
            },
            onError = { m -> if (!cancelScan) say("Je n'ai pas réussi : $m") },
            onFinished = { done.countDown() }
        )
        done.await(60, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun scaled(b: Bitmap, maxSide: Int): Bitmap {
        val s = maxSide.toFloat() / maxOf(b.width, b.height)
        return if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt(), (b.height * s).toInt(), true) else b
    }

    /** OCR du téléphone (ML Kit, sans internet), attente plafonnée ; "" si rien n'est lu ou en cas d'échec. */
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

    private fun doRead() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        main.post { face.scanLabel = "Je lis…" }
        TaskStatus.step("Photo prise, je lis le texte (sans internet)")
        val lock = Object()
        var result: String? = null
        var done = false
        ocr.process(InputImage.fromBitmap(b, 0))
            .addOnSuccessListener { result = it.text }
            .addOnCompleteListener { synchronized(lock) { done = true; lock.notifyAll() } }
        synchronized(lock) { if (!done) lock.wait(10_000) }
        val t = result?.replace('\n', ' ')?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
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
