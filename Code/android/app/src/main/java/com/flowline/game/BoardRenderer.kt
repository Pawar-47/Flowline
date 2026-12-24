package com.flowline.game

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class BoardLayout(
    val width: Float,
    val height: Float,
    val cellSize: Float,
    val gridX: Float,
    val gridY: Float,
    val gridW: Float,
    val gridH: Float,
    val topManifoldY: Float,
    val botManifoldY: Float,
    val manifoldH: Float,
    val reservoirTopY: Float
)

fun computeBoardLayout(width: Float, height: Float, rows: Int, cols: Int): BoardLayout {
    val padX = max(18f, min(48f, width * 0.055f))
    val topSpace = max(46f, min(72f, height * 0.1f))
    val botSpace = max(66f, min(100f, height * 0.14f))

    val availW = max(160f, width - padX * 2f)
    val availH = max(180f, height - topSpace - botSpace)

    val cellSize = floor(min(min(availW / cols, availH / rows), 88f))
    val gridW = cellSize * cols
    val gridH = cellSize * rows

    val gridX = floor((width - gridW) / 2f)
    val gridY = floor(topSpace + (availH - gridH) / 2f)
    val manifoldH = max(18f, min(28f, cellSize * 0.4f))

    return BoardLayout(
        width, height, cellSize, gridX, gridY, gridW, gridH,
        gridY - manifoldH * 0.72f,
        gridY + gridH + manifoldH * 0.72f,
        manifoldH,
        gridY + gridH + manifoldH * 1.48f
    )
}

class RenderState(
    val level: LevelBlueprint,
    val tiles: Array<Array<Tile>>,
    val sim: SimulationResult,
    val anims: Array<Array<TileAnimState>>,
    val particles: List<Particle>,
    val popups: List<FloatingPopup>,
    val hoveredCell: Pair<Int, Int>?,
    val focusedCell: Pair<Int, Int>?,
    val hintCell: HintCell?,
    val theme: SurfaceTheme,
    val timeSec: Float,
    val reducedMotion: Boolean,
    val valveAngles: FloatArray,
    val drainValveAngles: FloatArray,
    val waterFillProgress: Float,
    val victoryFlash: Float,
    val shakeX: Float,
    val shakeY: Float,
    val acidAlertFlash: Float
)

private class FluidTone(val core: Int, val edge: Int, val hi: Int, val bubble: Int, val glow: Int)

/** Direct port of src/game/renderer.ts to Android Canvas (all coordinates in dp-like units). */
class BoardRenderer(private val textures: ProceduralTextures) {

    var monoTypeface: Typeface = Typeface.MONOSPACE
    var displayTypeface: Typeface = Typeface.DEFAULT_BOLD

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val pp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pat = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val toneWater = FluidTone(
        0xFF38BDF8.toInt(), 0xFF0369A1.toInt(), 0xFFE0F2FE.toInt(),
        Color.argb(224, 224, 242, 254), Color.argb(115, 56, 189, 248)
    )
    private val toneAmber = FluidTone(
        0xFFFBBF24.toInt(), 0xFFB45309.toInt(), 0xFFFEF3C7.toInt(),
        Color.argb(224, 254, 243, 199), Color.argb(115, 245, 158, 11)
    )
    private val toneMixed = FluidTone(
        0xFFE879F9.toInt(), 0xFF86198F.toInt(), 0xFFFAE8FF.toInt(),
        Color.argb(224, 250, 232, 255), Color.argb(140, 232, 121, 249)
    )
    /** Fluid that has been tainted by the acid back-flood. */
    private val toneAcid = FluidTone(
        0xFFA3E635.toInt(), 0xFF3F6212.toInt(), 0xFFECFCCB.toInt(),
        Color.argb(224, 247, 254, 231), Color.argb(140, 163, 230, 53)
    )

    private fun toneOf(f: CellFluid): FluidTone = when (f) {
        CellFluid.AMBER -> toneAmber
        CellFluid.MIXED -> toneMixed
        else -> toneWater
    }

    private fun fluidOf(f: FluidType): CellFluid =
        if (f == FluidType.WATER) CellFluid.WATER else CellFluid.AMBER

    private fun centeredText(canvas: Canvas, text: String, x: Float, y: Float, paint: Paint) {
        val baseline = y - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(text, x, baseline, paint)
    }

    private fun roundPath(x: Float, y: Float, w: Float, h: Float, r: Float): Path {
        val rad = min(r, min(w / 2f, h / 2f))
        val path = Path()
        path.addRoundRect(x, y, x + w, y + h, rad, rad, Path.Direction.CW)
        return path
    }

    private fun drawRoundedRect(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, paint: Paint) {
        val rad = min(r, min(w / 2f, h / 2f))
        canvas.drawRoundRect(x, y, x + w, y + h, rad, rad, paint)
    }

    // ------------------------------------------------------------------ flanges & cylinders

    private fun flangeStops(variant: String): Pair<IntArray, FloatArray> = when (variant) {
        "iron" -> intArrayOf(0xFF0F172A.toInt(), 0xFF475569.toInt(), 0xFF64748B.toInt(), 0xFF334155.toInt(), 0xFF090D16.toInt()) to
            floatArrayOf(0f, 0.28f, 0.5f, 0.75f, 1f)
        "titanium" -> intArrayOf(0xFF1E293B.toInt(), 0xFF64748B.toInt(), 0xFFE2E8F0.toInt(), 0xFF475569.toInt(), 0xFF0F172A.toInt()) to
            floatArrayOf(0f, 0.24f, 0.46f, 0.72f, 1f)
        "chrome" -> intArrayOf(0xFF0369A1.toInt(), 0xFF7DD3FC.toInt(), 0xFFF0F9FF.toInt(), 0xFF38BDF8.toInt(), 0xFF0C4A6E.toInt()) to
            floatArrayOf(0f, 0.25f, 0.5f, 0.78f, 1f)
        "copper" -> intArrayOf(0xFF7C2D12.toInt(), 0xFFFB923C.toInt(), 0xFFFED7AA.toInt(), 0xFFEA580C.toInt(), 0xFF431407.toInt()) to
            floatArrayOf(0f, 0.25f, 0.5f, 0.78f, 1f)
        "emerald" -> intArrayOf(0xFF065F46.toInt(), 0xFF34D399.toInt(), 0xFFA7F3D0.toInt(), 0xFF10B981.toInt(), 0xFF064E3B.toInt()) to
            floatArrayOf(0f, 0.3f, 0.5f, 0.78f, 1f)
        else -> intArrayOf(0xFF78350F.toInt(), 0xFFF59E0B.toInt(), 0xFFFEF08A.toInt(), 0xFFD97706.toInt(), 0xFF451A03.toInt()) to
            floatArrayOf(0f, 0.24f, 0.45f, 0.74f, 1f)
    }

