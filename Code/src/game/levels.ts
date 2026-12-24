import {
  applyTileRotation,
  cloneTiles,
  computeParMoves,
  DIR_E,
  DIR_N,
  DIR_S,
  DIR_W,
  getDiverterPairs,
  getRotationPeriod,
  simulateFlow,
} from './pipeLogic';
import type {
  LevelBlueprint,
  LevelDifficulty,
  ManifoldValve,
  PipeKind,
  TileState,
} from './types';

function mulberry32(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

function hashDateKey(dateKey: string): number {
  let h = 2166136261;
  for (let i = 0; i < dateKey.length; i++) {
    h ^= dateKey.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return Math.abs(h) + 17;
}

/**
 * Cell shorthand tokens:
 *  '.'   empty
 *  '%'   corrosive ACID hazard vat (no placement!)
 *  'V'/'H' straight
 *  'L'/'F'/'7'/'J' elbow (NE, ES, SW, WN)
 *  'K'/'T'/'D'/'A' tee (NES, ESW, SWN, WNE)
 *  'X'   cross
 *  'B'   overpass bridge (N-S over E-W)
 *  't'/'y' turbine N-S / E-W
 *  '^'/'>'/'v'/'<' check valve
 *  'P'/'Q' diagonal baffle diverter (P: NE+SW solved, Q: NW+SE solved)
 *  'm'/'n'/'o'/'p' rail-mounted invertible flipper elbow (solved NE, ES, SW, WN)
 * Modifiers:
 *  '!' locked cast-iron anchor
 *  'i' invertible check valve
 *  'r' reinforced titanium coating (corrosion resistant)
 *  '1'..'4' coupled gear group ID
 */
function parseCellToken(token: string): TileState {
  if (!token || token === '.') return { kind: 'empty', rot: 0, solvedRot: 0 };
  if (token === '%') return { kind: 'acid', rot: 0, solvedRot: 0, locked: true };

  const ch = token[0];
  const rest = token.slice(1);
  const locked = rest.includes('!');
  const invertibleFlag = rest.includes('i');
  const reinforced = rest.includes('r');
  const groupMatch = rest.match(/[1-9]/);
  const coupledGroup = groupMatch ? parseInt(groupMatch[0], 10) : undefined;

  let kind: PipeKind = 'empty';
  let solvedRot = 0;
  let solvedInverted = false;
  let invertible = invertibleFlag;

  switch (ch) {
    case 'V': kind = 'straight'; solvedRot = 0; break;
    case 'H': kind = 'straight'; solvedRot = 1; break;
    case 'L': kind = 'elbow'; solvedRot = 0; break;
    case 'F': kind = 'elbow'; solvedRot = 1; break;
    case '7': kind = 'elbow'; solvedRot = 2; break;
    case 'J': kind = 'elbow'; solvedRot = 3; break;
    case 'K': kind = 'tee'; solvedRot = 0; break;
    case 'T': kind = 'tee'; solvedRot = 1; break;
    case 'D': kind = 'tee'; solvedRot = 2; break;
    case 'A': kind = 'tee'; solvedRot = 3; break;
    case 'X': kind = 'cross'; solvedRot = 0; break;
    case 'B': kind = 'bridge'; solvedRot = 0; break;
    case 't': kind = 'turbine'; solvedRot = 0; break;
    case 'y': kind = 'turbine'; solvedRot = 1; break;
    case '^': kind = 'check'; solvedRot = 0; break;
    case '>': kind = 'check'; solvedRot = 1; break;
    case 'v': kind = 'check'; solvedRot = 2; break;
    case '<': kind = 'check'; solvedRot = 3; break;
    case 'P': kind = 'diverter'; solvedRot = 0; solvedInverted = false; invertible = true; break;
    case 'Q': kind = 'diverter'; solvedRot = 0; solvedInverted = true; invertible = true; break;
    case 'm': kind = 'flipper'; solvedRot = 0; solvedInverted = false; invertible = true; break;
    case 'n': kind = 'flipper'; solvedRot = 1; solvedInverted = false; invertible = true; break;
    case 'o': kind = 'flipper'; solvedRot = 2; solvedInverted = false; invertible = true; break;
    case 'p': kind = 'flipper'; solvedRot = 3; solvedInverted = false; invertible = true; break;
    default: kind = 'empty'; solvedRot = 0; break;
  }

  return {
    kind,
    rot: solvedRot,
    solvedRot,
    locked: locked || kind === 'bridge',
    coupledGroup,
    invertible,
    inverted: solvedInverted,
    solvedInverted,
    reinforced,
  };
}

function scrambleTiles(solved: TileState[][], seed: number, scrambleFraction = 0.88): TileState[][] {
  const rng = mulberry32(seed);
  const grid = cloneTiles(solved);
  const rows = grid.length;
  const cols = grid[0].length;
  const handledGroups = new Set<number>();

  // Scramble coupled gear groups together
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const t = grid[r][c];
      if (t.coupledGroup !== undefined && !handledGroups.has(t.coupledGroup)) {
        handledGroups.add(t.coupledGroup);
        const steps = 1 + Math.floor(rng() * 3);
        for (let s = 0; s < steps; s++) {
          applyTileRotation(grid, r, c, 1);
        }
      }
    }
  }

  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      const t = grid[r][c];
      if (t.kind === 'empty' || t.kind === 'acid' || t.locked || t.coupledGroup !== undefined) continue;

      if (t.kind === 'diverter' || t.kind === 'flipper') {
        // Flip most invertible tiles so players immediately experience the 3D invert mechanic!
        if (rng() < 0.88) {
          t.inverted = !t.solvedInverted;
        }
        continue;
      }

      if (t.kind === 'check' && t.invertible && rng() < 0.65) {
        t.inverted = !t.solvedInverted;
        continue;
      }

      const period = getRotationPeriod(t.kind);
      if (period <= 1) continue;
      if (rng() < scrambleFraction) {
        const delta = 1 + Math.floor(rng() * (period - 1));
        t.rot = (t.solvedRot + delta) % 4;
      }
    }
  }

  return grid;
}

