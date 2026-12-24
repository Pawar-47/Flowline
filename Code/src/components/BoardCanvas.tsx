import { useEffect, useRef } from 'react';
import { soundEngine } from '../game/audio';
import { DIR_E, DIR_N, DIR_S, DIR_W } from '../game/pipeLogic';
import {
  computeBoardLayout,
  renderBoard,
  type BoardLayout,
  type FloatingPopup,
  type Particle,
  type TileAnimState,
} from '../game/renderer';
import type { LevelBlueprint, SimulationResult, SurfaceTheme, TileState, ToolMode } from '../game/types';

interface BoardCanvasProps {
  level: LevelBlueprint;
  tiles: TileState[][];
  sim: SimulationResult;
  hintCell: { r: number; c: number; neededCw: number; needsInvert: boolean; startedAt: number } | null;
  theme: SurfaceTheme;
  toolMode: ToolMode;
  interactive: boolean;
  actionEvent: {
    id: number;
    coords: Array<{ r: number; c: number }>;
    delta: 1 | -1;
    inverted?: boolean;
    locked?: { r: number; c: number };
    popupText?: string;
    popupColor?: string;
  } | null;
  onTileAction: (r: number, c: number, mode: 'cw' | 'ccw' | 'invert') => void;
  onLevelResetKey: string;
}

function createAnimGrid(rows: number, cols: number): TileAnimState[][] {
  return Array.from({ length: rows }, () =>
    Array.from({ length: cols }, () => ({
      angle: 0,
      targetAngle: 0,
      angularVel: 0,
      bounce: 0,
      lockShake: 0,
      flipAnim: 0,
      turbineAngle: 0,
      turbineSpeed: 0,
    }))
  );
}

