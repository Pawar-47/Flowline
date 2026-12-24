package com.flowline.game

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/**
 * Direct port of src/game/levels.ts: the exact mulberry32 generator, the cell
 * token parser, the 16 handcrafted campaign chambers (same paths, options and
 * seeds), the daily chamber and the four endless difficulty generators.
 */
object Levels {

    class Mulberry32(seedBits: Int) {
        private var a: Int = seedBits
        fun next(): Double {
            a += 0x6d2b79f5
            var t = (a xor (a ushr 15)) * (1 or a)
            t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
            return (t xor (t ushr 14)).toUInt().toDouble() / 4294967296.0
        }
        fun nextInt(bound: Int): Int = (next() * bound).toInt()
    }

    fun hashDateKey(dateKey: String): Int {
        var h = 2166136261.toInt()
        for (ch in dateKey) {
            h = h xor ch.code
            h *= 16777619
        }
        val absH = if (h.toLong() < 0) -h.toLong() else h.toLong()
        return (absH + 17L).toInt()
    }

    fun parseCellToken(tokenRaw: String): Tile {
        val token = tokenRaw.trim()
        if (token.isEmpty() || token == ".") return Tile(PipeKind.EMPTY, 0, 0)
        if (token == "%") return Tile(PipeKind.ACID, rot = 0, solvedRot = 0, locked = true)

        val ch = token[0]
        val rest = token.substring(1)
        val locked = rest.contains('!')
        val invertibleFlag = rest.contains('i')
        val reinforced = rest.contains('r')
        val groupMatch = Regex("[1-9]").find(rest)
        val coupledGroup = groupMatch?.value?.toIntOrNull()

        var kind = PipeKind.EMPTY
        var solvedRot = 0
        var solvedInverted = false
        var invertible = invertibleFlag

        when (ch) {
            'V' -> { kind = PipeKind.STRAIGHT; solvedRot = 0 }
            'H' -> { kind = PipeKind.STRAIGHT; solvedRot = 1 }
            'L' -> { kind = PipeKind.ELBOW; solvedRot = 0 }
            'F' -> { kind = PipeKind.ELBOW; solvedRot = 1 }
            '7' -> { kind = PipeKind.ELBOW; solvedRot = 2 }
            'J' -> { kind = PipeKind.ELBOW; solvedRot = 3 }
            'K' -> { kind = PipeKind.TEE; solvedRot = 0 }
            'T' -> { kind = PipeKind.TEE; solvedRot = 1 }
            'D' -> { kind = PipeKind.TEE; solvedRot = 2 }
            'A' -> { kind = PipeKind.TEE; solvedRot = 3 }
            'X' -> { kind = PipeKind.CROSS; solvedRot = 0 }
            'B' -> { kind = PipeKind.BRIDGE; solvedRot = 0 }
            't' -> { kind = PipeKind.TURBINE; solvedRot = 0 }
            'y' -> { kind = PipeKind.TURBINE; solvedRot = 1 }
            '^' -> { kind = PipeKind.CHECK; solvedRot = 0 }
            '>' -> { kind = PipeKind.CHECK; solvedRot = 1 }
            'v' -> { kind = PipeKind.CHECK; solvedRot = 2 }
            '<' -> { kind = PipeKind.CHECK; solvedRot = 3 }
            'P' -> { kind = PipeKind.DIVERTER; solvedRot = 0; solvedInverted = false; invertible = true }
            'Q' -> { kind = PipeKind.DIVERTER; solvedRot = 0; solvedInverted = true; invertible = true }
            'm' -> { kind = PipeKind.FLIPPER; solvedRot = 0; solvedInverted = false; invertible = true }
            'n' -> { kind = PipeKind.FLIPPER; solvedRot = 1; solvedInverted = false; invertible = true }
            'o' -> { kind = PipeKind.FLIPPER; solvedRot = 2; solvedInverted = false; invertible = true }
            'p' -> { kind = PipeKind.FLIPPER; solvedRot = 3; solvedInverted = false; invertible = true }
            else -> { kind = PipeKind.EMPTY; solvedRot = 0 }
        }

        return Tile(
            kind = kind,
            rot = solvedRot,
            solvedRot = solvedRot,
            locked = locked || kind == PipeKind.BRIDGE,
            coupledGroup = coupledGroup,
            invertible = invertible,
            inverted = solvedInverted,
            solvedInverted = solvedInverted,
            reinforced = reinforced
        )
    }

    private fun parseGrid(grid: List<String>): Array<Array<Tile>> {
        return Array(grid.size) { r ->
            grid[r].trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                .map { parseCellToken(it) }.toTypedArray()
        }
    }

    fun scrambleTiles(solved: Array<Array<Tile>>, seedBits: Int, scrambleFraction: Double = 0.88): Array<Array<Tile>> {
        val rng = Mulberry32(seedBits)
        val grid = PipeLogic.cloneTiles(solved)
        val rows = grid.size
        val cols = grid[0].size
        val handledGroups = HashSet<Int>()

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val t = grid[r][c]
                val group = t.coupledGroup
                if (group != null && handledGroups.add(group)) {
                    val steps = 1 + rng.nextInt(3)
                    repeat(steps) { PipeLogic.applyTileRotation(grid, r, c, 1) }
                }
            }
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val t = grid[r][c]
                if (t.kind == PipeKind.EMPTY || t.kind == PipeKind.ACID || t.locked || t.coupledGroup != null) continue

                if (t.kind == PipeKind.DIVERTER || t.kind == PipeKind.FLIPPER) {
                    if (rng.next() < 0.88) t.inverted = !t.solvedInverted
                    continue
                }

                if (t.kind == PipeKind.CHECK && t.invertible && rng.next() < 0.65) {
                    t.inverted = !t.solvedInverted
                    continue
                }

