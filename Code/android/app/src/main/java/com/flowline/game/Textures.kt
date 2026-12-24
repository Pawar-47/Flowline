package com.flowline.game

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader

/** Direct port of src/game/textures.ts — procedural surfaces and theme palettes. */
class ProceduralTextures {

    val brushedSteel: Bitmap
    val slateNoise: Bitmap
    val blueprintNoise: Bitmap
    val titaniumNoise: Bitmap
    val hazard: Bitmap

    val metalShader: BitmapShader
    val hazardShader: BitmapShader

    init {
        brushedSteel = buildBrushedSteel()
        slateNoise = buildSlateNoise()
        blueprintNoise = buildBlueprintNoise()
        titaniumNoise = buildTitaniumNoise()
        hazard = buildHazard()
        metalShader = BitmapShader(brushedSteel, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        hazardShader = BitmapShader(hazard, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    private fun argb(alphaFraction: Double, r: Int, g: Int, b: Int): Int {
        val a = (alphaFraction * 255.0).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }

    private fun newCanvas(w: Int, h: Int): Pair<Bitmap, Canvas> {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        return bmp to Canvas(bmp)
    }

    private fun buildBrushedSteel(): Bitmap {
        val (bmp, c) = newCanvas(256, 256)
        val p = Paint()
        val rng = Levels.Mulberry32(7711)
        for (y in 0 until 256) {
            val alpha = rng.next() * 0.09
            val bright = rng.next() > 0.5
            p.color = if (bright) argb(alpha, 255, 255, 255) else argb(alpha * 1.25, 8, 14, 24)
            c.drawRect(0f, y.toFloat(), 256f, (y + 1).toFloat(), p)
            if (rng.next() > 0.65) {
                val start = (rng.next() * 180).toInt()
                val len = 28 + (rng.next() * 72).toInt()
                p.color = argb(rng.next() * 0.14, 255, 255, 255)
                c.drawRect(start.toFloat(), y.toFloat(), (start + len).toFloat(), (y + 1).toFloat(), p)
            }
        }
        return bmp
    }

    private fun buildSlateNoise(): Bitmap {
        val (bmp, c) = newCanvas(256, 256)
        val p = Paint()
        val rng = Levels.Mulberry32(3344)
        p.color = Color.parseColor("#0d1c32")
        c.drawRect(0f, 0f, 256f, 256f, p)
        repeat(6500) {
            val x = rng.next() * 256
            val y = rng.next() * 256
            val a = rng.next() * 0.044
            p.color = if (rng.next() > 0.45) argb(a, 148, 197, 255) else argb(a * 1.7, 0, 0, 0)
            c.drawRect(x.toFloat(), y.toFloat(), (x + 1.5).toFloat(), (y + 1.5).toFloat(), p)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = argb(0.014, 255, 255, 255)
            strokeWidth = 1f
        }
        var i = -256
        while (i < 512) {
            c.drawLine(i.toFloat(), 0f, (i + 256).toFloat(), 256f, line)
            i += 8
        }
        return bmp
    }

    private fun buildBlueprintNoise(): Bitmap {
        val (bmp, c) = newCanvas(256, 256)
        val p = Paint()
        val rng = Levels.Mulberry32(9922)
        p.color = Color.parseColor("#124687")
        c.drawRect(0f, 0f, 256f, 256f, p)
        repeat(6500) {
            val x = rng.next() * 256
            val y = rng.next() * 256
            val a = rng.next() * 0.05
            p.color = if (rng.next() > 0.5) argb(a, 219, 234, 254) else argb(a * 1.3, 7, 25, 52)
            c.drawRect(x.toFloat(), y.toFloat(), (x + 1.5).toFloat(), (y + 1.5).toFloat(), p)
        }
        return bmp
    }

    private fun buildTitaniumNoise(): Bitmap {
        val (bmp, c) = newCanvas(256, 256)
        val p = Paint()
        val rng = Levels.Mulberry32(5566)
        p.color = Color.parseColor("#181c24")
        c.drawRect(0f, 0f, 256f, 256f, p)
        for (y in 0 until 256) {
            p.color = if (rng.next() > 0.5) argb(rng.next() * 0.032, 226, 232, 240)
            else argb(rng.next() * 0.05, 0, 0, 0)
            c.drawRect(0f, y.toFloat(), 256f, (y + 1).toFloat(), p)
        }
        repeat(4200) {
            p.color = argb(rng.next() * 0.025, 255, 255, 255)
            val x = rng.next() * 256
            val y = rng.next() * 256
            c.drawRect(x.toFloat(), y.toFloat(), (x + 2).toFloat(), (y + 1).toFloat(), p)
        }
        return bmp
    }

    private fun buildHazard(): Bitmap {
        val (bmp, c) = newCanvas(24, 24)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#1c1917")
        c.drawRect(0f, 0f, 24f, 24f, p)
        p.color = Color.parseColor("#a3e635")
        val path = Path()
        path.moveTo(-6f, 24f)
        path.lineTo(12f, 0f)
        path.lineTo(20f, 0f)
        path.lineTo(2f, 24f)
        path.close()
        c.drawPath(path, p)
        val path2 = Path()
        path2.moveTo(18f, 24f)
        path2.lineTo(36f, 0f)
        path2.lineTo(44f, 0f)
        path2.lineTo(26f, 24f)
        path2.close()
        c.drawPath(path2, p)
        return bmp
    }
}

class ThemePalette(
    val bgTop: Int,
    val bgBottom: Int,
    val gridLine: Int,
    val gridDot: Int,
    val wellBg: Int,
    val wellRim: Int,
    val spotGlow: Int,
    val chassisEdge: Int
)

object ThemePalettes {
    fun forTheme(theme: SurfaceTheme): ThemePalette = when (theme) {
        SurfaceTheme.BLUEPRINT -> ThemePalette(
            bgTop = Color.parseColor("#144d94"),
            bgBottom = Color.parseColor("#0a2a54"),
            gridLine = Color.argb(31, 219, 234, 254),
            gridDot = Color.argb(77, 186, 230, 253),
            wellBg = Color.argb(128, 6, 24, 52),
            wellRim = Color.argb(64, 147, 197, 253),
            spotGlow = Color.argb(46, 96, 165, 250),
            chassisEdge = Color.argb(71, 147, 197, 253)
        )
        SurfaceTheme.TITANIUM -> ThemePalette(
            bgTop = Color.parseColor("#1f242e"),
            bgBottom = Color.parseColor("#0f1218"),
            gridLine = Color.argb(15, 203, 213, 225),
            gridDot = Color.argb(46, 226, 232, 240),
            wellBg = Color.argb(166, 5, 7, 10),
            wellRim = Color.argb(36, 203, 213, 225),
            spotGlow = Color.argb(23, 251, 191, 36),
            chassisEdge = Color.argb(56, 203, 213, 225)
        )
        SurfaceTheme.VAULT -> ThemePalette(
            bgTop = Color.parseColor("#10243d"),
            bgBottom = Color.parseColor("#061120"),
            gridLine = Color.argb(20, 125, 169, 219),
            gridDot = Color.argb(61, 148, 197, 255),
            wellBg = Color.argb(153, 3, 10, 20),
            wellRim = Color.argb(41, 148, 184, 224),
            spotGlow = Color.argb(31, 56, 189, 248),
            chassisEdge = Color.argb(51, 148, 184, 224)
        )
    }
}
