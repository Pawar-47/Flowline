package com.flowline.game

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView

/** Palette — the web build's colours plus a deeper game-style surface set. */
object Pal {
    val bg = Color.parseColor("#081220")
    val bgDeep = Color.parseColor("#050D18")
    val topBar = Color.parseColor("#0A1626")
    val rail = Color.parseColor("#091525")
    val glass = Color.parseColor("#0E1E33")
    val glass2 = Color.parseColor("#132A47")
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
    val amber600 = Color.parseColor("#D97706")
    val amber700 = Color.parseColor("#B45309")
    val gold = Color.parseColor("#FDE68A")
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

    val AMBER_GRADIENT = intArrayOf(0xFFFDE68A.toInt(), 0xFFFBBF24.toInt(), 0xFFF59E0B.toInt())
    val LIME_GRADIENT = intArrayOf(0xFFBEF264.toInt(), 0xFFA3E635.toInt(), 0xFF65A30D.toInt())
    val CYAN_GRADIENT = intArrayOf(0xFF7DD3FC.toInt(), 0xFF0EA5E9.toInt(), 0xFF0369A1.toInt())

    /** Mirrors the in-game haptics setting for UI button ticks. */
    var uiHaptics: Boolean = true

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

    fun gradientBg(
        ctx: Context,
        colors: IntArray,
        radiusDp: Float,
        stroke: Int? = null,
        strokeDp: Float = 1.5f,
        horizontal: Boolean = true
    ): GradientDrawable {
        return GradientDrawable(
            if (horizontal) GradientDrawable.Orientation.LEFT_RIGHT else GradientDrawable.Orientation.TOP_BOTTOM,
            colors
        ).apply {
            cornerRadius = dp(ctx, radiusDp).toFloat()
            if (stroke != null) setStroke(kotlin.math.max(1, dp(ctx, strokeDp)), stroke)
        }
    }

