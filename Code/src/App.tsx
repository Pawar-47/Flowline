import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeftRight,
  ArrowRight,
  Award,
  BookOpen,
  Calendar,
  CheckCircle2,
  Droplets,
  Flame,
  Gauge,
  HelpCircle,
  Lock,
  Play,
  RefreshCw,
  RotateCcw,
  RotateCw,
  Shield,
  Shuffle,
  Star,
  Undo2,
  Volume2,
  VolumeX,
  Wind,
  X,
} from 'lucide-react';
import { BoardCanvas } from './components/BoardCanvas';
import { PressureGauge } from './components/PressureGauge';
import { soundEngine } from './game/audio';
import {
  buildSolvedTilesFromLevel,
  CAMPAIGN_LEVELS,
  cloneLevel,
  generateDailyLevel,
  generateProceduralLevel,
  getCampaignLevel,
} from './game/levels';
import {
  applyTileInvert,
  applyTileRotation,
  calculateStars,
  canInvertTile,
  cloneTiles,
  getEngineerRank,
  pickHintTile,
  simulateFlow,
} from './game/pipeLogic';
import {
  ACHIEVEMENTS,
  getTodayKey,
  loadSaveData,
  persistSaveData,
  recordLevelCompletion,
} from './game/storage';
import type {
  AchievementDef,
  GameScreen,
  LevelBlueprint,
  LevelDifficulty,
  SaveData,
  SurfaceTheme,
  TileState,
  ToolMode,
} from './game/types';

