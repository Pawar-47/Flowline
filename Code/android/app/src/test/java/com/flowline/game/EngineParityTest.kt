package com.flowline.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM parity tests for the ported engine (mirrors verifyAllCampaignLevels in levels.ts). */
class EngineParityTest {

    @Test
    fun campaignHasSixteenChambersWithMeta() {
        val levels = Levels.CAMPAIGN_LEVELS
        assertEquals(16, levels.size)
        for ((i, lvl) in levels.withIndex()) {
            assertEquals(i + 1, lvl.id)
            assertEquals((i + 1).toString().padStart(2, '0'), lvl.code)
            assertTrue(lvl.name.isNotBlank())
            assertTrue(lvl.subtitle.isNotBlank())
            assertTrue(lvl.parMoves >= 1)
            assertTrue(lvl.star2Moves >= lvl.parMoves + 4)
            assertEquals(lvl.rows, lvl.tiles.size)
            assertEquals(lvl.cols, lvl.tiles[0].size)
        }
    }

    @Test
    fun verifyAllCampaignLevelsPasses() {
        assertTrue(Levels.verifyAllCampaignLevels())
    }

    @Test
    fun everySolvedCampaignLevelWinsWithFullPressure() {
        for (lvl in Levels.CAMPAIGN_LEVELS) {
            val solved = Levels.buildSolvedTilesFromLevel(lvl)
            val res = PipeLogic.simulate(lvl, solved, true)
            assertTrue("Level ${lvl.id} ${lvl.name} must be won", res.isWon)
            assertEquals("Level ${lvl.id} pressure", 100, res.pressurePercent)
            assertTrue("Level ${lvl.id} leaks", res.leaks.isEmpty())
            assertTrue("Level ${lvl.id} acid spills", res.acidSpills.isEmpty())
            assertTrue("Level ${lvl.id} mixing", res.mixingCells.isEmpty())
        }
    }

    @Test
    fun campaignMechanicsMatchTheWebBlueprint() {
        val byId = Levels.CAMPAIGN_LEVELS.associateBy { it.id }

        val l6 = byId.getValue(6)
        assertEquals(10, l6.rows)
        assertEquals(8, l6.cols)
        assertTrue(l6.drains.any { it.decoy })
        assertEquals(2, l6.drains.size)
        assertEquals(1, l6.sources.size)

        val l7 = byId.getValue(7)
        val solved7 = Levels.buildSolvedTilesFromLevel(l7)
        assertEquals(1, PipeLogic.simulate(l7, solved7, true).sourcesConnectedCount(l7))

        val l8 = byId.getValue(8)
        assertTrue(l8.hasInverters)

        val l9 = byId.getValue(9)
        val solved9 = Levels.buildSolvedTilesFromLevel(l9)
        assertEquals(PipeKind.DIVERTER, solved9[3][3].kind)
        assertTrue(solved9[3][3].solvedInverted)

        val l10 = byId.getValue(10)
        assertTrue(l10.hasAcidHazards)

        val l11 = byId.getValue(11)
        assertTrue(l11.sources.any { it.fluid == FluidType.AMBER })
        assertTrue(l11.drains.any { it.fluid == FluidType.AMBER })
        assertTrue(l11.drains.any { it.decoy }.not())

        val l12 = byId.getValue(12)
        val solved12 = Levels.buildSolvedTilesFromLevel(l12)
        assertNotNull(solved12[1][1].coupledGroup)
        assertEquals(solved12[1][1].coupledGroup, solved12[1][4].coupledGroup)

        val l14 = byId.getValue(14)
        val solved14 = Levels.buildSolvedTilesFromLevel(l14)
        assertEquals(PipeKind.BRIDGE, solved14[6][5].kind)
        assertEquals(PipeKind.FLIPPER, solved14[3][5].kind)
        assertTrue(solved14[1][2].invertible)

        val l16 = byId.getValue(16)
        val solved16 = Levels.buildSolvedTilesFromLevel(l16)
        val res16 = PipeLogic.simulate(l16, solved16, true)
        assertEquals(3, res16.turbinesTotal)
        assertEquals(3, res16.turbinesPowered)
        assertEquals(3, l16.sources.size)
    }

