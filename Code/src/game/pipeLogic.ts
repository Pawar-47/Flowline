import type {
  CellFlowInfo,
  CellFluidState,
  Direction,
  FluidType,
  LeakPoint,
  LevelBlueprint,
  PipeKind,
  SimulationResult,
  TileState,
} from './types';

export const DIR_N: Direction = 1;
export const DIR_E: Direction = 2;
export const DIR_S: Direction = 4;
export const DIR_W: Direction = 8;

export const ALL_DIRS: Direction[] = [DIR_N, DIR_E, DIR_S, DIR_W];

export const DIR_DELTA: Record<Direction, { dr: number; dc: number }> = {
  [DIR_N]: { dr: -1, dc: 0 },
  [DIR_E]: { dr: 0, dc: 1 },
  [DIR_S]: { dr: 1, dc: 0 },
  [DIR_W]: { dr: 0, dc: -1 },
};

export const OPPOSITE_DIR: Record<Direction, Direction> = {
  [DIR_N]: DIR_S,
  [DIR_E]: DIR_W,
  [DIR_S]: DIR_N,
  [DIR_W]: DIR_E,
};

export function rotateDirMask(mask: number, rot: number): number {
  const steps = ((rot % 4) + 4) % 4;
  let m = mask & 0b1111;
  for (let i = 0; i < steps; i++) {
    m = ((m << 1) & 0b1111) | ((m & 0b1000) >> 3);
  }
  return m;
}

export function rotateSingleDir(dir: Direction, rot: number): Direction {
  return rotateDirMask(dir, rot) as Direction;
}

export function getBaseMask(kind: PipeKind): number {
  switch (kind) {
    case 'empty':
    case 'acid':
      return 0;
    case 'straight':
    case 'turbine':
    case 'check':
      return DIR_N | DIR_S;
    case 'elbow':
    case 'flipper':
      return DIR_N | DIR_E;
    case 'tee':
      return DIR_N | DIR_E | DIR_S;
    case 'cross':
    case 'bridge':
    case 'diverter':
      return DIR_N | DIR_E | DIR_S | DIR_W;
  }
}

/**
 * For a diagonal baffle diverter:
 *  - Not inverted: channel 'main' = N<->E, channel 'ew' = S<->W
 *  - Inverted:     channel 'main' = N<->W, channel 'ew' = S<->E
 */
export function getDiverterPairs(inverted: boolean): {
  a: [Direction, Direction];
  b: [Direction, Direction];
} {
  if (!inverted) {
    return { a: [DIR_N, DIR_E], b: [DIR_S, DIR_W] };
  }
  return { a: [DIR_N, DIR_W], b: [DIR_S, DIR_E] };
}

/**
 * For a rail-mounted flipper elbow:
 * Base orientation rot (0..3) defines the primary corner;
 * Inverting mirrors the elbow across the diagonal/opposite face (+2 steps mod 4, i.e., N-E <-> S-W, E-S <-> W-N).
 */
export function getEffectiveRotation(tile: TileState, rotOverride?: number, invOverride?: boolean): number {
  const rot = rotOverride ?? tile.rot;
  const inv = invOverride ?? Boolean(tile.inverted);
  if (tile.kind === 'flipper' && inv) {
    return (rot + 2) % 4;
  }
  return rot;
}

export function getTileMask(tile: TileState, rotOverride?: number, invOverride?: boolean): number {
  if (tile.kind === 'empty' || tile.kind === 'acid') return 0;
  const effRot = getEffectiveRotation(tile, rotOverride, invOverride);
  return rotateDirMask(getBaseMask(tile.kind), effRot);
}

/**
 * For one-way check valves:
 * rot=0: in=S, out=N (UP)
 * If inverted=true, flow arrow is REVERSED (in <-> out)!
 */
export function getCheckValveDirs(
  rot: number,
  inverted = false
): { inDir: Direction; outDir: Direction } {
  const inBase = rotateSingleDir(DIR_S, rot);
  const outBase = rotateSingleDir(DIR_N, rot);
  return inverted ? { inDir: outBase, outDir: inBase } : { inDir: inBase, outDir: outBase };
}

export function getRotationPeriod(kind: PipeKind): number {
  switch (kind) {
    case 'empty':
    case 'acid':
    case 'cross':
    case 'bridge':
    case 'diverter':
      return 1;
    case 'straight':
    case 'turbine':
      return 2;
    case 'elbow':
    case 'tee':
    case 'check':
    case 'flipper':
      return 4;
  }
}

