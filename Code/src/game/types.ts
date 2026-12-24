export type Direction = 1 | 2 | 4 | 8; // N=1, E=2, S=4, W=8

export type FluidType = 'water' | 'amber';
export type CellFluidState = 'none' | FluidType | 'mixed';

export type PipeKind =
  | 'empty'
  | 'acid'       // Corrosive no-placement vat hazard!
  | 'straight'
  | 'elbow'
  | 'tee'
  | 'cross'
  | 'bridge'     // Dual independent orthogonal channels (N-S over E-W)
  | 'turbine'    // Inline brass impeller
  | 'check'      // One-way glass check valve (invertible arrow when invertible=true)
  | 'diverter'   // Dual curved channel baffle! State 0: N↔E & S↔W; Inverted: N↔W & S↔E
  | 'flipper';   // Rail-mounted mirror elbow that flips/inverts between opposite faces

export interface TileState {
  kind: PipeKind;
  rot: number; // 0, 1, 2, 3 (clockwise 90° steps)
  solvedRot: number; // canonical solution orientation
  locked?: boolean;
  coupledGroup?: number; // tiles with same group rotate together
  invertible?: boolean; // can be flipped/inverted (always true for diverter/flipper; optional for check)
  inverted?: boolean; // current flip state
  solvedInverted?: boolean; // canonical flip state
  reinforced?: boolean; // dark titanium coating immune to ambient acid splash
}

export interface ManifoldValve {
  col: number;
  fluid: FluidType;
  decoy?: boolean;
}

export type LevelDifficulty = 'Easy' | 'Medium' | 'Hard' | 'Master';

export interface LevelBlueprint {
  id: number; // 1..16 campaign, 900 daily, >= 1000 procedural
  code: string;
  name: string;
  subtitle: string;
  difficulty: LevelDifficulty;
  rows: number;
  cols: number;
  sources: ManifoldValve[];
  drains: ManifoldValve[];
  tiles: TileState[][];
  parMoves: number;
  star2Moves: number;
  isProcedural?: boolean;
  isDaily?: boolean;
  mechanicTag?: string;
  hasAcidHazards?: boolean;
  hasInverters?: boolean;
}

export interface LeakPoint {
  r: number;
  c: number;
  dir: Direction;
  fluid: CellFluidState;
  intoAcid?: boolean; // TRUE when water sprays directly into an acid vat causing rapid corrosion!
}

export interface CellFlowInfo {
  fluid: CellFluidState; // main channel (or N-S for bridge, or pair A for diverter)
  ewFluid?: CellFluidState; // E-W for bridge, or pair B for diverter
  dist: number;
  ewDist?: number;
  blockedBackflow?: boolean;
  entryDirs: number;
  ewEntryDirs?: number;
  isTurbinePowered?: boolean;
  corroding?: boolean; // active acid spill reaction on this tile!
}

export interface SimulationResult {
  cells: CellFlowInfo[][];
  leaks: LeakPoint[];
  acidSpills: LeakPoint[];
  mixingCells: Array<{ r: number; c: number }>;
  sourceConnected: boolean[];
  drainStatus: Array<{
    col: number;
    fluid: FluidType;
    decoy?: boolean;
    connected: boolean;
    wrongFluid: boolean;
  }>;
  turbinesTotal: number;
  turbinesPowered: number;
  pressurizedTileCount: number;
  totalPipeTiles: number;
  allDrainsSatisfied: boolean;
  allTurbinesSatisfied: boolean;
  isWon: boolean;
  pressurePercent: number;
  maxDist: number;
}

export interface LevelRecord {
  stars: number; // 1..3
  bestMoves: number;
  bestTimeSec: number;
  bestScore?: number;
}

export type GameScreen =
  | 'TITLE_MENU'
  | 'PLAYING'
  | 'LEVEL_SELECT'
  | 'ROUND_SUMMARY'
  | 'GAME_OVER';

export type SurfaceTheme = 'vault' | 'blueprint' | 'titanium';
export type ToolMode = 'rotate' | 'invert';

export interface AchievementDef {
  id: string;
  title: string;
  description: string;
}

export interface SaveData {
  completed: Record<number, LevelRecord>;
  highestUnlocked: number;
  endlessCleared: number;
  totalScore: number;
  dailyCompletedKey?: string;
  achievements: string[];
  muted: boolean;
  haptics: boolean;
  liveFlow: boolean;
  theme: SurfaceTheme;
}
