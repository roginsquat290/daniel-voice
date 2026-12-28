package com.daniel.voice

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Base commune des écrans de Daniel (accueil, paramètres, mémoire) : thème bleu nuit,
 * petits outils pour construire l'interface (titres, cartes, boutons, interrupteurs, champs…),
 * autorisations courantes et rafraîchissement à chaque retour sur l'écran.
 */
abstract class DanielScreen : Activity() {

    companion object {
        /** Au-delà, une réponse met plus de sept secondes à se dire : on propose de l'arrêter ([TalkButton]). */
        const val LONG_REPLY = 120
        const val BG = 0xFF080A1E.toInt()
        const val NAVY = 0xFF0E1133.toInt()
        const val STROKE = 0xFF20256A.toInt()
        const val FIELD = 0xFF151A4A.toInt()
        const val INDIGO = 0xFF5B5BF7.toInt()
        /** Fin du dégradé des boutons bleus : assez foncé pour que le texte blanc reste lisible (contraste de 4,5 ou plus partout). */
        const val BLUE = 0xFF2F6BE0.toInt()
        const val CYAN = 0xFF22D3EE.toInt()
        const val LILAC = 0xFFC9CDFB.toInt()
        const val DIM = 0xFF8A90C9.toInt()
        const val AMBER = 0xFFFBBF24.toInt()
        const val RED = 0xFFF87171.toInt()
        const val REQ_MIC = 1
        const val REQ_OPTIONAL = 2
    }

