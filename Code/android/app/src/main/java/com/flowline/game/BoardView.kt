package com.flowline.game

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.provider.Settings
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hardware-accelerated board surface — the counterpart of BoardCanvas.tsx.
 * Owns tile animation springs, particles, popups, valve easing and the
 * reduced-motion handling exactly like the web build.
 */
class BoardView(context: Context) : View(context) {

    var level: LevelBlueprint = Levels.getCampaignLevel(1)
        private set
    private var tiles: Array<Array<Tile>> = level.cloneLevel().tiles
    private var sim: SimulationResult = PipeLogic.simulate(level, tiles, true)
    private var hintCell: HintCell? = null
    private var theme: SurfaceTheme = SurfaceTheme.VAULT
    private var toolMode: ToolMode = ToolMode.ROTATE
    private var interactive: Boolean = true

    var audio: AudioSynth? = null
    var onTileAction: ((r: Int, c: Int, gesture: TileGesture) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val renderer = BoardRenderer(MainActivity.textures)
    private val random = Random(System.nanoTime())

    private var anims: Array<Array<TileAnimState>> = createAnimGrid(level.rows, level.cols)
    private var particles = mutableListOf<Particle>()
    private var popups = mutableListOf<FloatingPopup>()
    private var valveAngles = FloatArray(level.sources.size)
    private var drainAngles = FloatArray(level.drains.size)

    private var hoveredCell: Pair<Int, Int>? = null
    private var focusedCell: Pair<Int, Int>? = null

    private var waterFill = 0.18f
    private var victoryFlash = 0f
    private var acidFlash = 0f
    private var shakeMag = 0f
    private var prevWon = false
    private var prevDrains = BooleanArray(level.drains.size)
    private var prevTurbines = 0
    private var prevCorroded = 0
    private var lastLeakSpawn = 0f
    private var lastActionId = 0L
    private var resetKey = ""
    private var lastSimRef: SimulationResult? = null

    private var lastFrameNs = 0L
    private var elapsed = 0f
    private var lastAcidSoundAt = 0L

    private val layoutRef: BoardLayout by lazy { computeBoardLayout(width / density, height / density, level.rows, level.cols) }

    private var reducedMotion = false

    init {
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        isClickable = true
        isFocusable = true
        renderer.monoTypeface = Fonts.mono(context)
        renderer.displayTypeface = Fonts.display(context)
        reducedMotion = readReducedMotion()
    }

    private fun readReducedMotion(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                !android.animation.ValueAnimator.areAnimatorsEnabled()
            } else {
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun createAnimGrid(rows: Int, cols: Int): Array<Array<TileAnimState>> =
        Array(rows) { Array(cols) { TileAnimState() } }

    fun bind(
        level: LevelBlueprint,
        tiles: Array<Array<Tile>>,
        sim: SimulationResult,
        hintCell: HintCell?,
        theme: SurfaceTheme,
        toolMode: ToolMode,
        interactive: Boolean,
        resetKey: String
    ) {
        val needsReset = resetKey != this.resetKey ||
            level.rows != this.level.rows || level.cols != this.level.cols ||
            level.sources.size != valveAngles.size || level.drains.size != drainAngles.size

        this.level = level
        this.tiles = tiles
        this.sim = sim
        this.hintCell = hintCell
        this.theme = theme
        this.toolMode = toolMode
        this.interactive = interactive
        this.resetKey = resetKey

        if (needsReset) {
            anims = createAnimGrid(level.rows, level.cols)
            particles.clear()
            popups.clear()
            valveAngles = FloatArray(level.sources.size)
            drainAngles = FloatArray(level.drains.size)
            prevWon = false
            prevDrains = BooleanArray(level.drains.size)
            prevTurbines = 0
            prevCorroded = 0
            waterFill = 0.18f
            victoryFlash = 0f
            acidFlash = 0f
            shakeMag = 0f
            focusedCell = null
            hoveredCell = null
            lastSimRef = null
        }
        if (sim !== lastSimRef) {
            lastSimRef = sim
            handleSimSideEffects()
        }
        invalidate()
    }

    fun triggerAction(
        actionId: Long,
        coords: List<Pair<Int, Int>>,
        delta: Int,
        inverted: Boolean,
        locked: Pair<Int, Int>?,
        popupText: String?,
        popupColor: Int
    ) {
        if (actionId == lastActionId) return
        lastActionId = actionId

        if (locked != null) {
            anims.getOrNull(locked.first)?.getOrNull(locked.second)?.lockShake = 1f
            shakeMag = max(shakeMag, 3.2f)
            return
        }

        val layout = if (width > 0 && height > 0) computeBoardLayout(width / density, height / density, level.rows, level.cols) else null
        for ((r, c) in coords) {
            val a = anims.getOrNull(r)?.getOrNull(c) ?: continue
            if (inverted) {
                a.flipAnim = 1f
                a.bounce = 1f
            } else {
                a.targetAngle += delta * Math.PI.toFloat() / 2f
                a.bounce = 1f
            }
            if (layout != null && popupText != null) {
                popups.add(
                    FloatingPopup(
                        layout.gridX + (c + 0.5f) * layout.cellSize,
                        layout.gridY + (r + 0.25f) * layout.cellSize,
                        popupText, popupColor, 0.9f, 0.9f
                    )
                )
            }
        }
        invalidate()
    }

    private fun handleSimSideEffects() {
        val layout = if (width > 0 && height > 0) computeBoardLayout(width / density, height / density, level.rows, level.cols) else null

        if (sim.turbinesPowered > prevTurbines && interactive) {
            audio?.playTurbineSpin()
        }
        prevTurbines = sim.turbinesPowered

        sim.drainStatus.forEachIndexed { idx, ds ->
            if (ds.decoy) return@forEachIndexed
            val was = prevDrains.getOrElse(idx) { false }
            if (ds.connected && !was && interactive) {
                audio?.playDrainSeal(ds.fluid == FluidType.AMBER)
                shakeMag = max(shakeMag, 3.5f)
                if (layout != null) {
                    val cx = layout.gridX + (ds.col + 0.5f) * layout.cellSize
                    val cy = layout.botManifoldY
                    for (i in 0 until 18) {
                        val ang = random.nextDouble() * Math.PI * 2.0
                        val spd = 45f + random.nextFloat() * 95f
                        particles.add(
                            Particle(
                                cx, cy,
                                (Math.cos(ang) * spd).toFloat(), (Math.sin(ang) * spd - 38f).toFloat(),
                                0.65f + random.nextFloat() * 0.35f, 1f,
                                2.5f + random.nextFloat() * 2.5f,
                                if (ds.fluid == FluidType.AMBER) 0xFFFDE68A.toInt() else 0xFFA7F3D0.toInt(),
                                ParticleKind.SPARK, 115f
                            )
                        )
                    }
                    popups.add(FloatingPopup(cx, cy - 28f, "SEALED", 0xFF6EE7B7.toInt(), 1.05f, 1.05f))
                }
            }
            prevDrains[idx] = ds.connected
        }

        if (sim.acidSpills.isNotEmpty() && interactive) {
            acidFlash = 0.85f
            shakeMag = max(shakeMag, 4.2f)
        }

        // Acid back-flood: the moment corrosion spreads, flash the chamber and spray acid mist
        val corrodedCount = sim.corrodedCells.size
        if (corrodedCount > prevCorroded && interactive) {
            acidFlash = max(acidFlash, 0.95f)
            shakeMag = max(shakeMag, 5f)
            if (layout != null) {
                for ((r, c) in sim.corrodedCells) {
                    val cx = layout.gridX + (c + 0.5f) * layout.cellSize
                    val cy = layout.gridY + (r + 0.5f) * layout.cellSize
                    for (i in 0 until 3) {
                        particles.add(
                            Particle(
                                cx + (random.nextFloat() - 0.5f) * 16f,
                                cy + (random.nextFloat() - 0.5f) * 16f,
                                (random.nextFloat() - 0.5f) * 78f,
                                -34f - random.nextFloat() * 62f,
                                0.5f + random.nextFloat() * 0.42f, 0.92f,
                                2.4f + random.nextFloat() * 2.4f,
                                if (i == 0) 0xFFA3E635.toInt() else 0xFFECFCCB.toInt(),
                                ParticleKind.ACID, 140f
                            )
                        )
                    }
                }
                val first = sim.corrodedCells.firstOrNull()
                if (first != null) {
                    popups.add(
                        FloatingPopup(
                            layout.gridX + (first.second + 0.5f) * layout.cellSize,
                            layout.gridY + first.first * layout.cellSize + 4f,
                            "CORRODED", 0xFFBEF264.toInt(), 1.0f, 1.0f
                        )
                    )
                }
            }
        }
        prevCorroded = corrodedCount

        if (sim.isWon && !prevWon && interactive) {
            victoryFlash = 1f
            shakeMag = max(shakeMag, 5f)
            if (layout != null) {
                val colors = intArrayOf(
                    0xFF38BDF8.toInt(), 0xFFFBBF24.toInt(), 0xFF34D399.toInt(),
                    0xFFE0F2FE.toInt(), 0xFFFEF08A.toInt()
                )
                for (i in 0 until 72) {
                    particles.add(
                        Particle(
                            layout.width * (0.18f + random.nextFloat() * 0.64f),
                            layout.botManifoldY - random.nextFloat() * layout.gridH * 0.42f,
                            (random.nextFloat() - 0.5f) * 280f,
                            -145f - random.nextFloat() * 235f,
                            1.4f + random.nextFloat() * 1.1f, 2.5f,
                            3.5f + random.nextFloat() * 3.5f,
                            colors[i % colors.size],
                            ParticleKind.CONFETTI, 265f
                        )
                    )
                }
            }
        }
        prevWon = sim.isWon
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return

        val now = System.nanoTime()
        val dt = if (lastFrameNs == 0L) 0.016f
        else ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNs = now
        elapsed += dt

        if (reducedMotion != readReducedMotion()) reducedMotion = readReducedMotion()

        val w = width / density
        val h = height / density
        val layout = computeBoardLayout(w, h, level.rows, level.cols)

        if (anims.size != level.rows || (anims.getOrNull(0)?.size ?: 0) != level.cols) {
            anims = createAnimGrid(level.rows, level.cols)
        }

        for (r in 0 until level.rows) {
            for (c in 0 until level.cols) {
                val a = anims[r][c]
                if (reducedMotion) {
                    a.angle = a.targetAngle
                    a.bounce = 0f
                    a.lockShake = 0f
                    a.flipAnim = 0f
                } else {
                    val diff = a.targetAngle - a.angle
                    a.angularVel += (diff * 290f - a.angularVel * 18f) * dt
                    a.angle += a.angularVel * dt
                    if (abs(diff) < 0.002f && abs(a.angularVel) < 0.02f) {
                        a.angle = a.targetAngle
                        a.angularVel = 0f
                    }
                    a.bounce = max(0f, a.bounce - dt * 5.8f)
                    a.lockShake = max(0f, a.lockShake - dt * 3.2f)
                    a.flipAnim = max(0f, a.flipAnim - dt * 4.4f)
                }
                val powered = sim.cells.getOrNull(r)?.getOrNull(c)?.isTurbinePowered == true
                val targetSpin = if (powered) 6.5f else 0f
                a.turbineSpeed += (targetSpin - a.turbineSpeed) * min(1f, dt * 4.5f)
                a.turbineAngle += a.turbineSpeed * dt
            }
        }

        sim.sourceConnected.forEachIndexed { i, connected ->
            if (i < valveAngles.size) {
                val target = if (connected) Math.PI.toFloat() * 1.15f else 0f
                valveAngles[i] += (target - valveAngles[i]) * min(1f, dt * 4.2f)
            }
        }
        sim.drainStatus.forEachIndexed { i, ds ->
            if (i < drainAngles.size) {
                val target = if (ds.connected) Math.PI.toFloat() * 1.25f else 0f
                drainAngles[i] += (target - drainAngles[i]) * min(1f, dt * 4.2f)
            }
        }

        val activeDrains = sim.drainStatus.count { !it.decoy }
        val connectedDrains = sim.drainStatus.count { !it.decoy && it.connected }
        val targetWater = if (activeDrains > 0) 0.16f + (connectedDrains.toFloat() / activeDrains) * 0.78f else 0.18f
        waterFill += (targetWater - waterFill) * min(1f, dt * 2.5f)
        victoryFlash = max(0f, victoryFlash - dt * 1.35f)
        acidFlash = max(0f, acidFlash - dt * (if (sim.acidSpills.isNotEmpty()) 0.45f else 1.8f))
        shakeMag = max(0f, shakeMag - dt * 18f)

        // ambient acid vapour
        if (!reducedMotion && level.hasAcidHazards && random.nextFloat() < 0.16f && particles.size < 220) {
            for (r in 0 until level.rows) {
                for (c in 0 until level.cols) {
                    if (tiles[r][c].kind == PipeKind.ACID && random.nextFloat() < 0.08f) {
                        particles.add(
                            Particle(
                                layout.gridX + (c + 0.25f + random.nextFloat() * 0.5f) * layout.cellSize,
                                layout.gridY + (r + 0.35f + random.nextFloat() * 0.3f) * layout.cellSize,
                                (random.nextFloat() - 0.5f) * 14f,
                                -18f - random.nextFloat() * 20f,
                                0.75f + random.nextFloat() * 0.45f, 1.2f,
                                3f + random.nextFloat() * 3f,
                                ColorUtils.rgba(190, 242, 100, 0.38f),
                                ParticleKind.STEAM, -8f
                            )
                        )
                    }
                }
            }
        }

        // acid bubbling through eaten conduits
        if (!reducedMotion && sim.corrodedCells.isNotEmpty() && random.nextFloat() < 0.32f && particles.size < 240) {
            val cell = sim.corrodedCells[random.nextInt(sim.corrodedCells.size)]
            particles.add(
                Particle(
                    layout.gridX + (cell.second + random.nextFloat()) * layout.cellSize,
                    layout.gridY + (cell.first + 0.3f + random.nextFloat() * 0.6f) * layout.cellSize,
                    (random.nextFloat() - 0.5f) * 18f,
                    -24f - random.nextFloat() * 30f,
                    0.5f + random.nextFloat() * 0.4f, 0.9f,
                    2f + random.nextFloat() * 2.2f,
                    ColorUtils.rgba(190, 242, 100, 0.5f),
                    ParticleKind.ACID, 60f
                )
            )
        }

        // leak & acid reaction sparks
        if (!reducedMotion && sim.leaks.isNotEmpty() && elapsed - lastLeakSpawn > 0.05f) {
            lastLeakSpawn = elapsed
            for (lk in sim.leaks) {
                if (particles.size > 220) break
                val cx = layout.gridX + (lk.c + 0.5f) * layout.cellSize
                val cy = layout.gridY + (lk.r + 0.5f) * layout.cellSize
                val half = layout.cellSize * 0.48f
                val lx = if (lk.dir == DIR_E) cx + half else if (lk.dir == DIR_W) cx - half else cx
                val ly = if (lk.dir == DIR_S) cy + half else if (lk.dir == DIR_N) cy - half else cy
                val dirX = if (lk.dir == DIR_E) 1f else if (lk.dir == DIR_W) -1f else 0f
                val dirY = if (lk.dir == DIR_S) 1f else if (lk.dir == DIR_N) -1f else 0f

                if (lk.intoAcid) {
                    for (k in 0 until 2) {
                        particles.add(
                            Particle(
                                lx, ly,
                                (random.nextFloat() - 0.5f) * 110f + dirX * 45f,
                                -60f - random.nextFloat() * 85f,
                                0.48f + random.nextFloat() * 0.3f, 0.78f,
                                2.5f + random.nextFloat() * 2.8f,
                                if (k == 0) 0xFFA3E635.toInt() else 0xFFECFCCB.toInt(),
                                ParticleKind.ACID, 190f
                            )
                        )
                    }
                    particles.add(
                        Particle(
                            lx, ly,
                            (random.nextFloat() - 0.5f) * 32f,
                            -38f - random.nextFloat() * 34f,
                            0.65f, 0.65f,
                            5f + random.nextFloat() * 3f,
                            ColorUtils.rgba(217, 249, 157, 0.55f),
                            ParticleKind.STEAM, -14f
                        )
                    )
                } else {
                    val spd = 75f + random.nextFloat() * 85f
                    val spread = (random.nextFloat() - 0.5f) * 65f
                    particles.add(
                        Particle(
                            lx, ly,
                            dirX * spd + (if (dirY != 0f) spread else 0f),
                            dirY * spd + (if (dirX != 0f) spread else 0f) - 18f,
                            0.38f + random.nextFloat() * 0.25f, 0.65f,
                            1.8f + random.nextFloat() * 2.2f,
                            when (lk.fluid) {
                                CellFluid.AMBER -> 0xFFFDE68A.toInt()
                                CellFluid.MIXED -> 0xFFF0ABFC.toInt()
                                else -> 0xFFBAE6FD.toInt()
                            },
                            ParticleKind.DROPLET, 240f
                        )
                    )
                }
            }
        }

        if (!reducedMotion && connectedDrains > 0 && random.nextFloat() < 0.45f && particles.size < 220) {
            for (ds in sim.drainStatus) {
                if (!ds.connected || ds.decoy) continue
                val cx = layout.gridX + (ds.col + 0.5f) * layout.cellSize
                val baseLine = layout.reservoirTopY + (h - layout.reservoirTopY) * 0.38f
                particles.add(
                    Particle(
                        cx + (random.nextFloat() - 0.5f) * 14f, baseLine,
                        (random.nextFloat() - 0.5f) * 68f,
                        -40f - random.nextFloat() * 55f,
                        0.42f + random.nextFloat() * 0.25f, 0.67f,
                        1.6f + random.nextFloat() * 2f,
                        if (ds.fluid == FluidType.AMBER) 0xFFFEF3C7.toInt() else 0xFFE0F2FE.toInt(),
                        ParticleKind.DROPLET, 220f
                    )
                )
            }
        }

        val aliveParticles = mutableListOf<Particle>()
        for (pt in particles) {
            pt.life -= dt
            if (pt.life <= 0f) continue
            pt.vy += pt.gravity * dt
            pt.x += pt.vx * dt
            pt.y += pt.vy * dt
            aliveParticles.add(pt)
        }
        particles = aliveParticles

        val alivePopups = mutableListOf<FloatingPopup>()
        for (pop in popups) {
            pop.life -= dt
            if (pop.life <= 0f) continue
            pop.y -= 26f * dt
            alivePopups.add(pop)
        }
        popups = alivePopups

        val sx = if (reducedMotion) 0f else (random.nextFloat() - 0.5f) * shakeMag * 1.4f
        val sy = if (reducedMotion) 0f else (random.nextFloat() - 0.5f) * shakeMag * 1.4f

        canvas.save()
        canvas.scale(density, density)
        renderer.render(
            canvas,
            layout,
            RenderState(
                level = level,
                tiles = tiles,
                sim = sim,
                anims = anims,
                particles = particles,
                popups = popups,
                hoveredCell = hoveredCell,
                focusedCell = focusedCell,
                hintCell = hintCell,
                theme = theme,
                timeSec = elapsed,
                reducedMotion = reducedMotion,
                valveAngles = valveAngles,
                drainValveAngles = drainAngles,
                waterFillProgress = waterFill,
                victoryFlash = victoryFlash,
                shakeX = sx,
                shakeY = sy,
                acidAlertFlash = acidFlash
            )
        )
        canvas.restore()

        postInvalidateOnAnimation()
    }

    // ------------------------------------------------------------------ input

    private fun cellAt(x: Float, y: Float): Pair<Int, Int>? {
        val layout = computeBoardLayout(width / density, height / density, level.rows, level.cols)
        val c = Math.floor(((x / density - layout.gridX) / layout.cellSize).toDouble()).toInt()
        val r = Math.floor(((y / density - layout.gridY) / layout.cellSize).toDouble()).toInt()
        if (r < 0 || r >= level.rows || c < 0 || c >= level.cols) return null
        return r to c
    }

    private fun triggerAt(r: Int, c: Int, gesture: TileGesture) {
        if (!interactive) return
        val tile = tiles.getOrNull(r)?.getOrNull(c) ?: return
        if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) return
        focusedCell = r to c
        onTileAction?.invoke(r, c, gesture)
    }

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapUp(e: MotionEvent): Boolean {
                val cell = cellAt(e.x, e.y) ?: return true
                val tile = tiles[cell.first][cell.second]
                if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) return true
                val isInvertible = tile.kind == PipeKind.DIVERTER || tile.kind == PipeKind.FLIPPER
                val gesture = if (toolMode == ToolMode.INVERT || isInvertible) TileGesture.INVERT else TileGesture.CW
                triggerAt(cell.first, cell.second, gesture)
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                val cell = cellAt(e.x, e.y) ?: return
                val tile = tiles[cell.first][cell.second]
                if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) return
                if (tile.kind == PipeKind.DIVERTER || tile.kind == PipeKind.FLIPPER) return
                triggerAt(cell.first, cell.second, TileGesture.CCW)
            }

            override fun onShowPress(e: MotionEvent) {}
        }
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) requestFocus()
        return gestureDetector.onTouchEvent(event) || super.onTouchEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)) {
            val cell = cellAt(event.x, event.y)
            val t = cell?.let { tiles.getOrNull(it.first)?.getOrNull(it.second) }
            hoveredCell = if (t != null && t.kind != PipeKind.EMPTY && t.kind != PipeKind.ACID) cell else null
            invalidate()
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (!interactive) return super.onKeyDown(keyCode, event)
        val cur = focusedCell ?: (0 to (level.sources.firstOrNull()?.col ?: 0))
        when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP ->
                focusedCell = max(0, cur.first - 1) to cur.second
            android.view.KeyEvent.KEYCODE_DPAD_DOWN ->
                focusedCell = min(level.rows - 1, cur.first + 1) to cur.second
            android.view.KeyEvent.KEYCODE_DPAD_LEFT ->
                focusedCell = cur.first to max(0, cur.second - 1)
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT ->
                focusedCell = cur.first to min(level.cols - 1, cur.second + 1)
            android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_SPACE -> {
                val tile = tiles.getOrNull(cur.first)?.getOrNull(cur.second) ?: return true
                if (tile.kind != PipeKind.EMPTY && tile.kind != PipeKind.ACID) {
                    triggerAt(cur.first, cur.second, if (toolMode == ToolMode.INVERT) TileGesture.INVERT else TileGesture.CW)
                }
            }
            android.view.KeyEvent.KEYCODE_F -> {
                val tile = tiles.getOrNull(cur.first)?.getOrNull(cur.second) ?: return true
                if (tile.kind != PipeKind.EMPTY && tile.kind != PipeKind.ACID) {
                    triggerAt(cur.first, cur.second, TileGesture.INVERT)
                }
            }
            else -> return super.onKeyDown(keyCode, event)
        }
        invalidate()
        return true
    }
}

/** Small color helpers shared by the canvas code. */
object ColorUtils {
    fun rgba(r: Int, g: Int, b: Int, a: Float): Int =
        android.graphics.Color.argb((a * 255f).toInt().coerceIn(0, 255), r, g, b)
}
