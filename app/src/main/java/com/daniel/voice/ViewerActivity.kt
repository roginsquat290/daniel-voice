package com.daniel.voice

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * La visionneuse : la caméra arrière en plein écran.
 * - Traduire : le texte filmé (anglais, espagnol, chinois…) apparaît en français à la place de l'original.
 * - Pause : fige l'image et sa traduction pour lire tranquillement.
 * - Lampe, Lire (à voix haute), Copier, PDF (scan de documents organisé), QR (codes QR et codes-barres).
 * Tout se passe sur le téléphone ; seul le premier usage d'une langue télécharge son traducteur.
 */
class ViewerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_TRANSLATE = "translate"
        const val MODE_QR = "qr"
        const val MODE_PDF = "pdf"
        private const val REQ_CAMERA = 21

        @Volatile
        var instance: ViewerActivity? = null
            private set

        /** Ouvre la visionneuse (modes : « translate », « qr », « pdf »). Marche aussi depuis l'arrière-plan. */
        fun open(ctx: Context, mode: String? = null) {
            val i = Intent(ctx, ViewerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            mode?.let { i.putExtra(EXTRA_MODE, it) }
            PhoneActions(ctx).start(i)
        }
    }

    private val navy = Color.rgb(14, 17, 51)
    private val cyan = Color.rgb(34, 211, 238)
    private val indigo = Color.rgb(91, 91, 247)

    private lateinit var pdfScanner: PdfScanner
    private lateinit var preview: PreviewView
    private lateinit var frozenView: ImageView
    private lateinit var overlay: TranslationOverlayView
    private lateinit var chip: TextView
    private lateinit var bottomBar: LinearLayout
    private lateinit var card: LinearLayout
    private lateinit var cardTitle: TextView
    private lateinit var cardText: TextView
    private lateinit var cardAction: TextView
    private lateinit var cardCopy: TextView

    private lateinit var pillTranslate: TextView
    private lateinit var pillPause: TextView
    private lateinit var pillTorch: TextView
    private lateinit var pillQr: TextView

    private val main = Handler(Looper.getMainLooper())
    private val camExec = Executors.newSingleThreadExecutor()
    private val translator = LiveTranslator()
    private val barcodes by lazy { BarcodeScanning.getClient() }
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var localSpeaker: Speaker? = null

    @Volatile
    private var translateOn = true

    @Volatile
    private var qrMode = false

    @Volatile
    private var paused = false

    @Volatile
    private var closing = false
    private var torchOn = false
    private var lastText = ""
    private var lastQrAt = 0L
    private var shownCode: Barcode? = null
    private var dismissedValue: String? = null
    private var pendingPdf = false

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pdfScanner = PdfScanner(this) // doit être créé avant STARTED (il enregistre un lanceur de résultat)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = navy
        setContentView(buildUi())
        applyMode(intent?.getStringExtra(EXTRA_MODE))
        ensureCamera()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyMode(intent.getStringExtra(EXTRA_MODE))
        if (pendingPdf) launchPdfSoon()
    }

    override fun onResume() {
        super.onResume()
        instance = this
        if (pendingPdf) launchPdfSoon()
    }

    override fun onPause() {
        super.onPause()
        localSpeaker?.stop()
        if (instance === this) instance = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // L'écran a tourné : on relance la caméra pour que l'analyse suive la nouvelle orientation
        if (paused) togglePause()
        overlay.clear()
        if (provider != null) bindCamera()
    }

    override fun onDestroy() {
        closing = true
        super.onDestroy()
        localSpeaker?.shutdown()
        camExec.execute {
            translator.close()
            runCatching { barcodes.close() }
        }
        camExec.shutdown()
    }

    private fun applyMode(mode: String?) {
        when (mode) {
            MODE_QR -> setQrMode(true)
            MODE_TRANSLATE -> {
                setQrMode(false); setTranslate(true)
            }
            MODE_PDF -> pendingPdf = true
        }
    }

    private fun launchPdfSoon() {
        pendingPdf = false
        main.postDelayed({ if (!isFinishing) pdfScanner.scan() }, 300)
    }

    // ------------------------------------------------------------------ interface

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun glass(active: Boolean = false, radius: Int = 22) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        if (active) {
            colors = intArrayOf(Color.argb(230, 91, 91, 247), Color.argb(230, 34, 211, 238))
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
            setStroke(dp(1), Color.argb(200, 34, 211, 238))
        } else {
            setColor(Color.argb(150, 14, 17, 51))
            setStroke(dp(1), Color.argb(90, 34, 211, 238))
        }
    }

    private fun setIcon(v: TextView, iconRes: Int, top: Boolean) {
        getDrawable(iconRes)?.mutate()?.let { d ->
            val s = if (top) dp(22) else dp(18)
            d.setBounds(0, 0, s, s)
            d.setTint(Color.WHITE)
            if (top) v.setCompoundDrawablesRelative(null, d, null, null)
            else v.setCompoundDrawablesRelative(d, null, null, null)
        }
    }

    private fun pill(label: String, iconRes: Int, onClick: () -> Unit) = TextView(this).apply {
        text = label
        contentDescription = label
        setTextColor(Color.WHITE)
        textSize = 11f
        gravity = Gravity.CENTER
        minWidth = dp(58)
        setPadding(dp(10), dp(8), dp(10), dp(7))
        setIcon(this, iconRes, true)
        compoundDrawablePadding = dp(3)
        background = glass()
        setOnClickListener { onClick() }
    }.also {
        bottomBar.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(4); rightMargin = dp(4)
        })
    }

    private fun setActive(v: TextView, active: Boolean) {
        v.background = glass(active)
    }

    private fun buildUi(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val match = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

        preview = PreviewView(this).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
        root.addView(preview, match)
        frozenView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            visibility = View.GONE
        }
        root.addView(frozenView, FrameLayout.LayoutParams(match))
        overlay = TranslationOverlayView(this)
        root.addView(overlay, FrameLayout.LayoutParams(match))

        // Haut : état + fermer
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(0))
        }
        chip = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = glass()
            text = LiveTranslator.NO_TEXT
            setIcon(this, R.drawable.ic_translate, false)
            compoundDrawablePadding = dp(8)
        }
        top.addView(chip, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val close = ImageView(this).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(Color.WHITE)
            contentDescription = "Fermer"
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = glass()
            setOnClickListener { finish() }
        }
        top.addView(close, LinearLayout.LayoutParams(dp(44), dp(44)).apply { leftMargin = dp(10) })
        root.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Bas : carte du code QR + barre de boutons
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        card = buildCard()
        bottom.addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(12); rightMargin = dp(12); bottomMargin = dp(10)
        })
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), 0, dp(8), 0)
        }
        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            addView(bottomBar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        bottom.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        pillTranslate = pill("Traduire", R.drawable.ic_translate) { setTranslate(!translateOn || qrMode) }
        pillPause = pill("Pause", R.drawable.ic_pause) { togglePause() }
        pillTorch = pill("Lampe", R.drawable.ic_flash) { toggleTorch() }
        pill("Lire", R.drawable.ic_volume) { readAloud() }
        pill("Copier", R.drawable.ic_copy) { copyText() }
        pill("PDF", R.drawable.ic_pdf) { pdfScanner.scan() }
        pillQr = pill("QR", R.drawable.ic_qr) { setQrMode(!qrMode) }
        setActive(pillTranslate, true)

        // Bords de l'écran (barre de navigation, encoche)
        root.setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION")
            top.setPadding(dp(12), dp(12) + ins.systemWindowInsetTop, dp(12), 0)
            @Suppress("DEPRECATION")
            bottom.setPadding(0, 0, 0, dp(16) + ins.systemWindowInsetBottom)
            ins
        }

        installTouch()
        return root
    }

    private fun buildCard(): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(235, 14, 17, 51))
                setStroke(dp(1), cyan)
            }
            visibility = View.GONE
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        cardTitle = TextView(this).apply {
            setTextColor(cyan); textSize = 12f
            setIcon(this, R.drawable.ic_qr, false)
            compoundDrawablePadding = dp(6)
        }
        head.addView(cardTitle, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val x = ImageView(this).apply {
            setImageResource(R.drawable.ic_close); setColorFilter(Color.WHITE)
            contentDescription = "Masquer"
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setOnClickListener {
                dismissedValue = shownCode?.rawValue
                hideCard()
            }
        }
        head.addView(x, LinearLayout.LayoutParams(dp(28), dp(28)))
        c.addView(head)
        cardText = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f; maxLines = 4
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, dp(10))
            setTextIsSelectable(true)
        }
        c.addView(cardText)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(active: Boolean) = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 14f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            compoundDrawablePadding = dp(6)
            background = glass(active)
        }
        cardAction = btn(true)
        cardCopy = btn(false).apply {
            text = "Copier"
            setIcon(this, R.drawable.ic_copy, false)
            setOnClickListener { shownCode?.let { copy(it.rawValue ?: it.displayValue ?: "", "Code copié") } }
        }
        actions.addView(cardAction, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        actions.addView(cardCopy)
        c.addView(actions)
        return c
    }

    /** Toucher : mise au point à l'endroit visé. Pincer : zoom (pratique pour un tableau au fond de la classe). */
    private fun installTouch() {
        val scaleDetector = ScaleGestureDetector(this, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                val cam = camera ?: return false
                val z = cam.cameraInfo.zoomState.value ?: return false
                cam.cameraControl.setZoomRatio((z.zoomRatio * d.scaleFactor).coerceIn(z.minZoomRatio, z.maxZoomRatio))
                return true
            }
        })
        val tapDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val cam = camera ?: return false
                if (paused) return false
                val pt = preview.meteringPointFactory.createPoint(e.x, e.y)
                cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).setAutoCancelDuration(4, TimeUnit.SECONDS).build())
                return true
            }
        })
        preview.setOnTouchListener { v, e ->
            scaleDetector.onTouchEvent(e)
            if (!scaleDetector.isInProgress) tapDetector.onTouchEvent(e)
            if (e.action == MotionEvent.ACTION_UP) v.performClick()
            true
        }
    }

    // ------------------------------------------------------------------ boutons

    private fun setTranslate(on: Boolean) {
        if (on && qrMode) setQrMode(false)
        translateOn = on
        setActive(pillTranslate, on && !qrMode)
        if (!on) {
            overlay.clear()
            lastText = ""
            chip.text = "Traduction désactivée. Touche Traduire pour la relancer."
        } else if (!qrMode) chip.text = LiveTranslator.NO_TEXT
        setIcon(chip, R.drawable.ic_translate, false)
    }

    private fun setQrMode(on: Boolean) {
        qrMode = on
        setActive(pillQr, on)
        setActive(pillTranslate, translateOn && !on)
        overlay.clear()
        if (on) {
            chip.text = "Vise un code QR ou un code-barres"
            setIcon(chip, R.drawable.ic_qr, false)
        } else {
            hideCard()
            dismissedValue = null
            chip.text = if (translateOn) LiveTranslator.NO_TEXT else "Traduction désactivée. Touche Traduire pour la relancer."
            setIcon(chip, R.drawable.ic_translate, false)
        }
    }

    private fun togglePause() {
        if (!paused) {
            val bmp = try {
                preview.bitmap
            } catch (_: Exception) {
                null
            }
            frozenView.setImageBitmap(bmp)
            frozenView.visibility = if (bmp != null) View.VISIBLE else View.GONE
            paused = true
            overlay.frozen = true
            pillPause.text = "Reprendre"
            setIcon(pillPause, R.drawable.ic_play, true)
            setActive(pillPause, true)
        } else {
            paused = false
            overlay.frozen = false
            frozenView.visibility = View.GONE
            frozenView.setImageDrawable(null)
            pillPause.text = "Pause"
            setIcon(pillPause, R.drawable.ic_pause, true)
            setActive(pillPause, false)
        }
    }

    private fun toggleTorch() {
        val cam = camera ?: return
        if (!cam.cameraInfo.hasFlashUnit()) {
            Toast.makeText(this, "Ce téléphone n'a pas de lampe à l'arrière", Toast.LENGTH_SHORT).show(); return
        }
        torchOn = !torchOn
        cam.cameraControl.enableTorch(torchOn)
        setActive(pillTorch, torchOn)
    }

    private fun currentText(): String = if (qrMode) shownCode?.let { it.displayValue ?: it.rawValue } ?: "" else lastText

    private fun readAloud() {
        val t = currentText()
        if (t.isBlank()) {
            say(if (qrMode) "Je ne vois pas encore de code." else "Je ne vois pas encore de texte à traduire. Vise un texte en langue étrangère.")
            return
        }
        say(t)
    }

    private fun copyText() {
        val t = currentText()
        if (t.isBlank()) {
            Toast.makeText(this, "Rien à copier pour l'instant", Toast.LENGTH_SHORT).show(); return
        }
        copy(t, if (qrMode) "Code copié" else "Traduction copiée")
    }

    private fun copy(text: String, toast: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Daniel", text))
        Toast.makeText(this, toast, Toast.LENGTH_SHORT).show()
    }

    private fun say(text: String) {
        val vs = VoiceService.instance
        if (vs != null) {
            vs.say(text); return
        }
        val sp = localSpeaker ?: Speaker(this, Prefs(this)).also { localSpeaker = it }
        sp.speak(text)
    }

    // ------------------------------------------------------------------ caméra

    private fun ensureCamera() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
            return
        }
        val f = ProcessCameraProvider.getInstance(this)
        f.addListener({
            if (isDestroyed) return@addListener
            provider = try {
                f.get()
            } catch (_: Exception) {
                null
            }
            bindCamera()
        }, androidx.core.content.ContextCompat.getMainExecutor(this))
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        @Suppress("DEPRECATION")
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) ensureCamera()
            else chip.text = "Autorise la caméra pour utiliser la visionneuse (réglages de Daniel)."
        }
    }

    private fun bindCamera() {
        val p = provider ?: run {
            chip.text = "Je n'arrive pas à ouvrir la caméra."; return
        }
        if (!p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) {
            chip.text = "Ce téléphone n'a pas de caméra arrière."; return
        }
        // Aperçu et analyse au même format 16:9 : ils montrent exactement le même cadre,
        // ce qui permet de poser la traduction pile sur le texte.
        val ratio = AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        val pv = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build())
            .build()
        pv.setSurfaceProvider(preview.surfaceProvider)
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(ratio)
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER))
                    .build()
            )
            .build()
        analysis.setAnalyzer(camExec) { analyze(it) }
        try {
            p.unbindAll()
            camera = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, analysis).also {
                if (torchOn) it.cameraControl.enableTorch(true)
            }
        } catch (_: Exception) {
            camera = null
            chip.text = "Je n'arrive pas à ouvrir la caméra arrière."
        }
    }

    /** Thread d'analyse (jamais le thread principal). */
    private fun analyze(proxy: ImageProxy) {
        if (closing || paused) {
            proxy.close(); return
        }
        if (qrMode) {
            analyzeQr(proxy); return
        }
        if (!translateOn) {
            proxy.close(); return
        }
        val f = translator.analyze(proxy) ?: return
        main.post {
            if (closing || paused || qrMode || !translateOn) return@post
            overlay.setFrame(f)
            chip.text = f.status
            lastText = f.text
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeQr(proxy: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - lastQrAt < 150) return
            lastQrAt = now
            val media = proxy.image ?: return
            val rot = proxy.imageInfo.rotationDegrees
            val uw = if (rot % 180 == 0) proxy.width else proxy.height
            val uh = if (rot % 180 == 0) proxy.height else proxy.width
            val found = try {
                Tasks.await(barcodes.process(InputImage.fromMediaImage(media, rot)), 2, TimeUnit.SECONDS)
            } catch (_: Exception) {
                emptyList()
            }
            val rects = found.mapNotNull { it.boundingBox }.map { Rect(it) }
            val best = found.maxByOrNull { (it.boundingBox?.width() ?: 0) * (it.boundingBox?.height() ?: 0) }
            main.post {
                if (closing || paused || !qrMode) return@post
                overlay.setCodes(rects, uw, uh)
                if (best != null) showCode(best)
            }
        } catch (_: Throwable) {
        } finally {
            proxy.close()
        }
    }

    // ------------------------------------------------------------------ codes QR

    private fun hideCard() {
        card.visibility = View.GONE
        shownCode = null
    }

    private fun showCode(b: Barcode) {
        val raw = b.rawValue ?: b.displayValue ?: return
        if (raw == dismissedValue) return
        if (shownCode?.rawValue == raw && card.visibility == View.VISIBLE) return
        shownCode = b
        chip.text = "Code détecté"
        cardAction.setOnClickListener(null)
        cardCopy.visibility = View.VISIBLE
        when (b.valueType) {
            Barcode.TYPE_URL -> {
                val url = b.url?.url ?: raw
                cardTitle.text = "Lien"
                cardText.text = url
                cardAction.text = "Ouvrir le lien"
                setIcon(cardAction, R.drawable.ic_web, false)
                cardAction.setOnClickListener { openLink(url) }
            }
            Barcode.TYPE_PHONE -> {
                val num = b.phone?.number ?: raw.removePrefix("tel:")
                cardTitle.text = "Numéro de téléphone"
                cardText.text = num
                cardAction.text = "Appeler"
                setIcon(cardAction, R.drawable.ic_phone, false)
                cardAction.setOnClickListener {
                    startSafely(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(num))))
                }
            }
            Barcode.TYPE_WIFI -> {
                val ssid = b.wifi?.ssid ?: ""
                val pwd = b.wifi?.password ?: ""
                cardTitle.text = "Réseau Wi-Fi"
                cardText.text = if (pwd.isNotEmpty()) "$ssid\nMot de passe : $pwd" else ssid
                cardAction.text = "Se connecter au Wi-Fi"
                setIcon(cardAction, R.drawable.ic_web, false)
                cardAction.setOnClickListener {
                    if (pwd.isNotEmpty()) copy(pwd, "Mot de passe copié : choisis « $ssid » et colle-le")
                    startSafely(Intent(Settings.ACTION_WIFI_SETTINGS))
                }
            }
            else -> {
                cardTitle.text = if (b.format == Barcode.FORMAT_QR_CODE) "Code QR" else "Code-barres"
                cardText.text = b.displayValue ?: raw
                cardAction.text = "Copier"
                setIcon(cardAction, R.drawable.ic_copy, false)
                cardAction.setOnClickListener { copy(raw, "Code copié") }
                cardCopy.visibility = View.GONE
            }
        }
        card.visibility = View.VISIBLE
    }

    private fun openLink(url: String) {
        val u = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(url)) url else "https://$url"
        startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
    }

    private fun startSafely(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            Toast.makeText(this, "Aucune application ne peut ouvrir ça", Toast.LENGTH_SHORT).show()
        }
    }
}