    private fun drawFlange(
        canvas: Canvas,
        x: Float,
        y: Float,
        length: Float,
        thickness: Float,
        horizontal: Boolean,
        variant: String
    ) {
        canvas.save()
        canvas.translate(x, y)
        if (!horizontal) canvas.rotate(90f)

        val (colors, stops) = flangeStops(variant)
        p.shader = LinearGradient(-length / 2f, 0f, length / 2f, 0f, colors, stops, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        p.alpha = 255
        drawRoundedRect(canvas, -length / 2f, -thickness / 2f, length, thickness, thickness * 0.34f, p)
        p.shader = null

        sp.shader = null
        sp.pathEffect = null
        sp.strokeCap = Paint.Cap.BUTT
        sp.color = Color.argb(87, 255, 255, 255)
        sp.strokeWidth = 0.9f
        canvas.drawLine(-length / 2f + 2f, -thickness / 2f + 1f, length / 2f - 2f, -thickness / 2f + 1f, sp)

        sp.color = Color.argb(122, 0, 0, 0)
        sp.strokeWidth = 1f
        canvas.drawLine(-length / 2f + 2f, thickness / 2f - 0.5f, length / 2f - 2f, thickness / 2f - 0.5f, sp)

        val boltOffsets =
            if (variant == "iron" || variant == "titanium") floatArrayOf(-0.36f, -0.12f, 0.12f, 0.36f)
            else floatArrayOf(-0.32f, 0.32f)
        val boltR = max(1.25f, thickness * 0.22f)
        p.style = Paint.Style.FILL
        for (frac in boltOffsets) {
            val bx = frac * length
            p.color = Color.argb(191, 15, 23, 42)
            canvas.drawCircle(bx, 0.5f, boltR + 0.45f, p)
            p.color = when (variant) {
                "iron" -> 0xFF94A3B8.toInt()
                "chrome" -> 0xFFE0F2FE.toInt()
                else -> 0xFFFEF3C7.toInt()
            }
            canvas.drawCircle(bx - 0.3f, -0.25f, boltR * 0.65f, p)
        }
        canvas.restore()
    }

    private fun cylinderColors(style: String): Pair<IntArray, FloatArray> = when (style) {
        "iron" -> intArrayOf(0xFF1E293B.toInt(), 0xFF475569.toInt(), 0xFF94A3B8.toInt(), 0xFF334155.toInt(), 0xFF0F172A.toInt()) to
            floatArrayOf(0f, 0.28f, 0.45f, 0.76f, 1f)
        "titanium" -> intArrayOf(
            0xFF272F3D.toInt(), 0xFF6B7A90.toInt(), 0xFFE2E8F0.toInt(),
            0xFF475569.toInt(), 0xFF1E293B.toInt(), 0xFF0F141C.toInt()
        ) to floatArrayOf(0f, 0.22f, 0.39f, 0.62f, 0.88f, 1f)
        else -> intArrayOf(
            0xFF475569.toInt(), 0xFFCBD5E1.toInt(), 0xFFFFFFFF.toInt(),
            0xFF94A3B8.toInt(), 0xFF475569.toInt(), 0xFF1E293B.toInt()
        ) to floatArrayOf(0f, 0.2f, 0.36f, 0.58f, 0.84f, 1f)
    }

    private fun drawSteelCylinder(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        radius: Float,
        style: String = "steel",
        withPattern: Boolean = true
    ) {
        val dx = x2 - x1
        val dy = y2 - y1
        val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        if (len < 0.5f) return

        val nx = -dy / len
        val ny = dx / len
        val (colors, stops) = cylinderColors(style)
        sp.shader = LinearGradient(
            x1 + nx * radius, y1 + ny * radius,
            x1 - nx * radius, y1 - ny * radius,
            colors, stops, Shader.TileMode.CLAMP
        )
        sp.pathEffect = null
        sp.strokeCap = Paint.Cap.BUTT
        sp.strokeWidth = radius * 2f
        canvas.drawLine(x1, y1, x2, y2, sp)
        sp.shader = null

        if (withPattern) {
            pat.shader = textures.metalShader
            pat.alpha = ((if (style == "titanium") 0.36f else 0.28f) * 255).toInt()
            pat.strokeWidth = radius * 2f
            pat.strokeCap = Paint.Cap.BUTT
            pat.pathEffect = null
            canvas.drawLine(x1, y1, x2, y2, pat)
            pat.alpha = 255
            pat.shader = null
        }
    }

    private fun drawFluidChannelSegment(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        radius: Float,
        fluid: CellFluid,
        timeSec: Float,
        phaseOffset: Float,
        reducedMotion: Boolean,
        acidTainted: Boolean = false
    ) {
        sp.shader = null
        sp.pathEffect = null
        sp.strokeCap = Paint.Cap.ROUND
        sp.color = Color.argb(214, 5, 14, 26)
        sp.strokeWidth = radius * 2f
        canvas.drawLine(x1, y1, x2, y2, sp)

        if (fluid != CellFluid.NONE) {
            val fc = if (acidTainted) toneAcid else toneOf(fluid)
            val grad = LinearGradient(
                x1, y1 - radius, x1, y1 + radius,
                intArrayOf(fc.edge, fc.core, fc.hi, fc.core, fc.edge),
                floatArrayOf(0f, 0.36f, 0.56f, 0.84f, 1f),
                Shader.TileMode.CLAMP
            )
            // soft glow replacing canvas shadowBlur
            sp.color = fc.glow
            sp.strokeWidth = radius * 2.5f
            canvas.drawLine(x1, y1, x2, y2, sp)

            sp.shader = grad
            sp.strokeWidth = radius * 1.7f
            canvas.drawLine(x1, y1, x2, y2, sp)
            sp.shader = null

            if (!reducedMotion) {
                sp.color = fc.bubble
                sp.strokeWidth = max(1.5f, radius * 0.54f)
                sp.pathEffect = DashPathEffect(
                    floatArrayOf(radius * 1.2f, radius * 2.1f),
                    -(timeSec * 38f + phaseOffset * 11f)
                )
                canvas.drawLine(x1, y1, x2, y2, sp)
                sp.pathEffect = null
            }
        }

        sp.color = Color.argb(87, 255, 255, 255)
        sp.strokeWidth = max(1f, radius * 0.34f)
        canvas.drawLine(
            x1 - radius * 0.14f, y1 - radius * 0.44f,
            x2 - radius * 0.14f, y2 - radius * 0.44f,
            sp
        )
    }

    // ------------------------------------------------------------------ acid vat

    private fun drawAcidVat(
        canvas: Canvas,
        x: Float,
        y: Float,
        cellSize: Float,
        r: Int,
        c: Int,
        timeSec: Float,
        reducedMotion: Boolean
    ) {
        val pad = max(3f, cellSize * 0.06f)
        val wx = x + pad
        val wy = y + pad
        val ww = cellSize - pad * 2f
        val wh = cellSize - pad * 2f
        val rad = max(7f, cellSize * 0.16f)

        canvas.save()

        // outer toxic glow
        p.style = Paint.Style.FILL
        p.shader = null
        p.color = Color.argb(54, 132, 204, 22)
        drawRoundedRect(canvas, wx - 3f, wy - 3f, ww + 6f, wh + 6f, rad + 3f, p)
        p.color = Color.argb(46, 132, 204, 22)
        drawRoundedRect(canvas, wx - 6f, wy - 6f, ww + 12f, wh + 12f, rad + 6f, p)

        pp.shader = textures.hazardShader
        pp.alpha = 255
        drawRoundedRect(canvas, wx, wy, ww, wh, rad, pp)
        pp.shader = null

        sp.shader = null
        sp.pathEffect = null
        sp.color = Color.argb(133, 217, 249, 157)
        sp.strokeWidth = 1.4f
        sp.strokeCap = Paint.Cap.ROUND
        drawRoundedRect(canvas, wx, wy, ww, wh, rad, sp)

        val rim = max(4.5f, cellSize * 0.1f)
        val ix = wx + rim
        val iy = wy + rim
        val iw = ww - rim * 2f
        val ih = wh - rim * 2f
        val basinRad = max(4f, rad * 0.6f)

        val acidPulse = if (reducedMotion) 0f else sin(timeSec * 3.1f + r * 1.7f + c * 2.3f) * 0.08f
        p.shader = RadialGradient(
            ix + iw * 0.48f, iy + ih * 0.46f, iw * 0.72f,
            intArrayOf(0xFFECFCCB.toInt(), 0xFFA3E635.toInt(), 0xFF4D7C0F.toInt(), 0xFF1A2E05.toInt()),
            floatArrayOf(0f, (0.28f + acidPulse * 0.3f).coerceIn(0.01f, 0.98f), 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        drawRoundedRect(canvas, ix, iy, iw, ih, basinRad, p)
        p.shader = null

        // clipped bubbling caustic details
        canvas.save()
        canvas.clipPath(roundPath(ix, iy, iw, ih, basinRad))

        val cx = ix + iw / 2f
        val cy = iy + ih / 2f
        val tr = iw * 0.28f
        sp.color = Color.argb(140, 26, 46, 5)
        sp.strokeWidth = 2.2f
        val tri = Path()
        tri.moveTo(cx, cy - tr * 0.9f)
        tri.lineTo(cx + tr, cy + tr * 0.75f)
        tri.lineTo(cx - tr, cy + tr * 0.75f)
        tri.close()
        canvas.drawPath(tri, sp)

        tp.typeface = displayTypeface
        tp.textSize = max(9f, tr * 1.1f)
        tp.textAlign = Paint.Align.CENTER
        tp.color = Color.argb(153, 26, 46, 5)
        centeredText(canvas, "!", cx, cy + tr * 0.22f, tp)

        for (i in 0 until 4) {
            val phase = ((timeSec * (0.7f + i * 0.18f) + r * 1.9f + c * 3.1f + i * 0.61f) % 1f + 1f) % 1f
            val bx = ix + iw * (0.2f + (((i * 0.27f) + (r + c) * 0.11f) % 0.62f))
            val by = iy + ih * (0.85f - phase * 0.68f)
            val br = (2f + (i % 2) * 1.4f) * sin(phase * Math.PI).toFloat()
            if (br > 0.4f) {
                p.shader = null
                p.color = Color.argb(184, 236, 252, 203)
                canvas.drawCircle(bx, by, br, p)
                sp.color = Color.argb(217, 255, 255, 255)
                sp.strokeWidth = 0.7f
                canvas.drawCircle(bx, by, br, sp)
            }
        }
        canvas.restore()

        sp.color = Color.argb(140, 0, 0, 0)
        sp.strokeWidth = 2f
        drawRoundedRect(canvas, ix, iy, iw, ih, basinRad, sp)

        canvas.restore()
    }

    // ------------------------------------------------------------------ handwheel valve

    private fun drawHandwheelValve(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        angle: Float,
        fluid: FluidType,
        connected: Boolean,
        wrongFluid: Boolean,
        decoy: Boolean
    ) {
        canvas.save()
        canvas.translate(x, y)
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(128, 0, 0, 0)
        canvas.drawCircle(2f, 3f, radius * 1.04f, p)

        if (decoy) {
            p.shader = RadialGradient(
                0f, 0f, radius,
                intArrayOf(0xFF64748B.toInt(), 0xFF334155.toInt(), 0xFF0F172A.toInt()),
                floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, radius * 0.92f, p)
            p.shader = null
            sp.shader = null
            sp.pathEffect = null
            sp.strokeCap = Paint.Cap.ROUND
            sp.color = 0xFF94A3B8.toInt()
            sp.strokeWidth = 1.5f
            canvas.drawCircle(0f, 0f, radius * 0.92f, sp)
            sp.color = 0xFF0F172A.toInt()
            sp.strokeWidth = 2.6f
            val xPath = Path()
            xPath.moveTo(-radius * 0.45f, -radius * 0.45f)
            xPath.lineTo(radius * 0.45f, radius * 0.45f)
            xPath.moveTo(radius * 0.45f, -radius * 0.45f)
            xPath.lineTo(-radius * 0.45f, radius * 0.45f)
            canvas.drawPath(xPath, sp)
            canvas.restore()
            return
        }

        sp.shader = null
        sp.pathEffect = null
        if (connected) {
            sp.color = if (fluid == FluidType.AMBER) Color.argb(217, 251, 191, 36) else Color.argb(230, 52, 211, 153)
            sp.strokeWidth = 2.8f
            canvas.drawCircle(0f, 0f, radius * 1.24f, sp)
        } else if (wrongFluid) {
            sp.color = Color.argb(242, 244, 63, 94)
            sp.strokeWidth = 3f
            canvas.drawCircle(0f, 0f, radius * 1.24f, sp)
        }

        canvas.rotate(angle)
        val rimOuter = if (fluid == FluidType.AMBER) 0xFFB45309.toInt() else 0xFF991B1B.toInt()
        val rimMid = if (fluid == FluidType.AMBER) 0xFFF59E0B.toInt() else 0xFFEF4444.toInt()
        val rimHi = if (fluid == FluidType.AMBER) 0xFFFEF08A.toInt() else 0xFFFCA5A5.toInt()

        sp.color = rimOuter
        sp.strokeWidth = max(2.6f, radius * 0.28f)
        sp.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 6) {
            val a = i * Math.PI / 3.0
            canvas.drawLine(0f, 0f, (cos(a) * radius * 0.85).toFloat(), (sin(a) * radius * 0.85).toFloat(), sp)
        }
        sp.color = rimMid
        sp.strokeWidth = max(1.4f, radius * 0.14f)
        for (i in 0 until 6) {
            val a = i * Math.PI / 3.0
            canvas.drawLine(0f, 0f, (cos(a) * radius * 0.82).toFloat(), (sin(a) * radius * 0.82).toFloat(), sp)
        }

        sp.color = rimOuter
        sp.strokeWidth = max(3.6f, radius * 0.34f)
        canvas.drawCircle(0f, 0f, radius * 0.88f, sp)

        sp.color = rimMid
        sp.strokeWidth = max(1.8f, radius * 0.18f)
        canvas.drawCircle(0f, 0f, radius * 0.90f, sp)

        sp.color = rimHi
        sp.strokeWidth = 1.25f
        val r91 = radius * 0.91f
        canvas.drawArc(-r91, -r91, r91, r91, -147.6f, 100.8f, false, sp)

        p.shader = null
        p.style = Paint.Style.FILL
        p.color = 0xFFD97706.toInt()
        canvas.drawCircle(0f, 0f, radius * 0.32f, p)
        p.color = 0xFFFEF08A.toInt()
        canvas.drawCircle(-radius * 0.08f, -radius * 0.08f, radius * 0.14f, p)
        canvas.restore()
    }

    // ------------------------------------------------------------------ manifolds

    private fun drawManifolds(canvas: Canvas, layout: BoardLayout, state: RenderState) {
        val width = layout.width
        val gridX = layout.gridX
        val cellSize = layout.cellSize
        val topY = layout.topManifoldY
        val botY = layout.botManifoldY
        val manifoldH = layout.manifoldH
        val gridY = layout.gridY
        val gridH = layout.gridH
        val level = state.level
        val sim = state.sim

        // soft drop shadow under the top manifold
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(90, 0, 0, 0)
        canvas.drawRect(0f, topY + manifoldH * 0.25f, width, topY + manifoldH * 0.72f, p)
        drawSteelCylinder(canvas, 0f, topY, width, topY, manifoldH * 0.56f, "steel")

        if (level.sources.isNotEmpty()) {
            val fc = toneOf(fluidOf(level.sources[0].fluid))
            p.color = Color.argb(148, 7, 17, 30)
            canvas.drawRect(0f, topY - 2.5f, width, topY + 2.5f, p)
            p.color = fc.core
            p.alpha = 178
            canvas.drawRect(0f, topY - 1.6f, width, topY + 1.6f, p)
            p.alpha = 255
        }

        val leftCollarX = max(20f, gridX - cellSize * 0.18f)
        val rightCollarX = min(width - 20f, gridX + layout.gridW + cellSize * 0.18f)
        drawFlange(canvas, leftCollarX, topY, 10f, manifoldH * 1.48f, false, "brass")
        drawFlange(canvas, rightCollarX, topY, 10f, manifoldH * 1.48f, false, "brass")

        level.sources.forEachIndexed { i, src ->
            val cx = gridX + (src.col + 0.5f) * cellSize
            val connected = sim.sourceConnected.getOrElse(i) { false }
            val pipeR = cellSize * 0.22f

            drawSteelCylinder(canvas, cx, topY, cx, gridY + 2f, pipeR, "steel")
            drawFluidChannelSegment(
                canvas, cx, topY + manifoldH * 0.2f, cx, gridY + 1f, pipeR * 0.34f,
                if (connected) fluidOf(src.fluid) else CellFluid.NONE,
                state.timeSec, 0f, state.reducedMotion
            )
            drawFlange(canvas, cx, gridY - 2f, pipeR * 2.55f, max(6f, cellSize * 0.12f), true, "brass")
            drawHandwheelValve(
                canvas, cx, topY, manifoldH * 0.72f, state.valveAngles.getOrElse(i) { 0f },
                src.fluid, connected, false, false
            )
        }

        p.color = Color.argb(90, 0, 0, 0)
        canvas.drawRect(0f, botY + manifoldH * 0.2f, width, botY + manifoldH * 0.72f, p)
        drawSteelCylinder(canvas, 0f, botY, width, botY, manifoldH * 0.56f, "steel")

        drawFlange(canvas, leftCollarX, botY, 10f, manifoldH * 1.48f, false, "brass")
        drawFlange(canvas, rightCollarX, botY, 10f, manifoldH * 1.48f, false, "brass")

        sim.drainStatus.forEachIndexed { i, ds ->
            val cx = gridX + (ds.col + 0.5f) * cellSize
            val pipeR = cellSize * 0.22f

            if (!ds.decoy) {
                drawSteelCylinder(canvas, cx, gridY + gridH - 2f, cx, botY, pipeR, "steel")
                drawFluidChannelSegment(
                    canvas, cx, gridY + gridH - 1f, cx, botY - manifoldH * 0.18f, pipeR * 0.34f,
                    if (ds.connected) fluidOf(ds.fluid) else if (ds.wrongFluid) CellFluid.MIXED else CellFluid.NONE,
                    state.timeSec, sim.maxDist.toFloat(), state.reducedMotion
                )
                drawFlange(
                    canvas, cx, gridY + gridH + 2f, pipeR * 2.55f, max(6f, cellSize * 0.12f), true,
                    if (ds.connected) "emerald" else "brass"
                )
            }

            drawSteelCylinder(canvas, cx, botY, cx, botY + manifoldH * 0.72f, pipeR * 0.9f, "steel")
            drawFlange(
                canvas, cx, botY + manifoldH * 0.68f, pipeR * 2.25f, max(5f, cellSize * 0.095f), true,
                if (ds.connected) "emerald" else "brass"
            )

            if (ds.connected && !ds.decoy) {
                val fc = toneOf(fluidOf(ds.fluid))
                val streamTop = botY + manifoldH * 0.74f
                val streamW = pipeR * (1.12f + sin(state.timeSec * 15f + i) * 0.12f)
                p.shader = LinearGradient(
                    cx - streamW, 0f, cx + streamW, 0f,
                    intArrayOf(fc.edge, fc.hi, fc.edge),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
                )
                p.style = Paint.Style.FILL
                p.alpha = 224
                canvas.drawRect(cx - streamW / 2f, streamTop, cx + streamW / 2f, layout.height, p)
                p.shader = null
                p.alpha = 255
            }

            drawHandwheelValve(
                canvas, cx, botY, manifoldH * 0.72f, state.drainValveAngles.getOrElse(i) { 0f },
                ds.fluid, ds.connected, ds.wrongFluid, ds.decoy
            )

            if (!ds.decoy && level.sources.any { it.fluid == FluidType.AMBER }) {
                tp.typeface = monoTypeface
                tp.textSize = max(9f, cellSize * 0.16f)
                tp.textAlign = Paint.Align.CENTER
                tp.color = when {
                    ds.connected -> 0xFF6EE7B7.toInt()
                    ds.fluid == FluidType.AMBER -> 0xFFFDE68A.toInt()
                    else -> 0xFFBAE6FD.toInt()
                }
                centeredText(
                    canvas,
                    if (ds.fluid == FluidType.AMBER) "OIL" else "H2O",
                    cx, botY + manifoldH * 1.16f, tp
                )
            }
        }
    }

    // ------------------------------------------------------------------ diverter tile

    private fun dirPoint(d: Int, half: Float): Pair<Float, Float> = when (d) {
        DIR_N -> 0f to -half
        DIR_S -> 0f to half
        DIR_E -> half to 0f
        else -> -half to 0f
    }

    private fun drawDiverterTile(
        canvas: Canvas,
        tile: Tile,
        info: CellFlowInfo,
        anim: TileAnimState,
        cx: Float,
        cy: Float,
        cellSize: Float,
        timeSec: Float,
        reducedMotion: Boolean
    ) {
        val half = cellSize / 2f
        val pipeR = cellSize * 0.21f
        val glassR = pipeR * 0.34f
        val flangeLen = pipeR * 2.45f
        val flangeThick = max(6f, cellSize * 0.12f)
        val flangePos = half - flangeThick * 0.56f
        val pairs = PipeLogic.getDiverterPairs(tile.inverted)
        val flipScale = cos(anim.flipAnim * Math.PI.toFloat())

        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(abs(flipScale) * 0.92f + 0.08f, 1f + anim.bounce * 0.07f)

        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(112, 0, 0, 0)
        canvas.drawCircle(3f, 5f, cellSize * 0.43f, p)

        val mat = if (tile.reinforced) "titanium" else "steel"
        drawSteelCylinder(canvas, 0f, -half, 0f, half, pipeR, mat)
        drawSteelCylinder(canvas, -half, 0f, half, 0f, pipeR, mat)

        val hr = cellSize * 0.41f
        p.shader = RadialGradient(
            -hr * 0.3f, -hr * 0.3f, hr,
            intArrayOf(0xFFF0F9FF.toInt(), 0xFF64748B.toInt(), 0xFF1E293B.toInt()),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(0f, 0f, hr, p)
        p.shader = null
        sp.shader = null
        sp.pathEffect = null
        sp.color = 0xFF7DD3FC.toInt()
        sp.strokeWidth = 2f
        canvas.drawCircle(0f, 0f, hr, sp)

        p.color = 0xFF071220.toInt()
        canvas.drawCircle(0f, 0f, hr * 0.84f, p)

        fun drawArcChannel(pair: Pair<Int, Int>, fluid: CellFluid) {
            val (x1, y1) = dirPoint(pair.first, half)
            val (x2, y2) = dirPoint(pair.second, half)
            canvas.save()
            sp.strokeCap = Paint.Cap.ROUND
            sp.pathEffect = null
            val path = Path()
            path.moveTo(x1 * 0.78f, y1 * 0.78f)
            path.quadTo(0f, 0f, x2 * 0.78f, y2 * 0.78f)

            if (fluid != CellFluid.NONE) {
                val fc = if (info.corroded) toneAcid else toneOf(fluid)
                sp.color = fc.glow
                sp.strokeWidth = glassR * 2.1f + 5f
                canvas.drawPath(path, sp)
                sp.color = fc.core
            } else {
                sp.color = Color.argb(115, 100, 116, 139)
            }
            sp.strokeWidth = glassR * 2.1f
            canvas.drawPath(path, sp)

            if (fluid != CellFluid.NONE && !reducedMotion) {
                val fc = if (info.corroded) toneAcid else toneOf(fluid)
                sp.color = fc.hi
                sp.strokeWidth = max(1.4f, glassR * 0.52f)
                sp.pathEffect = DashPathEffect(floatArrayOf(4f, 7f), -timeSec * 30f)
                canvas.drawPath(path, sp)
                sp.pathEffect = null
            }
            canvas.restore()
        }

        drawArcChannel(pairs.a, info.fluid)
        drawArcChannel(pairs.b, info.ewFluid ?: CellFluid.NONE)

        // metallic diagonal baffle wall
        canvas.save()
        canvas.rotate(if (tile.inverted) 45f else -45f)
        val bw = hr * 1.56f
        val bh = max(5f, cellSize * 0.09f)
        p.shader = LinearGradient(
            0f, -bh / 2f, 0f, bh / 2f,
            intArrayOf(0xFFF0F9FF.toInt(), 0xFF38BDF8.toInt(), 0xFF0C4A6E.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        p.style = Paint.Style.FILL
        drawRoundedRect(canvas, -bw / 2f, -bh / 2f, bw, bh, bh / 2f, p)
        p.shader = null
        canvas.restore()

        // chrome flip badge
        p.color = 0xFF0C4A6E.toInt()
        canvas.drawCircle(0f, 0f, cellSize * 0.125f, p)
        sp.color = 0xFFBAE6FD.toInt()
        sp.strokeWidth = 1.4f
        canvas.drawCircle(0f, 0f, cellSize * 0.125f, sp)
        tp.typeface = monoTypeface
        tp.textSize = max(8f, cellSize * 0.15f)
        tp.textAlign = Paint.Align.CENTER
        tp.color = 0xFFE0F2FE.toInt()
        centeredText(canvas, "⇄", 0f, 0.5f, tp)

        val fv = if (tile.reinforced) "titanium" else "chrome"
        drawFlange(canvas, 0f, -flangePos, flangeLen, flangeThick, true, fv)
        drawFlange(canvas, 0f, flangePos, flangeLen, flangeThick, true, fv)
        drawFlange(canvas, flangePos, 0f, flangeLen, flangeThick, false, fv)
        drawFlange(canvas, -flangePos, 0f, flangeLen, flangeThick, false, fv)
        canvas.restore()
        if (info.corroded) drawCorrosionWash(canvas, cx, cy, cellSize, timeSec, reducedMotion)
    }

    /** Acid-eaten overlay: lime wash, etched bubbles and a pulsing dashed rim. */
    private fun drawCorrosionWash(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        cellSize: Float,
        timeSec: Float,
        reducedMotion: Boolean
    ) {
        val half = cellSize / 2f
        canvas.save()
        canvas.translate(cx, cy)
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(46, 132, 204, 22)
        drawRoundedRect(canvas, -half + 2.5f, -half + 2.5f, cellSize - 5f, cellSize - 5f, 9f, p)

        p.color = Color.argb(128, 190, 242, 100)
        val r = cellSize
        canvas.drawCircle(-r * 0.16f, -r * 0.10f, max(1.6f, r * 0.055f), p)
        canvas.drawCircle(r * 0.14f, r * 0.16f, max(1.4f, r * 0.045f), p)
        canvas.drawCircle(r * 0.18f, -r * 0.18f, max(1.2f, r * 0.035f), p)
        canvas.drawCircle(-r * 0.20f, r * 0.15f, max(1.2f, r * 0.03f), p)

        sp.shader = null
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeWidth = max(1.4f, cellSize * 0.035f)
        sp.color = Color.argb(205, 163, 230, 53)
        sp.pathEffect = DashPathEffect(
            floatArrayOf(cellSize * 0.14f, cellSize * 0.10f),
            if (reducedMotion) 0f else -timeSec * 16f
        )
        val path = Path()
        val rr = max(6f, cellSize * 0.11f)
        path.addRoundRect(-half + 3f, -half + 3f, half - 3f, half - 3f, rr, rr, Path.Direction.CW)
        canvas.drawPath(path, sp)
        sp.pathEffect = null
        canvas.restore()
    }

    // ------------------------------------------------------------------ pipe tile

    private fun drawPipeTile(
        canvas: Canvas,
        tile: Tile,
        flow: CellFlowInfo,
        anim: TileAnimState,
        cx: Float,
        cy: Float,
        cellSize: Float,
        timeSec: Float,
        reducedMotion: Boolean,
        fluidDist: Float
    ) {
        if (tile.kind == PipeKind.DIVERTER) {
            drawDiverterTile(canvas, tile, flow, anim, cx, cy, cellSize, timeSec, reducedMotion)
            if (flow.corroded) drawCorrosionWash(canvas, cx, cy, cellSize, timeSec, reducedMotion)
            return
        }

        val half = cellSize / 2f
        val pipeR = cellSize * 0.22f
        val glassR = pipeR * 0.34f
        val flangeLen = pipeR * 2.55f
        val flangeThick = max(6f, cellSize * 0.125f)
        val flangePos = half - flangeThick * 0.56f
        val isLocked = tile.locked && tile.kind != PipeKind.BRIDGE
        val isCoupled = tile.coupledGroup != null
        val isFlipper = tile.kind == PipeKind.FLIPPER
        val matStyle = when {
            isLocked -> "iron"
            tile.reinforced -> "titanium"
            else -> "steel"
        }
        val flangeVariant = when {
            isLocked -> "iron"
            isCoupled -> "copper"
            isFlipper -> "chrome"
            tile.reinforced -> "titanium"
            else -> "brass"
        }

        val scale = 1f + anim.bounce * 0.08f
        val flipScaleX = if (isFlipper) abs(cos(anim.flipAnim * Math.PI.toFloat())) * 0.9f + 0.1f else 1f
        val shakeX = if (anim.lockShake > 0.01f) sin(timeSec * 65f) * anim.lockShake * 3.5f else 0f

        if (tile.kind == PipeKind.BRIDGE) {
            canvas.save()
            canvas.translate(cx + shakeX, cy)
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = Color.argb(112, 0, 0, 0)
            canvas.drawRect(-half + 3f, -pipeR + 5f, -half + 3f + cellSize, -pipeR + 5f + pipeR * 2f, p)

            drawSteelCylinder(canvas, -half, 0f, half, 0f, pipeR * 0.94f, "iron")
            drawFluidChannelSegment(
                canvas, -half, 0f, half, 0f, glassR * 0.92f, flow.ewFluid ?: CellFluid.NONE,
                timeSec, fluidDist, reducedMotion, acidTainted = flow.corroded
            )
            drawFlange(canvas, -flangePos, 0f, flangeLen * 0.92f, flangeThick * 0.9f, false, "iron")
            drawFlange(canvas, flangePos, 0f, flangeLen * 0.92f, flangeThick * 0.9f, false, "iron")

            p.color = Color.argb(153, 2, 6, 18)
            canvas.drawRect(-pipeR * 1.38f, -pipeR * 1.05f, pipeR * 1.38f, pipeR * 1.05f, p)

            drawSteelCylinder(canvas, 0f, -half, 0f, half, pipeR * 1.08f, if (tile.reinforced) "titanium" else "steel")
            drawFluidChannelSegment(
                canvas, 0f, -half, 0f, half, glassR * 1.02f, flow.fluid,
                timeSec, fluidDist, reducedMotion, acidTainted = flow.corroded
            )
            val fv = if (tile.reinforced) "titanium" else "brass"
            drawFlange(canvas, 0f, -flangePos, flangeLen * 1.04f, flangeThick, true, fv)
            drawFlange(canvas, 0f, flangePos, flangeLen * 1.04f, flangeThick, true, fv)

            p.style = Paint.Style.FILL
            p.color = 0xFF0F172A.toInt()
            for (bx in floatArrayOf(-pipeR * 0.95f, pipeR * 0.95f)) {
                for (by in floatArrayOf(-pipeR * 0.72f, pipeR * 0.72f)) {
                    canvas.drawCircle(bx, by, 2.2f, p)
                    p.color = 0xFFE2E8F0.toInt()
                    canvas.drawCircle(bx - 0.5f, by - 0.5f, 1f, p)
                    p.color = 0xFF0F172A.toInt()
                }
            }
            canvas.restore()
            if (flow.corroded) drawCorrosionWash(canvas, cx, cy, cellSize, timeSec, reducedMotion)
            return
        }

        val effRot = PipeLogic.getEffectiveRotation(tile)
        val solvedMask = PipeLogic.getTileMask(tile, tile.rot, tile.inverted)
        val visualAngleOffset = if (isFlipper) 0f else anim.angle - anim.targetAngle

        canvas.save()
        canvas.translate(cx + shakeX, cy)

        if (isFlipper) {
            canvas.save()
            val diag = if (tile.rot % 2 == 0) -45f else 45f
            canvas.rotate(diag)
            sp.shader = null
            sp.pathEffect = null
            sp.color = Color.argb(87, 125, 211, 252)
            sp.strokeWidth = 4f
            sp.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(-cellSize * 0.42f, 0f, cellSize * 0.42f, 0f, sp)
            canvas.restore()
        }

        canvas.scale(scale * flipScaleX, scale)

        // ambient cast shadow
        canvas.save()
        canvas.translate(3.5f, 5.5f)
        canvas.rotate(Math.toDegrees(visualAngleOffset.toDouble()).toFloat())
        sp.shader = null
        sp.color = Color.argb(117, 2, 8, 20)
        sp.strokeWidth = pipeR * 2.04f
        sp.strokeCap = Paint.Cap.ROUND
        sp.strokeJoin = Paint.Join.ROUND
        sp.pathEffect = null
        for (d in ALL_DIRS) {
            if ((solvedMask and d) == 0) continue
            val ex = if (d == DIR_E) half else if (d == DIR_W) -half else 0f
            val ey = if (d == DIR_S) half else if (d == DIR_N) -half else 0f
            canvas.drawLine(0f, 0f, ex, ey, sp)
        }
        canvas.restore()

        canvas.rotate(Math.toDegrees(visualAngleOffset.toDouble()).toFloat())

        class Arm(val dir: Int, val ex: Float, val ey: Float)
        val arms = ArrayList<Arm>(4)
        for (d in ALL_DIRS) {
            if ((solvedMask and d) == 0) continue
            arms.add(Arm(d, if (d == DIR_E) half else if (d == DIR_W) -half else 0f,
                if (d == DIR_S) half else if (d == DIR_N) -half else 0f))
        }

        if (arms.size >= 2) {
            p.style = Paint.Style.FILL
            p.shader = RadialGradient(
                -pipeR * 0.35f, -pipeR * 0.35f, pipeR * 1.15f,
                when {
                    isLocked -> intArrayOf(0xFF94A3B8.toInt(), 0xFF475569.toInt(), 0xFF1E293B.toInt())
                    tile.reinforced -> intArrayOf(0xFFE2E8F0.toInt(), 0xFF475569.toInt(), 0xFF0F172A.toInt())
                    else -> intArrayOf(0xFFFFFFFF.toInt(), 0xFF94A3B8.toInt(), 0xFF334155.toInt())
                },
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawCircle(0f, 0f, pipeR * 1.02f, p)
            p.shader = null
        }

        for (arm in arms) drawSteelCylinder(canvas, 0f, 0f, arm.ex, arm.ey, pipeR, matStyle)
        for (arm in arms) drawFluidChannelSegment(
            canvas, 0f, 0f, arm.ex, arm.ey, glassR, flow.fluid,
            timeSec, fluidDist, reducedMotion, acidTainted = flow.corroded
        )

        if (flow.corroding) {
            sp.shader = null
            sp.color = Color.argb(217, 163, 230, 53)
            sp.strokeWidth = 3f
            sp.pathEffect = DashPathEffect(floatArrayOf(4f, 3f), 0f)
            canvas.drawCircle(0f, 0f, pipeR * 1.25f, sp)
            sp.pathEffect = null
        }

        if (tile.kind == PipeKind.CROSS) {
            sp.shader = null
            sp.color = Color.argb(148, 15, 23, 42)
            sp.strokeWidth = 2.2f
            sp.pathEffect = null
            canvas.drawLine(-pipeR * 0.78f, -pipeR * 0.78f, pipeR * 0.78f, pipeR * 0.78f, sp)
            canvas.drawLine(pipeR * 0.78f, -pipeR * 0.78f, -pipeR * 0.78f, pipeR * 0.78f, sp)
            p.style = Paint.Style.FILL
            p.color = if (flow.fluid != CellFluid.NONE) toneOf(flow.fluid).core else 0xFF475569.toInt()
            canvas.drawCircle(0f, 0f, glassR * 1.25f, p)
            sp.color = Color.argb(128, 255, 255, 255)
            sp.strokeWidth = 1f
            canvas.drawCircle(0f, 0f, glassR * 1.25f, sp)
        }

        if (isFlipper) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = 0xFF0C4A6E.toInt()
            canvas.drawCircle(0f, 0f, pipeR * 0.6f, p)
            sp.color = 0xFF7DD3FC.toInt()
            sp.strokeWidth = 1.4f
            canvas.drawCircle(0f, 0f, pipeR * 0.6f, sp)
            tp.typeface = monoTypeface
            tp.textSize = max(8f, cellSize * 0.16f)
            tp.textAlign = Paint.Align.CENTER
            tp.color = 0xFFE0F2FE.toInt()
            centeredText(canvas, "⇄", 0f, 0.5f, tp)
        }

        if (tile.kind == PipeKind.TURBINE) {
            val housingR = pipeR * 1.46f
            val powered = flow.isTurbinePowered
            p.shader = RadialGradient(
                -housingR * 0.3f, -housingR * 0.3f, housingR,
                intArrayOf(0xFFFEF08A.toInt(), 0xFFD97706.toInt(), 0xFF78350F.toInt()),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            p.style = Paint.Style.FILL
            canvas.drawCircle(0f, 0f, housingR, p)
            p.shader = null

            p.color = if (powered) {
                if (flow.fluid == CellFluid.AMBER) 0xFF78350F.toInt() else 0xFF083344.toInt()
            } else 0xFF0F172A.toInt()
            canvas.drawCircle(0f, 0f, housingR * 0.76f, p)

            if (powered) {
                val fc = toneOf(if (flow.fluid == CellFluid.NONE) CellFluid.WATER else flow.fluid)
                sp.shader = null
                sp.pathEffect = null
                sp.color = fc.glow
                sp.strokeWidth = 7f
                canvas.drawCircle(0f, 0f, housingR * 0.72f, sp)
                sp.color = fc.core
                sp.strokeWidth = 2.4f
                canvas.drawCircle(0f, 0f, housingR * 0.72f, sp)
            }

            canvas.save()
            canvas.rotate(Math.toDegrees(anim.turbineAngle.toDouble()).toFloat())
            p.style = Paint.Style.FILL
            for (i in 0 until 6) {
                canvas.rotate(60f)
                p.color = if (powered) 0xFFFDE68A.toInt() else 0xFFB45309.toInt()
                val vane = Path()
                vane.moveTo(0f, -1.8f)
                vane.lineTo(housingR * 0.68f, -3.2f)
                vane.lineTo(housingR * 0.68f, 2.2f)
                vane.lineTo(0f, 1.8f)
                vane.close()
                canvas.drawPath(vane, p)
            }
            p.color = if (powered) 0xFF34D399.toInt() else 0xFFF59E0B.toInt()
            canvas.drawCircle(0f, 0f, housingR * 0.24f, p)
            canvas.restore()

            sp.shader = null
            sp.color = Color.argb(122, 255, 255, 255)
            sp.strokeWidth = 1.6f
            canvas.drawArc(-housingR * 0.64f, -housingR * 0.64f, housingR * 0.64f, housingR * 0.64f, -153f, 90f, false, sp)
        }

        if (tile.kind == PipeKind.CHECK) {
            val outDir = PipeLogic.getCheckValveDirs(effRot, tile.inverted).outDir
            val arrowAngle = when (outDir) {
                DIR_N -> -90f
                DIR_E -> 0f
                DIR_S -> 90f
                else -> 180f
            }
            canvas.save()
            canvas.rotate(arrowAngle)
            val boxW = pipeR * 2.18f
            val boxH = pipeR * 2.48f
            p.shader = LinearGradient(
                0f, -boxH / 2f, 0f, boxH / 2f,
                if (tile.invertible) intArrayOf(0xFFBAE6FD.toInt(), 0xFF0284C7.toInt(), 0xFF0C4A6E.toInt())
                else intArrayOf(0xFFFEF08A.toInt(), 0xFFD97706.toInt(), 0xFF78350F.toInt()),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            )
            p.style = Paint.Style.FILL
            drawRoundedRect(canvas, -boxW / 2f, -boxH / 2f, boxW, boxH, 5f, p)
            p.shader = null

            p.color = if (flow.blockedBackflow) 0xFF450A0A.toInt() else 0xFF0F172A.toInt()
            drawRoundedRect(canvas, -boxW * 0.38f, -boxH * 0.36f, boxW * 0.76f, boxH * 0.72f, 3f, p)

            p.color = when {
                flow.blockedBackflow -> 0xFFFB7185.toInt()
                flow.fluid != CellFluid.NONE -> 0xFF6EE7B7.toInt()
                else -> 0xFFFEF3C7.toInt()
            }
            val arrow = Path()
            arrow.moveTo(boxW * 0.25f, 0f)
            arrow.lineTo(-boxW * 0.16f, -boxH * 0.23f)
            arrow.lineTo(-boxW * 0.05f, 0f)
            arrow.lineTo(-boxW * 0.16f, boxH * 0.23f)
            arrow.close()
            canvas.drawPath(arrow, p)

            if (flow.blockedBackflow) {
                sp.shader = null
                sp.color = 0xFFEF4444.toInt()
                sp.strokeWidth = 2.8f
                sp.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(boxW * 0.28f, -boxH * 0.26f, boxW * 0.28f, boxH * 0.26f, sp)
            }
            canvas.restore()
        }

        if (tile.coupledGroup != null) {
            val gr = pipeR * 1.15f
            canvas.save()
            sp.shader = null
            sp.color = 0xFFFB923C.toInt()
            sp.strokeWidth = 2f
            sp.strokeCap = Paint.Cap.ROUND
            sp.pathEffect = null
            for (i in 0 until 10) {
                val a = i * Math.PI * 2.0 / 10.0
                canvas.drawLine(
                    (cos(a) * gr * 0.88).toFloat(), (sin(a) * gr * 0.88).toFloat(),
                    (cos(a) * gr * 1.12).toFloat(), (sin(a) * gr * 1.12).toFloat(), sp
                )
            }
            p.style = Paint.Style.FILL
            p.color = 0xFF7C2D12.toInt()
            canvas.drawCircle(0f, 0f, gr * 0.56f, p)
            sp.color = 0xFFFED7AA.toInt()
            sp.strokeWidth = 1.2f
            canvas.drawCircle(0f, 0f, gr * 0.56f, sp)
            tp.typeface = monoTypeface
            tp.textSize = max(9f, cellSize * 0.17f)
            tp.textAlign = Paint.Align.CENTER
            tp.color = 0xFFFFEDD5.toInt()
            centeredText(canvas, tile.coupledGroup.toString(), 0f, 0.5f, tp)
            canvas.restore()
        }

        if (isLocked && tile.kind != PipeKind.TURBINE && tile.kind != PipeKind.CHECK) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = 0xFF0F172A.toInt()
            canvas.drawCircle(0f, 0f, pipeR * 0.34f, p)
            p.color = 0xFF94A3B8.toInt()
            canvas.drawCircle(-0.5f, -0.5f, pipeR * 0.18f, p)
        }

        for (arm in arms) {
            when (arm.dir) {
                DIR_N -> drawFlange(canvas, 0f, -flangePos, flangeLen, flangeThick, true, flangeVariant)
                DIR_S -> drawFlange(canvas, 0f, flangePos, flangeLen, flangeThick, true, flangeVariant)
                DIR_E -> drawFlange(canvas, flangePos, 0f, flangeLen, flangeThick, false, flangeVariant)
                DIR_W -> drawFlange(canvas, -flangePos, 0f, flangeLen, flangeThick, false, flangeVariant)
            }
        }
        canvas.restore()
        if (flow.corroded) drawCorrosionWash(canvas, cx, cy, cellSize, timeSec, reducedMotion)
    }

    // ------------------------------------------------------------------ reservoir

    private fun drawReservoir(canvas: Canvas, layout: BoardLayout, state: RenderState) {
        val width = layout.width
        val height = layout.height
        val reservoirTopY = layout.reservoirTopY
        val timeSec = state.timeSec
        val sim = state.sim
        val level = state.level
        val reducedMotion = state.reducedMotion

        val baseLine = reservoirTopY + (height - reservoirTopY) * (0.48f - state.waterFillProgress * 0.32f)

        val hasAmberConnected = sim.drainStatus.any { !it.decoy && it.fluid == FluidType.AMBER && it.connected }
        val topCol = if (hasAmberConnected && level.sources.size == 1) 0xFFFBBF24.toInt() else 0xFF38BDF8.toInt()
        val botCol = if (hasAmberConnected && level.sources.size == 1) 0xFF78350F.toInt() else 0xFF034C8A.toInt()

        // back translucent layer
        val back = Path()
        back.moveTo(0f, height)
        var x = 0f
        while (x <= width) {
            val wave = if (reducedMotion) 0f
            else (sin(x * 0.025f + timeSec * 1.9f) * 4f + cos(x * 0.012f - timeSec * 1.3f) * 2.5f)
            back.lineTo(x, baseLine - 3f + wave)
            x += 8f
        }
        back.lineTo(width, height)
        back.close()
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = Color.argb(143, 14, 116, 144)
        canvas.drawPath(back, p)

        // main water body
        val front = Path()
        front.moveTo(0f, height)
        x = 0f
        while (x <= width) {
            val wave = if (reducedMotion) 0f
            else (sin(x * 0.032f - timeSec * 2.6f) * 3.8f + sin(x * 0.014f + timeSec * 1.5f) * 2f)
            front.lineTo(x, baseLine + 3f + wave)
            x += 6f
        }
        front.lineTo(width, height)
        front.close()
        p.shader = LinearGradient(
            0f, baseLine, 0f, height,
            intArrayOf(topCol, 0xFF0284C7.toInt(), botCol),
            floatArrayOf(0f, 0.28f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawPath(front, p)
        p.shader = null

        // bright crest line
        val crest = Path()
        x = 0f
        var first = true
        while (x <= width) {
            val wave = if (reducedMotion) 0f
            else (sin(x * 0.032f - timeSec * 2.6f) * 3.8f + sin(x * 0.014f + timeSec * 1.5f) * 2f)
            if (first) {
                crest.moveTo(x, baseLine + 3f + wave)
                first = false
            } else crest.lineTo(x, baseLine + 3f + wave)
            x += 6f
        }
        sp.shader = null
        sp.pathEffect = null
        sp.color = Color.argb(194, 224, 242, 254)
        sp.strokeWidth = 2f
        canvas.drawPath(crest, sp)
    }

    // ------------------------------------------------------------------ main render

    fun render(canvas: Canvas, layout: BoardLayout, state: RenderState) {
        val width = layout.width
        val height = layout.height
        val cellSize = layout.cellSize
        val gridX = layout.gridX
        val gridY = layout.gridY
        val gridW = layout.gridW
        val gridH = layout.gridH
        val level = state.level
        val tiles = state.tiles
        val sim = state.sim
        val anims = state.anims
        val pal = ThemePalettes.forTheme(state.theme)

        canvas.save()
        canvas.translate(state.shakeX, state.shakeY)

        // 1. textured background
        p.style = Paint.Style.FILL
        p.alpha = 255
        p.shader = LinearGradient(0f, 0f, 0f, height, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP)
        canvas.drawRect(-10f, -10f, width + 10f, height + 10f, p)
        p.shader = null

        val bgNoise = when (state.theme) {
            SurfaceTheme.BLUEPRINT -> textures.blueprintNoise
            SurfaceTheme.TITANIUM -> textures.titaniumNoise
            else -> textures.slateNoise
        }
        pp.shader = android.graphics.BitmapShader(bgNoise, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        pp.alpha = (0.45f * 255).toInt()
        canvas.drawRect(0f, 0f, width, height, pp)
        pp.alpha = 255
        pp.shader = null

        // volumetric spotlight
        p.shader = RadialGradient(
            width * 0.5f, height * 0.40f, max(width, height) * 0.72f,
            intArrayOf(pal.spotGlow, Color.argb(122, 0, 0, 0)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, p)
        p.shader = null

        // corner rivets
        p.shader = null
        p.style = Paint.Style.FILL
        for (pt in arrayOf(floatArrayOf(16f, 16f), floatArrayOf(width - 16f, 16f), floatArrayOf(16f, height - 16f), floatArrayOf(width - 16f, height - 16f))) {
            p.color = Color.argb(128, 0, 0, 0)
            canvas.drawCircle(pt[0] + 1f, pt[1] + 1f, 4.5f, p)
            p.color = pal.chassisEdge
            canvas.drawCircle(pt[0], pt[1], 4f, p)
        }

        // 2. blueprint grid + mounting wells
        sp.shader = null
        sp.pathEffect = null
        sp.color = pal.gridLine
        sp.strokeWidth = 1f
        for (r in 0..level.rows) {
            canvas.drawLine(gridX, gridY + r * cellSize, gridX + gridW, gridY + r * cellSize, sp)
        }
        for (c in 0..level.cols) {
            canvas.drawLine(gridX + c * cellSize, gridY, gridX + c * cellSize, gridY + gridH, sp)
        }

        for (r in 0 until level.rows) {
            for (c in 0 until level.cols) {
                if (tiles[r][c].kind == PipeKind.ACID) continue
                val cx = gridX + (c + 0.5f) * cellSize
                val cy = gridY + (r + 0.5f) * cellSize
                val dotR = max(4f, cellSize * 0.105f)
                p.style = Paint.Style.FILL
                p.color = pal.wellBg
                canvas.drawCircle(cx, cy, dotR, p)
                sp.color = pal.wellRim
                sp.strokeWidth = 1f
                canvas.drawArc(cx - dotR, cy - dotR, cx + dotR, cy + dotR, 54f, 180f, false, sp)
                p.color = pal.gridDot
                canvas.drawCircle(cx, cy, dotR * 0.36f, p)
            }
        }

        // 3. coupled gear linkage arcs
        val activeHover = state.hoveredCell ?: state.focusedCell
        if (activeHover != null) {
            val ht = tiles[activeHover.first][activeHover.second]
            val grp = ht.coupledGroup
            if (grp != null) {
                val twins = ArrayList<Pair<Float, Float>>()
                for (rr in 0 until level.rows) {
                    for (cc in 0 until level.cols) {
                        if (tiles[rr][cc].coupledGroup == grp) {
                            twins.add((gridX + (cc + 0.5f) * cellSize) to (gridY + (rr + 0.5f) * cellSize))
                        }
                    }
                }
                if (twins.size >= 2) {
                    canvas.save()
                    sp.color = Color.argb(199, 251, 146, 60)
                    sp.strokeWidth = 2.5f
                    sp.pathEffect = DashPathEffect(floatArrayOf(6f, 5f), if (state.reducedMotion) 0f else -state.timeSec * 24f)
                    val path = Path()
                    path.moveTo(twins[0].first, twins[0].second)
                    for (i in 1 until twins.size) {
                        val mx = (twins[i - 1].first + twins[i].first) / 2f
                        val my = (twins[i - 1].second + twins[i].second) / 2f - 24f
                        path.quadTo(mx, my, twins[i].first, twins[i].second)
                    }
                    canvas.drawPath(path, sp)
                    sp.pathEffect = null
                    canvas.restore()
                }
            }
        }

        // 4. reservoir & manifolds
        drawReservoir(canvas, layout, state)
        drawManifolds(canvas, layout, state)

        // 5. acid hazard vats
        for (r in 0 until level.rows) {
            for (c in 0 until level.cols) {
                if (tiles[r][c].kind == PipeKind.ACID) {
                    drawAcidVat(canvas, gridX + c * cellSize, gridY + r * cellSize, cellSize, r, c, state.timeSec, state.reducedMotion)
                }
            }
        }

        // 6. hover / cursor reticle
        if (activeHover != null) {
            val t = tiles[activeHover.first][activeHover.second]
            if (t.kind != PipeKind.EMPTY && t.kind != PipeKind.ACID) {
                val hx = gridX + activeHover.second * cellSize
                val hy = gridY + activeHover.first * cellSize
                val isInv = t.kind == PipeKind.DIVERTER || t.kind == PipeKind.FLIPPER
                canvas.save()
                p.shader = null
                p.style = Paint.Style.FILL
                p.color = if (t.locked && !isInv) Color.argb(20, 148, 163, 184)
                else if (isInv) Color.argb(36, 56, 189, 248) else Color.argb(31, 245, 158, 11)
                drawRoundedRect(canvas, hx + 2f, hy + 2f, cellSize - 4f, cellSize - 4f, 8f, p)

                sp.shader = null
                sp.pathEffect = null
                sp.color = if (t.locked && !isInv) Color.argb(115, 148, 163, 184)
                else if (isInv) Color.argb(217, 125, 211, 252) else Color.argb(191, 251, 191, 36)
                sp.strokeWidth = 1.6f
                sp.strokeCap = Paint.Cap.BUTT
                val bLen = max(8f, cellSize * 0.18f)
                val pad = 2.5f
                val corners = Path()
                corners.moveTo(hx + pad, hy + pad + bLen); corners.lineTo(hx + pad, hy + pad); corners.lineTo(hx + pad + bLen, hy + pad)
                corners.moveTo(hx + cellSize - pad - bLen, hy + pad); corners.lineTo(hx + cellSize - pad, hy + pad); corners.lineTo(hx + cellSize - pad, hy + pad + bLen)
                corners.moveTo(hx + pad, hy + cellSize - pad - bLen); corners.lineTo(hx + pad, hy + cellSize - pad); corners.lineTo(hx + pad + bLen, hy + cellSize - pad)
                corners.moveTo(hx + cellSize - pad - bLen, hy + cellSize - pad); corners.lineTo(hx + cellSize - pad, hy + cellSize - pad); corners.lineTo(hx + cellSize - pad, hy + cellSize - pad - bLen)
                canvas.drawPath(corners, sp)
                sp.strokeCap = Paint.Cap.ROUND
                canvas.restore()
            }
        }

        // 7. pipe grid
        for (r in 0 until level.rows) {
            for (c in 0 until level.cols) {
                val tile = tiles[r][c]
                if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) continue
                val cx = gridX + (c + 0.5f) * cellSize
                val cy = gridY + (r + 0.5f) * cellSize
                val info = sim.cells[r][c]
                drawPipeTile(
                    canvas, tile, info, anims[r][c], cx, cy, cellSize, state.timeSec, state.reducedMotion,
                    if (info.dist >= 0) info.dist.toFloat() else 0f
                )
            }
        }

        // 7b. corroded drain valves
        for (ds in sim.drainStatus) {
            if (!ds.corroded) continue
            val cx = gridX + (ds.col + 0.5f) * cellSize
            val cy = layout.botManifoldY
            val pulse = if (state.reducedMotion) 0.5f else 0.5f + 0.5f * sin(state.timeSec * 5.2f + ds.col * 1.7f)
            canvas.save()
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = Color.argb((50 + pulse * 40).toInt(), 163, 230, 53)
            canvas.drawCircle(cx, cy, cellSize * (0.42f + pulse * 0.05f), p)
            p.color = Color.argb(210, 190, 242, 100)
            canvas.drawCircle(cx - cellSize * 0.16f, cy - cellSize * 0.10f, max(2f, cellSize * 0.05f), p)
            canvas.drawCircle(cx + cellSize * 0.12f, cy + cellSize * 0.12f, max(1.6f, cellSize * 0.04f), p)
            sp.color = Color.argb(210, 132, 204, 22)
            sp.strokeWidth = max(1.5f, cellSize * 0.035f)
            sp.pathEffect = null
            canvas.drawCircle(cx, cy, cellSize * 0.34f, sp)
            canvas.restore()
        }

        // 8. hint reticle
        val hint = state.hintCell
        if (hint != null) {
            val cx = gridX + (hint.c + 0.5f) * cellSize
            val cy = gridY + (hint.r + 0.5f) * cellSize
            val pulse = if (state.reducedMotion) 0.5f else 0.5f + 0.5f * sin(state.timeSec * 6.5f)
            val ringR = cellSize * (0.45f + pulse * 0.05f)
            canvas.save()
            sp.shader = null
            sp.pathEffect = null
            sp.strokeCap = Paint.Cap.ROUND
            sp.strokeWidth = 3f
            sp.color = if (hint.needsInvert) Color.argb((((0.7f + pulse * 0.3f) * 255)).toInt(), 125, 211, 252)
            else Color.argb((((0.7f + pulse * 0.3f) * 255)).toInt(), 251, 191, 36)
            canvas.drawArc(cx - ringR, cy - ringR, cx + ringR, cy + ringR, -126f, 333f, false, sp)

            if (hint.needsInvert) {
                p.shader = null
                p.style = Paint.Style.FILL
                p.color = 0xFF0C4A6E.toInt()
                drawRoundedRect(canvas, cx - 18f, cy - ringR - 16f, 36f, 16f, 4f, p)
                tp.typeface = monoTypeface
                tp.textSize = 9f
                tp.textAlign = Paint.Align.CENTER
                tp.color = 0xFFE0F2FE.toInt()
                centeredText(canvas, "FLIP", cx, cy - ringR - 8f, tp)
            }
            canvas.restore()
        }

        // 9. leak & acid spill nozzles
        for (lk in sim.leaks) {
            val cx = gridX + (lk.c + 0.5f) * cellSize
            val cy = gridY + (lk.r + 0.5f) * cellSize
            val half = cellSize * 0.48f
            val lx = if (lk.dir == DIR_E) cx + half else if (lk.dir == DIR_W) cx - half else cx
            val ly = if (lk.dir == DIR_S) cy + half else if (lk.dir == DIR_N) cy - half else cy
            val tone = toneOf(if (lk.fluid == CellFluid.NONE) CellFluid.WATER else lk.fluid)
            canvas.save()
            p.shader = null
            p.style = Paint.Style.FILL
            val radius = max(3.5f, cellSize * (if (lk.intoAcid) 0.11f else 0.075f))
            p.color = if (lk.intoAcid) Color.argb(70, 163, 230, 53) else tone.glow
            canvas.drawCircle(lx, ly, radius * 2.1f, p)
            p.color = if (lk.intoAcid) 0xFFECFCCB.toInt() else tone.hi
            canvas.drawCircle(lx, ly, radius, p)
            canvas.restore()
        }

        // 10. particles
        for (pt in state.particles) {
            val alpha = max(0f, min(1f, pt.life / pt.maxLife))
            canvas.save()
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = pt.color
            p.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            if (pt.kind == ParticleKind.CONFETTI) {
                canvas.translate(pt.x, pt.y)
                canvas.rotate(Math.toDegrees((pt.life * 8f).toDouble()).toFloat())
                canvas.drawRect(-pt.size, -pt.size * 0.45f, pt.size, pt.size * 0.45f, p)
            } else {
                canvas.drawCircle(pt.x, pt.y, pt.size * (if (pt.kind == ParticleKind.STEAM) 1.65f - alpha * 0.55f else 1f), p)
            }
            p.alpha = 255
            canvas.restore()
        }

        // 11. floating popups
        for (pop in state.popups) {
            val alpha = max(0f, min(1f, pop.life / pop.maxLife))
            canvas.save()
            tp.typeface = monoTypeface
            tp.textSize = 12f
            tp.textAlign = Paint.Align.CENTER
            tp.alpha = (alpha * 255f).toInt().coerceIn(0, 255)
            tp.color = 0xFF020617.toInt()
            centeredText(canvas, pop.text, pop.x + 1f, pop.y + 1f, tp)
            tp.color = pop.color
            centeredText(canvas, pop.text, pop.x, pop.y, tp)
            tp.alpha = 255
            canvas.restore()
        }

        canvas.restore() // undo shake translate

        // screen edge flashes
        if (state.victoryFlash > 0.01f) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = Color.argb((state.victoryFlash * 0.16f * 255f).toInt().coerceIn(0, 255), 52, 211, 153)
            canvas.drawRect(0f, 0f, width, height, p)
        }
        if (state.acidAlertFlash > 0.01f) {
            p.shader = RadialGradient(
                width / 2f, height / 2f, max(width, height) * 0.65f,
                intArrayOf(Color.argb(0, 132, 204, 22), Color.argb((state.acidAlertFlash * 0.28f * 255f).toInt().coerceIn(0, 255), 163, 230, 53)),
                floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width, height, p)
            p.shader = null
        }
        p.alpha = 255
    }
}