    private fun SimulationResult.sourcesConnectedCount(lvl: LevelBlueprint): Int =
        sourceConnected.count { it }.let { if (it == lvl.sources.size) 1 else 0 }

    @Test
    fun flowDisabledReturnsZeroPressureAndIsNotWon() {
        val lvl = Levels.getCampaignLevel(1)
        val res = PipeLogic.simulate(lvl, PipeLogic.cloneTiles(lvl.tiles), false)
        assertFalse(res.isWon)
        assertEquals(0, res.pressurePercent)
        assertEquals(0, res.pressurizedTileCount)
        assertTrue(res.leaks.isEmpty())
        assertTrue(res.sourceConnected.none { it })
    }

    @Test
    fun coupledGroupRotatesTogether() {
        val lvl = Levels.getCampaignLevel(12)
        val tiles = PipeLogic.cloneTiles(lvl.tiles)
        val group = tiles[1][1].coupledGroup ?: 0
        assertTrue(group != 0)
        val beforeA = tiles[1][1].rot
        val beforeB = tiles[1][4].rot
        val res = PipeLogic.applyTileRotation(tiles, 1, 1, 1)
        assertTrue(res.coords.size >= 2)
        assertEquals((beforeA + 1) % 4, tiles[1][1].rot)
        assertEquals((beforeB + 1) % 4, tiles[1][4].rot)
    }

    @Test
    fun lockedAnchorsDoNotRotate() {
        val lvl = Levels.getCampaignLevel(3)
        val tiles = PipeLogic.cloneTiles(lvl.tiles)
        val lockedPos = tiles.indices.flatMap { r -> tiles[r].indices.map { c -> r to c } }
            .first { (r, c) -> tiles[r][c].locked }
        val before = tiles[lockedPos.first][lockedPos.second].rot
        val res = PipeLogic.applyTileRotation(tiles, lockedPos.first, lockedPos.second, 1)
        assertTrue(res.coords.isEmpty())
        assertEquals(before, tiles[lockedPos.first][lockedPos.second].rot)
    }

    @Test
    fun diverterInvertsInsteadOfRotating() {
        val lvl = Levels.getCampaignLevel(9)
        val tiles = PipeLogic.cloneTiles(lvl.tiles)
        val before = tiles[3][3].inverted
        val res = PipeLogic.applyTileRotation(tiles, 3, 3, 1)
        assertTrue(res.inverted)
        assertNotEquals(before, tiles[3][3].inverted)
    }

    @Test
    fun proceduralLevelsGenerateForEveryDifficulty() {
        val expected = mapOf(
            "Easy" to (6 to 5),
            "Medium" to (7 to 6),
            "Hard" to (8 to 7),
            "Master" to (9 to 8)
        )
        for ((diff, size) in expected) {
            for (seed in 1..25) {
                val lvl = Levels.generateProceduralLevel(diff, seed * 7919)
                assertTrue(lvl.isProcedural)
                assertEquals(size.first, lvl.rows)
                assertEquals(size.second, lvl.cols)
                assertEquals(lvl.rows, lvl.tiles.size)
                assertEquals(lvl.cols, lvl.tiles[0].size)
                assertTrue(lvl.parMoves >= 1)
                assertTrue(lvl.star2Moves >= lvl.parMoves + 4)
                // simulation must run cleanly on the scrambled board
                val sim = PipeLogic.simulate(lvl, lvl.tiles, true)
                assertTrue(sim.pressurePercent in 0..100)
            }
        }
    }