export function canInvertTile(tile: TileState): boolean {
  if (tile.locked && tile.kind !== 'diverter' && tile.kind !== 'flipper') return false;
  return tile.kind === 'diverter' || tile.kind === 'flipper' || Boolean(tile.invertible);
}

export function isTileAlignedWithSolution(tile: TileState): boolean {
  if (tile.kind === 'empty' || tile.kind === 'acid' || tile.kind === 'cross' || tile.kind === 'bridge') {
    return true;
  }
  if (tile.kind === 'diverter') {
    return Boolean(tile.inverted) === Boolean(tile.solvedInverted);
  }
  if (tile.kind === 'flipper') {
    return getEffectiveRotation(tile) % 4 === getEffectiveRotation(tile, tile.solvedRot, tile.solvedInverted) % 4;
  }
  if (tile.kind === 'check' && tile.invertible) {
    const cur = getCheckValveDirs(tile.rot, Boolean(tile.inverted));
    const sol = getCheckValveDirs(tile.solvedRot, Boolean(tile.solvedInverted));
    return cur.inDir === sol.inDir && cur.outDir === sol.outDir;
  }
  const period = getRotationPeriod(tile.kind);
  return ((tile.rot - tile.solvedRot) % period + period) % period === 0;
}

export function getTileMoveDistance(tile: TileState): { cw: number; needsInvert: boolean } {
  if (tile.kind === 'empty' || tile.kind === 'acid' || tile.locked) {
    return { cw: 0, needsInvert: false };
  }
  if (isTileAlignedWithSolution(tile)) return { cw: 0, needsInvert: false };
  if (tile.kind === 'diverter' || tile.kind === 'flipper') {
    return { cw: 0, needsInvert: true };
  }
  if (tile.kind === 'check' && tile.invertible) {
    const flipped = getCheckValveDirs(tile.rot, !tile.inverted);
    const sol = getCheckValveDirs(tile.solvedRot, Boolean(tile.solvedInverted));
    if (flipped.outDir === sol.outDir) {
      return { cw: 0, needsInvert: true };
    }
  }
  const period = getRotationPeriod(tile.kind);
  const cw = ((tile.solvedRot - tile.rot) % period + period) % period;
  return { cw, needsInvert: false };
}

export function mergeFluid(existing: CellFluidState, incoming: FluidType): CellFluidState {
  if (existing === 'none') return incoming;
  if (existing === incoming) return existing;
  return 'mixed';
}

export function cloneTiles(tiles: TileState[][]): TileState[][] {
  return tiles.map((row) => row.map((t) => ({ ...t })));
}

/**
 * Applies a rotation step (+1 CW or -1 CCW) to a tile AND any coupled twins.
 * Note: clicking a diverter or flipper directly inverts it automatically for smooth UX!
 */
export function applyTileRotation(
  tiles: TileState[][],
  r: number,
  c: number,
  delta: 1 | -1
): { coords: Array<{ r: number; c: number }>; inverted: boolean } {
  const target = tiles[r]?.[c];
  if (!target || target.kind === 'empty' || target.kind === 'acid') {
    return { coords: [], inverted: false };
  }
  if (target.kind === 'diverter' || target.kind === 'flipper') {
    return { coords: applyTileInvert(tiles, r, c), inverted: true };
  }
  if (target.locked) {
    return { coords: [], inverted: false };
  }

  const affected: Array<{ r: number; c: number }> = [];
  if (target.coupledGroup !== undefined) {
    for (let rr = 0; rr < tiles.length; rr++) {
      for (let cc = 0; cc < tiles[rr].length; cc++) {
        const t = tiles[rr][cc];
        if (
          t.coupledGroup === target.coupledGroup &&
          !t.locked &&
          t.kind !== 'empty' &&
          t.kind !== 'acid' &&
          t.kind !== 'diverter' &&
          t.kind !== 'flipper'
        ) {
          t.rot = (((t.rot + delta) % 4) + 4) % 4;
          affected.push({ r: rr, c: cc });
        }
      }
    }
  } else {
    target.rot = (((target.rot + delta) % 4) + 4) % 4;
    affected.push({ r, c });
  }
  return { coords: affected, inverted: false };
}