function dirMaskToToken(
  mask: number,
  extra: {
    turbine?: boolean;
    checkDir?: number;
    checkInvertible?: boolean;
    locked?: boolean;
    reinforced?: boolean;
    flipper?: boolean;
    group?: number;
  } = {}
): string {
  const n = (mask & DIR_N) !== 0;
  const e = (mask & DIR_E) !== 0;
  const s = (mask & DIR_S) !== 0;
  const w = (mask & DIR_W) !== 0;
  const count = (n ? 1 : 0) + (e ? 1 : 0) + (s ? 1 : 0) + (w ? 1 : 0);
  let ch = '.';
  if (count === 4) ch = 'X';
  else if (count === 3) {
    if (!w) ch = 'K';
    else if (!n) ch = 'T';
    else if (!e) ch = 'D';
    else ch = 'A';
  } else if (count === 2) {
    if (n && s) ch = extra.turbine ? 't' : 'V';
    else if (e && w) ch = extra.turbine ? 'y' : 'H';
    else if (n && e) ch = extra.flipper ? 'm' : 'L';
    else if (e && s) ch = extra.flipper ? 'n' : 'F';
    else if (s && w) ch = extra.flipper ? 'o' : '7';
    else if (w && n) ch = extra.flipper ? 'p' : 'J';
  }
  if (extra.checkDir !== undefined) {
    if (extra.checkDir === DIR_N) ch = '^';
    if (extra.checkDir === DIR_E) ch = '>';
    if (extra.checkDir === DIR_S) ch = 'v';
    if (extra.checkDir === DIR_W) ch = '<';
  }
  if (extra.locked) ch += '!';
  if (extra.checkInvertible) ch += 'i';
  if (extra.reinforced) ch += 'r';
  if (extra.group) ch += String(extra.group);
  return ch;
}

export function buildCleanGridFromPaths(
  rows: number,
  cols: number,
  sources: ManifoldValve[],
  drains: ManifoldValve[],
  paths: Array<Array<[number, number]>>,
  options?: {
    anchors?: Array<[number, number]>;
    turbines?: Array<[number, number]>;
    checks?: Array<[number, number]>;
    invertChecks?: Array<[number, number]>;
    flippers?: Array<[number, number]>;
    diverters?: Array<{ pos: [number, number]; inverted: boolean }>;
    coupled?: Array<[[number, number], [number, number]]>;
    bridges?: Array<[number, number]>;
    acids?: Array<[number, number]>;
    reinforced?: Array<[number, number]>;
  }
): string[] {
  const masks: number[][] = Array.from({ length: rows }, () => Array(cols).fill(0));
  const checkDirs = new Map<string, number>();
  const bridgeSet = new Set((options?.bridges ?? []).map(([r, c]) => `${r},${c}`));
  const acidSet = new Set((options?.acids ?? []).map(([r, c]) => `${r},${c}`));
  const anchorSet = new Set((options?.anchors ?? []).map(([r, c]) => `${r},${c}`));
  const turbineSet = new Set((options?.turbines ?? []).map(([r, c]) => `${r},${c}`));
  const flipperSet = new Set((options?.flippers ?? []).map(([r, c]) => `${r},${c}`));
  const checkSet = new Set((options?.checks ?? []).map(([r, c]) => `${r},${c}`));
  const invCheckSet = new Set((options?.invertChecks ?? []).map(([r, c]) => `${r},${c}`));
  const reinforcedSet = new Set((options?.reinforced ?? []).map(([r, c]) => `${r},${c}`));
  const diverterMap = new Map<string, boolean>();
  for (const d of options?.diverters ?? []) {
    diverterMap.set(`${d.pos[0]},${d.pos[1]}`, d.inverted);
  }
  const groupMap = new Map<string, number>();
  (options?.coupled ?? []).forEach(([a, b], idx) => {
    groupMap.set(`${a[0]},${a[1]}`, idx + 1);
    groupMap.set(`${b[0]},${b[1]}`, idx + 1);
  });

  for (const path of paths) {
    for (let i = 0; i < path.length; i++) {
      const [r, c] = path[i];
      if (i > 0) {
        const [pr, pc] = path[i - 1];
        if (pr === r - 1) masks[r][c] |= DIR_N;
        if (pr === r + 1) masks[r][c] |= DIR_S;
        if (pc === c + 1) masks[r][c] |= DIR_E;
        if (pc === c - 1) masks[r][c] |= DIR_W;
      }
      if (i < path.length - 1) {
        const [nr, nc] = path[i + 1];
        let outDir = 0;
        if (nr === r - 1) outDir = DIR_N;
        if (nr === r + 1) outDir = DIR_S;
        if (nc === c + 1) outDir = DIR_E;
        if (nc === c - 1) outDir = DIR_W;
        masks[r][c] |= outDir;
        const key = `${r},${c}`;
        if ((checkSet.has(key) || invCheckSet.has(key)) && !checkDirs.has(key)) {
          checkDirs.set(key, outDir);
        }
      }
    }
  }

  for (const src of sources) masks[0][src.col] |= DIR_N;
  for (const dr of drains) {
    if (!dr.decoy) masks[rows - 1][dr.col] |= DIR_S;
  }

  const gridRows: string[] = [];
  for (let r = 0; r < rows; r++) {
    const tokens: string[] = [];
    for (let c = 0; c < cols; c++) {
      const key = `${r},${c}`;
      if (acidSet.has(key)) {
        tokens.push('%');
      } else if (bridgeSet.has(key)) {
        tokens.push('B' + (reinforcedSet.has(key) ? 'r' : ''));
      } else if (diverterMap.has(key)) {
        const inv = diverterMap.get(key)!;
        tokens.push((inv ? 'Q' : 'P') + (reinforcedSet.has(key) ? 'r' : ''));
      } else if (masks[r][c] === 0) {
        tokens.push('.');
      } else {
        tokens.push(
          dirMaskToToken(masks[r][c], {
            turbine: turbineSet.has(key),
            checkDir: checkDirs.get(key),
            checkInvertible: invCheckSet.has(key),
            locked: anchorSet.has(key),
            reinforced: reinforcedSet.has(key),
            flipper: flipperSet.has(key),
            group: groupMap.get(key),
          })
        );
      }
    }
    gridRows.push(tokens.join(' '));
  }
  return gridRows;
}

