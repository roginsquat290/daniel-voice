package com.daniel.voice

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * La question de Daniel, posée par-dessus l'appli en cours : on y répond en touchant un bouton, sans quitter l'écran où la
 * tâche se déroule et sans parler. Affichée par le service d'accessibilité (qui tourne toujours pendant une tâche de l'IA).
 */
class AskCard(private val appContext: Context, private val onAnswer: (Questions.Question, String) -> Unit, private val onSpeak: () -> Unit) {

    private var root: View? = null
    private var wm: WindowManager? = null
    private var shownId = 0L

    /** true si la carte est à l'écran. Téléphone verrouillé : jamais, n'importe qui pourrait répondre. */
    fun show(q: Questions.Question): Boolean {
        if (root != null && shownId == q.id) return true
        hide()
        if (appContext.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return false
        val acc = ControlService.instance
        val ctx = acc ?: if (Settings.canDrawOverlays(appContext)) appContext else return false
        val type = if (acc != null) WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val v = build(ctx, q)
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            // Sans prise de focus : le champ de l'appli et son clavier restent en place
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
            y = dp(ctx, 16)
            title = "Question de Daniel"
        }
        return try {
            val w = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            w.addView(v, p)
            wm = w; root = v; shownId = q.id
            v.alpha = 0f; v.translationY = dp(ctx, 24).toFloat()
            v.animate().alpha(1f).translationY(0f).setDuration(180).start()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun hide() {
        root?.let { try { wm?.removeView(it) } catch (_: Exception) {} }
        root = null; wm = null; shownId = 0L
    }

    private fun dp(ctx: Context, v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    internal fun build(ctx: Context, q: Questions.Question): View {
        val openedAt = SystemClock.uptimeMillis()
        // Un doigt déjà en route vers l'appli ne doit pas répondre à la place de l'utilisateur
        fun reply(text: String) { if (SystemClock.uptimeMillis() - openedAt >= MIN_READ_MS) { hide(); onAnswer(q, text) } }
        fun rect(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
            cornerRadius = dp(ctx, radius).toFloat(); setColor(color); if (stroke != null) setStroke(dp(ctx, 1), stroke)
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 16))
            background = rect(DanielScreen.NAVY, 22, DanielScreen.CYAN)
            elevation = dp(ctx, 12).toFloat()
            filterTouchesWhenObscured = true
        }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_daniel_emblem) }, LinearLayout.LayoutParams(dp(ctx, 26), dp(ctx, 26)))
        head.addView(TextView(ctx).apply {
            text = "Daniel te demande"; textSize = 14f; setTextColor(DanielScreen.CYAN); setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(ctx, 10), 0, 0, 0)
        })
        card.addView(head)

        fun small(t: String, top: Int) = TextView(ctx).apply {
            text = t; textSize = 14f; setTextColor(DanielScreen.LILAC); setLineSpacing(0f, 1.1f); setPadding(0, dp(ctx, top), 0, 0)
        }
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        if (q.reminder.isNotEmpty()) body.addView(small(q.reminder, 8).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; tag = "question:mission" })
        body.addView(TextView(ctx).apply {
            text = q.text; textSize = 18f; setTextColor(Color.WHITE); setLineSpacing(0f, 1.1f); setPadding(0, dp(ctx, 10), 0, 0)
        })
        // Le texte complet, seulement quand la question n'en dit que le début
        if (q.detail.isNotBlank() && !q.text.contains(q.detail)) body.addView(TextView(ctx).apply {
            text = q.detail; textSize = 15f; setTextColor(DanielScreen.LILAC); setLineSpacing(0f, 1.1f)
            background = rect(DanielScreen.FIELD, 12); setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 10) })
        // En très grands caractères ou pour un long message, le texte défile ; les boutons restent toujours visibles
        val maxBody = (ctx.resources.displayMetrics.heightPixels * 0.42f).toInt()
        val scroll = object : ScrollView(ctx) {
            override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxBody, View.MeasureSpec.AT_MOST))
        }.apply { addView(body) }
        card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fun button(label: String, primary: Boolean, tag: String, icon: Int = 0, onClick: () -> Unit) = Button(ctx).apply {
            text = label; isAllCaps = false; textSize = 17f; setTextColor(Color.WHITE); stateListAnimator = null
            this.tag = tag
            minHeight = dp(ctx, 56); minimumHeight = dp(ctx, 56)
            filterTouchesWhenObscured = true
            background = RippleDrawable(
                ColorStateList.valueOf(0x40FFFFFF),
                if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(DanielScreen.INDIGO, DanielScreen.BLUE)).apply { cornerRadius = dp(ctx, 14).toFloat() }
                else rect(DanielScreen.FIELD, 14, DanielScreen.STROKE), null
            )
            if (icon != 0) {
                setCompoundDrawablesRelativeWithIntrinsicBounds(icon, 0, 0, 0)
                compoundDrawableTintList = ColorStateList.valueOf(Color.WHITE); compoundDrawablePadding = dp(ctx, 8)
                setPadding(dp(ctx, 16), 0, dp(ctx, 16), 0)
            }
            setOnClickListener { onClick() }
        }

        if (q.yesNo) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            fun lp(start: Int) = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = start }
            row.addView(button("Non", false, "question:non") { reply("Non") }, lp(0))
            row.addView(button("Oui", true, "question:oui") { reply("Oui") }, lp(dp(ctx, 10)))
            card.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 14) })
            card.addView(small(q.hint(VoiceService.isRunning), 10).apply { tag = "question:aide" })
        } else {
            fun full(top: Int) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, top) }
            q.choices.forEachIndexed { i, c -> card.addView(button(c, false, "question:choix$i") { reply(c) }, full(if (i == 0) 14 else 8)) }
            card.addView(button("Répondre à la voix", q.choices.isEmpty(), "question:voix", R.drawable.ic_mic) { onSpeak() }, full(if (q.choices.isEmpty()) 14 else 8))
        }

        // Marges autour de la carte (la fenêtre prend toute la largeur)
        return LinearLayout(ctx).apply {
            setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0)
            contentDescription = "Question de Daniel"
            addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    companion object {
        const val MIN_READ_MS = 500L
    }
}