function formatTime(sec: number): string {
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${m}:${String(s).padStart(2, '0')}`;
}

export default function App() {
  const [save, setSave] = useState<SaveData>(() => {
    const loaded = loadSaveData();
    soundEngine.setMuted(loaded.muted);
    soundEngine.setHaptics(loaded.haptics);
    return loaded;
  });

  const [screen, setScreen] = useState<GameScreen>('TITLE_MENU');
  const [showGuide, setShowGuide] = useState(false);
  const [showAwards, setShowAwards] = useState(false);

  const [level, setLevel] = useState<LevelBlueprint>(() => getCampaignLevel(1));
  const [tiles, setTiles] = useState<TileState[][]>(() => cloneTiles(level.tiles));
  const [history, setHistory] = useState<TileState[][][]>([]);
  const [moves, setMoves] = useState(0);
  const [elapsedSec, setElapsedSec] = useState(0);
  const [flowEnabled, setFlowEnabled] = useState<boolean>(save.liveFlow);
  const [toolMode, setToolMode] = useState<ToolMode>('rotate');
  const [hullIntegrity, setHullIntegrity] = useState(100);
  const [combo, setCombo] = useState(0);
  const [runScore, setRunScore] = useState(0);
  const [hintCell, setHintCell] = useState<{
    r: number;
    c: number;
    neededCw: number;
    needsInvert: boolean;
    startedAt: number;
  } | null>(null);
  const [resetKey, setResetKey] = useState('init-1');
  const [actionEvent, setActionEvent] = useState<{
    id: number;
    coords: Array<{ r: number; c: number }>;
    delta: 1 | -1;
    inverted?: boolean;
    locked?: { r: number; c: number };
    popupText?: string;
    popupColor?: string;
  } | null>(null);

  const actIdRef = useRef(0);
  const winTimeoutRef = useRef<number | null>(null);
  const [summaryData, setSummaryData] = useState<{
    stars: number;
    moves: number;
    par: number;
    timeSec: number;
    scoreEarned: number;
    isNewBest: boolean;
    unlockedAwards: AchievementDef[];
  } | null>(null);

  const todayKey = useMemo(() => getTodayKey(), []);
  const titleShowcase = useMemo(() => {
    const lvl16 = getCampaignLevel(16);
    const solved = buildSolvedTilesFromLevel(lvl16);
    const sim16 = simulateFlow(lvl16, solved, true);
    return { level: lvl16, tiles: solved, sim: sim16 };
  }, []);

  const sim = useMemo(() => simulateFlow(level, tiles, flowEnabled), [level, tiles, flowEnabled]);
  const rank = useMemo(() => getEngineerRank(save.totalScore), [save.totalScore]);

  useEffect(() => {
    soundEngine.setMuted(save.muted);
    soundEngine.setHaptics(save.haptics);
  }, [save.muted, save.haptics]);

  // Active play timer
  useEffect(() => {
    if (screen !== 'PLAYING' || sim.isWon) return;
    const id = window.setInterval(() => setElapsedSec((p) => p + 1), 1000);
    return () => window.clearInterval(id);
  }, [screen, sim.isWon]);

  // Active Acid Corrosion Hull Integrity drain when pressurized water leaks directly into an Acid Vat!
  useEffect(() => {
    if (screen !== 'PLAYING' || sim.isWon || !flowEnabled || sim.acidSpills.length === 0) return;
    const id = window.setInterval(() => {
      soundEngine.playAcidSizzle();
      setHullIntegrity((prev) => {
        const drop = Math.min(18, 4.5 * sim.acidSpills.length);
        const next = Math.max(0, prev - drop);
        if (next <= 0) {
          soundEngine.playBreachAlarm();
          setScreen('GAME_OVER');
        }
        return next;
      });
    }, 650);
    return () => window.clearInterval(id);
  }, [screen, sim.isWon, flowEnabled, sim.acidSpills.length]);

  useEffect(() => {
    return () => {
      if (winTimeoutRef.current !== null) window.clearTimeout(winTimeoutRef.current);
    };
  }, []);

  const loadLevel = useCallback(
    (nextLevel: LevelBlueprint) => {
      if (winTimeoutRef.current !== null) {
        window.clearTimeout(winTimeoutRef.current);
        winTimeoutRef.current = null;
      }
      const cloned = cloneLevel(nextLevel);
      setLevel(cloned);
      setTiles(cloneTiles(cloned.tiles));
      setHistory([]);
      setMoves(0);
      setElapsedSec(0);
      setHullIntegrity(100);
      setCombo(0);
      setRunScore(0);
      setHintCell(null);
      setSummaryData(null);
      setToolMode('rotate');
      setFlowEnabled(save.liveFlow);
      setResetKey(`${cloned.id}-${Date.now()}`);
      setScreen('PLAYING');
    },
    [save.liveFlow]
  );

  const handleStartCampaign = useCallback((id = 1) => loadLevel(getCampaignLevel(id)), [loadLevel]);
  const handleStartDaily = useCallback(() => loadLevel(generateDailyLevel(todayKey)), [loadLevel, todayKey]);
  const handleStartEndless = useCallback(
    (diff: LevelDifficulty) => loadLevel(generateProceduralLevel(diff, Math.floor(Math.random() * 999999) + 1)),
    [loadLevel]
  );

  const handleReset = useCallback(() => {
    if (winTimeoutRef.current !== null) {
      window.clearTimeout(winTimeoutRef.current);
      winTimeoutRef.current = null;
    }
    setTiles(cloneTiles(level.tiles));
    setHistory([]);
    setMoves(0);
    setElapsedSec(0);
    setHullIntegrity(100);
    setCombo(0);
    setRunScore(0);
    setHintCell(null);
    setSummaryData(null);
    setFlowEnabled(save.liveFlow);
    setResetKey(`${level.id}-reset-${Date.now()}`);
    setScreen('PLAYING');
  }, [level, save.liveFlow]);

  const handleUndo = useCallback(() => {
    if (history.length === 0 || screen !== 'PLAYING') return;
    setTiles(history[history.length - 1]);
    setHistory((h) => h.slice(0, -1));
    setMoves((m) => Math.max(0, m - 1));
    setHintCell(null);
    soundEngine.playRotate(false);
  }, [history, screen]);

  const handleHint = useCallback(() => {
    if (screen !== 'PLAYING' || sim.isWon) return;
    const hint = pickHintTile(tiles, sim);
    if (!hint) return;
    setHintCell({ ...hint, startedAt: performance.now() });
    soundEngine.playHint();
  }, [screen, sim, tiles]);

  const handleToggleMute = useCallback(() => {
    setSave((prev) => {
      const next = { ...prev, muted: !prev.muted };
      persistSaveData(next);
      return next;
    });
  }, []);

  const handleToggleHaptics = useCallback(() => {
    setSave((prev) => {
      const next = { ...prev, haptics: !prev.haptics };
      persistSaveData(next);
      return next;
    });
  }, []);

  const handleCycleTheme = useCallback(() => {
    const order: SurfaceTheme[] = ['vault', 'blueprint', 'titanium'];
    setSave((prev) => {
      const idx = order.indexOf(prev.theme);
      const next = { ...prev, theme: order[(idx + 1) % order.length] };
      persistSaveData(next);
      return next;
    });
  }, []);

  const handleToggleFlowMode = useCallback(() => {
    setFlowEnabled((prev) => {
      const next = !prev;
      if (next) soundEngine.playFlowSurge(0.8);
      return next;
    });
  }, []);

  const handleTileAction = useCallback(
    (r: number, c: number, mode: 'cw' | 'ccw' | 'invert') => {
      if (screen !== 'PLAYING' || sim.isWon) return;
      const target = tiles[r]?.[c];
      if (!target || target.kind === 'empty' || target.kind === 'acid') return;

      const wantsInvert =
        mode === 'invert' || target.kind === 'diverter' || target.kind === 'flipper';

      const prevSnapshot = cloneTiles(tiles);
      const nextTiles = cloneTiles(tiles);
      const prevPressurized = sim.pressurizedTileCount;
      const prevAcid = sim.acidSpills.length;
      const prevLeaks = sim.leaks.length;

      let coords: Array<{ r: number; c: number }> = [];
      let didInvert = false;

      if (wantsInvert && canInvertTile(target)) {
        coords = applyTileInvert(nextTiles, r, c);
        didInvert = true;
      } else if (mode === 'invert' && !canInvertTile(target)) {
        // Graceful fallback: right-clicking a normal non-invertible pipe rotates CCW!
        if (target.locked) {
          soundEngine.playLocked();
          actIdRef.current += 1;
          setActionEvent({ id: actIdRef.current, coords: [], delta: -1, locked: { r, c } });
          return;
        }
        const res = applyTileRotation(nextTiles, r, c, -1);
        coords = res.coords;
        didInvert = res.inverted;
      } else {
        if (target.locked) {
          soundEngine.playLocked();
          actIdRef.current += 1;
          setActionEvent({ id: actIdRef.current, coords: [], delta: mode === 'ccw' ? -1 : 1, locked: { r, c } });
          return;
        }
        const res = applyTileRotation(nextTiles, r, c, mode === 'ccw' ? -1 : 1);
        coords = res.coords;
        didInvert = res.inverted;
      }

      if (coords.length === 0) return;

      setHistory((h) => [...h.slice(-60), prevSnapshot]);
      setTiles(nextTiles);
      setMoves((m) => m + 1);
      setHintCell(null);

      let popupText: string | undefined;
      let popupColor = '#fde68a';

      if (didInvert) {
        soundEngine.playInvert();
        popupText = 'FLIP';
        popupColor = '#7dd3fc';
      } else {
        soundEngine.playRotate(target.coupledGroup !== undefined);
      }

      if (flowEnabled) {
        const nextSim = simulateFlow(level, nextTiles, true);
        if (nextSim.acidSpills.length > prevAcid) {
          soundEngine.playAcidSizzle();
          setCombo(0);
          setHullIntegrity((p) => Math.max(0, p - 8));
          popupText = 'ACID!';
          popupColor = '#a3e635';
        } else if (nextSim.pressurizedTileCount > prevPressurized && nextSim.leaks.length <= prevLeaks) {
          const nextCombo = Math.min(8, combo + 1);
          setCombo(nextCombo);
          const pts = 50 * nextCombo;
          setRunScore((s) => s + pts);
          if (nextCombo >= 2) {
            soundEngine.playCombo(nextCombo);
            popupText = `+${pts} · ×${nextCombo}`;
            popupColor = '#6ee7b7';
          } else {
            soundEngine.playFlowSurge(0.7);
          }
        } else if (nextSim.pressurizedTileCount > prevPressurized) {
          soundEngine.playFlowSurge(0.55);
        } else if (nextSim.leaks.length > prevLeaks) {
          setCombo(0);
          soundEngine.playLeakPulse();
        }
      }

      actIdRef.current += 1;
      setActionEvent({
        id: actIdRef.current,
        coords,
        delta: mode === 'ccw' ? -1 : 1,
        inverted: didInvert,
        popupText,
        popupColor,
      });
    },
    [screen, sim, tiles, flowEnabled, level, combo]
  );

  // Victory Detection & XP / Achievements Calculation
  useEffect(() => {
    if (screen !== 'PLAYING' || !sim.isWon || summaryData !== null) return;
    const stars = calculateStars(moves, level.parMoves, level.star2Moves);
    const efficiencyBonus = stars === 3 ? 400 : stars === 2 ? 220 : 100;
    const integrityBonus = level.hasAcidHazards ? Math.round(hullIntegrity * 3) : 0;
    const scoreEarned = runScore + efficiencyBonus + integrityBonus + level.rows * 25;

    const prevRec = save.completed[level.id];
    const isNewBest =
      !level.isProcedural &&
      (!prevRec || stars > prevRec.stars || (stars === prevRec.stars && moves < prevRec.bestMoves));

    soundEngine.playVictory(stars);

    const { next, newlyUnlocked } = recordLevelCompletion(save, {
      levelId: level.id,
      isProcedural: level.isProcedural,
      isDaily: level.isDaily,
      stars,
      moves,
      timeSec: elapsedSec,
      scoreEarned,
      hasAcid: level.hasAcidHazards,
      hasInverters: level.hasInverters,
      hasDualFluid: level.sources.some((s) => s.fluid === 'amber'),
    });
    setSave(next);

    setSummaryData({
      stars,
      moves,
      par: level.parMoves,
      timeSec: elapsedSec,
      scoreEarned,
      isNewBest,
      unlockedAwards: newlyUnlocked,
    });

    if (winTimeoutRef.current !== null) window.clearTimeout(winTimeoutRef.current);
    winTimeoutRef.current = window.setTimeout(() => setScreen('ROUND_SUMMARY'), 700);
  }, [sim.isWon, screen, summaryData, moves, level, elapsedSec, hullIntegrity, runScore, save]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setShowGuide(false);
        setShowAwards(false);
        return;
      }
      if (screen !== 'PLAYING' || showGuide || showAwards) return;
      if (e.key === 'z' || e.key === 'Z') handleUndo();
      else if (e.key === 'h' || e.key === 'H') handleHint();
      else if (e.key === 'r' || e.key === 'R') handleReset();
      else if (e.key === 'Tab') {
        e.preventDefault();
        setToolMode((m) => (m === 'rotate' ? 'invert' : 'rotate'));
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [screen, showGuide, showAwards, handleUndo, handleHint, handleReset]);

  const activeDrains = sim.drainStatus.filter((d) => !d.decoy);
  const sealedDrains = activeDrains.filter((d) => d.connected).length;
  const totalCampaignStars = Object.values(save.completed).reduce((acc, r) => acc + r.stars, 0);
  const maxCampaignStars = CAMPAIGN_LEVELS.length * 3;
  const hasDualFluid = level.sources.some((s) => s.fluid === 'amber');
  const nextCampaignExists = !level.isProcedural && level.id < CAMPAIGN_LEVELS.length;
  const projectedStars = moves <= level.parMoves ? 3 : moves <= level.star2Moves ? 2 : 1;
  const themeLabel =
    save.theme === 'vault' ? 'Marine Vault' : save.theme === 'blueprint' ? 'Blueprint' : 'OEM Titanium';

  return (
    <div className="flex h-screen w-screen flex-col overflow-hidden bg-[#081220] text-slate-100">
      {/* Strict 3-Zone Top Bar */}
      <header className="flex h-14 shrink-0 items-center justify-between gap-8 border-b border-slate-800/90 bg-[#081220]/95 px-4 sm:px-6">
        <button
          onClick={() => setScreen('TITLE_MENU')}
          className="font-display cursor-pointer whitespace-nowrap shrink-0 text-xl font-bold tracking-tight text-slate-100 transition-colors hover:text-amber-300"
        >
          Flowline
        </button>

        <nav className="hidden items-center gap-6 text-sm font-medium text-slate-400 md:flex">
          <button
            onClick={() => handleStartCampaign(screen === 'PLAYING' && !level.isProcedural ? level.id : 1)}
            className={`cursor-pointer whitespace-nowrap shrink-0 transition-colors hover:text-slate-100 ${
              screen === 'PLAYING' && !level.isProcedural ? 'text-slate-100 underline decoration-amber-400 decoration-2 underline-offset-8' : ''
            }`}
          >
            Campaign
          </button>
          <button
            onClick={() => setScreen('LEVEL_SELECT')}
            className={`cursor-pointer whitespace-nowrap shrink-0 transition-colors hover:text-slate-100 ${
              screen === 'LEVEL_SELECT' ? 'text-slate-100 underline decoration-amber-400 decoration-2 underline-offset-8' : ''
            }`}
          >
            Levels
          </button>
          <button
            onClick={handleStartDaily}
            className={`cursor-pointer whitespace-nowrap shrink-0 transition-colors hover:text-slate-100 ${
              screen === 'PLAYING' && level.isDaily ? 'text-slate-100 underline decoration-amber-400 decoration-2 underline-offset-8' : ''
            }`}
          >
            Daily
          </button>
          <button
            onClick={() => handleStartEndless('Master')}
            className={`cursor-pointer whitespace-nowrap shrink-0 transition-colors hover:text-slate-100 ${
              screen === 'PLAYING' && level.isProcedural && !level.isDaily ? 'text-slate-100 underline decoration-amber-400 decoration-2 underline-offset-8' : ''
            }`}
          >
            Endless
          </button>
          <button
            onClick={() => setShowGuide(true)}
            className="cursor-pointer whitespace-nowrap shrink-0 transition-colors hover:text-slate-100"
          >
            Mechanics
          </button>
        </nav>

        <div className="flex shrink-0 items-center">
          {screen === 'PLAYING' || screen === 'GAME_OVER' ? (
            <button
              onClick={handleReset}
              className="flex cursor-pointer items-center gap-2 whitespace-nowrap shrink-0 rounded-lg bg-amber-500 px-4 py-2 text-xs font-semibold text-slate-950 transition-colors hover:bg-amber-400"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Reset
            </button>
          ) : (
            <button
              onClick={() => handleStartCampaign(6)}
              className="flex cursor-pointer items-center gap-2 whitespace-nowrap shrink-0 rounded-lg bg-amber-500 px-4 py-2 text-xs font-semibold text-slate-950 transition-colors hover:bg-amber-400"
            >
              <Play className="h-3.5 w-3.5 fill-current" />
              Play
            </button>
          )}
        </div>
      </header>

      <main className="relative flex-1 overflow-hidden">
        {/* === TITLE MENU === */}
        {screen === 'TITLE_MENU' && (
          <div className="relative flex h-full w-full items-center justify-center">
            <div className="absolute inset-0 p-3 sm:p-6">
              <BoardCanvas
                level={titleShowcase.level}
                tiles={titleShowcase.tiles}
                sim={titleShowcase.sim}
                hintCell={null}
                theme={save.theme}
                toolMode="rotate"
                interactive={false}
                actionEvent={null}
                onTileAction={() => {}}
                onLevelResetKey="title-showcase-v2"
              />
            </div>

            <div className="absolute inset-0 bg-gradient-to-r from-[#071221]/92 via-[#071221]/78 to-[#071221]/50" />

            <div className="animate-panel-in relative z-10 mx-auto flex w-full max-w-4xl flex-col items-start px-6 sm:px-10">
              <p className="text-xs font-medium tracking-wide text-amber-300 tabular-nums">
                {rank.title}
                <span className="mx-2 text-slate-500" aria-hidden="true">·</span>
                {totalCampaignStars} / {maxCampaignStars} Stars
                <span className="mx-2 text-slate-500" aria-hidden="true">·</span>
                16 Chambers
              </p>

              <h1
                className="font-display mt-3 max-w-xl text-4xl font-extrabold leading-[1.05] tracking-tight text-slate-50 sm:text-6xl"
                style={{ textWrap: 'balance' }}
              >
                Route the pressure. Beat the corrosion.
              </h1>

              <p className="mt-4 max-w-lg text-base leading-relaxed text-slate-300">
                OEM-grade hydraulic engineering with brushed titanium conduits, invertible baffle diverters, bubbling acid trenches, live fluid flow, and combo scoring.
              </p>

              <div className="mt-8 flex flex-wrap items-center gap-3">
                <button
                  onClick={() => handleStartCampaign(1)}
                  className="flex cursor-pointer items-center gap-2 whitespace-nowrap rounded-lg bg-amber-500 px-6 py-3 text-sm font-semibold text-slate-950 transition-all hover:bg-amber-400 active:scale-[0.98]"
                >
                  <Play className="h-4 w-4 fill-current" />
                  Start Campaign
                </button>
                <button
                  onClick={() => handleStartCampaign(6)}
                  className="flex cursor-pointer items-center gap-2 whitespace-nowrap rounded-lg border border-slate-500/70 bg-slate-900/75 px-5 py-3 text-sm font-medium text-slate-100 transition-colors hover:border-amber-400/70 hover:text-amber-200"
                >
                  Level 06 Tribute
                </button>
                <button
                  onClick={() => handleStartCampaign(10)}
                  className="flex cursor-pointer items-center gap-2 whitespace-nowrap rounded-lg border border-lime-500/50 bg-lime-950/40 px-5 py-3 text-sm font-medium text-lime-200 transition-colors hover:border-lime-400"
                >
                  Acid Trench
                  <ArrowRight className="h-4 w-4" />
                </button>
                <button
                  onClick={handleStartDaily}
                  className="flex cursor-pointer items-center gap-1.5 whitespace-nowrap px-4 py-3 text-sm font-medium text-slate-300 transition-colors hover:text-amber-300"
                >
                  <Calendar className="h-4 w-4" />
                  Daily
                </button>
              </div>
            </div>
          </div>
        )}

        {/* === LEVEL SELECT === */}
        {screen === 'LEVEL_SELECT' && (
          <div className="h-full overflow-y-auto px-4 py-6 sm:px-8">
            <div className="animate-panel-in mx-auto max-w-5xl pb-10">
              <div className="flex flex-wrap items-end justify-between gap-4 border-b border-slate-800 pb-5">
                <div>
                  <h1 className="font-display text-3xl font-bold tracking-tight text-slate-50">
                    Chamber Index
                  </h1>
                  <p className="mt-1 text-sm text-slate-400 tabular-nums">
                    {rank.title} · {save.totalScore.toLocaleString()} XP
                    <span className="mx-2 text-slate-600" aria-hidden="true">·</span>
                    {totalCampaignStars} / {maxCampaignStars} Stars
                    <span className="mx-2 text-slate-600" aria-hidden="true">·</span>
                    {save.achievements.length} / {ACHIEVEMENTS.length} Medals
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <button
                    onClick={() => setShowAwards(true)}
                    className="flex cursor-pointer items-center gap-1.5 whitespace-nowrap rounded-lg border border-amber-500/45 bg-amber-950/30 px-3.5 py-2 text-xs font-medium text-amber-200 transition-colors hover:border-amber-400"
                  >
                    <Award className="h-3.5 w-3.5" />
                    Medals ({save.achievements.length}/{ACHIEVEMENTS.length})
                  </button>
                  <button
                    onClick={handleStartDaily}
                    className="flex cursor-pointer items-center gap-1.5 whitespace-nowrap rounded-lg border border-slate-700 bg-slate-900 px-3.5 py-2 text-xs font-medium text-slate-200 transition-colors hover:border-amber-400/70"
                  >
                    <Calendar className="h-3.5 w-3.5" />
                    {save.dailyCompletedKey === todayKey ? 'Daily Done' : 'Daily Chamber'}
                  </button>
                  {(['Medium', 'Hard', 'Master'] as LevelDifficulty[]).map((diff) => (
                    <button
                      key={diff}
                      onClick={() => handleStartEndless(diff)}
                      className="flex cursor-pointer items-center gap-1.5 whitespace-nowrap rounded-lg border border-slate-700 bg-slate-900 px-3.5 py-2 text-xs font-medium text-slate-200 transition-colors hover:border-amber-400/70 hover:text-amber-300"
                    >
                      <Shuffle className="h-3.5 w-3.5" />
                      {diff}
                    </button>
                  ))}
                </div>
              </div>

              <div className="mt-6 grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4">
                {CAMPAIGN_LEVELS.map((lvl) => {
                  const rec = save.completed[lvl.id];
                  const isTribute = lvl.id === 6;
                  const isAcid = Boolean(lvl.hasAcidHazards);
                  return (
                    <button
                      key={lvl.id}
                      onClick={() => loadLevel(lvl)}
                      className={`group flex cursor-pointer flex-col items-start rounded-xl border p-4 text-left transition-all active:scale-[0.99] ${
                        isTribute
                          ? 'border-amber-500/50 bg-[#0f2036] hover:border-amber-400'
                          : isAcid
                            ? 'border-lime-500/35 bg-[#0c1b28] hover:border-lime-400/70'
                            : 'border-slate-800 bg-[#0b182b] hover:border-slate-600'
                      }`}
                    >
                      <div className="flex w-full items-center justify-between gap-2">
                        <span
                          className={`font-mono text-xs font-semibold tabular-nums ${
                            isAcid ? 'text-lime-400' : 'text-amber-400'
                          }`}
                        >
                          {lvl.code}. {lvl.difficulty}
                        </span>
                        <div className="flex items-center gap-0.5">
                          {[1, 2, 3].map((s) => (
                            <Star
                              key={s}
                              className={`h-3.5 w-3.5 ${
                                rec && rec.stars >= s ? 'fill-amber-400 text-amber-400' : 'text-slate-700'
                              }`}
                            />
                          ))}
                        </div>
                      </div>

                      <h2 className="font-display mt-2 text-base font-bold text-slate-100 group-hover:text-amber-200">
                        {lvl.name}
                      </h2>

                      <p className="mt-1 line-clamp-2 text-xs leading-relaxed text-slate-400">
                        {lvl.subtitle}
                      </p>

                      <div className="mt-3 flex w-full items-center justify-between border-t border-slate-800/80 pt-2.5 text-[11px] text-slate-400 tabular-nums">
                        <span>{lvl.mechanicTag ?? 'Classic'}</span>
                        <span className="font-mono text-slate-300">
                          {rec ? `${rec.bestMoves}/${lvl.parMoves}` : `Par ${lvl.parMoves}`}
                        </span>
                      </div>
                    </button>
                  );
                })}
              </div>
            </div>
          </div>
        )}

        {/* === ACTIVE PLAY === */}
        {(screen === 'PLAYING' || screen === 'ROUND_SUMMARY' || screen === 'GAME_OVER') && (
          <div className="flex h-full w-full flex-col lg:flex-row">
            {/* Mobile Compact Top Info Strip */}
            <div className="flex shrink-0 items-center justify-between border-b border-slate-800/80 bg-[#0a1626] px-4 py-2 lg:hidden">
              <div className="min-w-0">
                <div className="font-display truncate text-sm font-bold text-slate-100">
                  {level.isProcedural ? level.name : `${level.code}. ${level.name}`}
                </div>
                <div className="text-xs text-slate-400 tabular-nums">
                  {sealedDrains}/{activeDrains.length} Drains
                  {level.hasAcidHazards && ` · Hull ${Math.round(hullIntegrity)}%`}
                  {combo >= 2 && ` · ×${combo}`}
                </div>
              </div>
              <div className="flex shrink-0 items-center gap-3">
                <div className="flex items-center gap-0.5">
                  {[1, 2, 3].map((s) => (
                    <Star
                      key={s}
                      className={`h-3.5 w-3.5 ${projectedStars >= s ? 'fill-amber-400 text-amber-400' : 'text-slate-700'}`}
                    />
                  ))}
                </div>
                <span className="font-mono text-xs font-semibold text-slate-200 tabular-nums">
                  {moves}/{level.parMoves}
                </span>
              </div>
            </div>

            {/* Massive Ultra HD Board Canvas */}
            <div className="relative min-h-0 flex-1 p-2.5 sm:p-4 lg:p-5">
              <BoardCanvas
                level={level}
                tiles={tiles}
                sim={sim}
                hintCell={hintCell}
                theme={save.theme}
                toolMode={toolMode}
                interactive={screen === 'PLAYING' && !sim.isWon}
                actionEvent={actionEvent}
                onTileAction={handleTileAction}
                onLevelResetKey={resetKey}
              />
            </div>

            {/* Desktop Control Rail */}
            <aside className="hidden w-[336px] shrink-0 flex-col border-l border-slate-800/90 bg-[#091525] p-5 lg:flex">
              <div className="border-b border-slate-800/80 pb-4">
                <p className="font-mono text-xs font-medium text-amber-400 tabular-nums">
                  {level.isDaily ? 'Daily Challenge' : level.isProcedural ? 'Endless' : `Chamber ${level.code}`}
                  <span className="mx-1.5 text-slate-600" aria-hidden="true">·</span>
                  {level.cols}×{level.rows}
                  <span className="mx-1.5 text-slate-600" aria-hidden="true">·</span>
                  {level.difficulty}
                </p>
                <h1 className="font-display mt-1 text-2xl font-bold leading-tight text-slate-50">
                  {level.name}
                </h1>
                <p className="mt-1 text-xs leading-relaxed text-slate-400">{level.subtitle}</p>
              </div>

              {/* Pressure Gauge, Score, Hull Integrity */}
              <div className="border-b border-slate-800/80 py-4">
                <PressureGauge
                  percent={sim.pressurePercent}
                  hasLeaks={sim.leaks.length > 0 || sim.mixingCells.length > 0}
                  isWon={sim.isWon}
                />

                <div className="mt-3 flex items-center justify-between text-xs text-slate-400">
                  <div className="flex items-center gap-1">
                    {[1, 2, 3].map((s) => (
                      <Star
                        key={s}
                        className={`h-4 w-4 ${projectedStars >= s ? 'fill-amber-400 text-amber-400' : 'text-slate-700'}`}
                      />
                    ))}
                  </div>
                  <div className="font-mono text-xs tabular-nums">
                    <span className="font-semibold text-slate-100">{moves}</span>
                    <span className="text-slate-500">/{level.parMoves} par</span>
                    <span className="mx-1.5 text-slate-700" aria-hidden="true">·</span>
                    <span className="text-slate-300">{formatTime(elapsedSec)}</span>
                  </div>
                </div>

                {/* Live Flow Score & Combo */}
                <div className="mt-2.5 flex items-center justify-between text-xs text-slate-400 tabular-nums">
                  <span>Score {runScore.toLocaleString()}</span>
                  <span className={combo >= 2 ? 'font-semibold text-emerald-400' : 'text-slate-500'}>
                    {combo >= 2 ? `Flow Chain ×${combo}` : 'Chain Ready'}
                  </span>
                </div>

                {/* Hull Integrity Bar (shown whenever acid hazards exist!) */}
                {level.hasAcidHazards && (
                  <div className="mt-3.5">
                    <div className="flex items-center justify-between text-xs tabular-nums">
                      <span className={`flex items-center gap-1.5 font-medium ${sim.acidSpills.length > 0 ? 'text-lime-300' : 'text-slate-300'}`}>
                        <Shield className="h-3.5 w-3.5" />
                        Hull Integrity
                      </span>
                      <span className={`font-mono font-semibold ${hullIntegrity < 40 ? 'text-rose-400' : 'text-lime-300'}`}>
                        {Math.round(hullIntegrity)}%
                      </span>
                    </div>
                    <div className="mt-1.5 h-2 w-full overflow-hidden rounded-full bg-slate-800">
                      <div
                        className={`h-full transition-all duration-200 ${
                          hullIntegrity < 35
                            ? 'bg-rose-500'
                            : sim.acidSpills.length > 0
                              ? 'bg-lime-400'
                              : 'bg-emerald-400'
                        }`}
                        style={{ width: `${hullIntegrity}%` }}
                      />
                    </div>
                  </div>
                )}
              </div>

              {/* Objectives */}
              <div className="space-y-2.5 border-b border-slate-800/80 py-4 text-sm">
                <div className="flex items-center justify-between">
                  <span className="flex items-center gap-2 text-slate-300">
                    <Droplets className={`h-4 w-4 ${sim.allDrainsSatisfied ? 'text-emerald-400' : 'text-sky-400'}`} />
                    Drain valves
                  </span>
                  <span className={`font-mono text-xs font-semibold tabular-nums ${sim.allDrainsSatisfied ? 'text-emerald-400' : 'text-slate-200'}`}>
                    {sealedDrains}/{activeDrains.length} {sim.allDrainsSatisfied ? 'Sealed' : 'Open'}
                  </span>
                </div>

                {sim.turbinesTotal > 0 && (
                  <div className="flex items-center justify-between">
                    <span className="flex items-center gap-2 text-slate-300">
                      <Wind className={`h-4 w-4 ${sim.allTurbinesSatisfied ? 'text-emerald-400' : 'text-amber-400'}`} />
                      Turbines
                    </span>
                    <span className={`font-mono text-xs font-semibold tabular-nums ${sim.allTurbinesSatisfied ? 'text-emerald-400' : 'text-slate-200'}`}>
                      {sim.turbinesPowered}/{sim.turbinesTotal} {sim.allTurbinesSatisfied ? 'Active' : 'Idle'}
                    </span>
                  </div>
                )}

                <div className="flex items-center justify-between">
                  <span className="flex items-center gap-2 text-slate-300">
                    {sim.acidSpills.length > 0 ? (
                      <Flame className="h-4 w-4 text-lime-400" />
                    ) : sim.leaks.length === 0 ? (
                      <CheckCircle2 className="h-4 w-4 text-emerald-400" />
                    ) : (
                      <AlertTriangle className="h-4 w-4 text-rose-400" />
                    )}
                    {sim.acidSpills.length > 0 ? 'Acid reaction' : 'Open leaks'}
                  </span>
                  <span
                    className={`font-mono text-xs font-semibold tabular-nums ${
                      sim.acidSpills.length > 0
                        ? 'text-lime-400'
                        : sim.leaks.length === 0
                          ? 'text-emerald-400'
                          : 'text-rose-400'
                    }`}
                  >
                    {sim.acidSpills.length > 0
                      ? `${sim.acidSpills.length} Corroding`
                      : sim.leaks.length === 0
                        ? 'Clear'
                        : `${sim.leaks.length} Spraying`}
                  </span>
                </div>

                {hasDualFluid && sim.mixingCells.length > 0 && (
                  <div className="flex items-center justify-between">
                    <span className="flex items-center gap-2 text-fuchsia-300">
                      <AlertTriangle className="h-4 w-4 text-fuchsia-400" />
                      Fluid mixing
                    </span>
                    <span className="font-mono text-xs font-semibold text-fuchsia-400 tabular-nums">
                      {sim.mixingCells.length} Fault
                    </span>
                  </div>
                )}
              </div>

              {/* Rotate / Invert Tool Mode Selector */}
              <div className="mt-4">
                <div className="grid grid-cols-2 gap-1 rounded-lg bg-slate-900 p-1">
                  <button
                    onClick={() => setToolMode('rotate')}
                    className={`flex cursor-pointer items-center justify-center gap-1.5 rounded-md py-2 text-xs font-semibold transition-colors ${
                      toolMode === 'rotate'
                        ? 'bg-amber-500 text-slate-950'
                        : 'text-slate-400 hover:text-slate-200'
                    }`}
                  >
                    <RotateCw className="h-3.5 w-3.5" />
                    Rotate
                  </button>
                  <button
                    onClick={() => setToolMode('invert')}
                    className={`flex cursor-pointer items-center justify-center gap-1.5 rounded-md py-2 text-xs font-semibold transition-colors ${
                      toolMode === 'invert'
                        ? 'bg-sky-500 text-slate-950'
                        : 'text-slate-400 hover:text-slate-200'
                    }`}
                  >
                    <ArrowLeftRight className="h-3.5 w-3.5" />
                    Invert
                  </button>
                </div>
              </div>

              {/* Action Controls */}
              <div className="mt-3 grid grid-cols-2 gap-2">
                <button
                  onClick={handleUndo}
                  disabled={history.length === 0}
                  className="flex cursor-pointer items-center justify-center gap-2 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-medium text-slate-200 transition-colors hover:border-slate-500 disabled:cursor-not-allowed disabled:opacity-40"
                >
                  <Undo2 className="h-3.5 w-3.5" />
                  Undo
                </button>
                <button
                  onClick={handleHint}
                  className="flex cursor-pointer items-center justify-center gap-2 rounded-lg border border-slate-700 bg-slate-900 px-3 py-2 text-xs font-medium text-amber-300 transition-colors hover:border-amber-400/70"
                >
                  <HelpCircle className="h-3.5 w-3.5" />
                  Hint
                </button>
                <button
                  onClick={handleToggleFlowMode}
                  className={`col-span-2 flex cursor-pointer items-center justify-center gap-2 rounded-lg border px-3 py-2 text-xs font-semibold transition-colors ${
                    flowEnabled
                      ? 'border-sky-500/50 bg-sky-950/50 text-sky-200 hover:border-sky-400'
                      : 'border-slate-700 bg-slate-900 text-slate-200 hover:border-amber-400'
                  }`}
                >
                  <Gauge className="h-3.5 w-3.5" />
                  {flowEnabled ? 'Main Valve: Open' : 'Main Valve: Closed — Release Flow'}
                </button>
              </div>

              <div className="mt-auto space-y-2.5 pt-4">
                <div className="flex items-center justify-between border-t border-slate-800/80 pt-3 text-xs text-slate-400">
                  <button
                    onClick={handleCycleTheme}
                    className="cursor-pointer font-medium text-slate-300 transition-colors hover:text-amber-300"
                  >
                    Surface: {themeLabel}
                  </button>
                  <button
                    onClick={handleToggleMute}
                    className="flex cursor-pointer items-center gap-1.5 font-medium text-slate-300 transition-colors hover:text-amber-300"
                  >
                    {save.muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
                    {save.muted ? 'Muted' : 'Sound'}
                  </button>
                </div>
                <div className="flex items-center justify-between text-xs text-slate-500">
                  <button onClick={handleToggleHaptics} className="cursor-pointer hover:text-slate-300">
                    Haptics: {save.haptics ? 'On' : 'Off'}
                  </button>
                  <button onClick={() => setScreen('LEVEL_SELECT')} className="cursor-pointer hover:text-slate-200">
                    Chamber index
                  </button>
                </div>
                <p className="text-[11px] text-slate-500">
                  Right-click or Tab flips · Z undo · H hint · R reset
                </p>
              </div>
            </aside>

            {/* Mobile Thumb Bar */}
            <div className="flex shrink-0 items-center justify-around border-t border-slate-800/90 bg-[#0a1626] px-1 py-1.5 lg:hidden">
              <button
                onClick={() => setToolMode((m) => (m === 'rotate' ? 'invert' : 'rotate'))}
                className={`flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-semibold ${
                  toolMode === 'invert' ? 'text-sky-400' : 'text-amber-400'
                }`}
              >
                {toolMode === 'invert' ? <ArrowLeftRight className="h-4 w-4" /> : <RotateCw className="h-4 w-4" />}
                {toolMode === 'invert' ? 'Invert' : 'Rotate'}
              </button>
              <button
                onClick={handleUndo}
                disabled={history.length === 0}
                className="flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-medium text-slate-300 disabled:opacity-35"
              >
                <Undo2 className="h-4 w-4" />
                Undo
              </button>
              <button
                onClick={handleHint}
                className="flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-medium text-amber-300"
              >
                <HelpCircle className="h-4 w-4" />
                Hint
              </button>
              <button
                onClick={handleCycleTheme}
                className="flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-medium text-slate-300"
              >
                <Droplets className="h-4 w-4" />
                Theme
              </button>
              <button
                onClick={handleToggleMute}
                className="flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-medium text-slate-300"
              >
                {save.muted ? <VolumeX className="h-4 w-4" /> : <Volume2 className="h-4 w-4" />}
                Audio
              </button>
              <button
                onClick={() => setScreen('LEVEL_SELECT')}
                className="flex min-h-[44px] flex-col items-center justify-center gap-0.5 px-2.5 text-[11px] font-medium text-slate-300"
              >
                <BookOpen className="h-4 w-4" />
                Levels
              </button>
            </div>
          </div>
        )}

        {/* === HULL BREACH / ACID FAILURE === */}
        {screen === 'GAME_OVER' && (
          <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#0a0f08]/80 p-4 backdrop-blur-sm">
            <div className="animate-panel-in w-full max-w-md rounded-2xl border border-lime-500/45 bg-[#101812] p-7 text-center shadow-2xl">
              <p className="font-mono text-xs font-semibold text-lime-400">
                Hull Breach · Acid Corrosion
              </p>
              <h2 className="font-display mt-2 text-3xl font-bold text-slate-50">
                Chamber Compromised
              </h2>
              <p className="mt-2 text-sm text-slate-300">
                Pressurized water sprayed into an exposed acid vat and corroded the manifold flange. Redirect flow away from acid trenches before releasing pressure.
              </p>

              <div className="mt-6 flex items-center justify-center gap-3">
                <button
                  onClick={() => setScreen('LEVEL_SELECT')}
                  className="cursor-pointer rounded-lg border border-slate-700 bg-slate-900 px-4 py-2.5 text-sm font-medium text-slate-200 hover:border-slate-500"
                >
                  Levels
                </button>
                <button
                  onClick={handleReset}
                  className="flex cursor-pointer items-center gap-2 rounded-lg bg-lime-400 px-6 py-2.5 text-sm font-semibold text-slate-950 hover:bg-lime-300"
                >
                  <RefreshCw className="h-4 w-4" />
                  Retry Chamber
                </button>
              </div>
            </div>
          </div>
        )}

        {/* === VICTORY SUMMARY === */}
        {screen === 'ROUND_SUMMARY' && summaryData && (
          <div className="absolute inset-0 z-30 flex items-center justify-center bg-[#060f1c]/78 p-4 backdrop-blur-sm">
            <div className="animate-panel-in w-full max-w-md rounded-2xl border border-slate-700/80 bg-[#0d1c30] p-7 text-center shadow-2xl">
              <p className="font-mono text-xs font-medium text-emerald-400">
                Circuit Sealed · +{summaryData.scoreEarned.toLocaleString()} XP
              </p>
              <h2 className="font-display mt-2 text-3xl font-bold text-slate-50">{level.name}</h2>

              <div className="mt-5 flex items-center justify-center gap-3">
                {[1, 2, 3].map((s) => (
                  <Star
                    key={s}
                    style={{ animationDelay: `${s * 95}ms` }}
                    className={`h-11 w-11 ${
                      summaryData.stars >= s
                        ? 'animate-star-pop fill-amber-400 text-amber-400 opacity-0'
                        : 'text-slate-700'
                    }`}
                  />
                ))}
              </div>

              <div className="mt-5 grid grid-cols-3 divide-x divide-slate-800 border-y border-slate-800 py-4 text-center">
                <div>
                  <div className="font-mono text-xl font-bold text-slate-100 tabular-nums">{summaryData.moves}</div>
                  <div className="mt-0.5 text-xs text-slate-400">Moves</div>
                </div>
                <div>
                  <div className="font-mono text-xl font-bold text-amber-300 tabular-nums">{summaryData.par}</div>
                  <div className="mt-0.5 text-xs text-slate-400">Par</div>
                </div>
                <div>
                  <div className="font-mono text-xl font-bold text-slate-100 tabular-nums">
                    {formatTime(summaryData.timeSec)}
                  </div>
                  <div className="mt-0.5 text-xs text-slate-400">Time</div>
                </div>
              </div>

              {summaryData.unlockedAwards.length > 0 && (
                <div className="mt-4 text-xs text-amber-300">
                  Medal unlocked: {summaryData.unlockedAwards.map((a) => a.title).join(' · ')}
                </div>
              )}

              <div className="mt-6 flex flex-wrap items-center justify-center gap-3">
                <button
                  onClick={handleReset}
                  className="flex cursor-pointer items-center gap-2 rounded-lg border border-slate-700 bg-slate-900 px-4 py-2.5 text-sm font-medium text-slate-200 hover:border-slate-500"
                >
                  <RefreshCw className="h-4 w-4" />
                  Replay
                </button>
                {level.isProcedural && !level.isDaily ? (
                  <button
                    onClick={() => handleStartEndless(level.difficulty)}
                    className="flex cursor-pointer items-center gap-2 rounded-lg bg-amber-500 px-6 py-2.5 text-sm font-semibold text-slate-950 hover:bg-amber-400"
                  >
                    Next Chamber
                    <ArrowRight className="h-4 w-4" />
                  </button>
                ) : nextCampaignExists ? (
                  <button
                    onClick={() => handleStartCampaign(level.id + 1)}
                    className="flex cursor-pointer items-center gap-2 rounded-lg bg-amber-500 px-6 py-2.5 text-sm font-semibold text-slate-950 hover:bg-amber-400"
                  >
                    Next Level
                    <ArrowRight className="h-4 w-4" />
                  </button>
                ) : (
                  <button
                    onClick={() => setScreen('LEVEL_SELECT')}
                    className="flex cursor-pointer items-center gap-2 rounded-lg bg-amber-500 px-6 py-2.5 text-sm font-semibold text-slate-950 hover:bg-amber-400"
                  >
                    All Levels
                    <ArrowRight className="h-4 w-4" />
                  </button>
                )}
              </div>
            </div>
          </div>
        )}

        {/* === MECHANICS GUIDE === */}
        {showGuide && (
          <div
            className="absolute inset-0 z-40 flex items-center justify-center bg-[#060f1c]/82 p-4 backdrop-blur-sm"
            onClick={() => setShowGuide(false)}
          >
            <div
              className="animate-panel-in w-full max-w-2xl rounded-2xl border border-slate-700/80 bg-[#0c1b2e] p-6 shadow-2xl"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="flex items-center justify-between border-b border-slate-800 pb-4">
                <h2 className="font-display text-xl font-bold text-slate-50">OEM Hardware & Hazards</h2>
                <button
                  onClick={() => setShowGuide(false)}
                  aria-label="Close guide"
                  className="cursor-pointer rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-slate-100"
                >
                  <X className="h-5 w-5" />
                </button>
              </div>

              <div className="mt-5 grid grid-cols-1 gap-4 text-sm sm:grid-cols-2">
                <div className="border-b border-slate-800/70 pb-3">
                  <div className="flex items-center gap-2 font-semibold text-sky-300">
                    <ArrowLeftRight className="h-4 w-4" />
                    Invertible Pipes (Flipper & Diverter)
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    Chrome rail elbows flip diagonally and baffle diverters swap dual isolated curves (N↔E & S↔W vs N↔W & S↔E). Right-click, press Tab, or tap Invert.
                  </p>
                </div>

                <div className="border-b border-slate-800/70 pb-3">
                  <div className="flex items-center gap-2 font-semibold text-lime-300">
                    <Flame className="h-4 w-4" />
                    Corrosive Acid Vats
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    No-placement hazard trenches. Leaking pressurized water into acid triggers sizzling corrosion that drains Hull Integrity to a breach!
                  </p>
                </div>

                <div className="border-b border-slate-800/70 pb-3">
                  <div className="flex items-center gap-2 font-semibold text-slate-200">
                    <Shield className="h-4 w-4 text-slate-300" />
                    Titanium Reinforced Pipes
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    Dark gunmetal armor plating protects joints positioned beside acid trenches from splash pitting.
                  </p>
                </div>

                <div className="border-b border-slate-800/70 pb-3">
                  <div className="flex items-center gap-2 font-semibold text-amber-300">
                    <Wind className="h-4 w-4" />
                    Turbines & Check Valves
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    Power every inline brass impeller. Blue check valves can also be inverted to reverse their permitted arrow direction.
                  </p>
                </div>

                <div>
                  <div className="flex items-center gap-2 font-semibold text-slate-100">
                    <Lock className="h-4 w-4 text-slate-400" />
                    Anchors, Bridges & Coupled Gears
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    Iron anchors stay bolted. Overpass bridges isolate crossing fluids. Copper-geared twins turn together.
                  </p>
                </div>

                <div>
                  <div className="flex items-center gap-2 font-semibold text-emerald-300">
                    <Droplets className="h-4 w-4" />
                    Flow Chains & Daily Mode
                  </div>
                  <p className="mt-1 text-xs leading-relaxed text-slate-400">
                    Extending live flow without leaks builds a combo multiplier (up to ×8) for higher Engineer XP ranks.
                  </p>
                </div>
              </div>

              <div className="mt-6 flex justify-end">
                <button
                  onClick={() => setShowGuide(false)}
                  className="cursor-pointer rounded-lg bg-amber-500 px-5 py-2 text-xs font-semibold text-slate-950 hover:bg-amber-400"
                >
                  Close
                </button>
              </div>
            </div>
          </div>
        )}

        {/* === ACHIEVEMENTS / MEDALS MODAL === */}
        {showAwards && (
          <div
            className="absolute inset-0 z-40 flex items-center justify-center bg-[#060f1c]/82 p-4 backdrop-blur-sm"
            onClick={() => setShowAwards(false)}
          >
            <div
              className="animate-panel-in w-full max-w-lg rounded-2xl border border-slate-700/80 bg-[#0c1b2e] p-6 shadow-2xl"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="flex items-center justify-between border-b border-slate-800 pb-4">
                <div>
                  <h2 className="font-display text-xl font-bold text-slate-50">Engineer Medals</h2>
                  <p className="mt-0.5 text-xs text-slate-400 tabular-nums">
                    {rank.title} · {save.totalScore.toLocaleString()} / {rank.nextAt.toLocaleString()} XP
                  </p>
                </div>
                <button
                  onClick={() => setShowAwards(false)}
                  aria-label="Close medals"
                  className="cursor-pointer rounded-lg p-1.5 text-slate-400 hover:bg-slate-800 hover:text-slate-100"
                >
                  <X className="h-5 w-5" />
                </button>
              </div>

              <div className="mt-4 divide-y divide-slate-800/70">
                {ACHIEVEMENTS.map((a) => {
                  const unlocked = save.achievements.includes(a.id);
                  return (
                    <div key={a.id} className="flex items-center justify-between py-3">
                      <div>
                        <div className={`text-sm font-semibold ${unlocked ? 'text-amber-300' : 'text-slate-500'}`}>
                          {a.title}
                        </div>
                        <div className="text-xs text-slate-400">{a.description}</div>
                      </div>
                      <span className={`font-mono text-xs ${unlocked ? 'text-emerald-400' : 'text-slate-600'}`}>
                        {unlocked ? 'Earned' : 'Locked'}
                      </span>
                    </div>
                  );
                })}
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
