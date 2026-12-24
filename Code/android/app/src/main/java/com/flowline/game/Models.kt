package com.flowline.game

/** Direction bit flags identical to the web build (N=1, E=2, S=4, W=8). */
const val DIR_N = 1
const val DIR_E = 2
const val DIR_S = 4
const val DIR_W = 8
val ALL_DIRS = intArrayOf(DIR_N, DIR_E, DIR_S, DIR_W)

enum class FluidType { WATER, AMBER }

enum class CellFluid { NONE, WATER, AMBER, MIXED }

enum class PipeKind {
    EMPTY, ACID, STRAIGHT, ELBOW, TEE, CROSS, BRIDGE, TURBINE, CHECK, DIVERTER, FLIPPER
}

data class Tile(
    val kind: PipeKind,
    var rot: Int = 0,
    val solvedRot: Int = 0,
    val locked: Boolean = false,
    val coupledGroup: Int? = null,
    val invertible: Boolean = false,
    var inverted: Boolean = false,
    val solvedInverted: Boolean = false,
    val reinforced: Boolean = false
) {
    fun copyTile(): Tile = copy()
}

data class ManifoldValve(
    var col: Int,
    val fluid: FluidType,
    val decoy: Boolean = false
)

class LevelBlueprint(
    val id: Int,
    val code: String,
    val name: String,
    val subtitle: String,
    val difficulty: String,
    val mechanicTag: String?,
    val rows: Int,
    val cols: Int,
    val sources: List<ManifoldValve>,
    val drains: List<ManifoldValve>,
    val tiles: Array<Array<Tile>>,
    val parMoves: Int,
    val star2Moves: Int,
    val isProcedural: Boolean = false,
    val isDaily: Boolean = false,
    val hasAcidHazards: Boolean = false,
    val hasInverters: Boolean = false,
    /** Hard move budget: every rotation/invert costs one move; running out fails the chamber. */
    val moveLimit: Int = star2Moves + 3
) {
    fun cloneLevel(): LevelBlueprint = LevelBlueprint(
        id, code, name, subtitle, difficulty, mechanicTag, rows, cols,
        sources.map { it.copy() },
        drains.map { it.copy() },
        PipeLogic.cloneTiles(tiles),
        parMoves, star2Moves, isProcedural, isDaily, hasAcidHazards, hasInverters, moveLimit
    )
}

class CellFlowInfo(
    var fluid: CellFluid = CellFluid.NONE,
    var ewFluid: CellFluid? = null,
    var dist: Int = -1,
    var ewDist: Int? = null,
    var entryDirs: Int = 0,
    var ewEntryDirs: Int? = null,
    var isTurbinePowered: Boolean = false,
    var corroding: Boolean = false,
    var blockedBackflow: Boolean = false,
    var corroded: Boolean = false
)

data class LeakPoint(
    val r: Int,
    val c: Int,
    val dir: Int,
    val fluid: CellFluid,
    val intoAcid: Boolean = false
)

class DrainStatus(
    val col: Int,
    val fluid: FluidType,
    val decoy: Boolean,
    var connected: Boolean = false,
    var wrongFluid: Boolean = false,
    var corroded: Boolean = false
)

class SimulationResult(
    val cells: Array<Array<CellFlowInfo>>,
    val leaks: List<LeakPoint>,
    val acidSpills: List<LeakPoint>,
    val mixingCells: List<Pair<Int, Int>>,
    val sourceConnected: BooleanArray,
    val drainStatus: List<DrainStatus>,
    val turbinesTotal: Int,
    val turbinesPowered: Int,
    val pressurizedTileCount: Int,
    val totalPipeTiles: Int,
    val allDrainsSatisfied: Boolean,
    val allTurbinesSatisfied: Boolean,
    val isWon: Boolean,
    val pressurePercent: Int,
    val maxDist: Int,
    /** Tiles eaten by the acid back-flood (acid flows backwards through mated pipes). */
    val corrodedCells: List<Pair<Int, Int>> = emptyList()
)

enum class SurfaceTheme { VAULT, BLUEPRINT, TITANIUM }

enum class ToolMode { ROTATE, INVERT }

enum class TileGesture { CW, CCW, INVERT }

enum class GameScreen { TITLE_MENU, PLAYING, LEVEL_SELECT, ROUND_SUMMARY, GAME_OVER }

data class AchievementDef(val id: String, val title: String, val description: String)

class LevelRecord(
    var stars: Int,
    var bestMoves: Int,
    var bestTimeSec: Int,
    var bestScore: Int
)

class SaveData(
    var completed: MutableMap<Int, LevelRecord> = mutableMapOf(),
    var highestUnlocked: Int = 1,
    var endlessCleared: Int = 0,
    var totalScore: Int = 0,
    var dailyCompletedKey: String? = null,
    var achievements: MutableList<String> = mutableListOf(),
    var muted: Boolean = false,
    var haptics: Boolean = true,
    var liveFlow: Boolean = true,
    var theme: SurfaceTheme = SurfaceTheme.VAULT
)

data class HintCell(
    val r: Int,
    val c: Int,
    val neededCw: Int,
    val needsInvert: Boolean,
    val startedAt: Long
)

data class SummaryData(
    val stars: Int,
    val moves: Int,
    val par: Int,
    val timeSec: Int,
    val scoreEarned: Int,
    val isNewBest: Boolean,
    val unlockedAwards: List<AchievementDef>,
    val moveLimit: Int = par,
    val pressureLeft: Int = 100
)

enum class FailReason { PRESSURE_LOST, OUT_OF_MOVES }

data class TileAnimState(
    var angle: Float = 0f,
    var targetAngle: Float = 0f,
    var angularVel: Float = 0f,
    var bounce: Float = 0f,
    var lockShake: Float = 0f,
    var flipAnim: Float = 0f,
    var turbineAngle: Float = 0f,
    var turbineSpeed: Float = 0f
)

enum class ParticleKind { DROPLET, STEAM, SPARK, CONFETTI, ACID }

class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val size: Float,
    val color: Int,
    val kind: ParticleKind,
    val gravity: Float
)

class FloatingPopup(
    var x: Float,
    var y: Float,
    val text: String,
    val color: Int,
    var life: Float,
    val maxLife: Float
)
