package com.daniel.voice

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Bulle flottante : appuyer dessus = parler tout de suite. On peut la déplacer.
 * Affichée via le service d'accessibilité (aucune autorisation en plus) ou, à défaut, en superposition.
 */
class Bubble(private val appContext: Context, private val onTap: () -> Unit, private val onLongPress: () -> Unit) {

    enum class State { WAITING, LISTENING, THINKING, SPEAKING, PAUSED }

    /** Écran qui reflète l'état de Daniel (le visage). */
    interface Mirror {
        fun onState(s: State)
        fun onMessage(text: String)
        fun onLevel(level: Float)
    }

    companion object {
        @Volatile
        var mirror: Mirror? = null
    }

    private var hidden = false

    /** Cache la bulle quand le visage est à l'écran. */
    fun setHidden(h: Boolean) {
        hidden = h
        main.post { root?.visibility = if (h) View.GONE else View.VISIBLE }
    }

    private val main = Handler(Looper.getMainLooper())
    private var root: LinearLayout? = null
    private var icon: ImageView? = null
    private var label: TextView? = null
    private var wm: WindowManager? = null
    private var params: WindowManager.LayoutParams? = null
    private val hideLabel = Runnable { label?.visibility = View.GONE }

    val shown: Boolean get() = root != null

    private fun dp(v: Int, ctx: Context) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    @SuppressLint("ClickableViewAccessibility")
    fun show() {
        if (root != null) return
        val acc = ControlService.instance
        val ctx: Context
        val type: Int
        if (acc != null) {
            ctx = acc
            type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else if (Settings.canDrawOverlays(appContext)) {
            ctx = appContext
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else return

        val w = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val size = dp(52, ctx)
        val img = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_mic)
            val pad = dp(12, ctx)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colorFor(State.WAITING))
            }
            elevation = dp(6, ctx).toFloat()
            contentDescription = "Daniel : appuyer pour parler"
        }
        layout.addView(img, LinearLayout.LayoutParams(size, size))
        val tv = TextView(ctx).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 3
            maxWidth = dp(240, ctx)
            setPadding(dp(10, ctx), dp(6, ctx), dp(10, ctx), dp(6, ctx))
            background = GradientDrawable().apply {
                cornerRadius = dp(14, ctx).toFloat()
                setColor(Color.argb(220, 30, 30, 40))
            }
            visibility = View.GONE
        }
        val lpLabel = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { leftMargin = dp(6, ctx) }
        layout.addView(tv, lpLabel)

        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(8, ctx)
            y = ctx.resources.displayMetrics.heightPixels / 3
        }

        // Déplacement au doigt + appui court / long
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val longPress = Runnable { if (!moved) onLongPress() }
        img.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false
                    main.postDelayed(longPress, 700)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        moved = true
                        main.removeCallbacks(longPress)
                        p.x = startX + dx.toInt(); p.y = startY + dy.toInt()
                        try {
                            w.updateViewLayout(layout, p)
                        } catch (_: Exception) {
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(longPress)
                    if (!moved && e.eventTime - e.downTime < 700) onTap()
                }
                MotionEvent.ACTION_CANCEL -> main.removeCallbacks(longPress)
            }
            true
        }

        try {
            w.addView(layout, p)
            wm = w; root = layout; icon = img; label = tv; params = p
        } catch (_: Exception) {
        }
    }

    fun hide() {
        root?.let {
            try {
                wm?.removeView(it)
            } catch (_: Exception) {
            }
        }
        root = null; icon = null; label = null
    }

    /** Si le service d'accessibilité vient de démarrer, on repasse en superposition d'accessibilité. */
    fun refresh() {
        if (root != null) {
            hide(); show()
        }
    }

    private fun colorFor(s: State) = when (s) {
        State.WAITING -> Color.argb(200, 90, 90, 110)
        State.LISTENING -> Color.rgb(0, 170, 90)
        State.THINKING -> Color.rgb(61, 90, 254)
        State.SPEAKING -> Color.rgb(255, 140, 0)
        State.PAUSED -> Color.rgb(200, 40, 40)
    }

    fun setState(s: State) {
        mirror?.onState(s)
        main.post {
            (icon?.background as? GradientDrawable)?.setColor(colorFor(s))
        }
    }

    fun message(text: String, durationMs: Long = 4000) {
        mirror?.onMessage(text)
        main.post {
            val tv = label ?: return@post
            tv.text = text
            tv.visibility = View.VISIBLE
            main.removeCallbacks(hideLabel)
            main.postDelayed(hideLabel, durationMs)
        }
    }
}