    @Test
    fun dailyLevelIsDeterministicPerDate() {
        val a = Levels.generateDailyLevel("2026-10-23")
        val b = Levels.generateDailyLevel("2026-10-23")
        val other = Levels.generateDailyLevel("2026-10-24")
        assertEquals(900, a.id)
        assertEquals("DAY", a.code)
        assertTrue(a.isDaily)
        assertTrue(a.isProcedural)
        assertEquals("Daily · 10-23", a.name)
        assertEquals(a.parMoves, b.parMoves)
        assertEquals(a.rows, b.rows)
        assertEquals(a.cols, b.cols)
        assertEquals("Daily · 10-24", other.name)
        for (r in 0 until a.rows) for (c in 0 until a.cols) {
            assertEquals(a.tiles[r][c].kind, b.tiles[r][c].kind)
            assertEquals(a.tiles[r][c].rot, b.tiles[r][c].rot)
            assertEquals(a.tiles[r][c].inverted, b.tiles[r][c].inverted)
        }
    }

    @Test
    fun starsAndRanksMatchTheWebThresholds() {
        assertEquals(3, PipeLogic.calculateStars(10, 10, 16))
        assertEquals(2, PipeLogic.calculateStars(11, 10, 16))
        assertEquals(2, PipeLogic.calculateStars(16, 10, 16))
        assertEquals(1, PipeLogic.calculateStars(17, 10, 16))

        assertEquals("Apprentice", PipeLogic.getEngineerRank(0).title)
        assertEquals(1400, PipeLogic.getEngineerRank(0).nextAt)
        assertEquals("Brass Technician", PipeLogic.getEngineerRank(1400).title)
        assertEquals("Flow Specialist", PipeLogic.getEngineerRank(3600).title)
        assertEquals("Master Engineer", PipeLogic.getEngineerRank(7000).title)
        assertEquals("Chief Architect", PipeLogic.getEngineerRank(12000).title)
        assertEquals(20000, PipeLogic.getEngineerRank(12000).nextAt)
    }

    @Test
    fun hintPickerReturnsMisalignedTileForScrambledBoard() {
        val lvl = Levels.getCampaignLevel(10)
        val scrambled = PipeLogic.cloneTiles(lvl.tiles)
        val sim = PipeLogic.simulate(lvl, scrambled, true)
        val hint = PipeLogic.pickHintTile(scrambled, sim)
        assertNotNull(hint)
        val t = scrambled[hint!!.r][hint.c]
        assertTrue(t.locked.not())
        assertFalse(PipeLogic.isTileAlignedWithSolution(t))
    }

    @Test
    fun waterSprayingIntoAnAcidVatIsFlagged() {
        val empty = Tile(PipeKind.EMPTY)
        val source = Tile(PipeKind.STRAIGHT, rot = 0, solvedRot = 0)
        val elbow = Tile(PipeKind.ELBOW, rot = 0, solvedRot = 0)
        val acid = Tile(PipeKind.ACID, locked = true)
        val tiles = arrayOf(
            arrayOf(source, empty),
            arrayOf(elbow, acid)
        )
        val res = PipeLogic.simulate(
            2, 2,
            listOf(ManifoldValve(0, FluidType.WATER)),
            listOf(ManifoldValve(1, FluidType.WATER)),
            tiles, true
        )
        assertTrue(res.leaks.any { it.intoAcid })
        assertEquals(1, res.acidSpills.size)
        assertEquals(CellFluid.WATER, res.cells[1][0].fluid)
        assertTrue(res.cells[1][0].corroding)
        assertFalse(res.isWon)
    }

    private fun gridWith(rows: Int, cols: Int, vararg cells: Triple<Int, Int, Tile>): Array<Array<Tile>> {
        val tiles = Array(rows) { Array(cols) { Tile(PipeKind.EMPTY) } }
        for ((r, c, t) in cells) tiles[r][c] = t
        return tiles
    }