export function BoardCanvas({
  level,
  tiles,
  sim,
  hintCell,
  theme,
  toolMode,
  interactive,
  actionEvent,
  onTileAction,
  onLevelResetKey,
}: BoardCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const containerRef = useRef<HTMLDivElement | null>(null);

  const layoutRef = useRef<BoardLayout | null>(null);
  const animsRef = useRef<TileAnimState[][]>(createAnimGrid(level.rows, level.cols));
  const particlesRef = useRef<Particle[]>([]);
  const popupsRef = useRef<FloatingPopup[]>([]);
  const valveAnglesRef = useRef<number[]>(level.sources.map(() => 0));
  const drainAnglesRef = useRef<number[]>(level.drains.map(() => 0));
  const hoveredRef = useRef<{ r: number; c: number } | null>(null);
  const focusedRef = useRef<{ r: number; c: number } | null>(null);
  const waterFillRef = useRef(0.18);
  const victoryFlashRef = useRef(0);
  const acidFlashRef = useRef(0);
  const shakeMagRef = useRef(0);
  const prevWonRef = useRef(false);
  const prevDrainsRef = useRef<boolean[]>(level.drains.map(() => false));
  const prevTurbinesRef = useRef(0);
  const lastLeakSpawnRef = useRef(0);
  const lastActionIdRef = useRef(0);

  const propsRef = useRef({ level, tiles, sim, hintCell, theme, interactive, toolMode });
  propsRef.current = { level, tiles, sim, hintCell, theme, interactive, toolMode };

  useEffect(() => {
    animsRef.current = createAnimGrid(level.rows, level.cols);
    particlesRef.current = [];
    popupsRef.current = [];
    valveAnglesRef.current = level.sources.map(() => 0);
    drainAnglesRef.current = level.drains.map(() => 0);
    prevWonRef.current = false;
    prevDrainsRef.current = level.drains.map(() => false);
    prevTurbinesRef.current = 0;
    waterFillRef.current = 0.18;
    victoryFlashRef.current = 0;
    acidFlashRef.current = 0;
    shakeMagRef.current = 0;
    focusedRef.current = null;
  }, [onLevelResetKey, level.rows, level.cols, level.sources, level.drains]);

  useEffect(() => {
    if (!actionEvent || actionEvent.id === lastActionIdRef.current) return;
    lastActionIdRef.current = actionEvent.id;
    const anims = animsRef.current;
    const layout = layoutRef.current;

    if (actionEvent.locked) {
      const a = anims[actionEvent.locked.r]?.[actionEvent.locked.c];
      if (a) a.lockShake = 1;
      shakeMagRef.current = Math.max(shakeMagRef.current, 3.2);
      return;
    }

    for (const { r, c } of actionEvent.coords) {
      const a = anims[r]?.[c];
      if (!a) continue;
      if (actionEvent.inverted) {
        a.flipAnim = 1;
        a.bounce = 1;
      } else {
        a.targetAngle += (actionEvent.delta * Math.PI) / 2;
        a.bounce = 1;
      }
      if (layout && actionEvent.popupText) {
        popupsRef.current.push({
          x: layout.gridX + (c + 0.5) * layout.cellSize,
          y: layout.gridY + (r + 0.25) * layout.cellSize,
          text: actionEvent.popupText,
          color: actionEvent.popupColor ?? '#fde68a',
          life: 0.9,
          maxLife: 0.9,
        });
      }
    }
  }, [actionEvent]);

  useEffect(() => {
    const layout = layoutRef.current;
    if (sim.turbinesPowered > prevTurbinesRef.current && interactive) {
      soundEngine.playTurbineSpin();
    }
    prevTurbinesRef.current = sim.turbinesPowered;

    sim.drainStatus.forEach((ds, idx) => {
      if (ds.decoy) return;
      const was = prevDrainsRef.current[idx] ?? false;
      if (ds.connected && !was && interactive) {
        soundEngine.playDrainSeal(ds.fluid === 'amber');
        shakeMagRef.current = Math.max(shakeMagRef.current, 3.5);
        if (layout) {
          const cx = layout.gridX + (ds.col + 0.5) * layout.cellSize;
          const cy = layout.botManifoldY;
          for (let i = 0; i < 18; i++) {
            const ang = Math.random() * Math.PI * 2;
            const spd = 45 + Math.random() * 95;
            particlesRef.current.push({
              x: cx,
              y: cy,
              vx: Math.cos(ang) * spd,
              vy: Math.sin(ang) * spd - 38,
              life: 0.65 + Math.random() * 0.35,
              maxLife: 1,
              size: 2.5 + Math.random() * 2.5,
              color: ds.fluid === 'amber' ? '#fde68a' : '#a7f3d0',
              kind: 'spark',
              gravity: 115,
            });
          }
          popupsRef.current.push({
            x: cx,
            y: cy - 28,
            text: 'SEALED',
            color: '#6ee7b7',
            life: 1.05,
            maxLife: 1.05,
          });
        }
      }
      prevDrainsRef.current[idx] = ds.connected;
    });

    if (sim.acidSpills.length > 0 && interactive) {
      acidFlashRef.current = 0.85;
      shakeMagRef.current = Math.max(shakeMagRef.current, 4.2);
    }

    if (sim.isWon && !prevWonRef.current && interactive) {
      victoryFlashRef.current = 1;
      shakeMagRef.current = Math.max(shakeMagRef.current, 5);
      if (layout) {
        const colors = ['#38bdf8', '#fbbf24', '#34d399', '#e0f2fe', '#fef08a'];
        for (let i = 0; i < 72; i++) {
          particlesRef.current.push({
            x: layout.width * (0.18 + Math.random() * 0.64),
            y: layout.botManifoldY - Math.random() * layout.gridH * 0.42,
            vx: (Math.random() - 0.5) * 280,
            vy: -145 - Math.random() * 235,
            life: 1.4 + Math.random() * 1.1,
            maxLife: 2.5,
            size: 3.5 + Math.random() * 3.5,
            color: colors[i % colors.length],
            kind: 'confetti',
            gravity: 265,
          });
        }
      }
    }
    prevWonRef.current = sim.isWon;
  }, [sim, interactive]);

  useEffect(() => {
    const canvas = canvasRef.current;
    const container = containerRef.current;
    if (!canvas || !container) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const reducedMotion =
      typeof window !== 'undefined' &&
      window.matchMedia &&
      window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    let width = 0;
    let height = 0;
    const resize = () => {
      const rect = container.getBoundingClientRect();
      width = Math.max(240, Math.floor(rect.width));
      height = Math.max(240, Math.floor(rect.height));
      const dpr = Math.min(window.devicePixelRatio || 1, 2.5);
      canvas.width = Math.floor(width * dpr);
      canvas.height = Math.floor(height * dpr);
      canvas.style.width = `${width}px`;
      canvas.style.height = `${height}px`;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      const { level: curLevel } = propsRef.current;
      layoutRef.current = computeBoardLayout(width, height, curLevel.rows, curLevel.cols);
    };

    resize();
    const ro = new ResizeObserver(resize);
    ro.observe(container);

    let rafId = 0;
    let lastTs = performance.now();
    let elapsed = 0;

    const frame = (ts: number) => {
      const dt = Math.min(0.05, Math.max(0.001, (ts - lastTs) / 1000));
      lastTs = ts;
      elapsed += dt;

      const cur = propsRef.current;
      const layout = computeBoardLayout(width, height, cur.level.rows, cur.level.cols);
      layoutRef.current = layout;

      if (
        animsRef.current.length !== cur.level.rows ||
        (animsRef.current[0]?.length ?? 0) !== cur.level.cols
      ) {
        animsRef.current = createAnimGrid(cur.level.rows, cur.level.cols);
      }

      const anims = animsRef.current;
      for (let r = 0; r < cur.level.rows; r++) {
        for (let c = 0; c < cur.level.cols; c++) {
          const a = anims[r][c];
          if (reducedMotion) {
            a.angle = a.targetAngle;
            a.bounce = 0;
            a.lockShake = 0;
            a.flipAnim = 0;
          } else {
            const diff = a.targetAngle - a.angle;
            a.angularVel += (diff * 290 - a.angularVel * 18) * dt;
            a.angle += a.angularVel * dt;
            if (Math.abs(diff) < 0.002 && Math.abs(a.angularVel) < 0.02) {
              a.angle = a.targetAngle;
              a.angularVel = 0;
            }
            a.bounce = Math.max(0, a.bounce - dt * 5.8);
            a.lockShake = Math.max(0, a.lockShake - dt * 3.2);
            a.flipAnim = Math.max(0, a.flipAnim - dt * 4.4);
          }

          const isPowered = cur.sim.cells[r]?.[c]?.isTurbinePowered;
          const targetSpin = isPowered ? 6.5 : 0;
          a.turbineSpeed += (targetSpin - a.turbineSpeed) * Math.min(1, dt * 4.5);
          a.turbineAngle += a.turbineSpeed * dt;
        }
      }

      cur.sim.sourceConnected.forEach((conn, i) => {
        const target = conn ? Math.PI * 1.15 : 0;
        const curA = valveAnglesRef.current[i] ?? 0;
        valveAnglesRef.current[i] = curA + (target - curA) * Math.min(1, dt * 4.2);
      });
      cur.sim.drainStatus.forEach((ds, i) => {
        const target = ds.connected ? Math.PI * 1.25 : 0;
        const curA = drainAnglesRef.current[i] ?? 0;
        drainAnglesRef.current[i] = curA + (target - curA) * Math.min(1, dt * 4.2);
      });

      const activeDrains = cur.sim.drainStatus.filter((d) => !d.decoy);
      const connectedDrains = activeDrains.filter((d) => d.connected).length;
      const targetWater =
        activeDrains.length > 0 ? 0.16 + (connectedDrains / activeDrains.length) * 0.78 : 0.18;
      waterFillRef.current += (targetWater - waterFillRef.current) * Math.min(1, dt * 2.5);
      victoryFlashRef.current = Math.max(0, victoryFlashRef.current - dt * 1.35);
      acidFlashRef.current = Math.max(0, acidFlashRef.current - dt * (cur.sim.acidSpills.length > 0 ? 0.45 : 1.8));
      shakeMagRef.current = Math.max(0, shakeMagRef.current - dt * 18);

      // Ambient green vapor puffs drifting from Acid Vats
      if (!reducedMotion && cur.level.hasAcidHazards && Math.random() < 0.16 && particlesRef.current.length < 220) {
        for (let r = 0; r < cur.level.rows; r++) {
          for (let c = 0; c < cur.level.cols; c++) {
            if (cur.tiles[r][c].kind === 'acid' && Math.random() < 0.08) {
              particlesRef.current.push({
                x: layout.gridX + (c + 0.25 + Math.random() * 0.5) * layout.cellSize,
                y: layout.gridY + (r + 0.35 + Math.random() * 0.3) * layout.cellSize,
                vx: (Math.random() - 0.5) * 14,
                vy: -18 - Math.random() * 20,
                life: 0.75 + Math.random() * 0.45,
                maxLife: 1.2,
                size: 3 + Math.random() * 3,
                color: 'rgba(190, 242, 100, 0.38)',
                kind: 'steam',
                gravity: -8,
              });
            }
          }
        }
      }

      // Leak & violent acid-corrosion reaction sparks!
      if (!reducedMotion && cur.sim.leaks.length > 0 && elapsed - lastLeakSpawnRef.current > 0.05) {
        lastLeakSpawnRef.current = elapsed;
        for (const lk of cur.sim.leaks) {
          if (particlesRef.current.length > 220) break;
          const cx = layout.gridX + (lk.c + 0.5) * layout.cellSize;
          const cy = layout.gridY + (lk.r + 0.5) * layout.cellSize;
          const half = layout.cellSize * 0.48;
          const lx = lk.dir === DIR_E ? cx + half : lk.dir === DIR_W ? cx - half : cx;
          const ly = lk.dir === DIR_S ? cy + half : lk.dir === DIR_N ? cy - half : cy;
          const dirX = lk.dir === DIR_E ? 1 : lk.dir === DIR_W ? -1 : 0;
          const dirY = lk.dir === DIR_S ? 1 : lk.dir === DIR_N ? -1 : 0;

          if (lk.intoAcid) {
            // Sizzling toxic lime-white reaction burst!
            for (let k = 0; k < 2; k++) {
              particlesRef.current.push({
                x: lx,
                y: ly,
                vx: (Math.random() - 0.5) * 110 + dirX * 45,
                vy: -60 - Math.random() * 85,
                life: 0.48 + Math.random() * 0.3,
                maxLife: 0.78,
                size: 2.5 + Math.random() * 2.8,
                color: k === 0 ? '#a3e635' : '#ecfccb',
                kind: 'acid',
                gravity: 190,
              });
            }
            particlesRef.current.push({
              x: lx,
              y: ly,
              vx: (Math.random() - 0.5) * 32,
              vy: -38 - Math.random() * 34,
              life: 0.65,
              maxLife: 0.65,
              size: 5 + Math.random() * 3,
              color: 'rgba(217, 249, 157, 0.55)',
              kind: 'steam',
              gravity: -14,
            });
          } else {
            const spd = 75 + Math.random() * 85;
            const spread = (Math.random() - 0.5) * 65;
            particlesRef.current.push({
              x: lx,
              y: ly,
              vx: dirX * spd + (dirY !== 0 ? spread : 0),
              vy: dirY * spd + (dirX !== 0 ? spread : 0) - 18,
              life: 0.38 + Math.random() * 0.25,
              maxLife: 0.65,
              size: 1.8 + Math.random() * 2.2,
              color: lk.fluid === 'amber' ? '#fde68a' : lk.fluid === 'mixed' ? '#f0abfc' : '#bae6fd',
              kind: 'droplet',
              gravity: 240,
            });
          }
        }
      }

      if (!reducedMotion && connectedDrains > 0 && Math.random() < 0.45 && particlesRef.current.length < 220) {
        for (const ds of cur.sim.drainStatus) {
          if (!ds.connected || ds.decoy) continue;
          const cx = layout.gridX + (ds.col + 0.5) * layout.cellSize;
          const baseLine = layout.reservoirTopY + (height - layout.reservoirTopY) * 0.38;
          particlesRef.current.push({
            x: cx + (Math.random() - 0.5) * 14,
            y: baseLine,
            vx: (Math.random() - 0.5) * 68,
            vy: -40 - Math.random() * 55,
            life: 0.42 + Math.random() * 0.25,
            maxLife: 0.67,
            size: 1.6 + Math.random() * 2,
            color: ds.fluid === 'amber' ? '#fef3c7' : '#e0f2fe',
            kind: 'droplet',
            gravity: 220,
          });
        }
      }

      const alive: Particle[] = [];
      for (const p of particlesRef.current) {
        p.life -= dt;
        if (p.life <= 0) continue;
        p.vy += p.gravity * dt;
        p.x += p.vx * dt;
        p.y += p.vy * dt;
        alive.push(p);
      }
      particlesRef.current = alive;

      const alivePops: FloatingPopup[] = [];
      for (const pop of popupsRef.current) {
        pop.life -= dt;
        if (pop.life <= 0) continue;
        pop.y -= 26 * dt;
        alivePops.push(pop);
      }
      popupsRef.current = alivePops;

      const sx = reducedMotion ? 0 : (Math.random() - 0.5) * shakeMagRef.current * 1.4;
      const sy = reducedMotion ? 0 : (Math.random() - 0.5) * shakeMagRef.current * 1.4;

      renderBoard(ctx, layout, {
        level: cur.level,
        tiles: cur.tiles,
        sim: cur.sim,
        anims,
        particles: alive,
        popups: alivePops,
        hoveredCell: hoveredRef.current,
        focusedCell: focusedRef.current,
        hintCell: cur.hintCell,
        theme: cur.theme,
        timeSec: elapsed,
        reducedMotion,
        valveAngles: valveAnglesRef.current,
        drainValveAngles: drainAnglesRef.current,
        waterFillProgress: waterFillRef.current,
        victoryFlash: victoryFlashRef.current,
        shakeX: sx,
        shakeY: sy,
        acidAlertFlash: acidFlashRef.current,
      });

      rafId = requestAnimationFrame(frame);
    };

    rafId = requestAnimationFrame(frame);
    return () => {
      cancelAnimationFrame(rafId);
      ro.disconnect();
    };
  }, []);

  const getCellFromClientPos = (clientX: number, clientY: number): { r: number; c: number } | null => {
    const canvas = canvasRef.current;
    const layout = layoutRef.current;
    if (!canvas || !layout) return null;
    const rect = canvas.getBoundingClientRect();
    const c = Math.floor((clientX - rect.left - layout.gridX) / layout.cellSize);
    const r = Math.floor((clientY - rect.top - layout.gridY) / layout.cellSize);
    if (r < 0 || r >= level.rows || c < 0 || c >= level.cols) return null;
    return { r, c };
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!interactive) { hoveredRef.current = null; return; }
    const cell = getCellFromClientPos(e.clientX, e.clientY);
    const t = cell ? tiles[cell.r]?.[cell.c] : undefined;
    hoveredRef.current = t && t.kind !== 'empty' && t.kind !== 'acid' ? cell : null;
  };

  const handleClick = (e: React.MouseEvent<HTMLCanvasElement>) => {
    if (!interactive) return;
    const cell = getCellFromClientPos(e.clientX, e.clientY);
    if (!cell) return;
    const tile = tiles[cell.r]?.[cell.c];
    if (!tile || tile.kind === 'empty' || tile.kind === 'acid') return;
    focusedRef.current = cell;
    if (toolMode === 'invert') {
      onTileAction(cell.r, cell.c, 'invert');
    } else {
      onTileAction(cell.r, cell.c, e.shiftKey ? 'ccw' : 'cw');
    }
  };

  const handleContextMenu = (e: React.MouseEvent<HTMLCanvasElement>) => {
    e.preventDefault();
    if (!interactive) return;
    const cell = getCellFromClientPos(e.clientX, e.clientY);
    if (!cell) return;
    const tile = tiles[cell.r]?.[cell.c];
    if (!tile || tile.kind === 'empty' || tile.kind === 'acid') return;
    focusedRef.current = cell;
    onTileAction(cell.r, cell.c, 'invert');
  };

  const handleKeyDown = (e: React.KeyboardEvent<HTMLCanvasElement>) => {
    if (!interactive) return;
    if (['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', ' ', 'Enter'].includes(e.key)) {
      e.preventDefault();
    }
    const cur = focusedRef.current ?? { r: 0, c: level.sources[0]?.col ?? 0 };
    if (e.key === 'ArrowUp') focusedRef.current = { r: Math.max(0, cur.r - 1), c: cur.c };
    else if (e.key === 'ArrowDown') focusedRef.current = { r: Math.min(level.rows - 1, cur.r + 1), c: cur.c };
    else if (e.key === 'ArrowLeft') focusedRef.current = { r: cur.r, c: Math.max(0, cur.c - 1) };
    else if (e.key === 'ArrowRight') focusedRef.current = { r: cur.r, c: Math.min(level.cols - 1, cur.c + 1) };
    else if (e.key === ' ' || e.key === 'Enter') {
      const t = tiles[cur.r]?.[cur.c];
      if (t && t.kind !== 'empty' && t.kind !== 'acid') {
        onTileAction(cur.r, cur.c, toolMode === 'invert' ? 'invert' : 'cw');
      }
    } else if (e.key === 'f' || e.key === 'F') {
      const t = tiles[cur.r]?.[cur.c];
      if (t && t.kind !== 'empty' && t.kind !== 'acid') {
        onTileAction(cur.r, cur.c, 'invert');
      }
    }
  };

  return (
    <div
      ref={containerRef}
      className="relative h-full w-full overflow-hidden rounded-xl border border-slate-700/60 bg-[#071221] shadow-2xl"
    >
      <canvas
        ref={canvasRef}
        tabIndex={interactive ? 0 : -1}
        role="img"
        aria-label={`Pipe puzzle board for ${level.name}, ${level.cols} by ${level.rows} grid`}
        className={`block h-full w-full touch-manipulation focus-visible:outline-2 focus-visible:outline-amber-400 focus-visible:-outline-offset-2 ${
          interactive ? 'cursor-pointer' : 'cursor-default'
        }`}
        onPointerMove={handlePointerMove}
        onPointerLeave={() => { hoveredRef.current = null; }}
        onClick={handleClick}
        onContextMenu={handleContextMenu}
        onKeyDown={handleKeyDown}
      />
    </div>
  );
}
