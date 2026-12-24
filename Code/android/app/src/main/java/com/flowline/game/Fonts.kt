package com.flowline.game

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

/** Bundled web fonts: Outfit (display), Plus Jakarta Sans (body), JetBrains Mono (numerals). */
object Fonts {
    private var displayTf: Typeface? = null
    private var sansTf: Typeface? = null
    private var monoTf: Typeface? = null

    fun display(context: Context): Typeface {
        displayTf?.let { return it }
        val tf = try {
            ResourcesCompat.getFont(context, R.font.outfit)
        } catch (e: Exception) {
            null
        } ?: Typeface.DEFAULT_BOLD
        displayTf = tf
        return tf
    }

    fun sans(context: Context): Typeface {
        sansTf?.let { return it }
        val tf = try {
            ResourcesCompat.getFont(context, R.font.plus_jakarta_sans)
        } catch (e: Exception) {
            null
        } ?: Typeface.DEFAULT
        sansTf = tf
        return tf
    }

    fun mono(context: Context): Typeface {
        monoTf?.let { return it }
        val tf = try {
            ResourcesCompat.getFont(context, R.font.jetbrains_mono)
        } catch (e: Exception) {
            null
        } ?: Typeface.MONOSPACE
        monoTf = tf
        return tf
    }

    fun bold(context: Context, base: Typeface): Typeface = Typeface.create(base, Typeface.BOLD)
}