    @Test
    fun acidBackfloodsThroughConnectedSteelPipes() {
        val tiles = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.TEE)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 1, Tile(PipeKind.ACID, locked = true))
        )
        val res = PipeLogic.simulate(
            3, 2,
            listOf(ManifoldValve(0, FluidType.WATER)),
            listOf(ManifoldValve(0, FluidType.WATER)),
            tiles, true
        )
        assertEquals(1, res.acidSpills.size)
        assertEquals(1, res.leaks.size)
        assertTrue(res.corrodedCells.containsAll(listOf(0 to 0, 1 to 0, 2 to 0)))
        assertTrue(res.cells[0][0].corroded)
        assertTrue(res.drainStatus[0].corroded)
        assertFalse(res.drainStatus[0].connected)
        assertFalse(res.isWon)
        assertTrue(res.pressurePercent < 100)
    }

    @Test
    fun titaniumFittingShrugsOffAcidSpray() {
        val tiles = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.TEE, reinforced = true)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 1, Tile(PipeKind.ACID, locked = true))
        )
        val res = PipeLogic.simulate(
            3, 2,
            listOf(ManifoldValve(0, FluidType.WATER)),
            listOf(ManifoldValve(0, FluidType.WATER)),
            tiles, true
        )
        assertEquals(0, res.acidSpills.size)
        assertTrue(res.leaks.isEmpty())
        assertTrue(res.corrodedCells.isEmpty())
        assertTrue(res.drainStatus[0].connected)
        assertFalse(res.drainStatus[0].corroded)
        assertTrue(res.isWon)
        assertEquals(100, res.pressurePercent)
    }

    @Test
    fun titaniumTileStopsTheAcidBackflood() {
        val tiles = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.TEE)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT, reinforced = true)),
            Triple(1, 1, Tile(PipeKind.ACID, locked = true))
        )
        val res = PipeLogic.simulate(
            3, 2,
            listOf(ManifoldValve(0, FluidType.WATER)),
            listOf(ManifoldValve(0, FluidType.WATER)),
            tiles, true
        )
        assertEquals(1, res.acidSpills.size)
        assertTrue(res.corrodedCells.containsAll(listOf(0 to 0, 1 to 0)))
        assertFalse(res.corrodedCells.contains(2 to 0))
        assertFalse(res.drainStatus[0].corroded)
        assertTrue(res.drainStatus[0].connected)
        assertFalse(res.isWon)
    }

    @Test
    fun deadPipeBlocksTheSealUntilItIsPressurized() {
        val base = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.STRAIGHT)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 1, Tile(PipeKind.STRAIGHT, rot = 1, solvedRot = 1))
        )
        val single = listOf(ManifoldValve(0, FluidType.WATER))
        val res = PipeLogic.simulate(3, 2, single, single, base, true)
        assertTrue(res.allDrainsSatisfied)
        assertTrue(res.leaks.isEmpty())
        assertEquals(3, res.pressurizedTileCount)
        assertEquals(4, res.totalPipeTiles)
        assertFalse(res.isWon)
        assertTrue(res.pressurePercent < 100)

        val joined = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.TEE)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 1, Tile(PipeKind.ELBOW, rot = 2, solvedRot = 2)),
            Triple(2, 1, Tile(PipeKind.STRAIGHT))
        )
        val drains = listOf(ManifoldValve(0, FluidType.WATER), ManifoldValve(1, FluidType.WATER))
        val live = PipeLogic.simulate(3, 2, single, drains, joined, true)
        assertEquals(5, live.pressurizedTileCount)
        assertEquals(5, live.totalPipeTiles)
        assertTrue(live.leaks.isEmpty())
        assertTrue(live.allDrainsSatisfied)
        assertTrue(live.isWon)
        assertEquals(100, live.pressurePercent)
    }

    @Test
    fun everyChamberHasAMoveBudgetThatTightensOnTheLadder() {
        for (lvl in Levels.CAMPAIGN_LEVELS) {
            assertTrue("level ${lvl.id} move limit", lvl.moveLimit > lvl.star2Moves)
            assertTrue("level ${lvl.id} budget floor", lvl.moveLimit >= lvl.parMoves + 8)
        }
        for (id in 17..30) {
            val lvl = Levels.getLevel(id)
            assertTrue("ladder $id move limit", lvl.moveLimit > lvl.star2Moves)
        }
        val easy = Levels.generateProceduralLevel("Easy", 42)
        assertTrue(easy.moveLimit > easy.star2Moves)
    }

    @Test
    fun pressureBleedsOnlyWhenTheCircuitLeaksOrIsUnsealed() {
        val singleSource = listOf(ManifoldValve(0, FluidType.WATER))
        val solvedTiles = gridWith(
            3, 1,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.STRAIGHT)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT))
        )
        val sealedSim = PipeLogic.simulate(3, 1, singleSource, singleSource, solvedTiles, true)
        assertTrue(sealedSim.isWon)
        assertTrue(PipeLogic.pressureDrainPerSecond(sealedSim) == 0f)

        // Break the line: the source now sprays, so pressure bleeds quickly.
        val broken = PipeLogic.cloneTiles(solvedTiles)
        broken[1][0].rot = 1
        val brokenSim = PipeLogic.simulate(3, 1, singleSource, singleSource, broken, true)
        assertFalse(brokenSim.isWon)
        assertTrue(PipeLogic.pressureDrainPerSecond(brokenSim) > 0.5f)
        assertTrue(PipeLogic.pressureSpikeForMove(sealedSim, brokenSim) > 0f)
        assertTrue(PipeLogic.pressureSpikeForMove(sealedSim, sealedSim) == 0f)

        // Leak-free but unsealed (dead pipe): only a slow idle bleed.
        val deadPipe = gridWith(
            3, 2,
            Triple(0, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 0, Tile(PipeKind.STRAIGHT)),
            Triple(2, 0, Tile(PipeKind.STRAIGHT)),
            Triple(1, 1, Tile(PipeKind.STRAIGHT, rot = 1, solvedRot = 1))
        )
        val deadSim = PipeLogic.simulate(3, 2, singleSource, singleSource, deadPipe, true)
        assertFalse(deadSim.isWon)
        val idleRate = PipeLogic.pressureDrainPerSecond(deadSim)
        assertTrue(idleRate > 0f && idleRate < 0.5f)
    }

    @Test
    fun rotatingASolvedTileBreaksTheSeal() {
        val lvl = Levels.getCampaignLevel(1)
        val solved = Levels.buildSolvedTilesFromLevel(lvl)
        assertTrue(PipeLogic.simulate(lvl, solved, true).isWon)

        val rotated = PipeLogic.cloneTiles(solved)
        // (0,1) is the vertical source conduit; turning it horizontal disconnects the header
        PipeLogic.applyTileRotation(rotated, 0, 1, 1)
        val res = PipeLogic.simulate(lvl, rotated, true)
        assertFalse(res.isWon)
        assertTrue(res.pressurePercent < 100)
    }

    @Test
    fun checkValveAdmitsFlowOnlyInItsArrowDirection() {
        val straight = Tile(PipeKind.STRAIGHT, rot = 0, solvedRot = 0)
        val checkUp = Tile(PipeKind.CHECK, rot = 0, solvedRot = 0)
        val checkInverted = Tile(
            PipeKind.CHECK, rot = 0, solvedRot = 0,
            invertible = true, inverted = true, solvedInverted = false
        )
        val sources = listOf(ManifoldValve(0, FluidType.WATER))
        val drains = listOf(ManifoldValve(0, FluidType.WATER))

        val blocked = arrayOf(
            arrayOf(straight.copyTile()),
            arrayOf(checkUp.copyTile()),
            arrayOf(straight.copyTile())
        )
        val resBlocked = PipeLogic.simulate(3, 1, sources, drains, blocked, true)
        assertFalse(resBlocked.isWon)
        assertTrue(resBlocked.cells[1][0].blockedBackflow)

        val allowed = arrayOf(
            arrayOf(straight.copyTile()),
            arrayOf(checkInverted.copyTile()),
            arrayOf(straight.copyTile())
        )
        val resAllowed = PipeLogic.simulate(3, 1, sources, drains, allowed, true)
        assertTrue(resAllowed.isWon)
    }

    @Test
    fun ladderChambersAreDeterministicAndSolvable() {
        for (id in 17..44) {
            val a = Levels.generateLadderLevel(id)
            val b = Levels.generateLadderLevel(id)
            assertEquals(id, a.id)
            assertEquals(id.toString(), a.code)
            assertFalse(a.isProcedural)
            assertEquals(a.rows, b.rows)
            assertEquals(a.cols, b.cols)
            assertEquals(a.parMoves, b.parMoves)
            for (r in 0 until a.rows) {
                for (c in 0 until a.cols) {
                    assertEquals(a.tiles[r][c].kind, b.tiles[r][c].kind)
                    assertEquals(a.tiles[r][c].rot, b.tiles[r][c].rot)
                    assertEquals(a.tiles[r][c].inverted, b.tiles[r][c].inverted)
                }
            }
            val solved = Levels.buildSolvedTilesFromLevel(a)
            val res = PipeLogic.simulate(a, solved, true)
            assertTrue("ladder $id must be won from solved", res.isWon)
            assertTrue("ladder $id par", a.parMoves >= 8)
            assertTrue("ladder $id stars", a.star2Moves > a.parMoves)
        }
    }

    @Test
    fun ladderRampsUpAfterTheCampaign() {
        val l17 = Levels.getLevel(17)
        val l21 = Levels.getLevel(21)
        val l30 = Levels.getLevel(30)
        val l45 = Levels.getLevel(45)
        assertEquals("Hard", l17.difficulty)
        assertEquals("Master", l21.difficulty)
        assertEquals("Expert", l30.difficulty)
        assertEquals("Nightmare", l45.difficulty)
        assertTrue(l30.sources.size >= 2)
        assertTrue(l45.rows >= l30.rows)
        assertTrue(l45.rows * l45.cols > l17.rows * l17.cols)
        assertTrue(l45.parMoves >= l17.parMoves)
    }

    @Test
    fun getLevelServesCampaignThenEndlessLadder() {
        val l1 = Levels.getLevel(1)
        val l16 = Levels.getLevel(16)
        val l17 = Levels.getLevel(17)
        assertEquals("01", l1.code)
        assertEquals("16", l16.code)
        assertEquals("17", l17.code)
        assertTrue(Levels.isLadder(17))
        assertFalse(Levels.isLadder(16))
    }

    @Test
    fun tokenParserMatchesWebShorthand() {
        val straight = Levels.parseCellToken("V")
        assertEquals(PipeKind.STRAIGHT, straight.kind)
        assertEquals(0, straight.solvedRot)

        val horiz = Levels.parseCellToken("H")
        assertEquals(1, horiz.solvedRot)

        val lockedTee = Levels.parseCellToken("K!r2")
        assertEquals(PipeKind.TEE, lockedTee.kind)
        assertTrue(lockedTee.locked)
        assertTrue(lockedTee.reinforced)
        assertEquals(2, lockedTee.coupledGroup)

        val divQ = Levels.parseCellToken("Q")
        assertEquals(PipeKind.DIVERTER, divQ.kind)
        assertTrue(divQ.solvedInverted)
        assertTrue(divQ.invertible)

        val bridge = Levels.parseCellToken("B")
        assertEquals(PipeKind.BRIDGE, bridge.kind)
        assertTrue(bridge.locked)

        val acid = Levels.parseCellToken("%")
        assertEquals(PipeKind.ACID, acid.kind)
        assertTrue(acid.locked)

        val check = Levels.parseCellToken(">i")
        assertEquals(PipeKind.CHECK, check.kind)
        assertEquals(1, check.solvedRot)
        assertTrue(check.invertible)

        val flipper = Levels.parseCellToken("o")
        assertEquals(PipeKind.FLIPPER, flipper.kind)
        assertEquals(2, flipper.solvedRot)
        assertTrue(flipper.invertible)
    }
}