                val period = PipeLogic.getRotationPeriod(t.kind)
                if (period <= 1) continue
                if (rng.next() < scrambleFraction) {
                    val delta = 1 + rng.nextInt(period - 1)
                    t.rot = (t.solvedRot + delta) % 4
                }
            }
        }
        return grid
    }

    private fun dirMaskToToken(
        mask: Int,
        turbine: Boolean = false,
        checkDir: Int? = null,
        checkInvertible: Boolean = false,
        locked: Boolean = false,
        reinforced: Boolean = false,
        flipper: Boolean = false,
        group: Int? = null
    ): String {
        val n = (mask and DIR_N) != 0
        val e = (mask and DIR_E) != 0
        val s = (mask and DIR_S) != 0
        val w = (mask and DIR_W) != 0
        val count = (if (n) 1 else 0) + (if (e) 1 else 0) + (if (s) 1 else 0) + (if (w) 1 else 0)
        var ch = "."
        if (count == 4) ch = "X"
        else if (count == 3) {
            ch = when {
                !w -> "K"
                !n -> "T"
                !e -> "D"
                else -> "A"
            }
        } else if (count == 2) {
            ch = when {
                n && s -> if (turbine) "t" else "V"
                e && w -> if (turbine) "y" else "H"
                n && e -> if (flipper) "m" else "L"
                e && s -> if (flipper) "n" else "F"
                s && w -> if (flipper) "o" else "7"
                w && n -> if (flipper) "p" else "J"
                else -> "."
            }
        }
        if (checkDir != null) {
            ch = when (checkDir) {
                DIR_N -> "^"
                DIR_E -> ">"
                DIR_S -> "v"
                DIR_W -> "<"
                else -> ch
            }
        }
        var extra = ""
        if (locked) extra += "!"
        if (checkInvertible) extra += "i"
        if (reinforced) extra += "r"
        if (group != null) extra += group.toString()
        return ch + extra
    }

    fun buildCleanGridFromPaths(
        rows: Int,
        cols: Int,
        sources: List<ManifoldValve>,
        drains: List<ManifoldValve>,
        paths: List<List<Pair<Int, Int>>>,
        anchors: Set<Pair<Int, Int>> = emptySet(),
        turbines: Set<Pair<Int, Int>> = emptySet(),
        checks: Set<Pair<Int, Int>> = emptySet(),
        invertChecks: Set<Pair<Int, Int>> = emptySet(),
        flippers: Set<Pair<Int, Int>> = emptySet(),
        diverters: Map<Pair<Int, Int>, Boolean> = emptyMap(),
        coupled: List<Pair<Pair<Int, Int>, Pair<Int, Int>>> = emptyList(),
        bridges: Set<Pair<Int, Int>> = emptySet(),
        acids: Set<Pair<Int, Int>> = emptySet(),
        reinforced: Set<Pair<Int, Int>> = emptySet()
    ): List<String> {
        val masks = Array(rows) { IntArray(cols) }
        val checkDirs = HashMap<Pair<Int, Int>, Int>()
        val groupMap = HashMap<Pair<Int, Int>, Int>()
        coupled.forEachIndexed { idx, (a, b) ->
            groupMap[a] = idx + 1
            groupMap[b] = idx + 1
        }

        for (path in paths) {
            for (i in path.indices) {
                val (r, c) = path[i]
                if (i > 0) {
                    val (pr, pc) = path[i - 1]
                    if (pr == r - 1) masks[r][c] = masks[r][c] or DIR_N
                    if (pr == r + 1) masks[r][c] = masks[r][c] or DIR_S
                    if (pc == c + 1) masks[r][c] = masks[r][c] or DIR_E
                    if (pc == c - 1) masks[r][c] = masks[r][c] or DIR_W
                }
                if (i < path.size - 1) {
                    val (nr, nc) = path[i + 1]
                    val outDir = when {
                        nr == r - 1 -> DIR_N
                        nr == r + 1 -> DIR_S
                        nc == c + 1 -> DIR_E
                        else -> DIR_W
                    }
                    masks[r][c] = masks[r][c] or outDir
                    val key = r to c
                    if ((key in checks || key in invertChecks) && !checkDirs.containsKey(key)) {
                        checkDirs[key] = outDir
                    }
                }
            }
        }

        for (src in sources) masks[0][src.col] = masks[0][src.col] or DIR_N
        for (dr in drains) {
            if (!dr.decoy) masks[rows - 1][dr.col] = masks[rows - 1][dr.col] or DIR_S
        }

        val gridRows = ArrayList<String>(rows)
        for (r in 0 until rows) {
            val tokens = ArrayList<String>(cols)
            for (c in 0 until cols) {
                val key = r to c
                val token = when {
                    key in acids -> "%"
                    key in bridges -> "B" + (if (key in reinforced) "r" else "")
                    diverters.containsKey(key) ->
                        (if (diverters[key] == true) "Q" else "P") + (if (key in reinforced) "r" else "")
                    masks[r][c] == 0 -> "."
                    else -> dirMaskToToken(
                        masks[r][c],
                        turbine = key in turbines,
                        checkDir = checkDirs[key],
                        checkInvertible = key in invertChecks,
                        locked = key in anchors,
                        reinforced = key in reinforced,
                        flipper = key in flippers,
                        group = groupMap[key]
                    )
                }
                tokens.add(token)
            }
            gridRows.add(tokens.joinToString(" "))
        }
        return gridRows
    }

    private class RawLevelDef(
        val id: Int,
        val code: String,
        val name: String,
        val subtitle: String,
        val difficulty: String,
        val mechanicTag: String?,
        val sources: List<ManifoldValve>,
        val drains: List<ManifoldValve>,
        val grid: List<String>,
        val seed: Int,
        val scrambleFraction: Double = 0.88
    )

    private fun buildCampaignLevel(def: RawLevelDef): LevelBlueprint {
        val solvedTiles = parseGrid(def.grid)
        val rows = solvedTiles.size
        val cols = solvedTiles[0].size
        val scrambled = scrambleTiles(solvedTiles, def.seed, def.scrambleFraction)
        val parMoves = PipeLogic.computeParMoves(scrambled)
        val star2Moves = max(parMoves + 4, ceil(parMoves * 1.48).toInt())
        val moveLimit = moveLimitFor(parMoves, star2Moves)

        var hasAcidHazards = false
        var hasInverters = false
        for (row in solvedTiles) {
            for (t in row) {
                if (t.kind == PipeKind.ACID) hasAcidHazards = true
                if (t.kind == PipeKind.DIVERTER || t.kind == PipeKind.FLIPPER || t.invertible) hasInverters = true
            }
        }

        return LevelBlueprint(
            id = def.id,
            code = def.code,
            name = def.name,
            subtitle = def.subtitle,
            difficulty = def.difficulty,
            mechanicTag = def.mechanicTag,
            rows = rows,
            cols = cols,
            sources = def.sources,
            drains = def.drains,
            tiles = scrambled,
            parMoves = parMoves,
            star2Moves = star2Moves,
            hasAcidHazards = hasAcidHazards,
            hasInverters = hasInverters,
            moveLimit = moveLimit
        )
    }

    /** Hard move budget. Campaign/procedural budgets leave room to learn; ladder budgets are tight. */
    private fun moveLimitFor(par: Int, star2: Int, tight: Boolean = false): Int =
        if (tight) max(star2 + 1, ceil(par * 1.42).toInt())
        else maxOf(star2 + 3, ceil(par * 1.6).toInt(), par + 8)

    private fun water() = FluidType.WATER

    private fun def(
        id: Int,
        code: String,
        name: String,
        subtitle: String,
        difficulty: String,
        mechanicTag: String?,
        rows: Int,
        cols: Int,
        sources: List<ManifoldValve>,
        drains: List<ManifoldValve>,
        paths: List<List<Pair<Int, Int>>>,
        seed: Int,
        scrambleFraction: Double = 0.88,
        anchors: Set<Pair<Int, Int>> = emptySet(),
        turbines: Set<Pair<Int, Int>> = emptySet(),
        checks: Set<Pair<Int, Int>> = emptySet(),
        invertChecks: Set<Pair<Int, Int>> = emptySet(),
        flippers: Set<Pair<Int, Int>> = emptySet(),
        diverters: Map<Pair<Int, Int>, Boolean> = emptyMap(),
        coupled: List<Pair<Pair<Int, Int>, Pair<Int, Int>>> = emptyList(),
        bridges: Set<Pair<Int, Int>> = emptySet(),
        acids: Set<Pair<Int, Int>> = emptySet(),
        reinforced: Set<Pair<Int, Int>> = emptySet()
    ): RawLevelDef {
        val grid = buildCleanGridFromPaths(
            rows, cols, sources, drains, paths,
            anchors = anchors, turbines = turbines, checks = checks, invertChecks = invertChecks,
            flippers = flippers, diverters = diverters, coupled = coupled, bridges = bridges,
            acids = acids, reinforced = reinforced
        )
        return RawLevelDef(id, code, name, subtitle, difficulty, mechanicTag, sources, drains, grid, seed, scrambleFraction)
    }

    private fun p(vararg cells: Pair<Int, Int>): List<Pair<Int, Int>> = cells.toList()

    private val campaignDefs: List<RawLevelDef> = listOf(
        // 01. First Flow
        def(
            1, "01", "First Flow",
            "Rotate machined steel conduits to carry pressurized water into the bottom drain.",
            "Easy", "Classic Pipes", 6, 5,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(3, water())),
            paths = listOf(
                p(0 to 1, 1 to 1, 1 to 2, 1 to 3, 2 to 3, 3 to 3, 3 to 2, 4 to 2, 5 to 2, 5 to 3)
            ),
            seed = 101
        ),
        // 02. Brass Split
        def(
            2, "02", "Brass Split",
            "Feed two collector valves from one pressure header with zero open leaks.",
            "Easy", "T-Junctions", 6, 5,
            sources = listOf(ManifoldValve(2, water())),
            drains = listOf(ManifoldValve(1, water()), ManifoldValve(3, water())),
            paths = listOf(
                p(0 to 2, 1 to 2, 1 to 1, 2 to 1, 3 to 1, 4 to 1, 5 to 1),
                p(1 to 2, 1 to 3, 2 to 3, 3 to 3, 4 to 3, 5 to 3),
                p(3 to 1, 3 to 2, 3 to 3)
            ),
            seed = 202
        ),
        // 03. Anchored Works
        def(
            3, "03", "Anchored Works",
            "Dark cast-iron anchor pipes are bolted solid. Align your route around them.",
            "Easy", "Locked Anchors", 7, 6,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(4, water())),
            paths = listOf(
                p(
                    0 to 1, 1 to 1, 1 to 2, 1 to 3, 2 to 3, 3 to 3, 3 to 2, 3 to 1,
                    4 to 1, 5 to 1, 5 to 2, 5 to 3, 5 to 4, 6 to 4
                )
            ),
            seed = 303,
            anchors = setOf(1 to 2, 3 to 1, 5 to 3)
        ),
        // 04. Turbine Run
        def(
            4, "04", "Turbine Run",
            "Spin both inline brass impellers under live pressure before sealing the drain.",
            "Medium", "Brass Turbines", 7, 6,
            sources = listOf(ManifoldValve(2, water())),
            drains = listOf(ManifoldValve(2, water())),
            paths = listOf(
                p(
                    0 to 2, 1 to 2, 1 to 3, 1 to 4, 2 to 4, 3 to 4, 3 to 3, 3 to 2,
                    3 to 1, 4 to 1, 5 to 1, 5 to 2, 6 to 2
                )
            ),
            seed = 404,
            anchors = setOf(1 to 3),
            turbines = setOf(2 to 4, 4 to 1)
        ),
        // 05. Check Valve
        def(
            5, "05", "Check Valve",
            "Glass check valves admit flow strictly along their arrow direction.",
            "Medium", "Check Valves", 8, 6,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(4, water())),
            paths = listOf(
                p(
                    0 to 1, 1 to 1, 1 to 2, 1 to 3, 1 to 4, 2 to 4, 3 to 4, 3 to 3, 3 to 2,
                    3 to 1, 4 to 1, 5 to 1, 5 to 2, 5 to 3, 5 to 4, 6 to 4, 7 to 4
                )
            ),
            seed = 505,
            checks = setOf(1 to 2, 3 to 3, 5 to 2, 6 to 4),
            turbines = setOf(2 to 4)
        ),
        // 06. Grand Conduit
        def(
            6, "06", "Grand Conduit",
            "OEM-grade tribute to your classic Level 6 blueprint with turbines, anchors, and decoy drain.",
            "Medium", "Classic Tribute", 10, 8,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(2, water(), decoy = true), ManifoldValve(6, water())),
            paths = listOf(
                p(
                    0 to 1, 0 to 2, 1 to 2, 1 to 3, 1 to 4, 1 to 5, 1 to 6, 2 to 6, 3 to 6,
                    4 to 6, 5 to 6, 6 to 6, 6 to 5, 6 to 4, 7 to 4, 7 to 5, 7 to 6, 8 to 6, 9 to 6
                ),
                p(1 to 4, 2 to 4, 3 to 4, 4 to 4, 4 to 5, 5 to 5, 6 to 5, 7 to 5),
                p(4 to 4, 5 to 4, 6 to 4),
                p(5 to 4, 5 to 5, 5 to 6)
            ),
            seed = 606,
            scrambleFraction = 0.92,
            anchors = setOf(1 to 3, 5 to 4),
            turbines = setOf(2 to 4, 8 to 6)
        ),
        // 07. Twin Overpass
        def(
            7, "07", "Twin Overpass",
            "Arched overpass bridges carry two streams cleanly past each other without mixing.",
            "Medium", "Overpass Bridge", 8, 7,
            sources = listOf(ManifoldValve(2, water()), ManifoldValve(4, water())),
            drains = listOf(ManifoldValve(1, water()), ManifoldValve(5, water())),
            paths = listOf(
                p(0 to 4, 1 to 4, 1 to 3, 2 to 3, 3 to 3, 4 to 3, 5 to 3, 5 to 2, 5 to 1, 6 to 1, 7 to 1),
                p(
                    0 to 2, 1 to 2, 1 to 1, 2 to 1, 3 to 1, 3 to 2, 3 to 3, 3 to 4, 3 to 5,
                    4 to 5, 5 to 5, 6 to 5, 7 to 5
                )
            ),
            seed = 707,
            bridges = setOf(3 to 3),
            turbines = setOf(6 to 1, 4 to 5)
        ),
        // 08. Mirror Rail
        def(
            8, "08", "Mirror Rail",
            "Rail-mounted chrome elbows invert across their diagonal axis with a 3D flip—tap directly to invert.",
            "Medium", "Invertible Pipes", 8, 7,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(5, water())),
            paths = listOf(
                p(
                    0 to 1, 1 to 1, 1 to 2, 1 to 3, 2 to 3, 3 to 3, 3 to 4, 3 to 5, 4 to 5,
                    5 to 5, 5 to 4, 5 to 3, 6 to 3, 6 to 4, 6 to 5, 7 to 5
                )
            ),
            seed = 808,
            flippers = setOf(1 to 1, 1 to 3, 3 to 3, 3 to 5, 5 to 3, 6 to 3),
            turbines = setOf(4 to 5),
            anchors = setOf(1 to 2)
        ),
        // 09. Baffle Diverter
        def(
            9, "09", "Baffle Diverter",
            "Diagonal baffle valves split one housing into two curved channels. Flip the baffle to align both curves.",
            "Hard", "Baffle Diverter", 8, 7,
            sources = listOf(ManifoldValve(2, water()), ManifoldValve(4, water())),
            drains = listOf(ManifoldValve(1, water()), ManifoldValve(5, water())),
            paths = listOf(
                p(0 to 2, 1 to 2, 1 to 3, 2 to 3, 3 to 3, 3 to 2, 3 to 1, 4 to 1, 5 to 1, 6 to 1, 7 to 1),
                p(0 to 4, 0 to 5, 1 to 5, 2 to 5, 3 to 5, 3 to 4, 3 to 3, 4 to 3, 5 to 3, 5 to 4, 5 to 5, 6 to 5, 7 to 5)
            ),
            seed = 909,
            diverters = mapOf((3 to 3) to true),
            turbines = setOf(6 to 1, 6 to 5)
        ),
        // 10. Acid Trench
        def(
            10, "10", "Acid Trench",
            "Glowing acid vats block placement and corrode any water that leaks into them. Route safely through titanium collars.",
            "Hard", "Acid Hazards", 8, 7,
            sources = listOf(ManifoldValve(1, water())),
            drains = listOf(ManifoldValve(5, water())),
            paths = listOf(
                p(
                    0 to 1, 1 to 1, 2 to 1, 2 to 2, 2 to 3, 2 to 4, 2 to 5, 3 to 5, 4 to 5, 4 to 4,
                    4 to 3, 4 to 2, 4 to 1, 5 to 1, 6 to 1, 6 to 2, 6 to 3, 6 to 4, 6 to 5, 7 to 5
                )
            ),
            seed = 1010,
            acids = setOf(0 to 3, 0 to 4, 0 to 5, 3 to 1, 3 to 2, 3 to 3, 5 to 3, 5 to 4, 5 to 5),
            reinforced = setOf(2 to 1, 2 to 2, 2 to 3, 4 to 1, 4 to 2, 4 to 3, 6 to 3, 6 to 4, 6 to 5),
            turbines = setOf(2 to 4, 6 to 2)
        ),
        // 11. Dual Fluids
        def(
            11, "11", "Dual Fluids",
            "Keep sapphire water (H2O) and amber coolant (OIL) separated across the overpass bridge.",
            "Hard", "Dual Fluid", 8, 7,
            sources = listOf(ManifoldValve(1, water()), ManifoldValve(5, FluidType.AMBER)),
            drains = listOf(ManifoldValve(5, water()), ManifoldValve(1, FluidType.AMBER)),
            paths = listOf(
                p(0 to 1, 1 to 1, 2 to 1, 3 to 1, 3 to 2, 3 to 3, 3 to 4, 3 to 5, 4 to 5, 5 to 5, 6 to 5, 7 to 5),
                p(0 to 5, 1 to 5, 1 to 4, 1 to 3, 2 to 3, 3 to 3, 4 to 3, 5 to 3, 5 to 2, 5 to 1, 6 to 1, 7 to 1)
            ),
            seed = 1111,
            bridges = setOf(3 to 3),
            turbines = setOf(6 to 5, 6 to 1)
        ),
        // 12. Coupled Gears
        def(
            12, "12", "Coupled Gears",
            "Numbered copper pipes share a gear linkage—rotating one turns its twin simultaneously.",
            "Hard", "Coupled Gears", 8, 7,
            sources = listOf(ManifoldValve(1, water()), ManifoldValve(5, water())),
            drains = listOf(ManifoldValve(2, water()), ManifoldValve(4, water())),
            paths = listOf(
                p(0 to 1, 1 to 1, 1 to 2, 2 to 2, 3 to 2, 4 to 2, 5 to 2, 6 to 2, 7 to 2),
                p(0 to 5, 1 to 5, 1 to 4, 2 to 4, 3 to 4, 4 to 4, 5 to 4, 6 to 4, 7 to 4)
            ),
            seed = 1212,
            coupled = listOf((1 to 1) to (1 to 4), (3 to 2) to (3 to 4)),
            turbines = setOf(5 to 2, 5 to 4)
        ),
        // 13. Caustic Crossing
        def(
            13, "13", "Caustic Crossing",
            "Thread sapphire water and amber coolant between acid vats over a reinforced overpass.",
            "Hard", "Acid + Dual", 8, 7,
            sources = listOf(ManifoldValve(1, water()), ManifoldValve(5, FluidType.AMBER)),
            drains = listOf(ManifoldValve(5, water()), ManifoldValve(1, FluidType.AMBER)),
            paths = listOf(
                p(0 to 1, 1 to 1, 2 to 1, 3 to 1, 3 to 2, 3 to 3, 3 to 4, 3 to 5, 4 to 5, 5 to 5, 6 to 5, 7 to 5),
                p(0 to 5, 1 to 5, 1 to 4, 1 to 3, 2 to 3, 3 to 3, 4 to 3, 5 to 3, 5 to 2, 5 to 1, 6 to 1, 7 to 1)
            ),
            seed = 1313,
            bridges = setOf(3 to 3),
            acids = setOf(0 to 3, 2 to 5, 4 to 1, 6 to 3, 7 to 3),
            reinforced = setOf(1 to 3, 2 to 3, 3 to 4, 4 to 3, 5 to 3, 5 to 2),
            turbines = setOf(6 to 5, 6 to 1)
        ),
        // 14. Inverted Flow
        def(
            14, "14", "Inverted Flow",
            "Flip the baffle diverter, rail elbows, and invertible check valves (press F or use Flip tool).",
            "Master", "Inverters + Bridge", 9, 8,
            sources = listOf(ManifoldValve(1, water()), ManifoldValve(6, FluidType.AMBER)),
            drains = listOf(ManifoldValve(6, water()), ManifoldValve(1, FluidType.AMBER)),
            paths = listOf(
                p(
                    0 to 1, 1 to 1, 1 to 2, 1 to 3, 2 to 3, 3 to 3, 3 to 4, 3 to 5, 4 to 5,
                    5 to 5, 6 to 5, 7 to 5, 7 to 6, 8 to 6
                ),
                p(
                    0 to 6, 1 to 6, 2 to 6, 3 to 6, 4 to 6, 5 to 6, 6 to 6, 6 to 5, 6 to 4,
                    6 to 3, 5 to 3, 4 to 3, 3 to 3, 3 to 2, 3 to 1, 4 to 1, 5 to 1, 6 to 1,
                    7 to 1, 8 to 1
                )
            ),
            seed = 1414,
            diverters = mapOf((3 to 3) to false),
            bridges = setOf(6 to 5),
            invertChecks = setOf(1 to 2, 4 to 6, 5 to 1),
            flippers = setOf(3 to 5, 6 to 3),
            turbines = setOf(4 to 5, 7 to 1)
        ),
        // 15. Corrosion Run
        def(
            15, "15", "Corrosion Run",
            "Thread dual high-pressure conduits between bubbling acid vats. Any spill damages hull integrity.",
            "Master", "Acid Labyrinth", 9, 8,
            sources = listOf(ManifoldValve(1, water()), ManifoldValve(6, water())),
            drains = listOf(ManifoldValve(2, water()), ManifoldValve(5, water())),
            paths = listOf(
                p(0 to 1, 1 to 1, 2 to 1, 2 to 2, 2 to 3, 3 to 3, 4 to 3, 4 to 2, 5 to 2, 6 to 2, 7 to 2, 8 to 2),
                p(0 to 6, 1 to 6, 2 to 6, 2 to 5, 2 to 4, 3 to 4, 4 to 4, 4 to 5, 5 to 5, 6 to 5, 7 to 5, 8 to 5),
                p(6 to 2, 6 to 3, 6 to 4, 6 to 5)
            ),
            seed = 1515,
            acids = setOf(0 to 3, 0 to 4, 1 to 3, 1 to 4, 3 to 1, 3 to 6, 5 to 0, 5 to 7, 7 to 3, 7 to 4),
            reinforced = setOf(2 to 3, 2 to 4, 3 to 3, 3 to 4, 6 to 3, 6 to 4),
            turbines = setOf(5 to 2, 5 to 5),
            flippers = setOf(2 to 1, 2 to 6),
            checks = setOf(6 to 3)
        ),
        // 16. The Hydrovault
        def(
            16, "16", "The Hydrovault",
            "Grand OEM finale: dual fluids, acid hazards, overpass bridge, flippers, invert-checks, gears, anchors, and triple turbines.",
            "Master", "Grand Finale", 9, 8,
            sources = listOf(
                ManifoldValve(1, water()),
                ManifoldValve(4, FluidType.AMBER),
                ManifoldValve(6, water())
            ),
            drains = listOf(
                ManifoldValve(1, FluidType.AMBER),
                ManifoldValve(3, water(), decoy = true),
                ManifoldValve(5, water())
            ),
            paths = listOf(
                p(0 to 1, 1 to 1, 2 to 1, 3 to 1, 3 to 2, 3 to 3, 3 to 4, 3 to 5, 4 to 5, 5 to 5, 6 to 5, 7 to 5, 8 to 5),
                p(0 to 6, 1 to 6, 2 to 6, 3 to 6, 4 to 6, 5 to 6, 5 to 5),
                p(0 to 4, 1 to 4, 1 to 3, 2 to 3, 3 to 3, 4 to 3, 5 to 3, 5 to 2, 5 to 1, 6 to 1, 7 to 1, 8 to 1)
            ),
            seed = 1616,
            scrambleFraction = 0.92,
            bridges = setOf(3 to 3),
            acids = setOf(0 to 2, 2 to 4, 4 to 1, 4 to 7, 7 to 3),
            reinforced = setOf(1 to 3, 2 to 3, 3 to 4, 4 to 3, 5 to 1, 6 to 3),
            anchors = setOf(1 to 1, 6 to 5),
            turbines = setOf(4 to 5, 2 to 3, 6 to 1),
            invertChecks = setOf(3 to 4, 5 to 2),
            coupled = listOf((2 to 6) to (4 to 6)),
            flippers = setOf(3 to 1, 5 to 3)
        )
    )

    val CAMPAIGN_LEVELS: List<LevelBlueprint> by lazy { campaignDefs.map { buildCampaignLevel(it) } }

    fun getCampaignLevel(id: Int): LevelBlueprint {
        val found = CAMPAIGN_LEVELS.firstOrNull { it.id == id } ?: CAMPAIGN_LEVELS[0]
        return found.cloneLevel()
    }

    fun cloneLevel(level: LevelBlueprint): LevelBlueprint = level.cloneLevel()

    fun buildSolvedTilesFromLevel(level: LevelBlueprint): Array<Array<Tile>> {
        return Array(level.rows) { r ->
            Array(level.cols) { c ->
                val t = level.tiles[r][c]
                t.copy(rot = t.solvedRot, inverted = t.solvedInverted)
            }
        }
    }

    // ---------------------------------------------------------------- procedural

    private class GenConfig(
        val rows: Int,
        val cols: Int,
        val dual: Boolean,
        val branches: Int,
        val turbines: Int,
        val checks: Int,
        val anchors: Int,
        val acids: Int,
        val flippers: Int
    )

    private fun configFor(difficulty: String): GenConfig = when (difficulty) {
        "Easy" -> GenConfig(6, 5, false, 1, 1, 0, 1, 0, 1)
        "Medium" -> GenConfig(7, 6, false, 2, 2, 1, 1, 2, 2)
        "Hard" -> GenConfig(8, 7, false, 2, 2, 2, 2, 4, 2)
        "Master" -> GenConfig(9, 8, true, 1, 3, 2, 2, 4, 2)
        else -> GenConfig(7, 6, false, 2, 2, 1, 1, 2, 2)
    }

    fun generateDailyLevel(dateKey: String): LevelBlueprint {
        val seed = hashDateKey(dateKey)
        val lvl = generateProceduralLevel("Hard", seed)
        return LevelBlueprint(
            id = 900,
            code = "DAY",
            name = "Daily · ${dateKey.substring(5)}",
            subtitle = "Fresh seeded daily chamber with acid hazards and rotating brass hardware.",
            difficulty = lvl.difficulty,
            mechanicTag = "Daily Challenge",
            rows = lvl.rows,
            cols = lvl.cols,
            sources = lvl.sources,
            drains = lvl.drains,
            tiles = lvl.tiles,
            parMoves = lvl.parMoves,
            star2Moves = lvl.star2Moves,
            isProcedural = true,
            isDaily = true,
            hasAcidHazards = lvl.hasAcidHazards,
            hasInverters = lvl.hasInverters,
            moveLimit = lvl.moveLimit
        )
    }

    fun generateProceduralLevel(difficulty: String, seed: Int): LevelBlueprint {
        val rng = Mulberry32(seed)
        val config = configFor(difficulty)
        val rows = config.rows
        val cols = config.cols

        if (config.dual) {
            val bridgeR = 2 + rng.nextInt(rows - 5)
            val bridgeC = 2 + rng.nextInt(cols - 4)
            val wSrc = 1
            val aSrc = cols - 2
            val wDrain = cols - 2
            val aDrain = 1

            val sources = listOf(
                ManifoldValve(wSrc, FluidType.WATER),
                ManifoldValve(aSrc, FluidType.AMBER)
            )
            val drains = listOf(
                ManifoldValve(aDrain, FluidType.AMBER),
                ManifoldValve(wDrain, FluidType.WATER)
            )

            val waterPath = mutableListOf<Pair<Int, Int>>()
            for (r in 0..bridgeR) waterPath.add(r to wSrc)
            for (c in (wSrc + 1)..wDrain) waterPath.add(bridgeR to c)
            for (r in (bridgeR + 1) until rows) waterPath.add(r to wDrain)

            val amberPath = mutableListOf<Pair<Int, Int>>()
            for (c in aSrc downTo bridgeC) amberPath.add(0 to c)
            for (r in 1 until rows - 2) amberPath.add(r to bridgeC)
            for (c in (bridgeC - 1) downTo aDrain) amberPath.add((rows - 3) to c)
            for (r in (rows - 2) until rows) amberPath.add(r to aDrain)

            val used = HashSet<Pair<Int, Int>>()
            used.addAll(waterPath)
            used.addAll(amberPath)

            val acids = mutableListOf<Pair<Int, Int>>()
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    if (acids.size >= config.acids) break
                    if ((r to c) !in used && rng.next() < 0.25) acids.add(r to c)
                }
            }

            val turbines = mutableSetOf(
                minOf(rows - 1, bridgeR + 2) to wDrain,
                (rows - 2) to aDrain
            )
            val grid = buildCleanGridFromPaths(
                rows, cols, sources, drains, listOf(waterPath, amberPath),
                bridges = setOf(bridgeR to bridgeC),
                turbines = turbines,
                anchors = setOf(bridgeR to wSrc),
                invertChecks = setOf(bridgeR to max(wSrc + 1, bridgeC - 1)),
                acids = acids.toSet(),
                reinforced = setOf(bridgeR to minOf(cols - 1, bridgeC + 1))
            )

            val solvedTiles = parseGrid(grid)
            val checkSim = PipeLogic.simulate(rows, cols, sources, drains, solvedTiles, true)
            if (checkSim.isWon) {
                val scrambled = scrambleTiles(solvedTiles, seed, 0.92)
                val par = PipeLogic.computeParMoves(scrambled)
                val star2 = max(par + 5, ceil(par * 1.48).toInt())
                return LevelBlueprint(
                    id = 1000 + (seed % 9000),
                    code = "END",
                    name = "Dual Acid Sector",
                    subtitle = "Procedurally synthesized dual-fluid chamber with acid hazard trenches.",
                    difficulty = difficulty,
                    mechanicTag = "Dual + Acid",
                    rows = rows,
                    cols = cols,
                    sources = sources,
                    drains = drains,
                    tiles = scrambled,
                    parMoves = par,
                    star2Moves = star2,
                    isProcedural = true,
                    hasAcidHazards = acids.isNotEmpty(),
                    hasInverters = true,
                    moveLimit = moveLimitFor(par, star2)
                )
            }
        }

        val srcCol = rng.nextInt(cols)
        val drainCol = rng.nextInt(cols)
        val sources = mutableListOf(ManifoldValve(srcCol, FluidType.WATER))
        val drains = mutableListOf(ManifoldValve(drainCol, FluidType.WATER))

        val mainPath = mutableListOf(0 to srcCol)
        val used = HashSet<Pair<Int, Int>>()
        used.add(0 to srcCol)
        var curR = 0
        var curC = srcCol

        while (curR < rows - 1) {
            var canGoLeft = curC > 0 && (curR to (curC - 1)) !in used
            if (canGoLeft && curR == 0) canGoLeft = rng.next() > 0.3
            var canGoRight = curC < cols - 1 && (curR to (curC + 1)) !in used
            if (canGoRight && curR == 0) canGoRight = rng.next() > 0.3
            val roll = rng.next()

            if (curR < rows - 2 && roll < 0.62 && (canGoLeft || canGoRight)) {
                val goRight = canGoRight && (!canGoLeft || rng.next() > 0.5)
                curC = if (goRight) curC + 1 else curC - 1
            } else {
                curR++
            }
            used.add(curR to curC)
            mainPath.add(curR to curC)
        }

        while (curC != drainCol) {
            curC += if (curC < drainCol) 1 else -1
            if ((curR to curC) !in used) {
                used.add(curR to curC)
                mainPath.add(curR to curC)
            } else {
                drains[0].col = curC
                break
            }
        }

        val allPaths = mutableListOf(mainPath)

        if (config.branches >= 2 && cols >= 6) {
            val altDrainCandidates = (0 until cols).filter { c ->
                abs(c - drains[0].col) >= 2 && ((rows - 1) to c) !in used
            }
            if (altDrainCandidates.isNotEmpty()) {
                val secondDrain = altDrainCandidates[rng.nextInt(altDrainCandidates.size)]
                val branchStartIdx = max(1, (mainPath.size * 0.3).toInt())
                var br = mainPath[branchStartIdx].first
                var bc = mainPath[branchStartIdx].second
                val bPath = mutableListOf(br to bc)
                var guard = 0
                var clean = true
                while (br < rows - 1 && guard < 40) {
                    guard++
                    if (bc != secondDrain && rng.next() < 0.55) {
                        val nc = bc + if (bc < secondDrain) 1 else -1
                        if ((br to nc) !in used) {
                            bc = nc
                            used.add(br to bc)
                            bPath.add(br to bc)
                            continue
                        }
                    }
                    if ((br + 1 to bc) !in used) {
                        br++
                        used.add(br to bc)
                        bPath.add(br to bc)
                    } else {
                        clean = false
                        break
                    }
                }
                if (clean && br == rows - 1) {
                    drains.add(ManifoldValve(bc, FluidType.WATER))
                    allPaths.add(bPath)
                }
            }
        }

        val straightCells = mutableListOf<Pair<Int, Int>>()
        val elbowCells = mutableListOf<Pair<Int, Int>>()
        for (i in 1 until mainPath.size - 1) {
            val (pr, pc) = mainPath[i - 1]
            val (r, c) = mainPath[i]
            val (nr, nc) = mainPath[i + 1]
            if ((pr == r && nr == r) || (pc == c && nc == c)) straightCells.add(r to c)
            else elbowCells.add(r to c)
        }

        val turbines = mutableListOf<Pair<Int, Int>>()
        val invertChecks = mutableListOf<Pair<Int, Int>>()
        val anchors = mutableListOf<Pair<Int, Int>>()
        val flippers = mutableListOf<Pair<Int, Int>>()

        for (pos in straightCells) {
            if (turbines.size < config.turbines && rng.next() < 0.45) turbines.add(pos)
            else if (invertChecks.size < config.checks && rng.next() < 0.4) invertChecks.add(pos)
            else if (anchors.size < config.anchors && rng.next() < 0.35) anchors.add(pos)
        }
        for (pos in elbowCells) {
            if (flippers.size < config.flippers && rng.next() < 0.42) flippers.add(pos)
        }

        val acids = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (acids.size >= config.acids) break
                if ((r to c) !in used && rng.next() < 0.24) acids.add(r to c)
            }
        }

        val grid = buildCleanGridFromPaths(
            rows, cols, sources, drains, allPaths,
            turbines = turbines.toSet(),
            invertChecks = invertChecks.toSet(),
            anchors = anchors.toSet(),
            flippers = flippers.toSet(),
            acids = acids.toSet()
        )

        val solvedTiles = parseGrid(grid)
        val scrambled = scrambleTiles(solvedTiles, seed, 0.9)
        val par = PipeLogic.computeParMoves(scrambled)
        val star2 = max(par + 4, ceil(par * 1.48).toInt())

        return LevelBlueprint(
            id = 1000 + (seed % 9000),
            code = "END",
            name = "$difficulty Chamber",
            subtitle = "Procedurally synthesized hydraulic circuit.",
            difficulty = difficulty,
            mechanicTag = if (acids.isNotEmpty()) "Endless + Acid" else "Endless Mode",
            rows = rows,
            cols = cols,
            sources = sources,
            drains = drains,
            tiles = scrambled,
            parMoves = par,
            star2Moves = star2,
            isProcedural = true,
            hasAcidHazards = acids.isNotEmpty(),
            hasInverters = flippers.isNotEmpty() || invertChecks.isNotEmpty(),
            moveLimit = moveLimitFor(par, star2)
        )
    }

    // ---------------------------------------------------------------- endless ladder

    private class LadderTier(
        val difficulty: String,
        val rows: Int,
        val cols: Int,
        val dual: Boolean,
        val turbines: Int,
        val checks: Int,
        val anchors: Int,
        val acids: Int,
        val flippers: Int,
        val coupled: Int,
        val decoys: Int,
        val minPar: Int
    )

    private fun ladderTier(id: Int): LadderTier {
        val over = id - 17
        return when {
            over < 2 -> LadderTier("Hard", 8, 7, false, 4, 2, 2, 6, 3, 2, 1, 12)
            over < 6 -> LadderTier("Master", 9, 8, false, 5, 2, 2, 7, 4, 2, 1, 15)
            over < 15 -> LadderTier("Expert", 9, 8, true, 5, 3, 3, 8, 4, 2, 2, 18)
            over < 23 -> LadderTier("Insane", 10, 9, true, 6, 3, 3, 10, 4, 2, 2, 22)
            else -> LadderTier("Nightmare", 10, 9, true, 6, 3, 3, 12, 5, 2, 2, 26)
        }
    }

    private val LADDER_NAMES = listOf(
        "Pressure Foundry", "Acid Gallery", "Titanium Gauntlet", "Baffle Maze",
        "Coolant Crossfire", "Turbine Cathedral", "Corrosion Core", "Hydro Reactor",
        "Meltdown Grid", "The Deep Vault", "Shattered Manifold", "Cauldron Works"
    )

    private val ladderCache = HashMap<Int, LevelBlueprint>()

    private fun ladderName(id: Int): String = LADDER_NAMES[Math.floorMod(id - 17, LADDER_NAMES.size)]

    /** Level 1..16 are the handcrafted campaign; 17+ are deterministic endless-ladder chambers. */
    fun getLevel(id: Int): LevelBlueprint {
        if (id in 1..CAMPAIGN_LEVELS.size) return getCampaignLevel(id)
        val cached = ladderCache[id]
        if (cached != null) return cached.cloneLevel()
        val generated = generateLadderLevel(id)
        ladderCache[id] = generated
        return generated.cloneLevel()
    }

    fun isLadder(id: Int): Boolean = id > CAMPAIGN_LEVELS.size

    fun generateLadderLevel(id: Int): LevelBlueprint {
        val tier = ladderTier(id)
        var attempt = 0
        while (attempt < 32) {
            val seed = id * 7919 + attempt * 104729 + 31
            val rng = Mulberry32(seed)
            val level = if (tier.dual) tryLadderDual(id, tier, rng, seed) else tryLadderSingle(id, tier, rng, seed)
            if (level != null) return level
            attempt++
        }
        return fallbackLadder(id, tier)
    }

    private fun ladderSubtitle(tier: LadderTier): String = when (tier.difficulty) {
        "Hard" -> "Endless ladder: acid trenches, coupled gears and zero-margin par. Every move counts."
        "Master" -> "Endless ladder: inverters, a decoy valve and tighter par. One wrong turn sprays."
        "Expert" -> "Expert ladder: dual fluids crossing an overpass amid bubbling acid. Seal both streams."
        "Insane" -> "Insane ladder: dense acid fields, twin decoys and dual fluids. Precision only."
        else -> "Nightmare ladder: the widest manifold, nine acid vats and dual fluids. Good luck."
    }

    private fun ladderTag(dual: Boolean, acids: Int, coupled: Int, inverters: Boolean): String {
        val parts = ArrayList<String>()
        if (dual) parts.add("Dual Fluid")
        if (acids > 0) parts.add("Acid")
        if (coupled > 0) parts.add("Coupled Gears")
        if (inverters) parts.add("Inverters")
        return if (parts.isEmpty()) "Classic" else parts.joinToString(" + ")
    }

    private fun countCoupledGroups(tiles: Array<Array<Tile>>): Int {
        val groups = HashSet<Int>()
        for (row in tiles) for (t in row) t.coupledGroup?.let { groups.add(it) }
        return groups.size
    }

    private fun countAcid(tiles: Array<Array<Tile>>): Int =
        tiles.sumOf { row -> row.count { it.kind == PipeKind.ACID } }

    private fun applyCoupled(
        solved: Array<Array<Tile>>,
        pairs: Int,
        rng: Mulberry32
    ): Array<Array<Tile>> {
        if (pairs <= 0) return solved
        val byRot = HashMap<Int, MutableList<Pair<Int, Int>>>()
        for (r in solved.indices) {
            for (c in solved[r].indices) {
                val t = solved[r][c]
                if (t.kind == PipeKind.STRAIGHT && !t.locked && t.coupledGroup == null) {
                    byRot.getOrPut(t.solvedRot) { mutableListOf() }.add(r to c)
                }
            }
        }
        val chosen = mutableListOf<Pair<Pair<Int, Int>, Pair<Int, Int>>>()
        for (rot in intArrayOf(0, 1)) {
            val list = byRot[rot] ?: continue
            val pool = list.toMutableList()
            while (chosen.size < pairs && pool.isNotEmpty()) {
                val a = pool.removeAt(rng.nextInt(pool.size))
                if (pool.isEmpty()) break
                val b = pool.removeAt(rng.nextInt(pool.size))
                chosen.add(a to b)
            }
        }
        if (chosen.isEmpty()) return solved
        val out = PipeLogic.cloneTiles(solved)
        chosen.forEachIndexed { idx, pair ->
            val a = pair.first
            val b = pair.second
            out[a.first][a.second] = out[a.first][a.second].copy(coupledGroup = idx + 1)
            out[b.first][b.second] = out[b.first][b.second].copy(coupledGroup = idx + 1)
        }
        return out
    }

    private fun buildLadderLevel(
        id: Int,
        tier: LadderTier,
        rows: Int,
        cols: Int,
        sources: List<ManifoldValve>,
        drains: List<ManifoldValve>,
        tiles: Array<Array<Tile>>,
        par: Int,
        dual: Boolean
    ): LevelBlueprint {
        val acids = countAcid(tiles)
        val coupled = countCoupledGroups(tiles)
        val inverters = tiles.any { row -> row.any { it.kind == PipeKind.FLIPPER || (it.kind == PipeKind.CHECK && it.invertible) } }
        val star2 = max(par + 2, ceil(par * 1.35).toInt())
        return LevelBlueprint(
            id = id,
            code = id.toString(),
            name = ladderName(id),
            subtitle = ladderSubtitle(tier),
            difficulty = tier.difficulty,
            mechanicTag = ladderTag(dual, acids, coupled, inverters),
            rows = rows,
            cols = cols,
            sources = sources,
            drains = drains,
            tiles = tiles,
            parMoves = par,
            star2Moves = star2,
            isProcedural = false,
            isDaily = false,
            hasAcidHazards = acids > 0,
            hasInverters = inverters,
            moveLimit = moveLimitFor(par, star2, tight = true)
        )
    }

    private fun tryLadderSingle(id: Int, tier: LadderTier, rng: Mulberry32, seed: Int): LevelBlueprint? {
        val rows = tier.rows
        val cols = tier.cols
        val srcCol = rng.nextInt(cols)
        val drainCol = rng.nextInt(cols)
        val sources = mutableListOf(ManifoldValve(srcCol, FluidType.WATER))
        val drains = mutableListOf(ManifoldValve(drainCol, FluidType.WATER))

        val mainPath = mutableListOf(0 to srcCol)
        val used = HashSet<Pair<Int, Int>>()
        used.add(0 to srcCol)
        var curR = 0
        var curC = srcCol

        while (curR < rows - 1) {
            var canGoLeft = curC > 0 && (curR to (curC - 1)) !in used
            if (canGoLeft && curR == 0) canGoLeft = rng.next() > 0.3
            var canGoRight = curC < cols - 1 && (curR to (curC + 1)) !in used
            if (canGoRight && curR == 0) canGoRight = rng.next() > 0.3
            val roll = rng.next()
            if (curR < rows - 2 && roll < 0.66 && (canGoLeft || canGoRight)) {
                val goRight = canGoRight && (!canGoLeft || rng.next() > 0.5)
                curC = if (goRight) curC + 1 else curC - 1
            } else {
                curR++
            }
            used.add(curR to curC)
            mainPath.add(curR to curC)
        }

        while (curC != drainCol) {
            curC += if (curC < drainCol) 1 else -1
            if ((curR to curC) !in used) {
                used.add(curR to curC)
                mainPath.add(curR to curC)
            } else {
                drains[0].col = curC
                break
            }
        }

        val allPaths = mutableListOf(mainPath)

        if (cols >= 6) {
            val altDrainCandidates = (0 until cols).filter { c ->
                abs(c - drains[0].col) >= 2 && ((rows - 1) to c) !in used
            }
            if (altDrainCandidates.isNotEmpty()) {
                val secondDrain = altDrainCandidates[rng.nextInt(altDrainCandidates.size)]
                val branchStartIdx = max(1, (mainPath.size * 0.3).toInt())
                var br = mainPath[branchStartIdx].first
                var bc = mainPath[branchStartIdx].second
                val bPath = mutableListOf(br to bc)
                var guard = 0
                var clean = true
                while (br < rows - 1 && guard < 40) {
                    guard++
                    if (bc != secondDrain && rng.next() < 0.55) {
                        val nc = bc + if (bc < secondDrain) 1 else -1
                        if ((br to nc) !in used) {
                            bc = nc
                            used.add(br to bc)
                            bPath.add(br to bc)
                            continue
                        }
                    }
                    if ((br + 1 to bc) !in used) {
                        br++
                        used.add(br to bc)
                        bPath.add(br to bc)
                    } else {
                        clean = false
                        break
                    }
                }
                if (clean && br == rows - 1) {
                    drains.add(ManifoldValve(bc, FluidType.WATER))
                    allPaths.add(bPath)
                }
            }
        }

        val straightCells = mutableListOf<Pair<Int, Int>>()
        val elbowCells = mutableListOf<Pair<Int, Int>>()
        for (i in 1 until mainPath.size - 1) {
            val (pr, pc) = mainPath[i - 1]
            val (r, c) = mainPath[i]
            val (nr, nc) = mainPath[i + 1]
            if ((pr == r && nr == r) || (pc == c && nc == c)) straightCells.add(r to c)
            else elbowCells.add(r to c)
        }

        val turbines = mutableListOf<Pair<Int, Int>>()
        val invertChecks = mutableListOf<Pair<Int, Int>>()
        val anchors = mutableListOf<Pair<Int, Int>>()
        val flippers = mutableListOf<Pair<Int, Int>>()

        for (pos in straightCells) {
            if (turbines.size < tier.turbines && rng.next() < 0.5) turbines.add(pos)
            else if (invertChecks.size < tier.checks && rng.next() < 0.35) invertChecks.add(pos)
            else if (anchors.size < tier.anchors && rng.next() < 0.3) anchors.add(pos)
        }
        for (pos in elbowCells) {
            if (flippers.size < tier.flippers && rng.next() < 0.42) flippers.add(pos)
        }

        val acids = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (acids.size >= tier.acids) break
                if ((r to c) !in used && rng.next() < 0.3) acids.add(r to c)
            }
        }

        if (tier.decoys > 0) {
            val decoyCols = mutableListOf<Int>()
            for (c in 0 until cols) {
                if (decoyCols.size >= tier.decoys) break
                if (c == srcCol || c == drains[0].col) continue
                if ((rows - 1 to c) in used || (rows - 1 to c) in acids) continue
                decoyCols.add(c)
            }
            if (decoyCols.size < tier.decoys) return null
            decoyCols.forEach { drains.add(ManifoldValve(it, FluidType.WATER, decoy = true)) }
        }

        val grid = buildCleanGridFromPaths(
            rows, cols, sources, drains, allPaths,
            turbines = turbines.toSet(),
            invertChecks = invertChecks.toSet(),
            anchors = anchors.toSet(),
            flippers = flippers.toSet(),
            acids = acids.toSet()
        )
        val solved = applyCoupled(parseGrid(grid), tier.coupled, rng)
        if (!PipeLogic.simulate(rows, cols, sources, drains, solved, true).isWon) return null
        val scrambled = scrambleTiles(solved, seed, 0.98)
        val par = PipeLogic.computeParMoves(scrambled)
        if (par < tier.minPar) return null
        return buildLadderLevel(id, tier, rows, cols, sources, drains, scrambled, par, dual = false)
    }

    private fun tryLadderDual(id: Int, tier: LadderTier, rng: Mulberry32, seed: Int): LevelBlueprint? {
        val rows = tier.rows
        val cols = tier.cols
        val bridgeR = 2 + rng.nextInt(rows - 5)
        val bridgeC = 2 + rng.nextInt(cols - 4)
        val wSrc = 1
        val aSrc = cols - 2
        val wDrain = cols - 2
        val aDrain = 1

        val sources = listOf(
            ManifoldValve(wSrc, FluidType.WATER),
            ManifoldValve(aSrc, FluidType.AMBER)
        )
        val drains = mutableListOf(
            ManifoldValve(aDrain, FluidType.AMBER),
            ManifoldValve(wDrain, FluidType.WATER)
        )

        val waterPath = mutableListOf<Pair<Int, Int>>()
        for (r in 0..bridgeR) waterPath.add(r to wSrc)
        for (c in (wSrc + 1)..wDrain) waterPath.add(bridgeR to c)
        for (r in (bridgeR + 1) until rows) waterPath.add(r to wDrain)

        val amberPath = mutableListOf<Pair<Int, Int>>()
        for (c in aSrc downTo bridgeC) amberPath.add(0 to c)
        for (r in 1 until rows - 2) amberPath.add(r to bridgeC)
        for (c in (bridgeC - 1) downTo aDrain) amberPath.add((rows - 3) to c)
        for (r in (rows - 2) until rows) amberPath.add(r to aDrain)

        val used = HashSet<Pair<Int, Int>>()
        used.addAll(waterPath)
        used.addAll(amberPath)

        val acids = mutableListOf<Pair<Int, Int>>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if (acids.size >= tier.acids) break
                if ((r to c) !in used && rng.next() < 0.3) acids.add(r to c)
            }
        }

        val turbines = setOf(
            minOf(rows - 1, bridgeR + 2) to wDrain,
            (rows - 2) to aDrain
        )

        if (tier.decoys > 0) {
            val decoyCols = mutableListOf<Int>()
            for (c in 2 until cols - 2) {
                if (decoyCols.size >= tier.decoys) break
                if ((rows - 1 to c) !in used && (rows - 1 to c) !in acids) decoyCols.add(c)
            }
            decoyCols.forEach { drains.add(ManifoldValve(it, FluidType.WATER, decoy = true)) }
        }

        val grid = buildCleanGridFromPaths(
            rows, cols, sources, drains, listOf(waterPath, amberPath),
            bridges = setOf(bridgeR to bridgeC),
            turbines = turbines,
            anchors = setOf(bridgeR to wSrc),
            invertChecks = setOf(bridgeR to max(wSrc + 1, bridgeC - 1)),
            acids = acids.toSet(),
            reinforced = setOf(bridgeR to minOf(cols - 1, bridgeC + 1))
        )

        val solved = applyCoupled(parseGrid(grid), tier.coupled, rng)
        if (!PipeLogic.simulate(rows, cols, sources, drains, solved, true).isWon) return null
        val scrambled = scrambleTiles(solved, seed, 0.98)
        val par = PipeLogic.computeParMoves(scrambled)
        if (par < tier.minPar) return null
        return buildLadderLevel(id, tier, rows, cols, sources, drains, scrambled, par, dual = true)
    }

    private fun fallbackLadder(id: Int, tier: LadderTier): LevelBlueprint {
        val base = CAMPAIGN_LEVELS[15]
        return LevelBlueprint(
            id = id,
            code = id.toString(),
            name = ladderName(id),
            subtitle = ladderSubtitle(tier),
            difficulty = tier.difficulty,
            mechanicTag = base.mechanicTag,
            rows = base.rows,
            cols = base.cols,
            sources = base.sources.map { it.copy() },
            drains = base.drains.map { it.copy() },
            tiles = PipeLogic.cloneTiles(base.tiles),
            parMoves = base.parMoves,
            star2Moves = base.star2Moves,
            isProcedural = false,
            isDaily = false,
            hasAcidHazards = base.hasAcidHazards,
            hasInverters = base.hasInverters,
            moveLimit = base.moveLimit
        )
    }

    fun verifyAllCampaignLevels(): Boolean {
        for (lvl in CAMPAIGN_LEVELS) {
            val solved = buildSolvedTilesFromLevel(lvl)
            val res = PipeLogic.simulate(lvl, solved, true)
            if (!res.isWon) return false
        }
        return true
    }
}
