package com.flowline.game

import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Direct port of src/game/pipeLogic.ts.
 * Every function keeps the web version's exact semantics, including the
 * diverter/flipper inversion rules, the acid-spill corrosion reaction and the
 * pressure formula.
 */
object PipeLogic {

    fun delta(dir: Int): Pair<Int, Int> = when (dir) {
        DIR_N -> -1 to 0
        DIR_E -> 0 to 1
        DIR_S -> 1 to 0
        else -> 0 to -1
    }

    fun opposite(dir: Int): Int = when (dir) {
        DIR_N -> DIR_S
        DIR_E -> DIR_W
        DIR_S -> DIR_N
        else -> DIR_E
    }

    fun rotateDirMask(mask: Int, rot: Int): Int {
        val steps = ((rot % 4) + 4) % 4
        var m = mask and 0b1111
        repeat(steps) {
            m = ((m shl 1) and 0b1111) or ((m and 0b1000) shr 3)
        }
        return m
    }

    fun getBaseMask(kind: PipeKind): Int = when (kind) {
        PipeKind.EMPTY, PipeKind.ACID -> 0
        PipeKind.STRAIGHT, PipeKind.TURBINE, PipeKind.CHECK -> DIR_N or DIR_S
        PipeKind.ELBOW, PipeKind.FLIPPER -> DIR_N or DIR_E
        PipeKind.TEE -> DIR_N or DIR_E or DIR_S
        PipeKind.CROSS, PipeKind.BRIDGE, PipeKind.DIVERTER -> DIR_N or DIR_E or DIR_S or DIR_W
    }

    class DiverterPairSet(val a: Pair<Int, Int>, val b: Pair<Int, Int>)

    /** Not inverted: N<->E and S<->W. Inverted: N<->W and S<->E. */
    fun getDiverterPairs(inverted: Boolean): DiverterPairSet =
        if (!inverted) DiverterPairSet(DIR_N to DIR_E, DIR_S to DIR_W)
        else DiverterPairSet(DIR_N to DIR_W, DIR_S to DIR_E)

    fun getEffectiveRotation(tile: Tile, rotOverride: Int? = null, invOverride: Boolean? = null): Int {
        val rot = rotOverride ?: tile.rot
        val inv = invOverride ?: tile.inverted
        return if (tile.kind == PipeKind.FLIPPER && inv) (rot + 2) % 4 else rot
    }