interface RawLevelDef {
  id: number;
  code: string;
  name: string;
  subtitle: string;
  difficulty: LevelDifficulty;
  mechanicTag?: string;
  sources: ManifoldValve[];
  drains: ManifoldValve[];
  grid: string[];
  seed: number;
  scrambleFraction?: number;
}

function buildCampaignLevel(def: RawLevelDef): LevelBlueprint {
  const solvedTiles = def.grid.map((rowStr) => rowStr.trim().split(/\s+/).map(parseCellToken));
  const rows = solvedTiles.length;
  const cols = solvedTiles[0].length;
  const scrambled = scrambleTiles(solvedTiles, def.seed, def.scrambleFraction ?? 0.88);
  const parMoves = computeParMoves(scrambled);
  const star2Moves = Math.max(parMoves + 4, Math.ceil(parMoves * 1.48));

  let hasAcidHazards = false;
  let hasInverters = false;
  for (const row of solvedTiles) {
    for (const t of row) {
      if (t.kind === 'acid') hasAcidHazards = true;
      if (t.kind === 'diverter' || t.kind === 'flipper' || t.invertible) hasInverters = true;
    }
  }

  return {
    id: def.id,
    code: def.code,
    name: def.name,
    subtitle: def.subtitle,
    difficulty: def.difficulty,
    mechanicTag: def.mechanicTag,
    rows,
    cols,
    sources: def.sources,
    drains: def.drains,
    tiles: scrambled,
    parMoves,
    star2Moves,
    hasAcidHazards,
    hasInverters,
  };
}

export function buildSolvedTilesFromLevel(level: LevelBlueprint): TileState[][] {
  return level.tiles.map((row) =>
    row.map((t) => ({ ...t, rot: t.solvedRot, inverted: t.solvedInverted }))
  );
}

