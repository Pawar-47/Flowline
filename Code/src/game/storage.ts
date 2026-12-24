import type { AchievementDef, LevelRecord, SaveData, SurfaceTheme } from './types';

const STORAGE_KEY = 'flowline_oem_save_v2';

export const ACHIEVEMENTS: AchievementDef[] = [
  { id: 'first_seal', title: 'First Seal', description: 'Seal your first hydraulic chamber.' },
  { id: 'par_master', title: 'Zero Waste', description: 'Finish any chamber within par moves (3 stars).' },
  { id: 'tribute_hero', title: 'Classic Tribute', description: 'Complete Chamber 06: Grand Conduit.' },
  { id: 'inverter_pro', title: 'Mirror Engineer', description: 'Clear a chamber featuring invertible pipes.' },
  { id: 'acid_survivor', title: 'Corrosion Proof', description: 'Seal an acid hazard chamber with hull intact.' },
  { id: 'dual_stream', title: 'Dual Separator', description: 'Route sapphire water & amber oil without mixing.' },
  { id: 'daily_seal', title: 'Daily Specialist', description: 'Seal a Daily Chamber challenge.' },
  { id: 'campaign_done', title: 'Hydrovault Master', description: 'Complete all 16 campaign chambers.' },
];

const DEFAULT_SAVE: SaveData = {
  completed: {},
  highestUnlocked: 16,
  endlessCleared: 0,
  totalScore: 0,
  achievements: [],
  muted: false,
  haptics: true,
  liveFlow: true,
  theme: 'vault',
};

export function loadSaveData(): SaveData {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) return { ...DEFAULT_SAVE, completed: {}, achievements: [] };
    const parsed = JSON.parse(raw) as Partial<SaveData>;
    const validTheme: SurfaceTheme =
      parsed.theme === 'blueprint' || parsed.theme === 'titanium' ? parsed.theme : 'vault';
    return {
      completed: parsed.completed && typeof parsed.completed === 'object' ? parsed.completed : {},
      highestUnlocked: 16,
      endlessCleared: typeof parsed.endlessCleared === 'number' ? parsed.endlessCleared : 0,
      totalScore: typeof parsed.totalScore === 'number' ? parsed.totalScore : 0,
      dailyCompletedKey: typeof parsed.dailyCompletedKey === 'string' ? parsed.dailyCompletedKey : undefined,
      achievements: Array.isArray(parsed.achievements) ? parsed.achievements : [],
      muted: typeof parsed.muted === 'boolean' ? parsed.muted : false,
      haptics: typeof parsed.haptics === 'boolean' ? parsed.haptics : true,
      liveFlow: typeof parsed.liveFlow === 'boolean' ? parsed.liveFlow : true,
      theme: validTheme,
    };
  } catch {
    return { ...DEFAULT_SAVE, completed: {}, achievements: [] };
  }
}

export function persistSaveData(data: SaveData): void {
  try {
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(data));
  } catch {
    // ignore storage quota errors
  }
}

export function getTodayKey(): string {
  const now = new Date();
  return `${now.getUTCFullYear()}-${String(now.getUTCMonth() + 1).padStart(2, '0')}-${String(
    now.getUTCDate()
  ).padStart(2, '0')}`;
}

export function recordLevelCompletion(
  current: SaveData,
  params: {
    levelId: number;
    isProcedural?: boolean;
    isDaily?: boolean;
    stars: number;
    moves: number;
    timeSec: number;
    scoreEarned: number;
    hasAcid?: boolean;
    hasInverters?: boolean;
    hasDualFluid?: boolean;
  }
): { next: SaveData; newlyUnlocked: AchievementDef[] } {
  const next: SaveData = {
    ...current,
    completed: { ...current.completed },
    achievements: [...current.achievements],
    totalScore: current.totalScore + params.scoreEarned,
  };

  if (params.isDaily) {
    next.dailyCompletedKey = getTodayKey();
  } else if (params.isProcedural) {
    next.endlessCleared = current.endlessCleared + 1;
  } else {
    const prev: LevelRecord | undefined = current.completed[params.levelId];
    if (!prev) {
      next.completed[params.levelId] = {
        stars: params.stars,
        bestMoves: params.moves,
        bestTimeSec: params.timeSec,
        bestScore: params.scoreEarned,
      };
    } else {
      next.completed[params.levelId] = {
        stars: Math.max(prev.stars, params.stars),
        bestMoves: Math.min(prev.bestMoves, params.moves),
        bestTimeSec: Math.min(prev.bestTimeSec, params.timeSec),
        bestScore: Math.max(prev.bestScore ?? 0, params.scoreEarned),
      };
    }
  }

  const newlyUnlocked: AchievementDef[] = [];
  const grant = (id: string) => {
    if (!next.achievements.includes(id)) {
      next.achievements.push(id);
      const def = ACHIEVEMENTS.find((a) => a.id === id);
      if (def) newlyUnlocked.push(def);
    }
  };

  grant('first_seal');
  if (params.stars === 3) grant('par_master');
  if (params.levelId === 6 && !params.isProcedural) grant('tribute_hero');
  if (params.hasInverters) grant('inverter_pro');
  if (params.hasAcid) grant('acid_survivor');
  if (params.hasDualFluid) grant('dual_stream');
  if (params.isDaily) grant('daily_seal');
  if (Object.keys(next.completed).length >= 16) grant('campaign_done');

  persistSaveData(next);
  return { next, newlyUnlocked };
}