/**
 * Applies an inversion/flip action to an invertible tile (diverter, flipper, invertible check valve).
 */
export function applyTileInvert(
  tiles: TileState[][],
  r: number,
  c: number
): Array<{ r: number; c: number }> {
  const target = tiles[r]?.[c];
  if (!target || !canInvertTile(target)) {
    return [];
  }
  const affected: Array<{ r: number; c: number }> = [];
  if (target.coupledGroup !== undefined) {
    for (let rr = 0; rr < tiles.length; rr++) {
      for (let cc = 0; cc < tiles[rr].length; cc++) {
        const t = tiles[rr][cc];
        if (t.coupledGroup === target.coupledGroup && canInvertTile(t)) {
          t.inverted = !t.inverted;
          affected.push({ r: rr, c: cc });
        }
      }
    }
  } else {
    target.inverted = !target.inverted;
    affected.push({ r, c });
  }
  return affected;
}

export function computeParMoves(tiles: TileState[][]): number {
  const seenGroups = new Set<number>();
  let total = 0;
  for (let r = 0; r < tiles.length; r++) {
    for (let c = 0; c < tiles[r].length; c++) {
      const t = tiles[r][c];
      if (t.kind === 'empty' || t.kind === 'acid' || t.locked || t.kind === 'cross' || t.kind === 'bridge') continue;
      if (t.coupledGroup !== undefined) {
        if (seenGroups.has(t.coupledGroup)) continue;
        seenGroups.add(t.coupledGroup);
      }
      const dist = getTileMoveDistance(t);
      total += dist.needsInvert ? 1 : dist.cw;
    }
  }
  return Math.max(1, total);
}

export function pickHintTile(
  tiles: TileState[][],
  sim: SimulationResult
): { r: number; c: number; neededCw: number; needsInvert: boolean } | null {
  const candidates: Array<{ r: number; c: number; score: number; neededCw: number; needsInvert: boolean }> = [];
  const rows = tiles.length;
  const cols = tiles[0]?.length ?? 0;

  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const t = tiles[r][c];
      if (t.locked || isTileAlignedWithSolution(t)) continue;
      const dist = getTileMoveDistance(t);
      if (dist.cw === 0 && !dist.needsInvert) continue;

      let nearFlow = false;
      for (const dir of ALL_DIRS) {
        const { dr, dc } = DIR_DELTA[dir];
        const nr = r + dr;
        const nc = c + dc;
        if (nr >= 0 && nr < rows && nc >= 0 && nc < cols) {
          const cf = sim.cells[nr][nc];
          if (cf.fluid !== 'none' || (cf.ewFluid && cf.ewFluid !== 'none')) {
            nearFlow = true;
            break;
          }
        }
      }
      const isAcidSpillTile = sim.acidSpills.some((lk) => lk.r === r && lk.c === c);
      const isActiveLeakTile = sim.leaks.some((lk) => lk.r === r && lk.c === c);
      let score = 10 + (rows - r) * 0.1;
      if (isAcidSpillTile) score += 160;
      if (isActiveLeakTile) score += 100;
      if (nearFlow) score += 40;
      if (t.kind === 'diverter' || t.kind === 'flipper' || t.kind === 'check') score += 14;

      candidates.push({ r, c, score, neededCw: dist.cw, needsInvert: dist.needsInvert });
    }
  }

  if (candidates.length === 0) return null;
  candidates.sort((a, b) => b.score - a.score);
  return {
    r: candidates[0].r,
    c: candidates[0].c,
    neededCw: candidates[0].neededCw,
    needsInvert: candidates[0].needsInvert,
  };
}

/**
 * Full hydraulic BFS simulation supporting:
 * - Overpass dual-bridges (N-S over E-W)
 * - Invertible baffle diverters (pair A vs pair B)
 * - Invertible rail-mounted flippers
 * - One-way & invertible glass check valves
 * - Corrosive acid vats (no-placement + acid-spill corrosion reaction!)
 * - Dual fluids (Sapphire Water + Amber Coolant)
 * - Spinning turbines & zero-leak sealing
 */