    fun ovalBg(ctx: Context, fill: Int, stroke: Int? = null, strokeDp: Float = 1.5f): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != null) setStroke(kotlin.math.max(1, dp(ctx, strokeDp)), stroke)
        }
    }

    /** Follows the system "remove animations" developer/reduced-motion setting. */
    fun motionEnabled(ctx: Context): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                android.animation.ValueAnimator.areAnimatorsEnabled()
            } else {
                android.provider.Settings.Global.getFloat(
                    ctx.contentResolver,
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                ) != 0f
            }
        } catch (e: Exception) {
            true
        }
    }

    /** Tap feedback: tick haptic + springy press scale (game-style button juice). */
    fun attachClick(v: View, onClick: () -> Unit) {
        v.isClickable = true
        v.isFocusable = true
        v.setOnClickListener { view ->
            if (uiHaptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            if (motionEnabled(view.context)) {
                view.animate().cancel()
                view.animate().scaleX(0.93f).scaleY(0.93f).setDuration(70)
                    .withEndAction {
                        view.animate().scaleX(1f).scaleY(1f).setDuration(150)
                            .setInterpolator(OvershootInterpolator(2.4f)).start()
                    }.start()
            }
            onClick()
        }
    }

    /** Glass pill button with icon + label. */
    fun button(
        ctx: Context,
        label: String,
        fill: Int,
        textColor: Int,
        iconRes: Int? = null,
        stroke: Int? = null,
        cornerDp: Float = 24f,
        sizeSp: Float = 13f,
        padH: Float = 16f,
        padV: Float = 12f,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV))
            background = roundedBg(ctx, fill, cornerDp, stroke, 1.5f)
            minimumHeight = dp(ctx, 48f)
        }
        if (iconRes != null) {
            row.addView(icon(ctx, iconRes, sizeSp + 3f, textColor))
            row.addView(spacer(ctx, 7, 0))
        }
        row.addView(text(ctx, label, sizeSp, textColor, Fonts.display(ctx), bold = true))
        attachClick(row, onClick)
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
        button(ctx, label, fill, textColor, iconRes, stroke = border, cornerDp = 20f, sizeSp = 11f, padH = 13f, padV = 9f, onClick = onClick)

    /** Warm amber gradient CTA (the game's primary action). */
    fun primaryButton(
        ctx: Context,
        label: String,
        iconRes: Int? = null,
        colors: IntArray = AMBER_GRADIENT,
        sizeSp: Float = 15f,
        padV: Float = 16f,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 22f), dp(ctx, padV), dp(ctx, 22f), dp(ctx, padV))
            background = gradientBg(ctx, colors, 28f, Color.argb(150, 254, 243, 199), 1.5f)
            elevation = dp(ctx, 6f).toFloat()
            minimumHeight = dp(ctx, 56f)
        }
        if (iconRes != null) {
            row.addView(icon(ctx, iconRes, sizeSp + 3f, Pal.slate950))
            row.addView(spacer(ctx, 8, 0))
        }
        row.addView(text(ctx, label, sizeSp, Pal.slate950, Fonts.display(ctx), bold = true).apply {
            letterSpacing = 0.03f
        })
        attachClick(row, onClick)
        return row
    }

    /** Glass secondary button. */
    fun secondaryButton(
        ctx: Context,
        label: String,
        iconRes: Int? = null,
        sizeSp: Float = 14f,
        padV: Float = 14f,
        onClick: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(ctx, 20f), dp(ctx, padV), dp(ctx, 20f), dp(ctx, padV))
            background = roundedBg(ctx, Color.argb(210, 19, 42, 71), 26f, Color.argb(90, 148, 163, 184), 1.5f)
            minimumHeight = dp(ctx, 52f)
        }
        if (iconRes != null) {
            row.addView(icon(ctx, iconRes, sizeSp + 3f, Pal.slate100))
            row.addView(spacer(ctx, 8, 0))
        }
        row.addView(text(ctx, label, sizeSp, Pal.slate100, Fonts.display(ctx), bold = true))
        attachClick(row, onClick)
        return row
    }

    /** Circular icon button (48dp+ targets) with glow ring. */
    fun circleButton(
        ctx: Context,
        iconRes: Int,
        sizeDp: Float,
        fill: Int,
        tint: Int,
        stroke: Int? = null,
        strokeDp: Float = 1.5f,
        contentDesc: String? = null,
        onClick: () -> Unit
    ): FrameLayout {
        val size = dp(ctx, sizeDp)
        val box = FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = ovalBg(ctx, fill, stroke, strokeDp)
            elevation = dp(ctx, 3f).toFloat()
            contentDescription = contentDesc
        }
        val iv = ImageView(ctx).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        box.addView(iv, FrameLayout.LayoutParams((size * 0.46f).toInt(), (size * 0.46f).toInt(), Gravity.CENTER))
        attachClick(box, onClick)
        return box
    }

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
        if (!motionEnabled(v.context)) {
            v.alpha = 1f
            v.translationY = 0f
            v.scaleX = 1f
            v.scaleY = 1f
            return
        }
        v.alpha = 0f
        v.translationY = dp(v.context, 10f).toFloat()
        v.scaleX = 0.985f
        v.scaleY = 0.985f
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(240)
            .setInterpolator(DecelerateInterpolator()).start()
    }

    /** Springy pop-in for reward elements (stars, badges). */
    fun popIn(v: View, delayMs: Long = 0L) {
        if (!motionEnabled(v.context)) {
            v.alpha = 1f
            v.scaleX = 1f
            v.scaleY = 1f
            return
        }
        v.alpha = 0f
        v.scaleX = 0.2f
        v.scaleY = 0.2f
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delayMs).setDuration(380)
            .setInterpolator(OvershootInterpolator(2.6f)).start()
    }

    fun shake(v: View) {
        if (!motionEnabled(v.context)) return
        val dx = dp(v.context, 6f).toFloat()
        v.animate().cancel()
        v.translationX = 0f
        v.animate().translationX(0f).setDuration(280)
            .setInterpolator(DecelerateInterpolator())
            .withStartAction { v.translationX = dx }
            .setUpdateListener { anim ->
                val f = anim.animatedFraction
                v.translationX = dx * (1f - f) * kotlin.math.cos(f * 18f)
            }
            .withEndAction { v.translationX = 0f }
            .start()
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