    protected lateinit var prefs: Prefs
    /** Colonne racine de l'écran (dans le défilement). */
    protected lateinit var page: LinearLayout
    /** Conteneur courant où les helpers ajoutent leurs vues (une carte, une section repliable…). */
    protected lateinit var container: LinearLayout
    protected val refreshers = mutableListOf<() -> Unit>()
    protected val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
    }

    override fun onResume() {
        super.onResume()
        refreshAll()
        if (showsReplies) { Replies.watch(replyWatcher); showReply(Replies.recent()) }
    }

    override fun onPause() {
        super.onPause()
        Replies.unwatch(replyWatcher)
    }

    // ---------------------------------------------------------------- ce que dit Daniel, à l'écran

    /** false = l'écran montre déjà les questions de Daniel à sa façon. */
    protected open val showsReplies get() = true
    /** Faux si l'écran montre déjà lui-même la question d'une tâche. */
    protected open val showsQuestions get() = true
    /** Vrai si l'écran affiche déjà cette réponse en grand. */
    protected open fun repeats(r: Replies.Reply) = false
    private var replyBox: LinearLayout? = null
    private val replyWatcher: (Replies.Reply?) -> Unit = { r -> ui.post { if (!isDestroyed) showReply(r) } }

    /** Une carte en bas de l'écran : la réponse, et s'il attend la suite, « Oui » et « Non » à toucher ou un champ pour écrire. */
    private fun showReply(r: Replies.Reply?) {
        val box = replyBox ?: return
        if (r != null && r.question != 0L && !showsQuestions) return
        box.removeAllViews()
        val hidden = r == null || repeats(r)
        box.visibility = if (hidden) View.GONE else View.VISIBLE
        if (r == null || hidden) return
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(this).apply { setImageResource(R.drawable.ic_daniel_emblem) }, LinearLayout.LayoutParams(dp(24), dp(24)))
        head.addView(TextView(this).apply {
            text = if (r.waiting) "Daniel te demande" else "Daniel"; textSize = 14f; setTextColor(CYAN); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(10), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(iconButton(R.drawable.ic_close, "Fermer la réponse de Daniel", DIM) {
            if (r.question != 0L) Questions.close(r.question)
            Replies.dismiss()
        }.apply { tag = "reponse:fermer" }, LinearLayout.LayoutParams(dp(40), dp(40)))
        box.addView(head)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun small(t: String) = TextView(this).apply { text = t; textSize = 14f; setTextColor(LILAC); setLineSpacing(0f, 1.1f) }
        if (r.head.isNotEmpty()) body.addView(small(r.head).apply { setPadding(0, 0, 0, dp(6)) })
        body.addView(TextView(this).apply {
            text = r.text; tag = "reponse:texte"; textSize = 17f; setTextColor(Color.WHITE); setLineSpacing(0f, 1.1f); setTextIsSelectable(true)
        })
        if (r.detail.isNotBlank() && !r.text.contains(r.detail)) body.addView(TextView(this).apply {
            text = r.detail; textSize = 15f; setTextColor(LILAC); setLineSpacing(0f, 1.1f)
            background = round(FIELD, dp(12)); setPadding(dp(12), dp(10), dp(12), dp(10))
        }, lpFull(dp(8)))
        // Un long texte défile ; les boutons restent visibles
        val max = resources.displayMetrics.heightPixels * 2 / 5
        box.addView(object : ScrollView(this) {
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST))
        }.apply { addView(body) }, lpFull())
        if (r.ai && AiReportActivity.available) box.addView(reportLink("Réponse d'une IA. La signaler", r.text).apply { tag = "reponse:signaler" }, lpFull())
        if (!r.waiting) {
            box.addView(TalkButton(this, wanted = { r.text.length > LONG_REPLY }) { VoiceService.instance?.read(it) ?: QuietDaniel.read(this, it) }.apply {
                background = round(FIELD, dp(12)); minHeight = dp(44)
            }, lpFull(dp(8)))
            return
        }
        fun answer(text: String) { if (r.question == 0L) sendToDaniel(text, feedback = null) else if (!Questions.answer(r.question, text)) Replies.dismiss() }
        if (r.choices.isEmpty()) sendRow("Écris ta réponse", "Répondre à Daniel", "reponse", parent = box, submit = ::answer)
        else if (r.choices == Questions.YES_NO) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun half(start: Int) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = start }
            row.addView(newButton("Non").apply { tag = "reponse:non"; setOnClickListener { answer("Non") } }, half(0))
            row.addView(newButton("Oui", primary = true).apply { tag = "reponse:oui"; setOnClickListener { answer("Oui") } }, half(dp(10)))
            box.addView(row, lpFull(dp(10)))
            if (r.hint.isNotEmpty()) box.addView(small(r.hint), lpFull(dp(8)))
        } else r.choices.forEachIndexed { i, c -> box.addView(newButton(c).apply { tag = "reponse:choix$i"; setOnClickListener { answer(c) } }, lpFull(dp(if (i == 0) 10 else 6))) }
    }

    /** Sous une réponse d'IA : qui l'a écrite, et de quoi la signaler. */
    protected fun reportLink(label: String, answer: String) = TextView(this).apply {
        text = label; textSize = 13f; setTextColor(DIM); gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(40); isClickable = true; isFocusable = true
        paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        setOnClickListener { AiReportActivity.open(this@DanielScreen, answer) }
    }

    // ---------------------------------------------------------------- bulles d'aide

    /** Visite guidée de l'écran (null = aucune). Elle s'affiche une seule fois, puis sur « Revoir l'aide ». */
    protected open val tour: Tutorial.Tour? get() = null

    /** false = ne pas lancer la visite toute seule à cette ouverture (écran ouvert pour une tâche précise). */
    protected open fun autoTour() = true

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        val t = tour ?: return
        if (intent?.getBooleanExtra(TutorialBubbles.EXTRA_SHOW_TOUR, false) == true) TutorialBubbles.start(this, t, delayMs = 500)
        else if (savedInstanceState == null && autoTour()) TutorialBubbles.autoStart(this, t)
    }

    /** Relance la visite de l'écran (bouton « Revoir l'aide »). */
    protected fun showTour() {
        val t = tour ?: return
        if (!TutorialBubbles.start(this, t)) toast("Pas d'aide à montrer ici pour le moment.")
    }

    /** Bouton discret « Revoir l'aide » (point d'interrogation), tag « aide ». */
    protected fun helpButton(): View = iconButton(R.drawable.ic_help, "Revoir l'aide de cet écran", LILAC) { showTour() }.apply {
        tag = "aide"
    }

    protected fun refreshAll() = refreshers.forEach { it() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshAll()
        Permissions.openIfNotAsked(this, permissions, grantResults)
    }

    // ---------------------------------------------------------------- commandes écrites

    /**
     * Envoie à Daniel une phrase écrite ou touchée, exactement comme si elle avait été dite après « Daniel ».
     * Tout ce qui se dit peut ainsi se faire au doigt, même si Daniel est arrêté ou si le micro est refusé ([QuietDaniel]).
     * Retourne true si la phrase est partie (alors [onSent] est appelé, par exemple pour vider le champ).
     */
    protected fun sendToDaniel(command: String, feedback: String? = null, onSent: (() -> Unit)? = null): Boolean {
        val cmd = ScreenAccess.typed(command) ?: return false
        return try {
            VoiceService.typed(this, cmd)
            if (feedback != null) toast(feedback)
            onSent?.invoke()
            true
        } catch (_: Exception) {
            toast("Daniel n'a pas pu recevoir la demande. Réessaie dans un instant.", true)
            false
        }
    }

    /**
     * Confie une longue tâche écrite (mission). S'il manque des mots, une IA ou l'accessibilité, dit quoi faire et garde le texte saisi.
     * Retourne true si elle est partie (alors [onSent] est appelé).
     */
    protected fun sendMission(text: String, onSent: () -> Unit): Boolean {
        val goal = text.trim()
        if (goal.split(Regex("\\s+")).size < 2) { toast("Décris la tâche en quelques mots."); return false }
        if (!AiRouter.anyReady(this)) { askForAi(); return false }
        if (!accessibilityEnabled()) {
            toast("Pour le faire à ta place, Daniel a besoin du contrôle de l'écran (accessibilité). Ton texte reste ici.", true)
            openAccessibility()
            return false
        }
        return sendToDaniel("mission : $goal", feedback = "Mission confiée à Daniel", onSent = onSent)
    }

    /** Aucune IA n'est prête : dire ce qu'il faut et y mener, au lieu de laisser la personne chercher dans les paramètres. */
    protected fun askForAi() {
        val local = if (LocalAi.supported) " Tu peux aussi installer une IA sur ton téléphone, sans internet." else ""
        AlertDialog.Builder(this)
            .setTitle("Il me faut une IA pour ça")
            .setMessage("Gemini est gratuit : il faut un compte Google et avoir 18 ans ou plus.$local Ce que tu as écrit reste ici.")
            .setPositiveButton("Choisir mon IA") { _, _ ->
                startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GEMINI_GUIDE, true))
            }
            .setNegativeButton("Plus tard", null)
            .show()
    }

    /**
     * Champ + bouton « envoyer » sur une ligne. [build] transforme le texte saisi en phrase pour Daniel
     * (null = rien à envoyer). [tag] identifie la ligne (le champ porte « tag:champ », le bouton « tag:envoyer »)
     * pour que les bulles d'aide puissent s'y ancrer. [submit] : ce qu'on fait de la phrase, au lieu de l'envoyer comme une demande.
     */
    protected fun sendRow(
        hint: String, sendLabel: String, tag: String,
        parent: LinearLayout = container, submit: ((String) -> Unit)? = null, build: (String) -> String? = { it }
    ): EditText {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            this.tag = tag
        }
        val f = newField(hint, "").apply {
            wrapLines()
            this.tag = "$tag:champ"
            contentDescription = hint
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
        }
        val send = {
            val phrase = build(f.text.toString())?.takeIf { it.isNotBlank() }
            if (phrase == null) toast("Écris d'abord quelques mots.")
            else if (submit != null) submit(phrase)
            else sendToDaniel(phrase, onSent = { f.setText("") })
        }
        f.setOnEditorActionListener { _, _, _ -> send(); true }
        row.addView(f, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val b = ImageView(this).apply {
            setImageResource(R.drawable.ic_send)
            imageTintList = ColorStateList.valueOf(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = sendLabel
            this.tag = "$tag:envoyer"
            background = RippleDrawable(
                ColorStateList.valueOf(0x40FFFFFF),
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(INDIGO, BLUE)).apply { cornerRadius = dp(14).toFloat() },
                null
            )
            isClickable = true; isFocusable = true
            setOnClickListener { send() }
        }
        row.addView(b, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(8) })
        parent.addView(row, lpFull(dp(6)))
        return f
    }

    // ---------------------------------------------------------------- structure

    protected fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Fond bleu nuit, défilement, marges hors des barres système. */
    @Suppress("DEPRECATION")
    protected fun setupScreen() {
        actionBar?.hide()
        window.setBackgroundDrawable(ColorDrawable(BG))
        window.statusBarColor = BG
        window.navigationBarColor = BG
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(40))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(BG)
            isFillViewport = true
            addView(page)
        }
        // En bas, hors du défilement : la réponse de Daniel reste au-dessus du clavier
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "reponse"
            visibility = View.GONE
            setPadding(dp(16), dp(10), dp(8), dp(14))
            background = GradientDrawable().apply { setColor(NAVY); setStroke(dp(1), CYAN); cornerRadius = dp(18).toFloat() }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        replyBox = box
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(box, lpFull().apply { setMargins(dp(8), dp(4), dp(8), dp(8)) })
        }
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }
        container = page
        setContentView(root)
    }

    /** Barre du haut des pages secondaires : retour + titre. */
    protected fun topBar(t: String, subtitle: String? = null) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
        }
        row.addView(iconButton(R.drawable.ic_arrow_back, "Retour") { finish() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), 0, 0, 0) }
        col.addView(TextView(this).apply {
            text = t; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        if (subtitle != null) col.addView(TextView(this).apply { text = subtitle; textSize = 14f; setTextColor(LILAC) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (tour != null) row.addView(helpButton(), LinearLayout.LayoutParams(dp(48), dp(48)))
        page.addView(row)
    }

    protected fun iconButton(res: Int, description: String, tint: Int = Color.WHITE, onClick: () -> Unit) = ImageView(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(tint)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, round(Color.WHITE, dp(22)))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun round(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = radius.toFloat()
        setColor(color)
        if (stroke != null) setStroke(dp(1), stroke)
    }

    protected fun lpFull(top: Int = 0) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = top
    }

    /** Carte bleu nuit arrondie. */
    protected fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = round(NAVY, dp(18), STROKE)
        layoutParams = lpFull(dp(12))
    }

    /**
     * Section : titre (avec icône) puis une carte dans laquelle [body] ajoute ses vues.
     * [ill] : dessin à droite du titre, posé sur le bord de la carte. Il redit le titre : il est décoratif.
     */
    protected fun section(t: String, iconRes: Int = 0, ill: Int = 0, body: () -> Unit): LinearLayout {
        val parent = container
        val head = TextView(this).apply {
            text = t; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(4), dp(22), 0, 0)
        }.icon(iconRes, CYAN)
        val c = card()
        if (ill == 0) parent.addView(head)
        else {
            head.setPadding(dp(4), dp(22), dp(8), dp(12))
            parent.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
                addView(head, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(illustration(ill, 60).apply { (layoutParams as LinearLayout.LayoutParams).apply { topMargin = dp(10); marginEnd = dp(20) } })
            }, lpFull())
            (c.layoutParams as LinearLayout.LayoutParams).topMargin = 0
        }
        parent.addView(c)
        container = c
        try {
            body()
        } finally {
            container = parent
        }
        return c
    }

    /** Bloc repliable (réglages avancés). */
    protected fun collapsible(label: String, body: () -> Unit) {
        val parent = container
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val head = TextView(this).apply {
            text = label; textSize = 15f; setTextColor(CYAN); setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(12), 0, dp(12))
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, getDrawable(R.drawable.ic_expand), null)
            compoundDrawableTintList = ColorStateList.valueOf(CYAN)
            isClickable = true
            setOnClickListener {
                val show = box.visibility != View.VISIBLE
                box.visibility = if (show) View.VISIBLE else View.GONE
                // Flèche vers le haut quand c'est ouvert
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                    getDrawable(R.drawable.ic_expand)?.let { d -> if (show) android.graphics.drawable.RotateDrawable().apply {
                        drawable = d; fromDegrees = 180f; toDegrees = 180f; level = 10000 } else d }, null)
            }
        }
        parent.addView(head, lpFull())
        parent.addView(box, lpFull())
        container = box
        try {
            body()
        } finally {
            container = parent
        }
    }

    /** Bloc montré seulement quand [visible] est vrai (revu à chaque retour sur l'écran) : un choix n'apparaît que s'il y a un choix. */
    protected fun onlyIf(visible: () -> Boolean, body: () -> Unit) {
        val parent = container
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(box, lpFull())
        container = box
        try { body() } finally { container = parent }
        refreshers.add { box.visibility = if (visible()) View.VISIBLE else View.GONE }
    }

    /** Un réglage allumé ne suffit pas toujours : ce qui l'empêche encore de marcher, et le bouton qui le règle. */
    protected fun needs(text: String, action: String, tag: String, missing: () -> Boolean, fix: () -> Unit) = onlyIf(missing) {
        para(text).apply { setTextColor(AMBER) }.icon(R.drawable.ic_warning, AMBER)
        button(action) { fix() }.tag = tag
    }

    protected fun title(t: String) = TextView(this).apply {
        text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
        setPadding(0, dp(14), 0, dp(4))
    }.also { container.addView(it) }

    protected fun para(t: String, size: Float = 14f) = TextView(this).apply {
        text = t; textSize = size; setTextColor(if (size < 14f) DIM else LILAC)
        setPadding(0, dp(2), 0, dp(6)); setLineSpacing(0f, 1.1f)
    }.also { container.addView(it) }

    /**
     * Illustration (res/drawable/ill_*), haute de [heightDp] et large selon ses proportions.
     * [description] : ce qu'elle montre, pour les lecteurs d'écran ; null si le texte voisin le dit déjà (décorative).
     */
    protected fun illustration(res: Int, heightDp: Int, description: String? = null) = ImageView(this).apply {
        val d = getDrawable(res)!!
        setImageDrawable(d)
        contentDescription = description
        importantForAccessibility = if (description == null) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        layoutParams = LinearLayout.LayoutParams(dp(heightDp) * d.intrinsicWidth / d.intrinsicHeight, dp(heightDp))
    }

    /** Rien à montrer pour l'instant : un dessin de ce qui viendra ici, et une phrase, au centre. */
    protected fun emptyState(ill: Int, heightDp: Int, t: String, into: LinearLayout = container) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(8), dp(28), dp(8), dp(16))
        addView(illustration(ill, heightDp))
        addView(TextView(this@DanielScreen).apply {
            text = t; textSize = 15f; setTextColor(LILAC); gravity = Gravity.CENTER; setLineSpacing(0f, 1.1f)
            setPadding(0, dp(16), 0, 0)
        }, lpFull())
    }.also { into.addView(it, lpFull()) }

    protected fun styleButton(b: Button, primary: Boolean) {
        b.isAllCaps = false
        b.textSize = 15f
        b.setTextColor(Color.WHITE)
        b.stateListAnimator = null
        b.minHeight = dp(48); b.minimumHeight = dp(48)
        b.setPadding(dp(16), dp(10), dp(16), dp(10))
        b.background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(INDIGO, BLUE)).apply { cornerRadius = dp(14).toFloat() }
            else round(FIELD, dp(14), STROKE),
            null
        )
    }

    protected fun newButton(t: String, primary: Boolean = false) = Button(this).apply {
        text = t; styleButton(this, primary)
    }

    protected fun button(t: String, primary: Boolean = false, onClick: () -> Unit) = newButton(t, primary).apply {
        setOnClickListener { onClick() }
    }.also { container.addView(it, lpFull(dp(6))) }

    /** Icône vectorielle à gauche du texte, teintée (par défaut de la couleur du texte). 0 = aucune icône. */
    protected fun <T : TextView> T.icon(res: Int, tint: Int? = null): T {
        setCompoundDrawablesRelativeWithIntrinsicBounds(if (res != 0) this@DanielScreen.getDrawable(res) else null, null, null, null)
        compoundDrawablePadding = dp(10)
        compoundDrawableTintList = ColorStateList.valueOf(tint ?: currentTextColor)
        return this
    }

    protected fun styleSwitch(s: CompoundButton) {
        s.setTextColor(Color.WHITE)
        s.textSize = 15f
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        if (s is Switch) {
            s.thumbTintList = ColorStateList(states, intArrayOf(CYAN, 0xFFB4B8DC.toInt()))
            s.trackTintList = ColorStateList(states, intArrayOf(0x8022D3EE.toInt(), 0x50FFFFFF))
        } else s.buttonTintList = ColorStateList(states, intArrayOf(CYAN, DIM))
    }

    @Suppress("DEPRECATION")
    protected fun switch(t: String, initial: Boolean, onChange: (Boolean) -> Unit) = Switch(this).apply {
        text = t; isChecked = initial
        styleSwitch(this)
        setPadding(0, dp(10), 0, dp(10))
        switchPadding = dp(12)
        setOnCheckedChangeListener { _: CompoundButton, v: Boolean -> onChange(v) }
    }.also { container.addView(it, lpFull()) }

    protected fun newField(hint: String, value: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint; setText(value); isSingleLine = true
        setTextColor(Color.WHITE); setHintTextColor(DIM); textSize = 15f
        background = round(FIELD, dp(12), STROKE)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
    }

    protected fun field(hint: String, value: String, password: Boolean = false) =
        newField(hint, value, password).also {
            if (!password) it.wrapLines()
            container.addView(it, lpFull(dp(4)))
        }

    /**
     * Laisse l'indication (et le texte) passer à la ligne au lieu d'être coupée, en grands caractères aussi.
     * Le champ reste « une seule ligne » pour le clavier : la touche Entrée garde son action (Envoyer).
     */
    private fun EditText.wrapLines() {
        setHorizontallyScrolling(false)
        maxLines = 3
    }

    /** Choix unique parmi [options] (id to libellé). */
    protected fun radios(options: List<Pair<String, String>>, selected: String, onChange: (String) -> Unit): RadioGroup {
        val g = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        options.forEachIndexed { i, (id, label) ->
            g.addView(RadioButton(this).apply {
                this.id = 1000 + i; text = label; styleSwitch(this); isSaveEnabled = false
                setPadding(dp(6), dp(8), 0, dp(8))
                isChecked = id == selected
            }, lpFull())
        }
        g.setOnCheckedChangeListener { _, checked ->
            options.getOrNull(checked - 1000)?.let { onChange(it.first) }
        }
        container.addView(g, lpFull())
        return g
    }

    protected fun divider() = View(this).apply { setBackgroundColor(STROKE) }
        .also { container.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(8) }) }

    protected fun toast(t: String, long: Boolean = false) =
        Toast.makeText(this, t, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    // ---------------------------------------------------------------- autorisations et réglages Android

    protected fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    protected fun hasMic() = granted(Manifest.permission.RECORD_AUDIO)

    protected fun requestMic() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        Permissions.ask(this, perms.toTypedArray(), REQ_MIC)
    }

    protected fun accessibilityEnabled(): Boolean {
        if (ControlService.isRunning) return true
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(this, ControlService::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    protected fun ignoringBattery(): Boolean =
        (getSystemService(POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(packageName)

    /** Ouvre le réglage d'accessibilité, en essayant plusieurs écrans selon le téléphone (Xiaomi compris). */
    protected fun openAccessibility() {
        if (!ConsentActivity.given(this, ConsentActivity.ACCESS)) { ConsentActivity.open(this, ConsentActivity.ACCESS); return }
        if (Permissions.openFirst(this, Permissions.accessibilityIntents(this))) {
            toast("Touche « Daniel – contrôle vocal » et active-le, puis reviens", true)
        } else {
            toast("Ouvre à la main : ${Permissions.accessibilityPath()}", true)
        }
    }

    protected fun open(i: Intent) {
        try {
            startActivity(i)
        } catch (_: Exception) {
            toast("Impossible d'ouvrir cet écran sur ce téléphone", true)
        }
    }

    protected fun restartIfRunning() {
        if (VoiceService.isRunning) {
            VoiceService.stop(this)
            ui.postDelayed({ VoiceService.start(this) }, 1200)
        }
    }

    /** Une ligne à toucher : une question, un exemple. */
    protected fun row(icon: Int, t: String, tag: String, into: LinearLayout = container, onClick: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; setTextColor(Color.WHITE)
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = RippleDrawable(ColorStateList.valueOf(0x3322D3EE), round(NAVY, dp(14), STROKE), null)
        icon(icon, CYAN)
        isClickable = true; isFocusable = true
        this.tag = tag
        setOnClickListener { onClick() }
    }.also { into.addView(it, lpFull(dp(6))) }

    protected class Tile(val icon: Int, val title: String, val subtitle: String, val tag: String? = null, val onClick: () -> Unit)

    protected fun tileView(t: Tile, wide: Boolean = false): View {
        val box = LinearLayout(this).apply {
            orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            gravity = if (wide) Gravity.CENTER_VERTICAL else Gravity.START
            setPadding(dp(14), dp(14), dp(14), dp(14))
            minimumHeight = if (wide) dp(64) else dp(118)
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3322D3EE), round(NAVY, dp(18), STROKE), null
            )
            isClickable = true; isFocusable = true
            contentDescription = if (t.subtitle.isBlank()) t.title else "${t.title}. ${t.subtitle}"
            tag = t.tag
            setOnClickListener {
                try {
                    t.onClick()
                } catch (_: Exception) {
                    toast("Cette fonction n'est pas disponible pour le moment", true)
                }
            }
        }
        val badge = ImageView(this).apply {
            setImageResource(t.icon)
            imageTintList = android.content.res.ColorStateList.valueOf(CYAN)
            scaleType = ImageView.ScaleType.CENTER
            background = round(0x335B5BF7, dp(12))
        }
        box.addView(badge, LinearLayout.LayoutParams(dp(42), dp(42)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(if (wide) dp(14) else 0, if (wide) 0 else dp(10), 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = t.title; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
        })
        texts.addView(TextView(this).apply {
            text = t.subtitle; textSize = 13.5f; setTextColor(LILAC); setPadding(0, dp(3), 0, 0)
            tag = t.tag?.let { "$it:etat" }
        })
        box.addView(texts, if (wide) LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f) else lpFull())
        if (wide) box.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_chevron_right)
            imageTintList = android.content.res.ColorStateList.valueOf(DIM)
        })
        return box
    }
}