const CAMPAIGN_DEFS: RawLevelDef[] = [
  // 01. First Flow
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 3, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(6, 5, sources, drains, [
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 2], [4, 2], [5, 2], [5, 3]],
    ]);
    return {
      id: 1, code: '01', name: 'First Flow',
      subtitle: 'Rotate machined steel conduits to carry pressurized water into the bottom drain.',
      difficulty: 'Easy', mechanicTag: 'Classic Pipes', sources, drains, grid, seed: 101,
    };
  })(),

  // 02. Brass Split
  (() => {
    const sources: ManifoldValve[] = [{ col: 2, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 3, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(6, 5, sources, drains, [
      [[0, 2], [1, 2], [1, 1], [2, 1], [3, 1], [4, 1], [5, 1]],
      [[1, 2], [1, 3], [2, 3], [3, 3], [4, 3], [5, 3]],
      [[3, 1], [3, 2], [3, 3]],
    ]);
    return {
      id: 2, code: '02', name: 'Brass Split',
      subtitle: 'Feed two collector valves from one pressure header with zero open leaks.',
      difficulty: 'Easy', mechanicTag: 'T-Junctions', sources, drains, grid, seed: 202,
    };
  })(),

  // 03. Anchored Works
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 4, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(7, 6, sources, drains, [
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [5, 2], [5, 3], [5, 4], [6, 4]],
    ], { anchors: [[1, 2], [3, 1], [5, 3]] });
    return {
      id: 3, code: '03', name: 'Anchored Works',
      subtitle: 'Dark cast-iron anchor pipes are bolted solid. Align your route around them.',
      difficulty: 'Easy', mechanicTag: 'Locked Anchors', sources, drains, grid, seed: 303,
    };
  })(),

  // 04. Turbine Run
  (() => {
    const sources: ManifoldValve[] = [{ col: 2, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 2, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(7, 6, sources, drains, [
      [[0, 2], [1, 2], [1, 3], [1, 4], [2, 4], [3, 4], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [5, 2], [6, 2]],
    ], { anchors: [[1, 3]], turbines: [[2, 4], [4, 1]] });
    return {
      id: 4, code: '04', name: 'Turbine Run',
      subtitle: 'Spin both inline brass impellers under live pressure before sealing the drain.',
      difficulty: 'Medium', mechanicTag: 'Brass Turbines', sources, drains, grid, seed: 404,
    };
  })(),

  // 05. Check Valve
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 4, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 6, sources, drains, [
      [[0, 1], [1, 1], [1, 2], [1, 3], [1, 4], [2, 4], [3, 4], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [5, 2], [5, 3], [5, 4], [6, 4], [7, 4]],
    ], { checks: [[1, 2], [3, 3], [5, 2], [6, 4]], turbines: [[2, 4]] });
    return {
      id: 5, code: '05', name: 'Check Valve',
      subtitle: 'Glass check valves admit flow strictly along their arrow direction.',
      difficulty: 'Medium', mechanicTag: 'Check Valves', sources, drains, grid, seed: 505,
    };
  })(),

  // 06. Grand Conduit — Flagship Tribute to User's Android Level 6 Screenshot!
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [
      { col: 2, fluid: 'water', decoy: true },
      { col: 6, fluid: 'water' },
    ];
    const grid = buildCleanGridFromPaths(10, 8, sources, drains, [
      [[0, 1], [0, 2], [1, 2], [1, 3], [1, 4], [1, 5], [1, 6], [2, 6], [3, 6], [4, 6], [5, 6], [6, 6], [6, 5], [6, 4], [7, 4], [7, 5], [7, 6], [8, 6], [9, 6]],
      [[1, 4], [2, 4], [3, 4], [4, 4], [4, 5], [5, 5], [6, 5], [7, 5]],
      [[4, 4], [5, 4], [6, 4]],
      [[5, 4], [5, 5], [5, 6]],
    ], { anchors: [[1, 3], [5, 4]], turbines: [[2, 4], [8, 6]] });
    return {
      id: 6, code: '06', name: 'Grand Conduit',
      subtitle: 'OEM-grade tribute to your classic Level 6 blueprint with turbines, anchors, and decoy drain.',
      difficulty: 'Medium', mechanicTag: 'Classic Tribute', sources, drains, grid, seed: 606, scrambleFraction: 0.92,
    };
  })(),

  // 07. Twin Overpass
  (() => {
    const sources: ManifoldValve[] = [{ col: 2, fluid: 'water' }, { col: 4, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 5, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      [[0, 4], [1, 4], [1, 3], [2, 3], [3, 3], [4, 3], [5, 3], [5, 2], [5, 1], [6, 1], [7, 1]],
      [[0, 2], [1, 2], [1, 1], [2, 1], [3, 1], [3, 2], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5]],
    ], { bridges: [[3, 3]], turbines: [[6, 1], [4, 5]] });
    return {
      id: 7, code: '07', name: 'Twin Overpass',
      subtitle: 'Arched overpass bridges carry two streams cleanly past each other without mixing.',
      difficulty: 'Medium', mechanicTag: 'Overpass Bridge', sources, drains, grid, seed: 707,
    };
  })(),

  // 08. Mirror Rail (NEW: Invertible Flipper Conduits!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 5, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [5, 4], [5, 3], [6, 3], [6, 4], [6, 5], [7, 5]],
    ], {
      flippers: [[1, 1], [1, 3], [3, 3], [3, 5], [5, 3], [6, 3]],
      turbines: [[4, 5]],
      anchors: [[1, 2]],
    });
    return {
      id: 8, code: '08', name: 'Mirror Rail',
      subtitle: 'Rail-mounted chrome elbows invert across their diagonal axis with a 3D flip—tap directly to invert.',
      difficulty: 'Medium', mechanicTag: 'Invertible Pipes', sources, drains, grid, seed: 808,
    };
  })(),

  // 09. Baffle Diverter (NEW: Dual-Channel Invertible Baffle!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 2, fluid: 'water' }, { col: 4, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 5, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      // Left stream hits (3,3) from N and turns W to col 1 -> inverted=true (N<->W & S<->E)
      [[0, 2], [1, 2], [2, 2], [2, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [6, 1], [7, 1]],
      // Right stream enters (3,3) from S and exits E to col 5!
      [[0, 4], [1, 4], [2, 4], [3, 4], [4, 4], [4, 3], [3, 3], [3, 4]],
    ], { diverters: [{ pos: [3, 3], inverted: true }] });
    // Build strictly clean non-overlapping diverter routes:
    const cleanGrid = buildCleanGridFromPaths(8, 7, sources, drains, [
      // Stream 1: N->(3,3)->W (uses N<->W)
      [[0, 2], [1, 2], [1, 3], [2, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [6, 1], [7, 1]],
      // Stream 2: down col 4 -> (5,4) -> left to (5,3) -> up to (4,3) -> into (3,3) from S -> exits E -> (3,5) -> drain (7,5)
      [[0, 4], [1, 4], [2, 4], [2, 5], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5]],
    ], { diverters: [] });
    // Actually let Stream 2 bounce off the SECOND baffle pair (S<->E) cleanly using a clean loop:
    const invGrid = buildCleanGridFromPaths(8, 7, sources, drains, [
      // Stream A (N -> W through (3,3)): col 2 -> (1,3) -> (3,3) [N->W] -> (3,1) -> (7,1)
      [[0, 2], [1, 2], [1, 3], [2, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [6, 1], [7, 1]],
      // Stream B (E -> S through (3,3)): col 4 -> (1,5) -> (3,5) -> (3,4) -> (3,3) [E->S] -> (4,3) -> (5,3) -> (5,5) -> (7,5)
      [[0, 4], [0, 5], [1, 5], [2, 5], [3, 5], [3, 4], [3, 3], [4, 3], [5, 3], [5, 4], [5, 5], [6, 5], [7, 5]],
    ], {
      diverters: [{ pos: [3, 3], inverted: true }], // inverted=true => N<->W & S<->E!
      turbines: [[6, 1], [6, 5]],
    });
    void grid; void cleanGrid;
    return {
      id: 9, code: '09', name: 'Baffle Diverter',
      subtitle: 'Diagonal baffle valves split one housing into two curved channels. Flip the baffle to align both curves.',
      difficulty: 'Hard', mechanicTag: 'Baffle Diverter', sources, drains, grid: invGrid, seed: 909,
    };
  })(),

  // 10. Acid Trench (NEW: Corrosive Acid Hazard Vats + Titanium Shielding!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 5, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      [[0, 1], [1, 1], [2, 1], [2, 2], [2, 3], [2, 4], [2, 5], [3, 5], [4, 5], [4, 4], [4, 3], [4, 2], [4, 1], [5, 1], [6, 1], [6, 2], [6, 3], [6, 4], [6, 5], [7, 5]],
    ], {
      acids: [
        [0, 3], [0, 4], [0, 5],
        [3, 1], [3, 2], [3, 3],
        [5, 3], [5, 4], [5, 5],
      ],
      reinforced: [[2, 1], [2, 2], [2, 3], [4, 1], [4, 2], [4, 3], [6, 3], [6, 4], [6, 5]],
      turbines: [[2, 4], [6, 2]],
    });
    return {
      id: 10, code: '10', name: 'Acid Trench',
      subtitle: 'Glowing acid vats block placement and corrode any water that leaks into them. Route safely through titanium collars.',
      difficulty: 'Hard', mechanicTag: 'Acid Hazards', sources, drains, grid, seed: 1010,
    };
  })(),

  // 11. Dual Fluids
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 5, fluid: 'amber' }];
    const drains: ManifoldValve[] = [{ col: 5, fluid: 'water' }, { col: 1, fluid: 'amber' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      [[0, 1], [1, 1], [2, 1], [3, 1], [3, 2], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5]],
      [[0, 5], [1, 5], [1, 4], [1, 3], [2, 3], [3, 3], [4, 3], [5, 3], [5, 2], [5, 1], [6, 1], [7, 1]],
    ], { bridges: [[3, 3]], turbines: [[6, 5], [6, 1]] });
    return {
      id: 11, code: '11', name: 'Dual Fluids',
      subtitle: 'Keep sapphire water (H2O) and amber coolant (OIL) separated across the overpass bridge.',
      difficulty: 'Hard', mechanicTag: 'Dual Fluid', sources, drains, grid, seed: 1111,
    };
  })(),

  // 12. Coupled Gears
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 5, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 2, fluid: 'water' }, { col: 4, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      [[0, 1], [1, 1], [1, 2], [2, 2], [3, 2], [4, 2], [5, 2], [6, 2], [7, 2]],
      [[0, 5], [1, 5], [1, 4], [2, 4], [3, 4], [4, 4], [5, 4], [6, 4], [7, 4]],
    ], {
      coupled: [[[1, 1], [1, 4]], [[3, 2], [3, 4]]],
      turbines: [[5, 2], [5, 4]],
    });
    return {
      id: 12, code: '12', name: 'Coupled Gears',
      subtitle: 'Numbered copper pipes share a gear linkage—rotating one turns its twin simultaneously.',
      difficulty: 'Hard', mechanicTag: 'Coupled Gears', sources, drains, grid, seed: 1212,
    };
  })(),

  // 13. Caustic Crossing (Acid Vats + Dual Fluids + Baffle Diverter!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 5, fluid: 'amber' }];
    const drains: ManifoldValve[] = [{ col: 5, fluid: 'water' }, { col: 1, fluid: 'amber' }];
    const grid = buildCleanGridFromPaths(8, 7, sources, drains, [
      // Water: col 1 -> (3,3) E-W across bridge -> col 5 drain
      [[0, 1], [1, 1], [2, 1], [3, 1], [3, 2], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5]],
      // Amber: col 5 -> (1,3) -> (3,3) N-S -> (5,3) -> col 1 drain
      [[0, 5], [1, 5], [1, 4], [1, 3], [2, 3], [3, 3], [4, 3], [5, 3], [5, 2], [5, 1], [6, 1], [7, 1]],
    ], {
      bridges: [[3, 3]],
      acids: [[0, 3], [2, 5], [4, 1], [6, 3], [7, 3]],
      reinforced: [[1, 3], [2, 3], [3, 4], [4, 3], [5, 3], [5, 2]],
      turbines: [[6, 5], [6, 1]],
    });
    return {
      id: 13, code: '13', name: 'Caustic Crossing',
      subtitle: 'Thread sapphire water and amber coolant between acid vats over a reinforced overpass.',
      difficulty: 'Hard', mechanicTag: 'Acid + Dual', sources, drains, grid, seed: 1313,
    };
  })(),

  // 14. Inverted Flow (Invertible Check Valves + Rail Flippers + Baffle Diverter!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 6, fluid: 'amber' }];
    const drains: ManifoldValve[] = [{ col: 6, fluid: 'water' }, { col: 1, fluid: 'amber' }];
    const grid = buildCleanGridFromPaths(9, 8, sources, drains, [
      // Water: N -> (3,3) [N->E] -> right to (3,6) -> down to (8,6)  (uses N<->E pair!)
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 4], [3, 5], [3, 6], [4, 6], [5, 6], [6, 6], [7, 6], [8, 6]],
      // Amber: col 6 -> (1,6) -> (1,5) -> (5,5) -> (5,3) -> (4,3) -> (3,3) [S->W] -> (3,1) -> (8,1) (uses S<->W pair!)
      [[0, 6], [1, 6], [1, 5], [2, 5], [2, 4], [2, 3]],
    ], {});
    // Strictly clean independent paths crossing through diverter (3,3) in non-inverted mode (N<->E & S<->W):
    const cleanGrid = buildCleanGridFromPaths(9, 8, sources, drains, [
      // Water enters (3,3) from N, exits E -> col 6 drain
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 4], [3, 5], [3, 6], [4, 6], [5, 6], [6, 6], [7, 6], [8, 6]],
      // Amber goes down col 6? Avoid col 6 at row 3! Route col 6 -> (1,6) -> down (1,7)->(5,7)->(5,3)->(4,3)->(3,3) [S->W] -> (3,1)->(8,1)
      [[0, 6], [0, 7], [1, 7], [2, 7], [3, 7], [4, 7], [5, 7], [5, 6], [5, 5]],
    ], {});
    const finalGrid = buildCleanGridFromPaths(9, 8, sources, drains, [
      // Water (col 1 -> (3,3) [N->E] -> (3,5) -> (7,5) -> (7,6) -> (8,6))
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5], [7, 6], [8, 6]],
      // Amber (col 6 -> (2,6) -> (2,7) -> (8,7)? No, must go to drain (8,1)!): route across (5,3) bridge? Better: (3,3) [S->W] reached via (6,3) -> (5,3)->(4,3)->(3,3) -> (3,1)->(8,1)
      [[0, 6], [1, 6], [2, 6], [3, 6], [4, 6], [5, 6], [6, 6], [6, 5], [6, 4], [6, 3], [5, 3], [4, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [6, 1], [7, 1], [8, 1]],
    ], {});
    // Notice (6,5) overlapped above. Keep Water at row 7 col 5 by putting Bridge at (6,5)!
    const zeroOverlap = buildCleanGridFromPaths(9, 8, sources, drains, [
      // Water: col 1 -> (3,3) [N->E] -> (3,5) -> straight down col 5 across bridge (6,5) -> (7,5) -> (7,6) -> drain (8,6)
      [[0, 1], [1, 1], [1, 2], [1, 3], [2, 3], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5], [7, 6], [8, 6]],
      // Amber: col 6 -> straight down col 6 to (6,6) -> E-W across bridge (6,5) -> (6,3) -> up to (3,3) [S->W] -> (3,1) -> drain (8,1)
      [[0, 6], [1, 6], [2, 6], [3, 6], [4, 6], [5, 6], [6, 6], [6, 5], [6, 4], [6, 3], [5, 3], [4, 3], [3, 3], [3, 2], [3, 1], [4, 1], [5, 1], [6, 1], [7, 1], [8, 1]],
    ], {
      diverters: [{ pos: [3, 3], inverted: false }], // N<->E & S<->W!
      bridges: [[6, 5]],
      invertChecks: [[1, 2], [4, 6], [5, 1]],
      flippers: [[3, 5], [6, 3]],
      turbines: [[4, 5], [7, 1]],
    });
    void grid; void cleanGrid; void finalGrid;
    return {
      id: 14, code: '14', name: 'Inverted Flow',
      subtitle: 'Flip the baffle diverter, rail elbows, and invertible check valves (press F or use Flip tool).',
      difficulty: 'Master', mechanicTag: 'Inverters + Bridge', sources, drains, grid: zeroOverlap, seed: 1414,
    };
  })(),

  // 15. Corrosion Run (Intense Acid Labyrinth!)
  (() => {
    const sources: ManifoldValve[] = [{ col: 1, fluid: 'water' }, { col: 6, fluid: 'water' }];
    const drains: ManifoldValve[] = [{ col: 2, fluid: 'water' }, { col: 5, fluid: 'water' }];
    const grid = buildCleanGridFromPaths(9, 8, sources, drains, [
      [[0, 1], [1, 1], [2, 1], [2, 2], [2, 3], [3, 3], [4, 3], [4, 2], [5, 2], [6, 2], [7, 2], [8, 2]],
      [[0, 6], [1, 6], [2, 6], [2, 5], [2, 4], [3, 4], [4, 4], [4, 5], [5, 5], [6, 5], [7, 5], [8, 5]],
      [[6, 2], [6, 3], [6, 4], [6, 5]],
    ], {
      acids: [
        [0, 3], [0, 4],
        [1, 3], [1, 4],
        [3, 1], [3, 6],
        [5, 0], [5, 7],
        [7, 3], [7, 4],
      ],
      reinforced: [[2, 3], [2, 4], [3, 3], [3, 4], [6, 3], [6, 4]],
      turbines: [[5, 2], [5, 5]],
      flippers: [[2, 1], [2, 6]],
      checks: [[6, 3]],
    });
    return {
      id: 15, code: '15', name: 'Corrosion Run',
      subtitle: 'Thread dual high-pressure conduits between bubbling acid vats. Any spill damages hull integrity.',
      difficulty: 'Master', mechanicTag: 'Acid Labyrinth', sources, drains, grid, seed: 1515,
    };
  })(),

  // 16. The Hydrovault (Grand OEM Finale!)
  (() => {
    const sources: ManifoldValve[] = [
      { col: 1, fluid: 'water' },
      { col: 4, fluid: 'amber' },
      { col: 6, fluid: 'water' },
    ];
    const drains: ManifoldValve[] = [
      { col: 1, fluid: 'amber' },
      { col: 3, fluid: 'water', decoy: true },
      { col: 5, fluid: 'water' },
    ];
    const grid = buildCleanGridFromPaths(9, 8, sources, drains, [
      [[0, 1], [1, 1], [2, 1], [3, 1], [3, 2], [3, 3], [3, 4], [3, 5], [4, 5], [5, 5], [6, 5], [7, 5], [8, 5]],
      [[0, 6], [1, 6], [2, 6], [3, 6], [4, 6], [5, 6], [5, 5]],
      [[0, 4], [1, 4], [1, 3], [2, 3], [3, 3], [4, 3], [5, 3], [5, 2], [5, 1], [6, 1], [7, 1], [8, 1]],
    ], {
      bridges: [[3, 3]],
      acids: [[0, 2], [2, 4], [4, 1], [4, 7], [7, 3]],
      reinforced: [[1, 3], [2, 3], [3, 4], [4, 3], [5, 1], [6, 3]],
      anchors: [[1, 1], [6, 5]],
      turbines: [[4, 5], [2, 3], [6, 1]],
      invertChecks: [[3, 4], [5, 2]],
      coupled: [[[2, 6], [4, 6]]],
      flippers: [[3, 1], [5, 3]],
    });
    return {
      id: 16, code: '16', name: 'The Hydrovault',
      subtitle: 'Grand OEM finale: dual fluids, acid hazards, overpass bridge, flippers, invert-checks, gears, anchors, and triple turbines.',
      difficulty: 'Master', mechanicTag: 'Grand Finale', sources, drains, grid, seed: 1616, scrambleFraction: 0.92,
    };
  })(),
];

