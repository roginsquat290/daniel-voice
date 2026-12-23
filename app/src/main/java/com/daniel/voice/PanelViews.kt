package com.daniel.voice

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Barre de titre et boutons des écrans Bilan de santé, Internet et Fichiers, qui ne sont pas des [DanielScreen] :
 * le même retour, les mêmes titres et les mêmes boutons que partout ailleurs. Un bouton fait au moins 48 dp de haut,
 * son texte se lit sur son fond et TalkBack l'annonce comme un bouton.
 */
internal object PanelViews {

    private fun Context.dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Retour, titre, sous-titre, et « actualiser » à droite. [busy] : l'actualisation est déjà en cours. */
    fun topBar(
        ctx: Context, title: String, subtitle: String, refresh: String, busy: Boolean = false,
        onBack: () -> Unit, onRefresh: () -> Unit
    ): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(0, ctx.dp(4), 0, ctx.dp(4))
        addView(icon(ctx, R.drawable.ic_arrow_back, "Retour", onBack), LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48)))
        addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(ctx.dp(8), 0, ctx.dp(8), 0)
            addView(TextView(ctx).apply {
                text = title; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)
            })
            addView(TextView(ctx).apply { text = subtitle; textSize = 14f; setTextColor(DanielScreen.LILAC) })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(icon(ctx, R.drawable.ic_refresh, refresh) { if (!busy) onRefresh() }.apply {
            alpha = if (busy) 0.4f else 1f
        }, LinearLayout.LayoutParams(ctx.dp(48), ctx.dp(48)))
    }

    private fun icon(ctx: Context, res: Int, description: String, onClick: () -> Unit) = ImageView(ctx).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = description
        background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), null, round(Color.WHITE, ctx.dp(22)))
        isClickable = true; isFocusable = true
        setOnClickListener { onClick() }
    }

    fun button(ctx: Context, label: String, primary: Boolean, onClick: () -> Unit): TextView = Button(ctx, null, 0).apply {
        text = label; isAllCaps = false; gravity = Gravity.CENTER
        setTextColor(Color.WHITE); textSize = 15f; setTypeface(typeface, Typeface.BOLD)
        minHeight = ctx.dp(48); minimumHeight = ctx.dp(48)
        setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
        background = RippleDrawable(
            ColorStateList.valueOf(0x40FFFFFF),
            if (primary) accent(ctx, 14) else round(DanielScreen.FIELD, ctx.dp(14)).apply { setStroke(ctx.dp(1), DanielScreen.STROKE) },
            null
        )
        isFocusable = true
        setOnClickListener { onClick() }
    }

    /** Le dégradé des boutons principaux et des onglets choisis : le texte blanc y reste lisible. */
    fun accent(ctx: Context, radius: Int) =
        GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(DanielScreen.INDIGO, DanielScreen.BLUE)).apply { cornerRadius = ctx.dp(radius).toFloat() }

    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }
}
