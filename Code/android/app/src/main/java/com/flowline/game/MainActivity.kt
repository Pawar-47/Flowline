package com.flowline.game

import android.content.res.Configuration
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * App shell + game state machine — the port of App.tsx. Screens live in
 * Screens.kt, the canvas board in BoardView/BoardRenderer, rules in PipeLogic.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        val textures: ProceduralTextures by lazy { ProceduralTextures() }
        private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
    }

    lateinit var audio: AudioSynth
    lateinit var root: FrameLayout
    lateinit var container: LinearLayout
    lateinit var overlayHost: FrameLayout

    var save = SaveData()
    var screen = GameScreen.TITLE_MENU
    var level: LevelBlueprint = Levels.getCampaignLevel(1)
    var tiles: Array<Array<Tile>> = level.cloneLevel().tiles
    var sim: SimulationResult = PipeLogic.simulate(level, tiles, true)
    val history = ArrayDeque<Array<Array<Tile>>>()
    var moves = 0
    var elapsedSec = 0
    var flowEnabled = true
    var toolMode = ToolMode.ROTATE
    /** System pressure: 100% at start; bleeds while the valve is open and the circuit leaks. 0% fails. */
    var pressure = 100f
    var gameOverReason = FailReason.PRESSURE_LOST
    val movesLimit: Int get() = level.moveLimit
    val movesLeft: Int get() = max(0, level.moveLimit - moves)
    var combo = 0
    var runScore = 0
    var hintCell: HintCell? = null
    var summary: SummaryData? = null
    var showGuide = false
    var showAwards = false
    var resetKey = "init"
    val todayKey: String = Storage.getTodayKey()
    var playScreen: PlayScreen? = null
    var hudPanel: View? = null

    private var actionId = 0L
    private var lastTimerMs = 0L
    private var lastPressureMs = 0L
    private var lastHudMs = 0L
    private var lowPressureWarned = false
    private var winRunnable: Runnable? = null
    private val handler = Handler(Looper.getMainLooper())

    private fun cancelWinTimeout() {
        winRunnable?.let { handler.removeCallbacks(it) }
        winRunnable = null
    }

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        save = Storage.load(this)
        audio = AudioSynth(this).apply {
            muted = save.muted
            hapticsEnabled = save.haptics
        }
        Ui.uiHaptics = save.haptics
        flowEnabled = save.liveFlow

        root = FrameLayout(this).apply { setBackgroundColor(Pal.bgDeep) }
        container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Pal.bgDeep)
        }
        overlayHost = FrameLayout(this)
        root.addView(container, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(overlayHost, FrameLayout.LayoutParams(MATCH, MATCH))
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            container.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            overlayHost.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)

        setLevelState(Levels.getCampaignLevel(1))
        screen = GameScreen.TITLE_MENU
        render()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
    }

    override fun onStart() {
        super.onStart()
        lastTimerMs = System.currentTimeMillis()
        lastPressureMs = lastTimerMs
        lastHudMs = lastTimerMs
        handler.postDelayed(ticker, 250L)
    }

    override fun onStop() {
        handler.removeCallbacks(ticker)
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        winRunnable = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        playScreen = null
        render()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (showGuide || showAwards) {
                showGuide = false
                showAwards = false
                renderOverlays()
                return true
            }
        }
        if (screen != GameScreen.PLAYING || showGuide || showAwards) return super.onKeyDown(keyCode, event)
        return when (keyCode) {
            KeyEvent.KEYCODE_Z -> { undo(); true }
            KeyEvent.KEYCODE_H -> { hint(); true }
            KeyEvent.KEYCODE_R -> { resetLevel(); true }
            KeyEvent.KEYCODE_TAB -> {
                toolMode = if (toolMode == ToolMode.ROTATE) ToolMode.INVERT else ToolMode.ROTATE
                playScreen?.refresh()
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    // ------------------------------------------------------------------ rendering

    fun render() {
        hudPanel = null
        container.removeAllViews()
        container.addView(buildHeader(this), LinearLayout.LayoutParams(MATCH, WRAP))

        val holder = FrameLayout(this)
        container.addView(holder, LinearLayout.LayoutParams(MATCH, 0, 1f))

        when (screen) {
            GameScreen.TITLE_MENU -> {
                playScreen = null
                holder.addView(buildTitleScreen(this), FrameLayout.LayoutParams(MATCH, MATCH))
            }
            GameScreen.LEVEL_SELECT -> {
                playScreen = null
                holder.addView(buildLevelSelect(this), FrameLayout.LayoutParams(MATCH, MATCH))
            }
            GameScreen.PLAYING, GameScreen.ROUND_SUMMARY, GameScreen.GAME_OVER -> {
                val ps = playScreen ?: PlayScreen(this).also { playScreen = it }
                (ps.parent as? ViewGroup)?.removeView(ps)
                holder.addView(ps, FrameLayout.LayoutParams(MATCH, MATCH))
            }
        }
        renderOverlays()
    }

    fun renderOverlays() {
        overlayHost.removeAllViews()
        hudPanel = null
        if (showGuide) buildGuideOverlay(this)
        if (showAwards) buildAwardsOverlay(this)
        if (screen == GameScreen.ROUND_SUMMARY && summary != null) buildSummaryOverlay(this)
        if (screen == GameScreen.GAME_OVER) buildBreachOverlay(this)
    }

    private fun setLevelState(lvl: LevelBlueprint) {
        cancelWinTimeout()
        level = lvl.cloneLevel()
        tiles = PipeLogic.cloneTiles(level.tiles)
        history.clear()
        moves = 0
        elapsedSec = 0
        pressure = 100f
        gameOverReason = FailReason.PRESSURE_LOST
        lowPressureWarned = false
        combo = 0
        runScore = 0
        hintCell = null
        summary = null
        toolMode = ToolMode.ROTATE
        flowEnabled = true
        sim = PipeLogic.simulate(level, tiles, flowEnabled)
    }

    // ------------------------------------------------------------------ navigation / flow

    fun loadLevel(lvl: LevelBlueprint) {
        setLevelState(lvl)
        resetKey = "${level.id}-${System.currentTimeMillis()}"
        screen = GameScreen.PLAYING
        playScreen = null
        lastTimerMs = System.currentTimeMillis()
        lastPressureMs = lastTimerMs
        lastHudMs = lastTimerMs
        render()
    }

    fun startCampaign(id: Int = 1) = loadLevel(Levels.getLevel(id))

    fun startDaily() = loadLevel(Levels.generateDailyLevel(todayKey))

    fun startEndless(difficulty: String) =
        loadLevel(Levels.generateProceduralLevel(difficulty, (Math.random() * 999999).toInt() + 1))

    fun goTitle() {
        cancelWinTimeout()
        screen = GameScreen.TITLE_MENU
        playScreen = null
        summary = null
        render()
    }

    fun goLevelSelect() {
        cancelWinTimeout()
        screen = GameScreen.LEVEL_SELECT
        playScreen = null
        render()
    }

    fun resetLevel() {
        cancelWinTimeout()
        tiles = PipeLogic.cloneTiles(level.tiles)
        history.clear()
        moves = 0
        elapsedSec = 0
        pressure = 100f
        gameOverReason = FailReason.PRESSURE_LOST
        lowPressureWarned = false
        combo = 0
        runScore = 0
        hintCell = null
        summary = null
        flowEnabled = true
        sim = PipeLogic.simulate(level, tiles, flowEnabled)
        resetKey = "${level.id}-reset-${System.currentTimeMillis()}"
        screen = GameScreen.PLAYING
        lastTimerMs = System.currentTimeMillis()
        lastPressureMs = lastTimerMs
        lastHudMs = lastTimerMs
        render()
        playScreen?.refresh()
    }

    fun undo() {
        if (history.isEmpty() || screen != GameScreen.PLAYING) return
        // Undo restores the board, but the spent move stays committed to the budget.
        tiles = history.removeLast()
        hintCell = null
        sim = PipeLogic.simulate(level, tiles, flowEnabled)
        audio.playRotate(false)
        playScreen?.refresh()
    }

    fun hint() {
        if (screen != GameScreen.PLAYING || sim.isWon) return
        val hint = PipeLogic.pickHintTile(tiles, sim) ?: return
        hintCell = hint
        audio.playHint()
        playScreen?.refresh()
    }

    fun toggleMute() {
        save.muted = !save.muted
        audio.muted = save.muted
        Storage.persist(this, save)
        playScreen?.refresh()
    }

    fun toggleHaptics() {
        save.haptics = !save.haptics
        audio.hapticsEnabled = save.haptics
        Ui.uiHaptics = save.haptics
        Storage.persist(this, save)
        playScreen?.refresh()
    }

    fun cycleTheme() {
        save.theme = when (save.theme) {
            SurfaceTheme.VAULT -> SurfaceTheme.BLUEPRINT
            SurfaceTheme.BLUEPRINT -> SurfaceTheme.TITANIUM
            SurfaceTheme.TITANIUM -> SurfaceTheme.VAULT
        }
        Storage.persist(this, save)
        playScreen?.refresh()
    }

    fun toggleFlow() {
        flowEnabled = !flowEnabled
        if (flowEnabled) audio.playFlowSurge(0.8f)
        sim = PipeLogic.simulate(level, tiles, flowEnabled)
        lastPressureMs = System.currentTimeMillis()
        playScreen?.refresh()
        if (flowEnabled && sim.isWon) checkVictory()
    }

    fun handleTileAction(r: Int, c: Int, gesture: TileGesture) {
        if (screen != GameScreen.PLAYING || sim.isWon) return
        val target = tiles.getOrNull(r)?.getOrNull(c) ?: return
        if (target.kind == PipeKind.EMPTY || target.kind == PipeKind.ACID) return

        val wantsInvert = gesture == TileGesture.INVERT ||
            target.kind == PipeKind.DIVERTER || target.kind == PipeKind.FLIPPER

        val prevSnapshot = PipeLogic.cloneTiles(tiles)
        val nextTiles = PipeLogic.cloneTiles(tiles)
        val prevSimRef = sim
        val prevPressurized = sim.pressurizedTileCount
        val prevAcid = sim.acidSpills.size
        val prevLeaks = sim.leaks.size
        val prevCorroded = sim.corrodedCells.size

        var coords: List<Pair<Int, Int>> = emptyList()
        var didInvert = false

        if (wantsInvert && PipeLogic.canInvertTile(target)) {
            coords = PipeLogic.applyTileInvert(nextTiles, r, c)
            didInvert = true
        } else if (gesture == TileGesture.INVERT && !PipeLogic.canInvertTile(target)) {
            // Graceful fallback: inverting a normal pipe rotates it CCW
            if (target.locked) {
                audio.playLocked()
                actionId++
                playScreen?.board?.triggerAction(actionId, emptyList(), -1, false, r to c, null, Pal.amber200)
                return
            }
            val res = PipeLogic.applyTileRotation(nextTiles, r, c, -1)
            coords = res.coords
            didInvert = res.inverted
        } else {
            if (target.locked) {
                audio.playLocked()
                actionId++
                playScreen?.board?.triggerAction(
                    actionId, emptyList(),
                    if (gesture == TileGesture.CCW) -1 else 1,
                    false, r to c, null, Pal.amber200
                )
                return
            }
            val res = PipeLogic.applyTileRotation(
                nextTiles, r, c,
                if (gesture == TileGesture.CCW) -1 else 1
            )
            coords = res.coords
            didInvert = res.inverted
        }

        if (coords.isEmpty()) return

        history.addLast(prevSnapshot)
        while (history.size > 61) history.removeFirst()
        tiles = nextTiles
        moves++
        hintCell = null

        var popupText: String? = null
        var popupColor = Pal.amber200

        if (didInvert) {
            audio.playInvert()
            popupText = "FLIP"
            popupColor = Pal.sky300
        } else {
            audio.playRotate(target.coupledGroup != null)
        }

        if (flowEnabled) {
            val nextSim = PipeLogic.simulate(level, nextTiles, true)
            val spike = PipeLogic.pressureSpikeForMove(prevSimRef, nextSim)
            if (spike > 0f) {
                pressure = max(0f, pressure - spike)
            }
            if (nextSim.acidSpills.size > prevAcid) {
                audio.playAcidSizzle()
                combo = 0
                popupText = "ACID!"
                popupColor = Pal.lime400
            } else if (nextSim.corrodedCells.size > prevCorroded) {
                combo = 0
                audio.playAcidSizzle()
                popupText = "CORRODED!"
                popupColor = Pal.lime300
            } else if (nextSim.pressurizedTileCount > prevPressurized && nextSim.leaks.size <= prevLeaks) {
                combo = min(8, combo + 1)
                val pts = 50 * combo
                runScore += pts
                if (combo >= 2) {
                    audio.playCombo(combo)
                    popupText = "+$pts · ×$combo"
                    popupColor = Pal.emerald300
                } else {
                    audio.playFlowSurge(0.7f)
                }
            } else if (nextSim.pressurizedTileCount > prevPressurized) {
                audio.playFlowSurge(0.55f)
            } else if (nextSim.leaks.size > prevLeaks) {
                combo = 0
                audio.playLeakPulse()
            }
        }

        sim = PipeLogic.simulate(level, tiles, flowEnabled)

        actionId++
        playScreen?.board?.triggerAction(
            actionId, coords,
            if (gesture == TileGesture.CCW) -1 else 1,
            didInvert, null, popupText, popupColor
        )
        playScreen?.refresh()

        if (sim.isWon) {
            checkVictory()
            return
        }
        if (pressure <= 0f) {
            failLevel(FailReason.PRESSURE_LOST)
            return
        }
        if (moves >= level.moveLimit) {
            failLevel(FailReason.OUT_OF_MOVES)
        }
    }

    private fun failLevel(reason: FailReason) {
        if (screen != GameScreen.PLAYING) return
        cancelWinTimeout()
        gameOverReason = reason
        audio.playBreachAlarm()
        screen = GameScreen.GAME_OVER
        render()
    }

    private fun checkVictory() {
        if (screen != GameScreen.PLAYING || !sim.isWon || summary != null) return

        val stars = PipeLogic.calculateStars(moves, level.parMoves, level.star2Moves)
        val movesLeft = max(0, level.moveLimit - moves)
        val efficiencyBonus = movesLeft * 12
        val pressureBonus = (pressure * 4f).roundToInt()
        val scoreEarned = runScore + efficiencyBonus + pressureBonus + 120 + level.rows * 25

        val prevRec = save.completed[level.id]
        val isNewBest = !level.isProcedural &&
            (prevRec == null || stars > prevRec.stars || (stars == prevRec.stars && moves < prevRec.bestMoves))

        audio.playVictory(stars)

        val (next, unlocked) = Storage.recordLevelCompletion(
            this, save,
            Storage.CompletionParams(
                levelId = level.id,
                isProcedural = level.isProcedural,
                isDaily = level.isDaily,
                stars = stars,
                moves = moves,
                timeSec = elapsedSec,
                scoreEarned = scoreEarned,
                hasAcid = level.hasAcidHazards,
                hasInverters = level.hasInverters,
                hasDualFluid = level.sources.any { it.fluid == FluidType.AMBER }
            )
        )
        save = next
        summary = SummaryData(
            stars, moves, level.parMoves, elapsedSec, scoreEarned, isNewBest, unlocked,
            level.moveLimit, pressure.toInt()
        )

        cancelWinTimeout()
        val win = Runnable {
            if (screen == GameScreen.PLAYING) {
                screen = GameScreen.ROUND_SUMMARY
                render()
            }
        }
        winRunnable = win
        handler.postDelayed(win, 700L)
    }

    private fun tick() {
        if (screen != GameScreen.PLAYING || sim.isWon) return
        val now = System.currentTimeMillis()
        var dirty = false
        if (now - lastTimerMs >= 1000L) {
            lastTimerMs = now
            elapsedSec++
            dirty = true
        }
        val dtMs = (now - lastPressureMs).coerceIn(0L, 600L)
        lastPressureMs = now
        if (flowEnabled && pressure > 0f) {
            val rate = PipeLogic.pressureDrainPerSecond(sim)
            if (rate > 0f) {
                pressure = max(0f, pressure - rate * (dtMs / 1000f))
                if (!lowPressureWarned && pressure <= 20f) {
                    lowPressureWarned = true
                    audio.playLeakPulse()
                }
                if (now - lastHudMs >= 350L) {
                    lastHudMs = now
                    dirty = true
                }
                if (pressure <= 0f) {
                    playScreen?.refresh()
                    failLevel(FailReason.PRESSURE_LOST)
                    return
                }
            }
        }
        if (dirty) playScreen?.refresh()
    }

    private fun handleBack() {
        if (showGuide || showAwards) {
            showGuide = false
            showAwards = false
            renderOverlays()
            return
        }
        if (hudPanel != null) {
            playScreen?.closeHudPanel()
            return
        }
        when (screen) {
            GameScreen.TITLE_MENU -> finish()
            GameScreen.LEVEL_SELECT -> goTitle()
            GameScreen.PLAYING, GameScreen.ROUND_SUMMARY, GameScreen.GAME_OVER -> goLevelSelect()
        }
    }

    // ------------------------------------------------------------------ derived values

    fun rank(): PipeLogic.Rank = PipeLogic.getEngineerRank(save.totalScore)

    fun totalCampaignStars(): Int = save.completed.values.sumOf { it.stars }

    fun activeDrains(): Int = sim.drainStatus.count { !it.decoy }

    fun sealedDrains(): Int = sim.drainStatus.count { !it.decoy && it.connected }

    fun projectedStars(): Int = when {
        moves <= level.parMoves -> 3
        moves <= level.star2Moves -> 2
        else -> 1
    }

    fun nextCampaignExists(): Boolean = !level.isProcedural
}