export const CAMPAIGN_LEVELS: LevelBlueprint[] = CAMPAIGN_DEFS.map(buildCampaignLevel);

export function getCampaignLevel(id: number): LevelBlueprint {
  const found = CAMPAIGN_LEVELS.find((l) => l.id === id);
  return found ? cloneLevel(found) : cloneLevel(CAMPAIGN_LEVELS[0]);
}

export function cloneLevel(level: LevelBlueprint): LevelBlueprint {
  return {
    ...level,
    sources: level.sources.map((s) => ({ ...s })),
    drains: level.drains.map((d) => ({ ...d })),
    tiles: cloneTiles(level.tiles),
  };
}

export function generateDailyLevel(dateKey: string): LevelBlueprint {
  const seed = hashDateKey(dateKey);
  const lvl = generateProceduralLevel('Hard', seed);
  return {
    ...lvl,
    id: 900,
    code: 'DAY',
    name: `Daily · ${dateKey.slice(5)}`,
    subtitle: 'Fresh seeded daily chamber with acid hazards and rotating brass hardware.',
    mechanicTag: 'Daily Challenge',
    isDaily: true,
    isProcedural: true,
  };
}

export function generateProceduralLevel(
  difficulty: LevelDifficulty,
  seed: number = Date.now()
): LevelBlueprint {
  const rng = mulberry32(seed);
  const config = {
    Easy: { rows: 6, cols: 5, dual: false, branches: 1, turbines: 1, checks: 0, anchors: 1, acids: 0, flippers: 1 },
    Medium: { rows: 7, cols: 6, dual: false, branches: 2, turbines: 2, checks: 1, anchors: 1, acids: 2, flippers: 2 },
    Hard: { rows: 8, cols: 7, dual: false, branches: 2, turbines: 2, checks: 2, anchors: 2, acids: 4, flippers: 2 },
    Master: { rows: 9, cols: 8, dual: true, branches: 1, turbines: 3, checks: 2, anchors: 2, acids: 4, flippers: 2 },
  }[difficulty];

  const { rows, cols } = config;

  if (config.dual) {
    const bridgeR = 2 + Math.floor(rng() * (rows - 5));
    const bridgeC = 2 + Math.floor(rng() * (cols - 4));
    const wSrc = 1;
    const aSrc = cols - 2;
    const wDrain = cols - 2;
    const aDrain = 1;

    const sources: ManifoldValve[] = [
      { col: wSrc, fluid: 'water' },
      { col: aSrc, fluid: 'amber' },
    ];
    const drains: ManifoldValve[] = [
      { col: aDrain, fluid: 'amber' },
      { col: wDrain, fluid: 'water' },
    ];

    const waterPath: Array<[number, number]> = [];
    for (let r = 0; r <= bridgeR; r++) waterPath.push([r, wSrc]);
    for (let c = wSrc + 1; c <= wDrain; c++) waterPath.push([bridgeR, c]);
    for (let r = bridgeR + 1; r < rows; r++) waterPath.push([r, wDrain]);

    const amberPath: Array<[number, number]> = [];
    for (let c = aSrc; c >= bridgeC; c--) amberPath.push([0, c]);
    for (let r = 1; r < rows - 2; r++) amberPath.push([r, bridgeC]);
    for (let c = bridgeC - 1; c >= aDrain; c--) amberPath.push([rows - 3, c]);
    for (let r = rows - 2; r < rows; r++) amberPath.push([r, aDrain]);

    const used = new Set<string>();
    for (const [r, c] of [...waterPath, ...amberPath]) used.add(`${r},${c}`);

    const acids: Array<[number, number]> = [];
    for (let r = 0; r < rows; r++) {
      for (let c = 0; c < cols; c++) {
        if (acids.length >= config.acids) break;
        if (!used.has(`${r},${c}`) && rng() < 0.25) {
          acids.push([r, c]);
        }
      }
    }

    const turbines: Array<[number, number]> = [
      [Math.min(rows - 1, bridgeR + 2), wDrain],
      [rows - 2, aDrain],
    ];
    const grid = buildCleanGridFromPaths(rows, cols, sources, drains, [waterPath, amberPath], {
      bridges: [[bridgeR, bridgeC]],
      turbines,
      anchors: [[bridgeR, wSrc]],
      invertChecks: [[bridgeR, Math.max(wSrc + 1, bridgeC - 1)]],
      acids,
      reinforced: [[bridgeR, Math.min(cols - 1, bridgeC + 1)]],
    });

    const solvedTiles = grid.map((rs) => rs.trim().split(/\s+/).map(parseCellToken));
    const checkSim = simulateFlow({ rows, cols, sources, drains }, solvedTiles, true);
    if (checkSim.isWon) {
      const scrambled = scrambleTiles(solvedTiles, seed, 0.92);
      const par = computeParMoves(scrambled);
      return {
        id: 1000 + (seed % 9000),
        code: 'END',
        name: 'Dual Acid Sector',
        subtitle: 'Procedurally synthesized dual-fluid chamber with acid hazard trenches.',
        difficulty,
        mechanicTag: 'Dual + Acid',
        rows,
        cols,
        sources,
        drains,
        tiles: scrambled,
        parMoves: par,
        star2Moves: Math.max(par + 5, Math.ceil(par * 1.48)),
        isProcedural: true,
        hasAcidHazards: acids.length > 0,
        hasInverters: true,
      };
    }
  }

  const srcCol = Math.floor(rng() * cols);
  const drainCol = Math.floor(rng() * cols);
  const sources: ManifoldValve[] = [{ col: srcCol, fluid: 'water' }];
  const drains: ManifoldValve[] = [{ col: drainCol, fluid: 'water' }];

  const mainPath: Array<[number, number]> = [[0, srcCol]];
  const used = new Set<string>([`0,${srcCol}`]);
  let curR = 0;
  let curC = srcCol;

  while (curR < rows - 1) {
    const canGoLeft = curC > 0 && !used.has(`${curR},${curC - 1}`) && (curR > 0 || rng() > 0.3);
    const canGoRight = curC < cols - 1 && !used.has(`${curR},${curC + 1}`) && (curR > 0 || rng() > 0.3);
    const roll = rng();

    if (curR < rows - 2 && roll < 0.62 && (canGoLeft || canGoRight)) {
      const goRight = canGoRight && (!canGoLeft || rng() > 0.5);
      curC = goRight ? curC + 1 : curC - 1;
    } else {
      curR++;
    }
    used.add(`${curR},${curC}`);
    mainPath.push([curR, curC]);
  }

  while (curC !== drainCol) {
    curC += curC < drainCol ? 1 : -1;
    if (!used.has(`${curR},${curC}`)) {
      used.add(`${curR},${curC}`);
      mainPath.push([curR, curC]);
    } else {
      drains[0].col = curC;
      break;
    }
  }

  const allPaths: Array<Array<[number, number]>> = [mainPath];

  if (config.branches >= 2 && cols >= 6) {
    const altDrainCandidates = Array.from({ length: cols }, (_, i) => i).filter(
      (c) => Math.abs(c - drains[0].col) >= 2 && !used.has(`${rows - 1},${c}`)
    );
    if (altDrainCandidates.length > 0) {
      const secondDrain = altDrainCandidates[Math.floor(rng() * altDrainCandidates.length)];
      const branchStartIdx = Math.max(1, Math.floor(mainPath.length * 0.3));
      let [br, bc] = mainPath[branchStartIdx];
      const bPath: Array<[number, number]> = [[br, bc]];
      let guard = 0;
      let clean = true;
      while (br < rows - 1 && guard < 40) {
        guard++;
        if (bc !== secondDrain && rng() < 0.55) {
          const nc = bc + (bc < secondDrain ? 1 : -1);
          if (!used.has(`${br},${nc}`)) {
            bc = nc;
            used.add(`${br},${bc}`);
            bPath.push([br, bc]);
            continue;
          }
        }
        if (!used.has(`${br + 1},${bc}`)) {
          br++;
          used.add(`${br},${bc}`);
          bPath.push([br, bc]);
        } else {
          clean = false;
          break;
        }
      }
      if (clean && br === rows - 1) {
        drains.push({ col: bc, fluid: 'water' });
        allPaths.push(bPath);
      }
    }
  }

  const straightCells: Array<[number, number]> = [];
  const elbowCells: Array<[number, number]> = [];
  for (let i = 1; i < mainPath.length - 1; i++) {
    const [pr, pc] = mainPath[i - 1];
    const [r, c] = mainPath[i];
    const [nr, nc] = mainPath[i + 1];
    if ((pr === r && nr === r) || (pc === c && nc === c)) straightCells.push([r, c]);
    else elbowCells.push([r, c]);
  }

  const turbines: Array<[number, number]> = [];
  const invertChecks: Array<[number, number]> = [];
  const anchors: Array<[number, number]> = [];
  const flippers: Array<[number, number]> = [];

  for (const pos of straightCells) {
    if (turbines.length < config.turbines && rng() < 0.45) turbines.push(pos);
    else if (invertChecks.length < config.checks && rng() < 0.4) invertChecks.push(pos);
    else if (anchors.length < config.anchors && rng() < 0.35) anchors.push(pos);
  }
  for (const pos of elbowCells) {
    if (flippers.length < config.flippers && rng() < 0.42) flippers.push(pos);
  }

  // Place acid hazard vats only in empty cells away from path
  const acids: Array<[number, number]> = [];
  for (let r = 0; r < rows; r++) {
    for (let c = 0; c < cols; c++) {
      if (acids.length >= config.acids) break;
      if (!used.has(`${r},${c}`) && rng() < 0.24) {
        acids.push([r, c]);
      }
    }
  }

  const grid = buildCleanGridFromPaths(rows, cols, sources, drains, allPaths, {
    turbines,
    invertChecks,
    anchors,
    flippers,
    acids,
  });

  const solvedTiles = grid.map((rs) => rs.trim().split(/\s+/).map(parseCellToken));
  const scrambled = scrambleTiles(solvedTiles, seed, 0.9);
  const par = computeParMoves(scrambled);

  return {
    id: 1000 + (seed % 9000),
    code: 'END',
    name: `${difficulty} Chamber`,
    subtitle: 'Procedurally synthesized hydraulic circuit.',
    difficulty,
    mechanicTag: acids.length > 0 ? 'Endless + Acid' : 'Endless Mode',
    rows,
    cols,
    sources,
    drains,
    tiles: scrambled,
    parMoves: par,
    star2Moves: Math.max(par + 4, Math.ceil(par * 1.48)),
    isProcedural: true,
    hasAcidHazards: acids.length > 0,
    hasInverters: flippers.length > 0 || invertChecks.length > 0,
  };
}

export function verifyAllCampaignLevels(): boolean {
  for (const lvl of CAMPAIGN_LEVELS) {
    const solved = buildSolvedTilesFromLevel(lvl);
    const res = simulateFlow(lvl, solved, true);
    if (!res.isWon) {
      console.error(`Level ${lvl.id} (${lvl.name}) FAILED!`, {
        leaks: res.leaks,
        acids: res.acidSpills,
        mixing: res.mixingCells,
        drains: res.drainStatus,
        turbines: `${res.turbinesPowered}/${res.turbinesTotal}`,
      });
      return false;
    }
  }
  return true;
}

// Re-export helper so tests can inspect diverter logic
export { getDiverterPairs };
