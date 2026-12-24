package com.flowline.game

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView

/** Palette identical to the Tailwind colours used by App.tsx. */
object Pal {
    val bg = Color.parseColor("#081220")
    val topBar = Color.parseColor("#0A1626")
    val rail = Color.parseColor("#091525")
    val card = Color.parseColor("#0B182B")
    val cardAcid = Color.parseColor("#0C1B28")
    val cardTribute = Color.parseColor("#0F2036")
    val dialog = Color.parseColor("#0D1C30")
    val dialogAlt = Color.parseColor("#0C1B2E")
    val dialogBreach = Color.parseColor("#101812")
    val amber = Color.parseColor("#F59E0B")
    val amber200 = Color.parseColor("#FDE68A")
    val amber300 = Color.parseColor("#FCD34D")
    val amber400 = Color.parseColor("#FBBF24")
    val amber500 = Color.parseColor("#F59E0B")
    val lime300 = Color.parseColor("#BEF264")
    val lime400 = Color.parseColor("#A3E635")
    val emerald300 = Color.parseColor("#6EE7B7")
    val emerald400 = Color.parseColor("#34D399")
    val emerald500 = Color.parseColor("#10B981")
    val rose400 = Color.parseColor("#FB7185")
    val rose500 = Color.parseColor("#F43F5E")
    val sky200 = Color.parseColor("#BAE6FD")
    val sky300 = Color.parseColor("#7DD3FC")
    val sky400 = Color.parseColor("#38BDF8")
    val sky500 = Color.parseColor("#0EA5E9")
    val fuchsia300 = Color.parseColor("#F0ABFC")
    val fuchsia400 = Color.parseColor("#E879F9")
    val slate50 = Color.parseColor("#F8FAFC")
    val slate100 = Color.parseColor("#F1F5F9")
    val slate200 = Color.parseColor("#E2E8F0")
    val slate300 = Color.parseColor("#CBD5E1")
    val slate400 = Color.parseColor("#94A3B8")
    val slate500 = Color.parseColor("#64748B")
    val slate600 = Color.parseColor("#475569")
    val slate700 = Color.parseColor("#334155")
    val slate800 = Color.parseColor("#1E293B")
    val slate900 = Color.parseColor("#0F172A")
    val slate950 = Color.parseColor("#020617")
    val slateK = Color.parseColor("#060F1C")
}

object Ui {

    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun widthDp(ctx: Context): Int = ctx.resources.configuration.screenWidthDp

    fun lineParams(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, weight: Float = 0f): LinearLayout.LayoutParams =
        if (weight > 0f) LinearLayout.LayoutParams(w, h, weight) else LinearLayout.LayoutParams(w, h)

    fun text(ctx: Context, s: String, sizeSp: Float, color: Int, tf: Typeface, bold: Boolean = false): TextView {
        return TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            typeface = if (bold) Typeface.create(tf, Typeface.BOLD) else tf
            includeFontPadding = false
        }
    }

    fun icon(ctx: Context, resId: Int, sizeDp: Float, tint: Int): ImageView {
        return ImageView(ctx).apply {
            setImageResource(resId)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
        }
    }

    fun spacer(ctx: Context, wDp: Int, hDp: Int): Space =
        Space(ctx).apply { layoutParams = LinearLayout.LayoutParams(dp(ctx, wDp.toFloat()), dp(ctx, hDp.toFloat())) }

    fun hRow(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun vCol(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun roundedBg(ctx: Context, fill: Int, radiusDp: Float, stroke: Int? = null, strokeDp: Float = 1f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(kotlin.math.max(1, dp(ctx, strokeDp)), stroke)
        }
    }

    /** Pill button with icon + label, mirroring the web's rounded buttons. */
    fun button(
        ctx: Context,
        label: String,
        fill: Int,
        textColor: Int,
        iconRes: Int? = null,
        stroke: Int? = null,
        cornerDp: Float = 8f,
        sizeSp: Float = 13f,
        padH: Float = 16f,
        padV: Float = 11f,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV))
            background = roundedBg(ctx, fill, cornerDp, stroke)
            isClickable = true
            isFocusable = true
        }
        if (iconRes != null) {
            row.addView(icon(ctx, iconRes, sizeSp + 3f, textColor))
            row.addView(spacer(ctx, 7, 0))
        }
        row.addView(text(ctx, label, sizeSp, textColor, Fonts.sans(ctx), bold = true))
        row.setOnClickListener {
            it.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70).withEndAction {
                it.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
            }.start()
            onClick()
        }
        return row
    }

    fun chip(
        ctx: Context,
        label: String,
        border: Int,
        fill: Int,
        textColor: Int,
        iconRes: Int? = null,
        onClick: () -> Unit
    ): LinearLayout =
        button(ctx, label, fill, textColor, iconRes, stroke = border, cornerDp = 8f, sizeSp = 11f, padH = 12f, padV = 8f, onClick = onClick)

    fun starIcon(ctx: Context, filled: Boolean, sizeDp: Float): ImageView {
        return icon(
            ctx,
            if (filled) R.drawable.ic_star_filled else R.drawable.ic_star,
            sizeDp,
            if (filled) Pal.amber400 else Pal.slate700
        )
    }

    fun starRow(ctx: Context, count: Int, sizeDp: Float): LinearLayout {
        val row = hRow(ctx)
        for (s in 1..3) {
            val v = starIcon(ctx, count >= s, sizeDp)
            if (s > 1) v.layoutParams = (v.layoutParams as LinearLayout.LayoutParams).apply { marginStart = dp(ctx, 2f) }
            row.addView(v)
        }
        return row
    }

    fun setStars(row: LinearLayout, count: Int, sizeDp: Float) {
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i) as? ImageView ?: continue
            val filled = count >= i + 1
            v.setImageResource(if (filled) R.drawable.ic_star_filled else R.drawable.ic_star)
            v.imageTintList = ColorStateList.valueOf(if (filled) Pal.amber400 else Pal.slate700)
            v.layoutParams = LinearLayout.LayoutParams(dp(row.context, sizeDp), dp(row.context, sizeDp))
        }
    }

    fun animatePanelIn(v: View) {
        v.alpha = 0f
        v.translationY = dp(v.context, 8f).toFloat()
        v.scaleX = 0.985f
        v.scaleY = 0.985f
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    fun divider(ctx: Context, color: Int = Pal.slate800): View {
        return View(ctx).apply {
            setBackgroundColor(color)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, kotlin.math.max(1, dp(ctx, 1f)))
        }
    }

    fun fmtXp(n: Int): String = String.format(java.util.Locale.US, "%,d", n)

    fun fmtTime(sec: Int): String {
        val m = sec / 60
        val s = sec % 60
        return "$m:${s.toString().padStart(2, '0')}"
    }

    fun label(ctx: Context, s: String, color: Int, sizeSp: Float, bold: Boolean = false): TextView =
        text(ctx, s, sizeSp, color, Fonts.sans(ctx), bold)
}
