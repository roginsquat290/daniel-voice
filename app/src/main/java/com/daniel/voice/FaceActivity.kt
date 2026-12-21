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
        const val ACT_KEYBOARD = "keyboard"
        private const val YAW_RANGE = 14f
        private const val PITCH_RANGE = 10f
        const val ACT_HANDSFREE = "handsfree"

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
    private var lookingSince = 0L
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

    // ------------------------------------------------------------------ commande par les yeux et la tête
    private val gestures = EyeGestures { g -> main.post { onGesture(g) } }
    private lateinit var keyboard: EyeKeyboardView
    private val keyboardOpen get() = ::keyboard.isInitialized && keyboard.visibility == View.VISIBLE

    @Volatile
    private var yaw0 = Float.NaN
    private var pitch0 = 0f

    private fun onGesture(g: EyeGestures.Gesture) {
        if (!prefs.eyeControl) return
        if (keyboardOpen) {
            when (g) {
                EyeGestures.Gesture.LONG_BLINK -> keyboard.select()
                EyeGestures.Gesture.DOUBLE_LONG_BLINK -> closeKeyboard()
                else -> {}
            }
            return
        }
        when (g) {
            EyeGestures.Gesture.FIVE_BLINKS -> openKeyboard()
            EyeGestures.Gesture.LONG_BLINK -> {
                val vs = VoiceService.instance ?: return
                if (!vs.eyeAnswer(true)) {
                    val pausedNow = vs.togglePauseFromEyes()
                    face.caption = if (pausedNow) "En pause. Ferme les yeux longtemps pour reprendre." else "Je t'écoute de nouveau."
                } else face.caption = "Oui"
                tick(40)
            }
            EyeGestures.Gesture.DOUBLE_LONG_BLINK -> {
                if (VoiceService.instance?.eyeAnswer(false) == true) {
                    face.caption = "Non"; tick(40)
                }
            }
            else -> {}
        }
    }

    private fun tick(ms: Long) {
        try {
            val v = if (android.os.Build.VERSION.SDK_INT >= 31)
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as android.os.VibratorManager).defaultVibrator
            else @Suppress("DEPRECATION") (getSystemService(VIBRATOR_SERVICE) as android.os.Vibrator)
            v.vibrate(android.os.VibrationEffect.createOneShot(ms, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (_: Exception) {
        }
    }

    /** Clavier discret : on vise avec la tête, on appuie en restant 2 s ou en fermant les yeux longtemps. */
    private fun openKeyboard() {
        if (!prefs.eyeControl) {
            say("Active d'abord la commande par les yeux dans les réglages de Daniel."); return
        }
        yaw0 = Float.NaN // recalibre : la position de la tête à l'ouverture devient le centre
        keyboard.clear()
        keyboard.visibility = View.VISIBLE
        VoiceService.gazeActive = false
        tick(60)
    }

    private fun closeKeyboard() {
        keyboard.visibility = View.GONE
        keyboard.pointerLost()
    }

    /** Lecture mains libres : la caméra passe au service, et on revient à l'appli de lecture. */
    private fun startHandsFree() {
        if (!prefs.eyeControl) {
            say("Active d'abord la commande par les yeux dans les réglages de Daniel."); return
        }
        if (ControlService.instance == null) {
            say("Active d'abord le contrôle de l'écran."); return
        }
        provider?.unbindAll()
        if (EyeService.start(this)) {
            say("Lecture mains libres : clin d'œil droit pour descendre, gauche pour remonter, deux clignements longs pour arrêter.")
            main.postDelayed({ moveTaskToBack(true) }, 1500)
        }
    }

    private fun buildKeyboard(): EyeKeyboardView = EyeKeyboardView(this).apply {
        visibility = View.GONE
        listener = object : EyeKeyboardView.Listener {
            override fun onCommit(text: String, action: EyeKeyboardView.Action) {
                when (action) {
                    EyeKeyboardView.Action.SPEAK -> say(text)
                    EyeKeyboardView.Action.COPY -> {
                        val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Daniel", text))
                        android.widget.Toast.makeText(this@FaceActivity, "Texte copié", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    EyeKeyboardView.Action.TYPE_IN_APP -> {
                        // On revient à l'appli précédente et on écrit dans son champ de texte
                        closeKeyboard()
                        moveTaskToBack(true)
                        main.postDelayed({
                            val ok = ControlService.instance?.typeText(text, true) == true
                            if (!ok) {
                                val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("Daniel", text))
                                VoiceService.instance?.say("Je n'ai pas trouvé de champ de texte. Le message est copié, tu peux le coller.")
                            }
                        }, 900)
                    }
                }
            }

            override fun onClose() = closeKeyboard()
            override fun onKeyPressed() = tick(25)
        }
    }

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
        root.addView(buildButtons(), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply { bottomMargin = dp(24) })
        keyboard = buildKeyboard()
        root.addView(keyboard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        root.addOnLayoutChangeListener { _, l, t, r, b, _, _, _, _ ->
            val w = r - l
            val h = b - t
            val size = (minOf(w, h) * 0.78f).toInt()
            val lp = preview.layoutParams as FrameLayout.LayoutParams
            if (lp.width != size) {
                lp.width = size; lp.height = size
                lp.leftMargin = (w - size) / 2
                lp.topMargin = (h * 0.42f - size / 2f).toInt()
                preview.layoutParams = lp
            }
            face.lensRect.set(lp.leftMargin.toFloat(), lp.topMargin.toFloat(), (lp.leftMargin + size).toFloat(), (lp.topMargin + size).toFloat())
        }

        face.hint = if (prefs.wakeWordEnabled) "Regarde-moi et parle, ou dis « Daniel »." else "Touche-moi pour parler."
        face.setOnClickListener { VoiceService.instance?.listenNow() ?: VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }

        intent?.getStringExtra(EXTRA_ACTION)?.let { pending = it to intent.getStringExtra(EXTRA_QUERY) }
        if (intent?.action == "com.daniel.voice.DESCRIBE") pending = ACT_DESCRIBE to null
        if (!VoiceService.isRunning && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            VoiceService.start(this)
        }
        ensureCamera()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (keyboardOpen) closeKeyboard() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_ACTION)?.let { perform(it, intent.getStringExtra(EXTRA_QUERY)) }
        if (intent.action == "com.daniel.voice.DESCRIBE") perform(ACT_DESCRIBE, null)
    }

    override fun onResume() {
        super.onResume()
        if (EyeService.isRunning) EyeService.stop(this)
        instance = this
        Bubble.mirror = this
        VoiceService.instance?.setBubbleVisible(false)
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

    private fun buildButtons(): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun pill(label: String, iconRes: Int, onClick: () -> Unit) = TextView(this).apply {
            text = label
            contentDescription = label.ifEmpty { "Fermer" }
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            getDrawable(iconRes)?.mutate()?.let { d ->
                d.setBounds(0, 0, dp(18), dp(18))
                d.setTint(Color.WHITE)
                setCompoundDrawablesRelative(d, null, null, null)
                compoundDrawablePadding = if (label.isEmpty()) 0 else dp(6)
            }
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.argb(60, 255, 255, 255))
                setStroke(dp(1), Color.argb(90, 34, 211, 238))
            }
            setOnClickListener { onClick() }
        }.also {
            row.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(5); rightMargin = dp(5)
            })
        }
        pill("Décrire", R.drawable.ic_eye) { perform(ACT_DESCRIBE, null) }
        pill("Lire", R.drawable.ic_document) { perform(ACT_READ, null) }
        pill("Parler", R.drawable.ic_mic) { VoiceService.instance?.listenNow() ?: VoiceService.start(this, VoiceService.ACTION_LISTEN_NOW) }
        pill("Guide", R.drawable.ic_guide) { startActivity(Intent(this, GuideActivity::class.java)) }
        pill("", R.drawable.ic_close) { if (busy) cancelScan = true else finish() }
        return row
    }

    // ------------------------------------------------------------------ voix

    private fun say(text: String) {
        val vs = VoiceService.instance
        if (vs != null) {
            vs.say(text); return
        }
        face.caption = text
        face.mood = FaceView.Mood.SPEAKING
        val sp = localSpeaker ?: Speaker(this, prefs).also { localSpeaker = it }
        sp.speak(text) { face.mood = FaceView.Mood.IDLE }
    }

    // Bubble.Mirror : ce que fait le service vocal se reflète sur le visage
    override fun onState(s: Bubble.State) = runOnUiThread {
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
                val now = System.currentTimeMillis()
                if (prefs.eyeControl) {
                    gestures.feed(f?.leftEyeOpenProbability, f?.rightEyeOpenProbability, now)
                    if (keyboardOpen) {
                        if (f == null) keyboard.pointerLost() else pointWithHead(f.headEulerAngleY, f.headEulerAngleX)
                    }
                }
                if (f == null) onNoFace()
                else {
                    val looking = kotlin.math.abs(f.headEulerAngleY) < 20f && kotlin.math.abs(f.headEulerAngleX) < 20f
                    onFace(f.boundingBox.exactCenterX() / uw, f.boundingBox.exactCenterY() / uh, (f.smilingProbability ?: 0f) > 0.7f, looking)
                }
            }
            .addOnFailureListener {
                // Modèle pas encore téléchargé par Google Play, ou ML Kit absent : on passe au détecteur d'Android
                mlkitRetryAt = System.currentTimeMillis() + 30_000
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

    /**
     * Curseur du clavier piloté par la tête. Angle Y positif = visage tourné vers la gauche de la personne
     * (convention ML Kit, côté caméra) : tourner la tête à droite déplace donc le curseur à droite.
     */
    private fun pointWithHead(yaw: Float, pitch: Float) {
        if (yaw0.isNaN()) {
            yaw0 = yaw; pitch0 = pitch
        }
        val nx = (0.5f - (yaw - yaw0) / (2 * YAW_RANGE)).coerceIn(0f, 1f)
        val ny = (0.5f - (pitch - pitch0) / (2 * PITCH_RANGE)).coerceIn(0f, 1f)
        keyboard.setPointer(nx, ny)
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

    /** Vous regardez Daniel depuis plus d'une seconde : il vous écoute sans qu'il faille dire son nom. */
    private fun setGaze(looking: Boolean) {
        face.userLooking = looking
        if (!looking) {
            lookingSince = 0L; VoiceService.gazeActive = false; return
        }
        if (lookingSince == 0L) lookingSince = System.currentTimeMillis()
        VoiceService.gazeActive = !keyboardOpen && System.currentTimeMillis() - lookingSince > 1000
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
        if (action == ACT_KEYBOARD) {
            openKeyboard(); return
        }
        if (action == ACT_HANDSFREE) {
            startHandsFree(); return
        }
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
            ACT_READ -> "Visez le texte…"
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
                    face.mood = FaceView.Mood.IDLE
                    bindFront()
                }
            }
        }
    }

    private fun doDescribe() {
        val b = snap() ?: throw RuntimeException("photo impossible")
        main.post { face.scanLabel = "J'analyse…" }
        TaskStatus.step("Photo prise, j'analyse l'image")
        val r = AiVision.ask(this, jpeg(b), "Décris en quelques phrases ce que tu vois, comme à un ami, en commençant par l'essentiel.")
        if (!cancelScan) main.post { say(r.ifBlank { "Je ne sais pas trop ce que je vois." }) }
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
        if (!cancelScan) main.post { say(if (t.isEmpty()) "Je ne vois pas de texte. Rapprochez le téléphone et réessayez." else t.take(1500)) }
    }

    private fun doFind(what: String) {
        val until = System.currentTimeMillis() + 60_000
        main.post { say("D'accord, montrez-moi les alentours, je cherche $what.") }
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
