package com.daniel.voice

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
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
import android.view.Surface
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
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
 * - Copier : fige l'image et propose le texte d'origine (blocs à choisir, texte complet) et sa traduction.
 * - Lampe, Lire (à voix haute), PDF (scan de documents organisé), QR (codes QR et codes-barres).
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
    private val buttons = ArrayList<TextView>()
    private lateinit var card: LinearLayout
    private lateinit var cardTitle: TextView
    private lateinit var cardText: TextView
    private lateinit var cardAction: TextView
    private lateinit var cardCopy: TextView

    private lateinit var pillTranslate: TextView
    private lateinit var pillPause: TextView
    private lateinit var pillTorch: TextView
    private lateinit var pillQr: TextView
    private lateinit var pillRead: TextView

    private val main = Handler(Looper.getMainLooper())
    private val camExec = Executors.newSingleThreadExecutor()
    private val translator by lazy { LiveTranslator(applicationContext) }
    private val barcodes by lazy { BarcodeScanning.getClient() }
    private var provider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var previewUc: Preview? = null
    private var analysisUc: ImageAnalysis? = null
    private var surfaceRotation = -1

    /** Rotation attendue des images d'analyse (degrés), -1 si inconnue. */
    @Volatile
    private var expectedRotation = -1

    @Volatile
    private var rotationChangedAt = 0L

    /** Lecture à voix haute en cours (le bouton Lire devient Stop). */
    private var reading = false
    private var readToken = 0
    private var shownStatus = ""
    private var shownStatusAt = 0L
    private var lastTextSeenAt = 0L

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {
            // Couvre aussi le demi-tour (paysage -> paysage inversé), qui ne déclenche pas onConfigurationChanged
            main.post { if (!isDestroyed) updateRotation() }
        }
    }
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

    // Outil Copier : image figée, texte d'origine lu à la demande, blocs à choisir
    private var copyMode = false
    private var copyPausedByMe = false
    private var copyToken = 0
    private var copyBlocks: List<CopyText.Block> = emptyList()
    private val copySelected = HashSet<Int>()
    private var copyTranslation = ""
    private var lastSel = ""
    private var selCollapsedAt = 0L
    private lateinit var copyView: CopyBlocksView
    private lateinit var copyPanel: LinearLayout
    private lateinit var copyStatus: TextView
    private lateinit var copyFull: TextView
    private lateinit var copyFullScroll: ScrollView
    private lateinit var copySelBtn: TextView
    private lateinit var copyTrBtn: TextView
    private lateinit var copyFullBtn: TextView
    private val copyBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = exitCopyMode()
    }

    // ------------------------------------------------------------------ cycle de vie

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pdfScanner = PdfScanner(this) // doit être créé avant STARTED (il enregistre un lanceur de résultat)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = navy
        setContentView(buildUi())
        onBackPressedDispatcher.addCallback(this, copyBack)
        applyMode(intent?.getStringExtra(EXTRA_MODE))
        runCatching { (getSystemService(DISPLAY_SERVICE) as DisplayManager).registerDisplayListener(displayListener, main) }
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
        stopReading()
        if (instance === this) instance = null
    }

    override fun finish() {
        stopReading()
        super.finish()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // L'écran a tourné : l'image figée ne correspond plus, les boutons se réorganisent,
        // et l'analyse suit la nouvelle orientation (sans relancer la caméra)
        if (copyMode) exitCopyMode()
        if (paused) togglePause()
        layoutButtons(newConfig.screenWidthDp)
        updateRotation(force = true)
    }

    override fun onDestroy() {
        closing = true
        runCatching { (getSystemService(DISPLAY_SERVICE) as DisplayManager).unregisterDisplayListener(displayListener) }
        main.removeCallbacksAndMessages(null)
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
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(4), dp(8), dp(4), dp(7))
        setIcon(this, iconRes, true)
        compoundDrawablePadding = dp(3)
        background = glass()
        setOnClickListener { onClick() }
    }.also { buttons.add(it) }

    /**
     * Range les boutons pour qu'ils soient tous visibles en entier, sans défilement :
     * une seule rangée si la largeur le permet (paysage), sinon deux rangées centrées (portrait).
     */
    private fun layoutButtons(widthDp: Int) {
        bottomBar.removeAllViews()
        buttons.forEach { (it.parent as? LinearLayout)?.removeView(it) }
        val n = buttons.size
        if (n == 0) return
        val avail = (if (widthDp > 0) widthDp else (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()) - 16
        val minCell = 70
        val perRow = if (avail >= n * minCell) n else (n + 1) / 2
        val cellDp = minOf(96, avail / perRow)
        var row: LinearLayout? = null
        for ((i, b) in buttons.withIndex()) {
            if (i % perRow == 0) {
                row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                bottomBar.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    if (i > 0) topMargin = dp(8)
                })
            }
            row!!.addView(b, LinearLayout.LayoutParams(dp(cellDp - 8), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                leftMargin = dp(4); rightMargin = dp(4)
            })
        }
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
        copyView = CopyBlocksView().apply { visibility = View.GONE }
        root.addView(copyView, FrameLayout.LayoutParams(match))

        // Haut : état + fermer
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(0))
        }
        chip = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            maxLines = 4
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
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        bottom.addView(bottomBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        copyPanel = buildCopyPanel()
        bottom.addView(copyPanel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(12); rightMargin = dp(12)
        })
        root.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))

        pillTranslate = pill("Traduire", R.drawable.ic_translate) { setTranslate(!translateOn || qrMode) }
        pillPause = pill("Pause", R.drawable.ic_pause) { togglePause() }
        pillTorch = pill("Lampe", R.drawable.ic_flash) { toggleTorch() }
        pillRead = pill("Lire", R.drawable.ic_volume) { if (reading) stopReading() else readAloud() }
        pill("Copier", R.drawable.ic_copy) { copyText() }
        pill("PDF", R.drawable.ic_pdf) { stopReading(); pdfScanner.scan() }
        pillQr = pill("QR", R.drawable.ic_qr) { setQrMode(!qrMode) }
        setActive(pillTranslate, true)
        layoutButtons(resources.configuration.screenWidthDp)

        // Bords de l'écran (barre de navigation, encoche)
        root.setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION")
            top.setPadding(dp(12), dp(12) + ins.systemWindowInsetTop, dp(12), 0)
            @Suppress("DEPRECATION")
            bottom.setPadding(ins.systemWindowInsetLeft, 0, ins.systemWindowInsetRight, dp(16) + ins.systemWindowInsetBottom)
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
            shownStatus = ""
            chip.text = "Traduction désactivée. Touche Traduire pour la relancer."
        } else if (!qrMode) chip.text = LiveTranslator.NO_TEXT
        setIcon(chip, R.drawable.ic_translate, false)
    }

    private fun setQrMode(on: Boolean) {
        qrMode = on
        shownStatus = ""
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

    private fun currentText(): String =
        if (qrMode) shownCode?.let { it.displayValue ?: it.rawValue } ?: ""
        else overlay.visibleText().ifBlank { lastText }

    private fun readAloud() {
        val t = currentText()
        if (t.isBlank()) {
            say(if (qrMode) "Je ne vois pas encore de code." else "Je ne vois pas encore de texte à traduire. Vise un texte en langue étrangère.")
            return
        }
        say(t)
    }

    /** Le bouton Lire devient Stop pendant la lecture. */
    private fun setReading(on: Boolean) {
        reading = on
        if (!::pillRead.isInitialized) return
        pillRead.text = if (on) "Stop" else "Lire"
        pillRead.contentDescription = if (on) "Arrêter la lecture" else "Lire à voix haute"
        setIcon(pillRead, if (on) R.drawable.ic_stop else R.drawable.ic_volume, true)
        setActive(pillRead, on)
    }

    /** Arrête la lecture à voix haute (bouton Stop, pause de l'écran, fermeture). */
    private fun stopReading() {
        readToken++
        localSpeaker?.stop()
        if (reading) setReading(false)
    }

    private fun copyText() {
        if (!qrMode) {
            enterCopyMode(); return
        }
        val t = currentText()
        if (t.isBlank()) {
            Toast.makeText(this, "Vise d'abord un code QR ou un code-barres", Toast.LENGTH_SHORT).show(); return
        }
        copy(t, "Code copié")
    }

    // ------------------------------------------------------------------ outil Copier

    private fun panelBtn(label: String, iconRes: Int, active: Boolean, onClick: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        textSize = 13f
        gravity = Gravity.CENTER
        maxLines = 2
        setPadding(dp(10), dp(10), dp(10), dp(10))
        compoundDrawablePadding = dp(6)
        setIcon(this, iconRes, false)
        background = glass(active, 16)
        setOnClickListener { onClick() }
    }

    @android.annotation.SuppressLint("AppCompatCustomView")
    private fun buildCopyPanel(): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.argb(240, 14, 17, 51))
                setStroke(dp(1), cyan)
            }
            visibility = View.GONE
            isClickable = true // les touchers sur le panneau ne traversent pas vers l'image
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(this).apply {
            text = "Copier du texte"
            setTextColor(cyan); textSize = 15f
            setIcon(this, R.drawable.ic_copy, false)
            compoundDrawablePadding = dp(8)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(panelBtn("Fermer", R.drawable.ic_close, false) { exitCopyMode() }.apply { contentDescription = "Fermer l'outil Copier" })
        c.addView(head)
        copyStatus = TextView(this).apply {
            setTextColor(Color.argb(230, 255, 255, 255)); textSize = 13f
            setPadding(0, dp(8), 0, dp(8))
        }
        c.addView(copyStatus)
        fun row(a: View, b: View) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(a, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) })
            addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4) })
        }
        val all = panelBtn("Tout copier (texte d'origine)", R.drawable.ic_copy, true) { copyAllOriginal() }
        copySelBtn = panelBtn("Copier la sélection", R.drawable.ic_check, false) { copySelection() }
        copyTrBtn = panelBtn("Copier la traduction", R.drawable.ic_translate, false) { copyTranslationText() }
        copyFullBtn = panelBtn("Texte complet", R.drawable.ic_document, false) { toggleFullText() }
        c.addView(row(all, copySelBtn))
        c.addView(row(copyTrBtn, copyFullBtn), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        copyFull = object : TextView(this) {
            override fun onSelectionChanged(selStart: Int, selEnd: Int) {
                super.onSelectionChanged(selStart, selEnd)
                val t = text ?: return
                if (selStart in 0..t.length && selEnd in 0..t.length && selStart != selEnd) {
                    lastSel = t.substring(minOf(selStart, selEnd), maxOf(selStart, selEnd))
                    selCollapsedAt = 0L
                } else if (lastSel.isNotEmpty() && selCollapsedAt == 0L) selCollapsedAt = SystemClock.elapsedRealtime()
            }
        }.apply {
            setTextColor(Color.WHITE); textSize = 16f
            setTextIsSelectable(true)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setBackgroundColor(Color.argb(120, 0, 0, 0))
        }
        copyFullScroll = ScrollView(this).apply {
            visibility = View.GONE
            addView(copyFull)
        }
        c.addView(copyFullScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(200)).apply { topMargin = dp(10) })
        return c
    }

    /** Copier : fige l'image, lit le texte d'origine sur l'image figée et affiche les blocs à choisir. */
    private fun enterCopyMode() {
        if (copyMode) return
        stopReading()
        copyTranslation = overlay.visibleText().ifBlank { lastText }
        copyPausedByMe = !paused
        if (!paused) togglePause()
        val bmp = (frozenView.drawable as? BitmapDrawable)?.bitmap
        copyMode = true
        copyBack.isEnabled = true
        copyBlocks = emptyList()
        copySelected.clear()
        lastSel = ""
        copyFull.text = ""
        copyFullScroll.visibility = View.GONE
        copyFullBtn.text = "Texte complet"
        copyTrBtn.alpha = if (copyTranslation.isBlank()) 0.5f else 1f
        overlay.visibility = View.INVISIBLE
        bottomBar.visibility = View.GONE
        copyPanel.visibility = View.VISIBLE
        copyView.setBlocks(emptyList(), 0, 0)
        copyView.visibility = View.VISIBLE
        updateCopyUi()
        if (bmp == null) {
            copyStatus.text = "Je n'arrive pas à figer l'image. Ferme puis réessaie." +
                if (copyTranslation.isNotBlank()) " La traduction reste disponible." else ""
            return
        }
        copyStatus.text = "Lecture du texte de l'image..."
        val token = ++copyToken
        try {
            camExec.execute {
                val blocks = try {
                    translator.readOriginal(bmp)
                } catch (_: Throwable) {
                    emptyList()
                }
                main.post {
                    if (!copyMode || token != copyToken || isDestroyed) return@post
                    copyBlocks = blocks
                    copyView.setBlocks(blocks, bmp.width, bmp.height)
                    copyFull.text = CopyText.join(blocks)
                    updateCopyUi()
                }
            }
        } catch (_: Exception) {
            copyStatus.text = "Je n'arrive pas à lire le texte maintenant. Ferme puis réessaie."
        }
    }

    private fun exitCopyMode() {
        if (!copyMode) return
        copyMode = false
        copyToken++
        copyBack.isEnabled = false
        copyView.visibility = View.GONE
        copyView.setBlocks(emptyList(), 0, 0)
        copyPanel.visibility = View.GONE
        bottomBar.visibility = View.VISIBLE
        overlay.visibility = View.VISIBLE
        if (copyPausedByMe && paused) togglePause()
        copyPausedByMe = false
    }

    private fun updateCopyUi() {
        val n = copySelected.size
        copySelBtn.text = if (n > 0) "Copier la sélection ($n)" else "Copier la sélection"
        copySelBtn.background = glass(n > 0, 16)
        copyView.invalidate()
        copyStatus.text = when {
            copyBlocks.isEmpty() -> "Je ne vois pas de texte sur cette image. Ferme, approche-toi du texte, puis réessaie."
            n == 0 -> "${copyBlocks.size} bloc(s) de texte trouvé(s). Touche un bloc pour le choisir, ou ouvre le texte complet et appuie longuement pour choisir des mots précis."
            else -> "$n bloc(s) choisi(s). Touche un bloc à nouveau pour le retirer."
        }
    }

    private fun toggleCopyBlock(i: Int) {
        if (!copySelected.remove(i)) copySelected.add(i)
        updateCopyUi()
    }

    private fun copyAllOriginal() {
        if (copyBlocks.isEmpty()) {
            Toast.makeText(this, "Pas encore de texte à copier", Toast.LENGTH_SHORT).show(); return
        }
        copy(CopyText.join(copyBlocks), "Texte copié")
    }

    private fun copySelection() {
        // Sélection précise dans le texte complet (appui long), sinon les blocs touchés
        val t = copyFull.text?.toString().orEmpty()
        val s = copyFull.selectionStart
        val e = copyFull.selectionEnd
        val precise = when {
            copyFullScroll.visibility != View.VISIBLE -> ""
            s >= 0 && e >= 0 && s != e && maxOf(s, e) <= t.length -> t.substring(minOf(s, e), maxOf(s, e))
            lastSel.isNotEmpty() && selCollapsedAt != 0L && SystemClock.elapsedRealtime() - selCollapsedAt < 1500 -> lastSel
            else -> ""
        }
        when {
            precise.isNotBlank() -> copy(precise, "Texte copié")
            copySelected.isNotEmpty() -> copy(CopyText.join(copyBlocks, copySelected), "Texte copié")
            else -> Toast.makeText(this, "Touche d'abord un bloc de texte sur l'image pour le choisir", Toast.LENGTH_SHORT).show()
        }
    }

    private fun copyTranslationText() {
        if (copyTranslation.isBlank()) {
            Toast.makeText(
                this,
                if (translateOn) "Pas de traduction pour ce texte" else "Traduction désactivée : seul le texte d'origine est disponible",
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        copy(copyTranslation, "Traduction copiée")
    }

    private fun toggleFullText() {
        val show = copyFullScroll.visibility != View.VISIBLE
        copyFullScroll.visibility = if (show) View.VISIBLE else View.GONE
        copyFullBtn.text = if (show) "Masquer le texte" else "Texte complet"
        if (show && copyFull.text.isNullOrEmpty()) {
            copyFull.text = if (copyBlocks.isEmpty()) "Aucun texte trouvé sur cette image." else CopyText.join(copyBlocks)
        }
    }

    /** Cadres du texte d'origine posés sur l'image figée ; toucher un cadre le choisit ou le retire. */
    private inner class CopyBlocksView : View(this@ViewerActivity) {
        private var blocks: List<CopyText.Block> = emptyList()
        private var bw = 0
        private var bh = 0
        private val rect = RectF()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 34, 211, 238) }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(2).toFloat(); color = cyan
        }
        private val selFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 91, 91, 247) }
        private val selStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(3).toFloat(); color = Color.WHITE
        }
        private var downX = 0f
        private var downY = 0f

        fun setBlocks(b: List<CopyText.Block>, w: Int, h: Int) {
            blocks = b; bw = w; bh = h
            invalidate()
        }

        // L'image figée remplit la vue (FIT_XY) : simple mise à l'échelle
        private fun sx() = if (bw > 0) width.toFloat() / bw else 1f
        private fun sy() = if (bh > 0) height.toFloat() / bh else 1f

        override fun onDraw(canvas: Canvas) {
            val sx = sx()
            val sy = sy()
            val r = dp(6).toFloat()
            val pad = dp(3).toFloat()
            for ((i, b) in blocks.withIndex()) {
                rect.set(b.left * sx - pad, b.top * sy - pad, b.right * sx + pad, b.bottom * sy + pad)
                val sel = i in copySelected
                canvas.drawRoundRect(rect, r, r, if (sel) selFill else fill)
                canvas.drawRoundRect(rect, r, r, if (sel) selStroke else stroke)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x; downY = e.y
                }
                MotionEvent.ACTION_UP -> {
                    if (Math.hypot((e.x - downX).toDouble(), (e.y - downY).toDouble()) < dp(16)) {
                        val sx = sx()
                        val sy = sy()
                        val i = CopyText.hit(blocks, e.x / sx, e.y / sy, dp(10) / sx)
                        if (i >= 0) toggleCopyBlock(i)
                        performClick()
                    }
                }
            }
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }

    private fun copy(text: String, toast: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Daniel", text))
        Toast.makeText(this, toast, Toast.LENGTH_SHORT).show()
    }

    /**
     * Lecture par la voix propre à la visionneuse (et non celle du service vocal) :
     * elle peut ainsi être arrêtée à tout moment avec le bouton Stop.
     */
    private fun say(text: String) {
        val sp = localSpeaker ?: Speaker(this, Prefs(this)).also { localSpeaker = it }
        sp.stop()
        val token = ++readToken
        setReading(true)
        sp.speak(text) { if (token == readToken) setReading(false) }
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
        val rot = currentSurfaceRotation()
        surfaceRotation = rot
        val pv = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(ratio).build())
            .setTargetRotation(rot)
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
            .setTargetRotation(rot)
            .build()
        analysis.setAnalyzer(camExec) { analyze(it) }
        try {
            p.unbindAll()
            camera = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, analysis).also {
                if (torchOn) it.cameraControl.enableTorch(true)
            }
            previewUc = pv
            analysisUc = analysis
            expectedRotation = runCatching { camera!!.cameraInfo.getSensorRotationDegrees(rot) }.getOrDefault(-1)
            rotationChangedAt = SystemClock.elapsedRealtime()
        } catch (_: Exception) {
            camera = null
            previewUc = null
            analysisUc = null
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
        if (staleRotation(proxy.imageInfo.rotationDegrees)) {
            proxy.close(); return
        }
        val f = translator.analyze(proxy) ?: return
        main.post {
            if (closing || paused || qrMode || !translateOn) return@post
            // Image analysée dans une autre orientation que l'écran (juste après une rotation) : ignorée
            val ow = overlay.width
            val oh = overlay.height
            if (ow > 0 && oh > 0 && (f.width > f.height) != (ow > oh) && f.width != f.height) return@post
            overlay.setFrame(f)
            showStatus(f)
            if (f.text.isNotBlank()) lastText = f.text
        }
    }

    /**
     * Texte de la pastille d'état, sans clignotement : un message « pas de texte » n'en remplace
     * un autre qu'après 1,5 s sans texte ; les messages de téléchargement passent tout de suite.
     */
    private fun showStatus(f: LiveTranslator.Frame) {
        val now = SystemClock.elapsedRealtime()
        if (f.items.isNotEmpty()) lastTextSeenAt = now
        val s = f.status
        if (s == shownStatus) {
            shownStatusAt = now; return
        }
        val weak = s == LiveTranslator.NO_TEXT || s.startsWith("Langue pas encore reconnue")
        if (!f.important && weak && now - lastTextSeenAt < 1500) return
        if (!f.important && now - shownStatusAt < 900 && !weak && shownStatus.isNotEmpty() &&
            !shownStatus.startsWith("Première traduction") && !shownStatus.startsWith("Langue prête")
        ) return
        shownStatus = s
        shownStatusAt = now
        chip.text = s
    }

    /** Vrai pour les images encore tournées selon l'ancienne orientation, juste après une rotation. */
    private fun staleRotation(deg: Int): Boolean {
        val exp = expectedRotation
        if (exp < 0 || deg == exp) return false
        // Sécurité : passé 1,5 s, on fait confiance à l'image (jamais d'écran bloqué sans traduction)
        return SystemClock.elapsedRealtime() - rotationChangedAt < 1500
    }

    private fun currentSurfaceRotation(): Int = try {
        val d = if (android.os.Build.VERSION.SDK_INT >= 30) display else null
        @Suppress("DEPRECATION")
        (d ?: windowManager.defaultDisplay).rotation
    } catch (_: Exception) {
        Surface.ROTATION_0
    }

    /**
     * L'écran a tourné : on donne la nouvelle orientation à l'aperçu et à l'analyse, pour que
     * les images soient redressées comme l'écran, et on efface les traductions placées pour l'ancienne.
     * Marche après n'importe quel nombre de rotations.
     */
    private fun updateRotation(force: Boolean = false) {
        val rot = currentSurfaceRotation()
        if (!force && rot == surfaceRotation) return
        val changed = rot != surfaceRotation
        surfaceRotation = rot
        previewUc?.targetRotation = rot
        analysisUc?.targetRotation = rot
        camera?.let { c -> expectedRotation = runCatching { c.cameraInfo.getSensorRotationDegrees(rot) }.getOrDefault(-1) }
        if (changed || force) {
            rotationChangedAt = SystemClock.elapsedRealtime()
            overlay.clear()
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
            if (staleRotation(rot)) return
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