/** La même question en notification : pour répondre plus tard, ou quand le téléphone est verrouillé (Android demande alors de le déverrouiller). */
object AskNotification {

    private const val CHANNEL = "daniel_questions"
    private const val ID = 43

    /** [onScreen] : la carte est déjà affichée, la notification reste silencieuse. */
    fun show(ctx: Context, q: Questions.Question, onScreen: Boolean) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Questions de Daniel", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Daniel te demande ton accord avant d'envoyer, de payer ou de supprimer."
                setSound(null, null)   // Daniel pose déjà la question à voix haute
                enableVibration(true)
            })
        }
        // Sans missions (édition play), pas de journal : un appui ouvre l'accueil
        val screen = if (Edition.AUTONOMOUS_AI) MissionsActivity.intent(ctx, 0) else Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val b = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_help)
            .setColor(DanielScreen.INDIGO)
            .setContentTitle("Daniel te demande")
            .setContentText(q.text)
            .setStyle(Notification.BigTextStyle().bigText(listOf(q.reminder, q.text).filter { it.isNotEmpty() }.joinToString("\n")))
            .setContentIntent(PendingIntent.getActivity(ctx, ID, screen, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setTimeoutAfter(AiAgent.WAIT_MISSION)
        if (onScreen) b.setGroup("daniel_question_affichee").setGroupAlertBehavior(Notification.GROUP_ALERT_SUMMARY)
        q.choices.take(3).forEachIndexed { i, c ->
            val pi = PendingIntent.getBroadcast(ctx, 100 + i, AnswerReceiver.intent(ctx, q.id, c), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, c, pi).also { if (Build.VERSION.SDK_INT >= 31) it.setAuthenticationRequired(true) }.build())
        }
        try {
            nm.notify(ID, b.build())
        } catch (_: SecurityException) {
            // notifications refusées : la carte et la voix suffisent
        }
    }

    fun cancel(ctx: Context) { ctx.getSystemService(NotificationManager::class.java)?.cancel(ID) }

    /** Téléphone verrouillé : on peut refuser, pas accepter (avant Android 12, les boutons d'une notification marchent sans déverrouiller). */
    fun mayAnswer(ctx: Context, answer: String?): Boolean =
        ctx.getSystemService(KeyguardManager::class.java)?.isDeviceLocked != true || AiAgent.classifyAnswer(answer) == AiAgent.Companion.Answer.NO

}
