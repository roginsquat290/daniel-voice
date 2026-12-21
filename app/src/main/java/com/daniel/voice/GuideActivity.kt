package com.daniel.voice

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Le guide : toutes les fonctionnalités de Daniel, avec des exemples à toucher pour les essayer. */
class GuideActivity : Activity() {

    companion object {
        private const val NAVY = 0xFF0E1133.toInt()
        private const val CARD = 0xFF1C2160.toInt()
        private const val CARD_STROKE = 0xFF2A3080.toInt()
        private const val INDIGO = 0xFF5B5BF7.toInt()
        private const val CYAN = 0xFF22D3EE.toInt()
        private const val LILAC = 0xFFC9CDFB.toInt()
        private const val DIM = 0xFF8A90C9.toInt()

        fun open(ctx: Context) {
            try {
                val i = Intent(ctx, GuideActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (!PhoneActions(ctx).start(i)) ctx.startActivity(i)
            } catch (_: Exception) {
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var list: LinearLayout
    private lateinit var empty: TextView
    private val expanded = HashSet<Int>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawable(ColorDrawable(NAVY))
        window.statusBarColor = NAVY
        window.navigationBarColor = NAVY
        expanded.add(0); expanded.add(1)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(NAVY)
            isFillViewport = true
            addView(content)
        }
        // Bord à bord (Android 15+) : on garde le contenu hors des barres système
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
            } else {
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        content.addView(topBar())
        content.addView(header(), lp(top = dp(8)))

        val search = EditText(this).apply {
            hint = "Chercher (ex. : photo, appel, lampe)"
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
            compoundDrawablePadding = dp(10)
            compoundDrawableTintList = android.content.res.ColorStateList.valueOf(DIM)
            setHintTextColor(DIM)
            setTextColor(Color.WHITE)
            textSize = 15f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT
            // En très grands caractères, l'indication passe à la ligne au lieu d'être coupée
            setHorizontallyScrolling(false)
            maxLines = 3
            background = round(CARD, dp(14), CARD_STROKE)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        content.addView(search, lp(top = dp(14)))

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(top = dp(4)))

        empty = TextView(this).apply {
            text = "Rien trouvé. Essaie un autre mot, ou demande simplement à Daniel."
            setTextColor(LILAC); textSize = 14f; gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(24)); visibility = View.GONE
        }
        content.addView(empty)

        val version = try { Updater.currentVersion(this) } catch (_: Exception) { "" }
        content.addView(TextView(this).apply {
            text = "Daniel $version".trim()
            setTextColor(DIM); textSize = 12f; gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(6))
        })

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = render(TextUtil.norm(s))
        })

        setContentView(scroll)
        render("")
    }

    // ---------------------------------------------------------------- en-tête

    private fun topBar(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_arrow_back)
            imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Retour"
            background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, round(Color.WHITE, dp(22)))
            isClickable = true; isFocusable = true
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        row.addView(TextView(this).apply {
            text = "Guide"
            setTextColor(Color.WHITE); textSize = 24f; setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(8), 0, 0, 0)
        })
        return row
    }

    private fun header(): View {
        val band = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(18))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(INDIGO, CYAN)).apply {
                cornerRadius = dp(18).toFloat()
            }
        }
        band.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_daniel_emblem)
            scaleType = ImageView.ScaleType.FIT_CENTER
            // L'emblème a les couleurs du dégradé : un disque sombre derrière le rend visible
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(NAVY) }
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }, LinearLayout.LayoutParams(dp(56), dp(56)).apply { rightMargin = dp(14) })

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = "Tout ce que Daniel sait faire"
            setTextColor(Color.WHITE); textSize = 21f; setTypeface(typeface, Typeface.BOLD)
        })
        texts.addView(TextView(this).apply {
            text = getString(R.string.app_description)
            setTextColor(Color.WHITE); textSize = 14f
            setPadding(0, dp(6), 0, 0)
        })
        texts.addView(TextView(this).apply {
            text = "Touche un exemple pour l'essayer."
            setTextColor(0xFFEFF1FF.toInt()); textSize = 14f
            setPadding(0, dp(4), 0, 0)
        })
        band.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return band
    }

    // ---------------------------------------------------------------- liste

    private fun matches(item: Features.Item, q: String): Boolean {
        if (q.isEmpty()) return true
        val hay = buildString {
            append(TextUtil.norm(item.title)).append(' ')
            append(TextUtil.norm(item.text)).append(' ')
            item.examples.forEach { append(TextUtil.norm(it)).append(' ') }
        }
        return q.split(' ').filter { it.isNotBlank() }.all { hay.contains(it) }
    }

    private fun render(q: String) {
        list.removeAllViews()
        val searching = q.isNotEmpty()
        var shown = 0
        Features.sections.forEachIndexed { index, section ->
            val sectionHit = searching && q.split(' ').filter { it.isNotBlank() }
                .all { TextUtil.norm(section.title + " " + section.intro).contains(it) }
            val items = if (!searching || sectionHit) section.items else section.items.filter { matches(it, q) }
            if (items.isEmpty()) return@forEachIndexed
            shown++
            list.addView(sectionCard(index, section, items, searching), lp(top = dp(12)))
        }
        empty.visibility = if (shown == 0) View.VISIBLE else View.GONE
    }

    private fun sectionCard(index: Int, section: Features.Section, items: List<Features.Item>, searching: Boolean): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(CARD, dp(16), CARD_STROKE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = !searching
        }
        head.addView(ImageView(this).apply {
            setImageResource(section.icon)
            imageTintList = android.content.res.ColorStateList.valueOf(CYAN)
        }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(12) })
        head.addView(TextView(this).apply {
            text = section.title
            setTextColor(Color.WHITE); textSize = 18f; setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val arrow = ImageView(this).apply {
            setImageResource(R.drawable.ic_expand)
            imageTintList = android.content.res.ColorStateList.valueOf(CYAN)
            visibility = if (searching) View.GONE else View.VISIBLE
        }
        head.addView(arrow, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) })
        card.addView(head)

        if (section.intro.isNotBlank()) card.addView(TextView(this).apply {
            text = section.intro
            setTextColor(LILAC); textSize = 14f
            setPadding(0, dp(6), 0, 0)
        })

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        items.forEach { body.addView(itemView(it), lp(top = dp(14))) }
        card.addView(body)

        fun refresh() {
            val open = searching || index in expanded
            body.visibility = if (open) View.VISIBLE else View.GONE
            // Flèche vers le haut quand la section est ouverte
            arrow.rotation = if (open) 180f else 0f
        }
        refresh()
        if (!searching) {
            val toggle = View.OnClickListener {
                if (!expanded.remove(index)) expanded.add(index)
                refresh()
            }
            head.setOnClickListener(toggle)
        }
        return card
    }

    private fun itemView(item: Features.Item): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // fine ligne de séparation
        box.addView(View(this).apply { setBackgroundColor(CARD_STROKE) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)).apply { bottomMargin = dp(12) })
        box.addView(TextView(this).apply {
            text = item.title
            setTextColor(Color.WHITE); textSize = 15.5f; setTypeface(typeface, Typeface.BOLD)
        })
        if (item.text.isNotBlank()) box.addView(TextView(this).apply {
            text = item.text
            setTextColor(LILAC); textSize = 14f
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(4), 0, 0)
        })
        if (item.needs.isNotBlank()) {
            box.addView(TextView(this).apply {
                text = "Nécessite : ${item.needs}"
                setTextColor(CYAN); textSize = 12f
                setPadding(0, dp(4), 0, 0)
            })
        }
        if (item.examples.isNotEmpty()) {
            val flow = FlowLayout(this, dp(8), dp(8))
            item.examples.forEach { flow.addView(chip(it)) }
            box.addView(flow, lp(top = dp(10)))
        }
        return box
    }

    private fun chip(raw: String): View {
        val displayOnly = raw.startsWith("!")
        val text = raw.removePrefix("!").trim()
        return TextView(this).apply {
            this.text = "« $text »"
            textSize = 13.5f
            setPadding(dp(12), dp(7), dp(12), dp(7))
            if (displayOnly) {
                setTextColor(DIM)
                background = round(Color.TRANSPARENT, dp(50), CARD_STROKE)
            } else {
                setTextColor(Color.WHITE)
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xFF3B3FC4.toInt(), 0xFF1F6F9E.toInt())).apply {
                    cornerRadius = dp(50).toFloat()
                    setStroke(dp(1), 0x6622D3EE)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { tryCommand(text) }
            }
        }
    }

    private fun tryCommand(text: String) {
        Toast.makeText(this, "« $text »", Toast.LENGTH_SHORT).show()
        val svc = VoiceService.instance
        if (VoiceService.isRunning && svc != null) {
            svc.execute(text)
        } else {
            try { VoiceService.start(this) } catch (_: Exception) {}
            main.postDelayed({ VoiceService.instance?.execute(text) }, 900)
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun round(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
        stroke?.let { setStroke(dp(1), it) }
    }

    private fun lp(top: Int = 0) = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = top }

    /** Petit conteneur qui range ses enfants en ligne et passe à la ligne suivante quand il n'y a plus de place. */
    private class FlowLayout(ctx: Context, private val hGap: Int, private val vGap: Int) : ViewGroup(ctx) {

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxW = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
            val childSpec = MeasureSpec.makeMeasureSpec(maxW.coerceAtLeast(0), MeasureSpec.AT_MOST)
            var x = 0; var y = 0; var rowH = 0; var widest = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                if (c.visibility == GONE) continue
                c.measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                if (x > 0 && x + c.measuredWidth > maxW) {
                    x = 0; y += rowH + vGap; rowH = 0
                }
                x += c.measuredWidth + hGap
                rowH = maxOf(rowH, c.measuredHeight)
                widest = maxOf(widest, x - hGap)
            }
            val h = y + rowH + paddingTop + paddingBottom
            val w = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) widest + paddingLeft + paddingRight
            else MeasureSpec.getSize(widthMeasureSpec)
            setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val maxW = r - l - paddingLeft - paddingRight
            var x = 0; var y = 0; var rowH = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                if (c.visibility == GONE) continue
                if (x > 0 && x + c.measuredWidth > maxW) {
                    x = 0; y += rowH + vGap; rowH = 0
                }
                val left = paddingLeft + x
                val top = paddingTop + y
                c.layout(left, top, left + c.measuredWidth, top + c.measuredHeight)
                x += c.measuredWidth + hGap
                rowH = maxOf(rowH, c.measuredHeight)
            }
        }
    }
}