export function simulateFlow(
  level: Pick<LevelBlueprint, 'rows' | 'cols' | 'sources' | 'drains'>,
  tiles: TileState[][],
  flowEnabled = true
): SimulationResult {
  const { rows, cols, sources, drains } = level;

  const cells: CellFlowInfo[][] = Array.from({ length: rows }, (_, r) =>
    Array.from({ length: cols }, (_, c) => {
      const k = tiles[r][c].kind;
      const dual = k === 'bridge' || k === 'diverter';
      return {
        fluid: 'none',
        ewFluid: dual ? 'none' : undefined,
        dist: -1,
        ewDist: dual ? -1 : undefined,
        entryDirs: 0,
        ewEntryDirs: dual ? 0 : undefined,
      };
    })
  );

  let totalPipeTiles = 0;
  let turbinesTotal = 0;
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const k = tiles[r][c].kind;
      if (k !== 'empty' && k !== 'acid') totalPipeTiles++;
      if (k === 'turbine') turbinesTotal++;
    }
  }

  const drainMap = new Map<number, { fluid: FluidType; decoy?: boolean }>();
  for (const d of drains) drainMap.set(d.col, { fluid: d.fluid, decoy: d.decoy });
  const sourceMap = new Map<number, FluidType>();
  for (const s of sources) sourceMap.set(s.col, s.fluid);

  const sourceConnected: boolean[] = sources.map(() => false);
  const drainStatus = drains.map((d) => ({
    col: d.col,
    fluid: d.fluid,
    decoy: d.decoy,
    connected: false,
    wrongFluid: false,
  }));

  if (!flowEnabled) {
    return {
      cells,
      leaks: [],
      acidSpills: [],
      mixingCells: [],
      sourceConnected,
      drainStatus,
      turbinesTotal,
      turbinesPowered: 0,
      pressurizedTileCount: 0,
      totalPipeTiles,
      allDrainsSatisfied: false,
      allTurbinesSatisfied: turbinesTotal === 0,
      isWon: false,
      pressurePercent: 0,
      maxDist: 1,
    };
  }

  interface QueueNode {
    r: number;
    c: number;
    channel: 'main' | 'ew';
    fluid: FluidType;
    dist: number;
    entryDir: Direction;
  }

  const queue: QueueNode[] = [];
  const visited = new Set<string>();

  const enqueue = (
    r: number,
    c: number,
    channel: 'main' | 'ew',
    fluid: FluidType,
    dist: number,
    entryDir: Direction
  ) => {
    const key = `${r},${c},${channel},${fluid}`;
    if (visited.has(key)) return;
    visited.add(key);
    queue.push({ r, c, channel, fluid, dist, entryDir });
  };

  sources.forEach((src, idx) => {
    const r = 0;
    const c = src.col;
    if (c < 0 || c >= cols) return;
    const tile = tiles[r][c];
    const mask = getTileMask(tile);
    if ((mask & DIR_N) === 0) return;

    if (tile.kind === 'check') {
      const { inDir } = getCheckValveDirs(tile.rot, Boolean(tile.inverted));
      if (inDir !== DIR_N) {
        cells[r][c].blockedBackflow = true;
        return;
      }
    }

    let ch: 'main' | 'ew' = 'main';
    if (tile.kind === 'diverter') {
      const pairs = getDiverterPairs(Boolean(tile.inverted));
      ch = pairs.a.includes(DIR_N) ? 'main' : 'ew';
    }

    sourceConnected[idx] = true;
    enqueue(r, c, ch, src.fluid, 1, DIR_N);
  });

  let maxDist = 1;

  while (queue.length > 0) {
    const node = queue.shift()!;
    const { r, c, channel, fluid, dist, entryDir } = node;
    const tile = tiles[r][c];
    const info = cells[r][c];

    if (dist > maxDist) maxDist = dist;

    if (channel === 'main') {
      info.fluid = mergeFluid(info.fluid, fluid);
      info.dist = info.dist === -1 ? dist : Math.min(info.dist, dist);
      info.entryDirs |= entryDir;
    } else {
      info.ewFluid = mergeFluid(info.ewFluid ?? 'none', fluid);
      info.ewDist = info.ewDist === undefined || info.ewDist === -1 ? dist : Math.min(info.ewDist, dist);
      info.ewEntryDirs = (info.ewEntryDirs ?? 0) | entryDir;
    }

    let outDirs: Direction[] = [];
    if (tile.kind === 'bridge') {
      outDirs = channel === 'main' ? [DIR_N, DIR_S] : [DIR_E, DIR_W];
    } else if (tile.kind === 'diverter') {
      const pairs = getDiverterPairs(Boolean(tile.inverted));
      outDirs = channel === 'main' ? [...pairs.a] : [...pairs.b];
    } else if (tile.kind === 'check') {
      const { inDir, outDir } = getCheckValveDirs(tile.rot, Boolean(tile.inverted));
      if (entryDir === inDir) {
        outDirs = [outDir];
      } else {
        info.blockedBackflow = true;
        continue;
      }
    } else {
      const mask = getTileMask(tile);
      for (const d of ALL_DIRS) {
        if ((mask & d) !== 0) outDirs.push(d);
      }
    }

    for (const outDir of outDirs) {
      if (outDir === entryDir) continue;
      const { dr, dc } = DIR_DELTA[outDir];
      const nr = r + dr;
      const nc = c + dc;
      if (nr < 0 || nr >= rows || nc < 0 || nc >= cols) continue;

      const nTile = tiles[nr][nc];
      if (nTile.kind === 'empty' || nTile.kind === 'acid') continue;

      const nEntry = OPPOSITE_DIR[outDir];
      const nMask = getTileMask(nTile);
      if ((nMask & nEntry) === 0) continue;

      if (nTile.kind === 'check') {
        const { inDir } = getCheckValveDirs(nTile.rot, Boolean(nTile.inverted));
        if (nEntry !== inDir) {
          cells[nr][nc].blockedBackflow = true;
          continue;
        }
      }

      let nChannel: 'main' | 'ew' = 'main';
      if (nTile.kind === 'bridge') {
        nChannel = nEntry === DIR_E || nEntry === DIR_W ? 'ew' : 'main';
      } else if (nTile.kind === 'diverter') {
        const pairs = getDiverterPairs(Boolean(nTile.inverted));
        nChannel = pairs.a.includes(nEntry) ? 'main' : 'ew';
      }

      enqueue(nr, nc, nChannel, fluid, dist + 1, nEntry);
    }
  }

  // Evaluate leaks, acid-spill corrosion reactions, mixing, turbines, drains
  const leaks: LeakPoint[] = [];
  const acidSpills: LeakPoint[] = [];
  const mixingCells: Array<{ r: number; c: number }> = [];
  let turbinesPowered = 0;
  let pressurizedTileCount = 0;

  const checkPortLeak = (r: number, c: number, dir: Direction, fluid: CellFluidState) => {
    if (fluid === 'none') return;
    const { dr, dc } = DIR_DELTA[dir];
    const nr = r + dr;
    const nc = c + dc;

    if (nr < 0 && dir === DIR_N) {
      const srcFluid = sourceMap.get(nc);
      if (srcFluid) {
        if (srcFluid !== fluid && fluid !== 'mixed') {
          leaks.push({ r, c, dir, fluid });
        }
        return;
      }
      leaks.push({ r, c, dir, fluid });
      return;
    }

    if (nr >= rows && dir === DIR_S) {
      const drain = drainMap.get(nc);
      if (drain && !drain.decoy) return;
      leaks.push({ r, c, dir, fluid });
      return;
    }

    if (nc < 0 || nc >= cols) {
      leaks.push({ r, c, dir, fluid });
      return;
    }

    const nTile = tiles[nr][nc];
    if (nTile.kind === 'acid') {
      const lk: LeakPoint = { r, c, dir, fluid, intoAcid: true };
      leaks.push(lk);
      acidSpills.push(lk);
      if (!tiles[r][c].reinforced) {
        cells[r][c].corroding = true;
      }
      return;
    }
    if (nTile.kind === 'empty') {
      leaks.push({ r, c, dir, fluid });
      return;
    }
    const nMask = getTileMask(nTile);
    if ((nMask & OPPOSITE_DIR[dir]) === 0) {
      leaks.push({ r, c, dir, fluid });
    }
  };

  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const tile = tiles[r][c];
      const info = cells[r][c];
      if (tile.kind === 'empty' || tile.kind === 'acid') continue;

      const hasMain = info.fluid !== 'none';
      const hasEw = info.ewFluid !== undefined && info.ewFluid !== 'none';
      if (hasMain || hasEw) pressurizedTileCount++;

      if (info.fluid === 'mixed' || info.ewFluid === 'mixed') {
        mixingCells.push({ r, c });
      }

      if (tile.kind === 'turbine' && hasMain) {
        info.isTurbinePowered = true;
        turbinesPowered++;
      }

      if (tile.kind === 'bridge') {
        if (hasMain) {
          checkPortLeak(r, c, DIR_N, info.fluid);
          checkPortLeak(r, c, DIR_S, info.fluid);
        }
        if (hasEw) {
          checkPortLeak(r, c, DIR_E, info.ewFluid!);
          checkPortLeak(r, c, DIR_W, info.ewFluid!);
        }
      } else if (tile.kind === 'diverter') {
        const pairs = getDiverterPairs(Boolean(tile.inverted));
        if (hasMain) {
          for (const d of pairs.a) checkPortLeak(r, c, d, info.fluid);
        }
        if (hasEw) {
          for (const d of pairs.b) checkPortLeak(r, c, d, info.ewFluid!);
        }
      } else if (hasMain) {
        const mask = getTileMask(tile);
        for (const d of ALL_DIRS) {
          if ((mask & d) !== 0) checkPortLeak(r, c, d, info.fluid);
        }
      }
    }
  }

  let activeDrains = 0;
  let satisfiedDrains = 0;
  drainStatus.forEach((ds) => {
    if (ds.decoy) return;
    activeDrains++;
    const tile = tiles[rows - 1][ds.col];
    const info = cells[rows - 1][ds.col];
    const mask = getTileMask(tile);
    const hasSouthPort = (mask & DIR_S) !== 0;

    let incoming: CellFluidState = 'none';
    if (hasSouthPort) {
      if (tile.kind === 'check') {
        const { outDir } = getCheckValveDirs(tile.rot, Boolean(tile.inverted));
        if (outDir === DIR_S) incoming = info.fluid;
      } else if (tile.kind === 'diverter') {
        const pairs = getDiverterPairs(Boolean(tile.inverted));
        incoming = pairs.a.includes(DIR_S) ? info.fluid : info.ewFluid ?? 'none';
      } else {
        incoming = info.fluid;
      }
    }

    if (incoming === ds.fluid) {
      ds.connected = true;
      satisfiedDrains++;
    } else if (incoming !== 'none') {
      ds.wrongFluid = true;
    }
  });

  const allDrainsSatisfied = activeDrains > 0 && satisfiedDrains === activeDrains;
  const allTurbinesSatisfied = turbinesPowered === turbinesTotal;
  const isWon =
    allDrainsSatisfied &&
    allTurbinesSatisfied &&
    leaks.length === 0 &&
    mixingCells.length === 0;

  let pressure = 0;
  if (totalPipeTiles > 0) {
    const coverage = pressurizedTileCount / totalPipeTiles;
    const drainScore = activeDrains > 0 ? satisfiedDrains / activeDrains : 0;
    const turbineScore = turbinesTotal > 0 ? turbinesPowered / turbinesTotal : 1;
    pressure = coverage * 35 + drainScore * 45 + turbineScore * 20;
    if (acidSpills.length > 0) {
      pressure = Math.min(pressure, Math.max(8, 65 - acidSpills.length * 16));
    } else if (leaks.length > 0) {
      pressure = Math.min(pressure, Math.max(12, 82 - leaks.length * 10));
    }
    if (mixingCells.length > 0) pressure = Math.min(pressure, 38);
    if (isWon) pressure = 100;
  }

  return {
    cells,
    leaks,
    acidSpills,
    mixingCells,
    sourceConnected,
    drainStatus,
    turbinesTotal,
    turbinesPowered,
    pressurizedTileCount,
    totalPipeTiles,
    allDrainsSatisfied,
    allTurbinesSatisfied,
    isWon,
    pressurePercent: Math.round(Math.max(0, Math.min(100, pressure))),
    maxDist,
  };
}

export function calculateStars(moves: number, parMoves: number, star2Moves: number): number {
  if (moves <= parMoves) return 3;
  if (moves <= star2Moves) return 2;
  return 1;
}

export function getEngineerRank(totalScore: number): { title: string; nextAt: number } {
  if (totalScore >= 12000) return { title: 'Chief Architect', nextAt: 20000 };
  if (totalScore >= 7000) return { title: 'Master Engineer', nextAt: 12000 };
  if (totalScore >= 3600) return { title: 'Flow Specialist', nextAt: 7000 };
  if (totalScore >= 1400) return { title: 'Brass Technician', nextAt: 3600 };
  return { title: 'Apprentice', nextAt: 1400 };
}