    fun getTileMask(tile: Tile, rotOverride: Int? = null, invOverride: Boolean? = null): Int {
        if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) return 0
        val effRot = getEffectiveRotation(tile, rotOverride, invOverride)
        return rotateDirMask(getBaseMask(tile.kind), effRot)
    }

    class CheckDirs(val inDir: Int, val outDir: Int)

    fun getCheckValveDirs(rot: Int, inverted: Boolean = false): CheckDirs {
        val inBase = rotateDirMask(DIR_S, rot)
        val outBase = rotateDirMask(DIR_N, rot)
        return if (inverted) CheckDirs(outBase, inBase) else CheckDirs(inBase, outBase)
    }

    fun getRotationPeriod(kind: PipeKind): Int = when (kind) {
        PipeKind.EMPTY, PipeKind.ACID, PipeKind.CROSS, PipeKind.BRIDGE, PipeKind.DIVERTER -> 1
        PipeKind.STRAIGHT, PipeKind.TURBINE -> 2
        PipeKind.ELBOW, PipeKind.TEE, PipeKind.CHECK, PipeKind.FLIPPER -> 4
    }

    fun canInvertTile(tile: Tile): Boolean {
        if (tile.locked && tile.kind != PipeKind.DIVERTER && tile.kind != PipeKind.FLIPPER) return false
        return tile.kind == PipeKind.DIVERTER || tile.kind == PipeKind.FLIPPER || tile.invertible
    }

    fun isTileAlignedWithSolution(tile: Tile): Boolean {
        if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID ||
            tile.kind == PipeKind.CROSS || tile.kind == PipeKind.BRIDGE
        ) return true
        if (tile.kind == PipeKind.DIVERTER) return tile.inverted == tile.solvedInverted
        if (tile.kind == PipeKind.FLIPPER) {
            return getEffectiveRotation(tile) % 4 ==
                getEffectiveRotation(tile, tile.solvedRot, tile.solvedInverted) % 4
        }
        if (tile.kind == PipeKind.CHECK && tile.invertible) {
            val cur = getCheckValveDirs(tile.rot, tile.inverted)
            val sol = getCheckValveDirs(tile.solvedRot, tile.solvedInverted)
            return cur.inDir == sol.inDir && cur.outDir == sol.outDir
        }
        val period = getRotationPeriod(tile.kind)
        return ((tile.rot - tile.solvedRot) % period + period) % period == 0
    }

    class MoveDistance(val cw: Int, val needsInvert: Boolean)

    fun getTileMoveDistance(tile: Tile): MoveDistance {
        if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID || tile.locked) {
            return MoveDistance(0, false)
        }
        if (isTileAlignedWithSolution(tile)) return MoveDistance(0, false)
        if (tile.kind == PipeKind.DIVERTER || tile.kind == PipeKind.FLIPPER) {
            return MoveDistance(0, true)
        }
        if (tile.kind == PipeKind.CHECK && tile.invertible) {
            val flipped = getCheckValveDirs(tile.rot, !tile.inverted)
            val sol = getCheckValveDirs(tile.solvedRot, tile.solvedInverted)
            if (flipped.outDir == sol.outDir) return MoveDistance(0, true)
        }
        val period = getRotationPeriod(tile.kind)
        val cw = ((tile.solvedRot - tile.rot) % period + period) % period
        return MoveDistance(cw, false)
    }

    fun mergeFluid(existing: CellFluid, incoming: FluidType): CellFluid {
        val inc = if (incoming == FluidType.WATER) CellFluid.WATER else CellFluid.AMBER
        if (existing == CellFluid.NONE) return inc
        if (existing == inc) return existing
        return CellFluid.MIXED
    }

    fun cloneTiles(tiles: Array<Array<Tile>>): Array<Array<Tile>> =
        Array(tiles.size) { r -> Array(tiles[r].size) { c -> tiles[r][c].copyTile() } }

    class RotationResult(val coords: List<Pair<Int, Int>>, val inverted: Boolean)

    /** Rotates a tile and any coupled twins. Diverters/flippers invert instead. */
    fun applyTileRotation(
        tiles: Array<Array<Tile>>,
        r: Int,
        c: Int,
        delta: Int
    ): RotationResult {
        if (r !in tiles.indices || c !in tiles[r].indices) return RotationResult(emptyList(), false)
        val target = tiles[r][c]
        if (target.kind == PipeKind.EMPTY || target.kind == PipeKind.ACID) {
            return RotationResult(emptyList(), false)
        }
        if (target.kind == PipeKind.DIVERTER || target.kind == PipeKind.FLIPPER) {
            return RotationResult(applyTileInvert(tiles, r, c), true)
        }
        if (target.locked) return RotationResult(emptyList(), false)

        val affected = mutableListOf<Pair<Int, Int>>()
        val group = target.coupledGroup
        if (group != null) {
            for (rr in tiles.indices) {
                for (cc in tiles[rr].indices) {
                    val t = tiles[rr][cc]
                    if (t.coupledGroup == group && !t.locked &&
                        t.kind != PipeKind.EMPTY && t.kind != PipeKind.ACID &&
                        t.kind != PipeKind.DIVERTER && t.kind != PipeKind.FLIPPER
                    ) {
                        t.rot = (((t.rot + delta) % 4) + 4) % 4
                        affected.add(rr to cc)
                    }
                }
            }
        } else {
            target.rot = (((target.rot + delta) % 4) + 4) % 4
            affected.add(r to c)
        }
        return RotationResult(affected, false)
    }

    /** Applies an inversion/flip to an invertible tile (and linked twins). */
    fun applyTileInvert(tiles: Array<Array<Tile>>, r: Int, c: Int): List<Pair<Int, Int>> {
        if (r !in tiles.indices || c !in tiles[r].indices) return emptyList()
        val target = tiles[r][c]
        if (!canInvertTile(target)) return emptyList()
        val affected = mutableListOf<Pair<Int, Int>>()
        val group = target.coupledGroup
        if (group != null) {
            for (rr in tiles.indices) {
                for (cc in tiles[rr].indices) {
                    val t = tiles[rr][cc]
                    if (t.coupledGroup == group && canInvertTile(t)) {
                        t.inverted = !t.inverted
                        affected.add(rr to cc)
                    }
                }
            }
        } else {
            target.inverted = !target.inverted
            affected.add(r to c)
        }
        return affected
    }

    fun computeParMoves(tiles: Array<Array<Tile>>): Int {
        val seenGroups = HashSet<Int>()
        var total = 0
        for (r in tiles.indices) {
            for (c in tiles[r].indices) {
                val t = tiles[r][c]
                if (t.kind == PipeKind.EMPTY || t.kind == PipeKind.ACID || t.locked ||
                    t.kind == PipeKind.CROSS || t.kind == PipeKind.BRIDGE
                ) continue
                val group = t.coupledGroup
                if (group != null) {
                    if (!seenGroups.add(group)) continue
                }
                val dist = getTileMoveDistance(t)
                total += if (dist.needsInvert) 1 else dist.cw
            }
        }
        return max(1, total)
    }

    fun pickHintTile(tiles: Array<Array<Tile>>, sim: SimulationResult): HintCell? {
        class Candidate(val r: Int, val c: Int, val score: Double, val neededCw: Int, val needsInvert: Boolean)

        val candidates = mutableListOf<Candidate>()
        val rows = tiles.size
        val cols = if (rows > 0) tiles[0].size else 0

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val t = tiles[r][c]
                if (t.locked || isTileAlignedWithSolution(t)) continue
                val dist = getTileMoveDistance(t)
                if (dist.cw == 0 && !dist.needsInvert) continue

                var nearFlow = false
                for (dir in ALL_DIRS) {
                    val (dr, dc) = delta(dir)
                    val nr = r + dr
                    val nc = c + dc
                    if (nr in 0 until rows && nc in 0 until cols) {
                        val cf = sim.cells[nr][nc]
                        val ew = cf.ewFluid
                        if (cf.fluid != CellFluid.NONE || (ew != null && ew != CellFluid.NONE)) {
                            nearFlow = true
                            break
                        }
                    }
                }
                val isAcidSpillTile = sim.acidSpills.any { it.r == r && it.c == c }
                val isActiveLeakTile = sim.leaks.any { it.r == r && it.c == c }
                var score = 10.0 + (rows - r) * 0.1
                if (isAcidSpillTile) score += 160
                if (isActiveLeakTile) score += 100
                if (nearFlow) score += 40
                if (t.kind == PipeKind.DIVERTER || t.kind == PipeKind.FLIPPER || t.kind == PipeKind.CHECK) {
                    score += 14
                }
                candidates.add(Candidate(r, c, score, dist.cw, dist.needsInvert))
            }
        }

        if (candidates.isEmpty()) return null
        candidates.sortByDescending { it.score }
        val best = candidates[0]
        return HintCell(best.r, best.c, best.neededCw, best.needsInvert, System.currentTimeMillis())
    }

    private fun fluidCell(f: FluidType): CellFluid =
        if (f == FluidType.WATER) CellFluid.WATER else CellFluid.AMBER

    /**
     * Full hydraulic BFS simulation: bridges, diverters, flippers, check valves,
     * acid vats, dual fluids, leak detection and turbine scoring.
     */
    fun simulate(level: LevelBlueprint, tiles: Array<Array<Tile>>, flowEnabled: Boolean = true): SimulationResult =
        simulate(level.rows, level.cols, level.sources, level.drains, tiles, flowEnabled)

    fun simulate(
        rows: Int,
        cols: Int,
        sources: List<ManifoldValve>,
        drains: List<ManifoldValve>,
        tiles: Array<Array<Tile>>,
        flowEnabled: Boolean = true
    ): SimulationResult {
        val cells: Array<Array<CellFlowInfo>> = Array(rows) { r ->
            Array(cols) { c ->
                val k = tiles[r][c].kind
                val dual = k == PipeKind.BRIDGE || k == PipeKind.DIVERTER
                CellFlowInfo(
                    fluid = CellFluid.NONE,
                    ewFluid = if (dual) CellFluid.NONE else null,
                    dist = -1,
                    ewDist = if (dual) -1 else null,
                    entryDirs = 0,
                    ewEntryDirs = if (dual) 0 else null
                )
            }
        }

        var totalPipeTiles = 0
        var turbinesTotal = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val k = tiles[r][c].kind
                if (k != PipeKind.EMPTY && k != PipeKind.ACID) totalPipeTiles++
                if (k == PipeKind.TURBINE) turbinesTotal++
            }
        }

        val sourceMap = HashMap<Int, FluidType>()
        sources.forEach { sourceMap[it.col] = it.fluid }
        val drainMap = HashMap<Int, ManifoldValve>()
        drains.forEach { drainMap[it.col] = it }

        val sourceConnected = BooleanArray(sources.size)
        val drainStatus = drains.map { DrainStatus(it.col, it.fluid, it.decoy, false, false) }

        if (!flowEnabled) {
            return SimulationResult(
                cells = cells,
                leaks = emptyList(),
                acidSpills = emptyList(),
                mixingCells = emptyList(),
                sourceConnected = sourceConnected,
                drainStatus = drainStatus,
                turbinesTotal = turbinesTotal,
                turbinesPowered = 0,
                pressurizedTileCount = 0,
                totalPipeTiles = totalPipeTiles,
                allDrainsSatisfied = false,
                allTurbinesSatisfied = turbinesTotal == 0,
                isWon = false,
                pressurePercent = 0,
                maxDist = 1
            )
        }

        class Node(
            val r: Int,
            val c: Int,
            val channel: Int, // 0 = main, 1 = ew
            val fluid: FluidType,
            val dist: Int,
            val entryDir: Int
        )

        val queue = ArrayDeque<Node>()
        val visited = HashSet<String>()

        fun enqueue(r: Int, c: Int, channel: Int, fluid: FluidType, dist: Int, entryDir: Int) {
            val key = "$r,$c,$channel,${fluid.name}"
            if (!visited.add(key)) return
            queue.addLast(Node(r, c, channel, fluid, dist, entryDir))
        }

        sources.forEachIndexed { idx, src ->
            val r = 0
            val c = src.col
            if (c < 0 || c >= cols) return@forEachIndexed
            val tile = tiles[r][c]
            val mask = getTileMask(tile)
            if ((mask and DIR_N) == 0) return@forEachIndexed

            if (tile.kind == PipeKind.CHECK) {
                val inDir = getCheckValveDirs(tile.rot, tile.inverted).inDir
                if (inDir != DIR_N) {
                    cells[r][c].blockedBackflow = true
                    return@forEachIndexed
                }
            }

            var channel = 0
            if (tile.kind == PipeKind.DIVERTER) {
                val pairs = getDiverterPairs(tile.inverted)
                channel = if (pairs.a.first == DIR_N || pairs.a.second == DIR_N) 0 else 1
            }

            sourceConnected[idx] = true
            enqueue(r, c, channel, src.fluid, 1, DIR_N)
        }

        var maxDist = 1

        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val r = node.r
            val c = node.c
            val channel = node.channel
            val fluid = node.fluid
            val dist = node.dist
            val entryDir = node.entryDir
            val tile = tiles[r][c]
            val info = cells[r][c]

            if (dist > maxDist) maxDist = dist

            if (channel == 0) {
                info.fluid = mergeFluid(info.fluid, fluid)
                info.dist = if (info.dist == -1) dist else min(info.dist, dist)
                info.entryDirs = info.entryDirs or entryDir
            } else {
                info.ewFluid = mergeFluid(info.ewFluid ?: CellFluid.NONE, fluid)
                val ew = info.ewDist
                info.ewDist = if (ew == null || ew == -1) dist else min(ew, dist)
                info.ewEntryDirs = (info.ewEntryDirs ?: 0) or entryDir
            }

            val outDirs: List<Int> = when (tile.kind) {
                PipeKind.BRIDGE -> if (channel == 0) listOf(DIR_N, DIR_S) else listOf(DIR_E, DIR_W)
                PipeKind.DIVERTER -> {
                    val pairs = getDiverterPairs(tile.inverted)
                    if (channel == 0) listOf(pairs.a.first, pairs.a.second)
                    else listOf(pairs.b.first, pairs.b.second)
                }
                PipeKind.CHECK -> {
                    val dirs = getCheckValveDirs(tile.rot, tile.inverted)
                    if (entryDir == dirs.inDir) listOf(dirs.outDir) else {
                        info.blockedBackflow = true
                        emptyList()
                    }
                }
                else -> {
                    val mask = getTileMask(tile)
                    ALL_DIRS.filter { (mask and it) != 0 }
                }
            }

            for (outDir in outDirs) {
                if (outDir == entryDir) continue
                val (dr, dc) = delta(outDir)
                val nr = r + dr
                val nc = c + dc
                if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) continue

                val nTile = tiles[nr][nc]
                if (nTile.kind == PipeKind.EMPTY || nTile.kind == PipeKind.ACID) continue

                val nEntry = opposite(outDir)
                val nMask = getTileMask(nTile)
                if ((nMask and nEntry) == 0) continue

                if (nTile.kind == PipeKind.CHECK) {
                    val inDir = getCheckValveDirs(nTile.rot, nTile.inverted).inDir
                    if (nEntry != inDir) {
                        cells[nr][nc].blockedBackflow = true
                        continue
                    }
                }

                var nChannel = 0
                if (nTile.kind == PipeKind.BRIDGE) {
                    nChannel = if (nEntry == DIR_E || nEntry == DIR_W) 1 else 0
                } else if (nTile.kind == PipeKind.DIVERTER) {
                    val pairs = getDiverterPairs(nTile.inverted)
                    nChannel = if (pairs.a.first == nEntry || pairs.a.second == nEntry) 0 else 1
                }

                enqueue(nr, nc, nChannel, fluid, dist + 1, nEntry)
            }
        }

        val leaks = mutableListOf<LeakPoint>()
        val acidSpills = mutableListOf<LeakPoint>()
        val mixingCells = mutableListOf<Pair<Int, Int>>()
        var turbinesPowered = 0
        var pressurizedTileCount = 0

        fun checkPortLeak(r: Int, c: Int, dir: Int, f: CellFluid) {
            if (f == CellFluid.NONE) return
            val (dr, dc) = delta(dir)
            val nr = r + dr
            val nc = c + dc

            if (nr < 0 && dir == DIR_N) {
                val srcFluid = sourceMap[nc]
                if (srcFluid != null) {
                    if (fluidCell(srcFluid) != f && f != CellFluid.MIXED) {
                        leaks.add(LeakPoint(r, c, dir, f))
                    }
                    return
                }
                leaks.add(LeakPoint(r, c, dir, f))
                return
            }

            if (nr >= rows && dir == DIR_S) {
                val drain = drainMap[nc]
                if (drain != null && !drain.decoy) return
                leaks.add(LeakPoint(r, c, dir, f))
                return
            }

            if (nc < 0 || nc >= cols) {
                leaks.add(LeakPoint(r, c, dir, f))
                return
            }

            val nTile = tiles[nr][nc]
            if (nTile.kind == PipeKind.ACID) {
                // Titanium fittings are acid-proof: they shrug off the spray completely.
                if (tiles[r][c].reinforced) return
                val leak = LeakPoint(r, c, dir, f, intoAcid = true)
                leaks.add(leak)
                acidSpills.add(leak)
                cells[r][c].corroding = true
                return
            }
            if (nTile.kind == PipeKind.EMPTY) {
                leaks.add(LeakPoint(r, c, dir, f))
                return
            }
            val nMask = getTileMask(nTile)
            if ((nMask and opposite(dir)) == 0) {
                leaks.add(LeakPoint(r, c, dir, f))
            }
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val tile = tiles[r][c]
                val info = cells[r][c]
                if (tile.kind == PipeKind.EMPTY || tile.kind == PipeKind.ACID) continue

                val hasMain = info.fluid != CellFluid.NONE
                val ew = info.ewFluid
                val hasEw = ew != null && ew != CellFluid.NONE
                if (hasMain || hasEw) pressurizedTileCount++

                if (info.fluid == CellFluid.MIXED || info.ewFluid == CellFluid.MIXED) {
                    mixingCells.add(r to c)
                }

                when (tile.kind) {
                    PipeKind.BRIDGE -> {
                        if (hasMain) {
                            checkPortLeak(r, c, DIR_N, info.fluid)
                            checkPortLeak(r, c, DIR_S, info.fluid)
                        }
                        if (hasEw) {
                            checkPortLeak(r, c, DIR_E, ew!!)
                            checkPortLeak(r, c, DIR_W, ew)
                        }
                    }
                    PipeKind.DIVERTER -> {
                        val pairs = getDiverterPairs(tile.inverted)
                        if (hasMain) {
                            checkPortLeak(r, c, pairs.a.first, info.fluid)
                            checkPortLeak(r, c, pairs.a.second, info.fluid)
                        }
                        if (hasEw) {
                            checkPortLeak(r, c, pairs.b.first, ew!!)
                            checkPortLeak(r, c, pairs.b.second, ew)
                        }
                    }
                    else -> if (hasMain) {
                        val mask = getTileMask(tile)
                        for (d in ALL_DIRS) {
                            if ((mask and d) != 0) checkPortLeak(r, c, d, info.fluid)
                        }
                    }
                }
            }
        }

        // --- acid back-flood ---------------------------------------------------
        // A steel fitting that sprays into a vat ruptures, and the acid eats
        // backwards through every mated fitting it can reach. Corroded drains
        // reject their fluid, corroded turbines seize, and titanium-reinforced
        // tiles are immune and act as fire breaks.
        val corroded = Array(rows) { BooleanArray(cols) }
        val corrodedCells = mutableListOf<Pair<Int, Int>>()
        if (acidSpills.isNotEmpty()) {
            val cq = ArrayDeque<Pair<Int, Int>>()
            for (lk in acidSpills) {
                if (!corroded[lk.r][lk.c]) {
                    corroded[lk.r][lk.c] = true
                    cq.addLast(lk.r to lk.c)
                }
            }
            while (cq.isNotEmpty()) {
                val (r, c) = cq.removeFirst()
                corrodedCells.add(r to c)
                cells[r][c].corroded = true
                val mask = getTileMask(tiles[r][c])
                for (d in ALL_DIRS) {
                    if ((mask and d) == 0) continue
                    val (dr, dc) = delta(d)
                    val nr = r + dr
                    val nc = c + dc
                    if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) continue
                    val nt = tiles[nr][nc]
                    if (nt.kind == PipeKind.EMPTY || nt.kind == PipeKind.ACID) continue
                    if (nt.reinforced || corroded[nr][nc]) continue
                    if ((getTileMask(nt) and opposite(d)) == 0) continue
                    corroded[nr][nc] = true
                    cq.addLast(nr to nc)
                }
            }
        }

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val tile = tiles[r][c]
                if (tile.kind != PipeKind.TURBINE) continue
                val info = cells[r][c]
                if (info.fluid != CellFluid.NONE && !corroded[r][c]) {
                    info.isTurbinePowered = true
                    turbinesPowered++
                }
            }
        }

        var activeDrains = 0
        var satisfiedDrains = 0
        drainStatus.forEach { ds ->
            if (ds.decoy) return@forEach
            activeDrains++
            val tile = tiles[rows - 1][ds.col]
            val info = cells[rows - 1][ds.col]
            val drainCorroded = corroded[rows - 1][ds.col]
            if (drainCorroded) ds.corroded = true
            val mask = getTileMask(tile)
            val hasSouthPort = (mask and DIR_S) != 0

            var incoming = CellFluid.NONE
            if (hasSouthPort) {
                when (tile.kind) {
                    PipeKind.CHECK -> {
                        val outDir = getCheckValveDirs(tile.rot, tile.inverted).outDir
                        if (outDir == DIR_S) incoming = info.fluid
                    }
                    PipeKind.DIVERTER -> {
                        val pairs = getDiverterPairs(tile.inverted)
                        val southIsA = pairs.a.first == DIR_S || pairs.a.second == DIR_S
                        incoming = if (southIsA) info.fluid else (info.ewFluid ?: CellFluid.NONE)
                    }
                    else -> incoming = info.fluid
                }
            }

            if (incoming == fluidCell(ds.fluid)) {
                if (!drainCorroded) {
                    ds.connected = true
                    satisfiedDrains++
                }
            } else if (incoming != CellFluid.NONE && !drainCorroded) {
                ds.wrongFluid = true
            }
        }

        val allDrainsSatisfied = activeDrains > 0 && satisfiedDrains == activeDrains
        val allTurbinesSatisfied = turbinesPowered == turbinesTotal
        // Every fitting must be pressurized: no dead pipe left off the network.
        val allConduitsPressurized = totalPipeTiles == 0 || pressurizedTileCount == totalPipeTiles
        val isWon = allDrainsSatisfied && allTurbinesSatisfied && allConduitsPressurized &&
            leaks.isEmpty() && mixingCells.isEmpty() && corrodedCells.isEmpty()

        var pressure = 0.0
        if (totalPipeTiles > 0) {
            val coverage = pressurizedTileCount.toDouble() / totalPipeTiles
            val drainScore = if (activeDrains > 0) satisfiedDrains.toDouble() / activeDrains else 0.0
            val turbineScore = if (turbinesTotal > 0) turbinesPowered.toDouble() / turbinesTotal else 1.0
            pressure = coverage * 35 + drainScore * 45 + turbineScore * 20
            if (acidSpills.isNotEmpty() || corrodedCells.isNotEmpty()) {
                pressure = min(
                    pressure,
                    max(8.0, 65.0 - acidSpills.size * 14.0 - corrodedCells.size * 3.0)
                )
            } else if (leaks.isNotEmpty()) {
                pressure = min(pressure, max(12.0, 82.0 - leaks.size * 10.0))
            }
            if (mixingCells.isNotEmpty()) pressure = min(pressure, 38.0)
            if (isWon) pressure = 100.0
        }

        return SimulationResult(
            cells = cells,
            leaks = leaks,
            acidSpills = acidSpills,
            mixingCells = mixingCells,
            sourceConnected = sourceConnected,
            drainStatus = drainStatus,
            turbinesTotal = turbinesTotal,
            turbinesPowered = turbinesPowered,
            pressurizedTileCount = pressurizedTileCount,
            totalPipeTiles = totalPipeTiles,
            allDrainsSatisfied = allDrainsSatisfied,
            allTurbinesSatisfied = allTurbinesSatisfied,
            isWon = isWon,
            pressurePercent = max(0.0, min(100.0, pressure)).roundToInt(),
            maxDist = maxDist,
            corrodedCells = corrodedCells
        )
    }

    /**
     * System-pressure bleed while the main valve is open (percent per second).
     * A sealed manifold bleeds nothing; leaks, acid spills, corrosion, fluid
     * mixing and an unsealed circuit all bleed pressure. Close the valve (HOLD)
     * to freeze the bleed while planning.
     */
    fun pressureDrainPerSecond(sim: SimulationResult): Float {
        if (sim.isWon) return 0f
        var rate = 0f
        rate += sim.leaks.size * 0.55f
        rate += sim.acidSpills.size * 1.1f
        rate += sim.corrodedCells.size * 0.25f
        rate += sim.mixingCells.size * 0.8f
        if (rate <= 0f) rate = 0.2f
        return min(rate, 9f)
    }

    /** Immediate pressure spike for a move that makes the system leak, mix or corrode. */
    fun pressureSpikeForMove(prev: SimulationResult, next: SimulationResult): Float {
        var hit = 0f
        hit += max(0, next.acidSpills.size - prev.acidSpills.size) * 2f
        hit += max(0, next.corrodedCells.size - prev.corrodedCells.size) * 1f
        hit += max(0, next.leaks.size - prev.leaks.size) * 0.8f
        hit += max(0, next.mixingCells.size - prev.mixingCells.size) * 2f
        return min(hit, 14f)
    }

    fun calculateStars(moves: Int, parMoves: Int, star2Moves: Int): Int {
        if (moves <= parMoves) return 3
        if (moves <= star2Moves) return 2
        return 1
    }

    class Rank(val title: String, val nextAt: Int)

    fun getEngineerRank(totalScore: Int): Rank = when {
        totalScore >= 12000 -> Rank("Chief Architect", 20000)
        totalScore >= 7000 -> Rank("Master Engineer", 12000)
        totalScore >= 3600 -> Rank("Flow Specialist", 7000)
        totalScore >= 1400 -> Rank("Brass Technician", 3600)
        else -> Rank("Apprentice", 1400)
    }
}
