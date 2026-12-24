import {
  ALL_DIRS,
  DIR_E,
  DIR_N,
  DIR_S,
  DIR_W,
  getCheckValveDirs,
  getDiverterPairs,
  getEffectiveRotation,
  getTileMask,
} from './pipeLogic';
import { getProceduralTextures, getThemePalette } from './textures';
import type {
  CellFluidState,
  Direction,
  FluidType,
  LevelBlueprint,
  SimulationResult,
  SurfaceTheme,
  TileState,
} from './types';

export interface TileAnimState {
  angle: number;
  targetAngle: number;
  angularVel: number;
  bounce: number;
  lockShake: number;
  flipAnim: number; // 1 -> 0 drives 3D scale-flip squeeze animation on invert!
  turbineAngle: number;
  turbineSpeed: number;
}

export interface Particle {
  x: number;
  y: number;
  vx: number;
  vy: number;
  life: number;
  maxLife: number;
  size: number;
  color: string;
  kind: 'droplet' | 'steam' | 'spark' | 'confetti' | 'acid';
  gravity: number;
}

export interface FloatingPopup {
  x: number;
  y: number;
  text: string;
  color: string;
  life: number;
  maxLife: number;
}

export interface BoardLayout {
  width: number;
  height: number;
  cellSize: number;
  gridX: number;
  gridY: number;
  gridW: number;
  gridH: number;
  topManifoldY: number;
  botManifoldY: number;
  manifoldH: number;
  reservoirTopY: number;
}

export interface RenderContextState {
  level: LevelBlueprint;
  tiles: TileState[][];
  sim: SimulationResult;
  anims: TileAnimState[][];
  particles: Particle[];
  popups: FloatingPopup[];
  hoveredCell: { r: number; c: number } | null;
  focusedCell: { r: number; c: number } | null;
  hintCell: { r: number; c: number; neededCw: number; needsInvert: boolean; startedAt: number } | null;
  theme: SurfaceTheme;
  timeSec: number;
  reducedMotion: boolean;
  valveAngles: number[];
  drainValveAngles: number[];
  waterFillProgress: number;
  victoryFlash: number;
  shakeX: number;
  shakeY: number;
  acidAlertFlash: number;
}

const FLUID_COLORS: Record<
  Exclude<CellFluidState, 'none'>,
  { core: string; edge: string; hi: string; bubble: string; glow: string }
> = {
  water: {
    core: '#38bdf8',
    edge: '#0369a1',
    hi: '#e0f2fe',
    bubble: 'rgba(224, 242, 254, 0.88)',
    glow: 'rgba(56, 189, 248, 0.45)',
  },
  amber: {
    core: '#fbbf24',
    edge: '#b45309',
    hi: '#fef3c7',
    bubble: 'rgba(254, 243, 199, 0.88)',
    glow: 'rgba(245, 158, 11, 0.45)',
  },
  mixed: {
    core: '#e879f9',
    edge: '#86198f',
    hi: '#fae8ff',
    bubble: 'rgba(250, 232, 255, 0.88)',
    glow: 'rgba(232, 121, 249, 0.55)',
  },
};

export function computeBoardLayout(
  width: number,
  height: number,
  rows: number,
  cols: number
): BoardLayout {
  const padX = Math.max(18, Math.min(48, width * 0.055));
  const topSpace = Math.max(46, Math.min(72, height * 0.1));
  const botSpace = Math.max(66, Math.min(100, height * 0.14));

  const availW = Math.max(160, width - padX * 2);
  const availH = Math.max(180, height - topSpace - botSpace);

  const cellSize = Math.floor(Math.min(availW / cols, availH / rows, 88));
  const gridW = cellSize * cols;
  const gridH = cellSize * rows;

  const gridX = Math.floor((width - gridW) / 2);
  const gridY = Math.floor(topSpace + (availH - gridH) / 2);
  const manifoldH = Math.max(18, Math.min(28, cellSize * 0.4));

  return {
    width,
    height,
    cellSize,
    gridX,
    gridY,
    gridW,
    gridH,
    topManifoldY: gridY - manifoldH * 0.72,
    botManifoldY: gridY + gridH + manifoldH * 0.72,
    manifoldH,
    reservoirTopY: gridY + gridH + manifoldH * 1.48,
  };
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  const rad = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + rad, y);
  ctx.arcTo(x + w, y, x + w, y + h, rad);
  ctx.arcTo(x + w, y + h, x, y + h, rad);
  ctx.arcTo(x, y + h, x, y, rad);
  ctx.arcTo(x, y, x + w, y, rad);
  ctx.closePath();
}

function drawFlange(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  length: number,
  thickness: number,
  horizontal: boolean,
  variant: 'brass' | 'iron' | 'copper' | 'emerald' | 'chrome' | 'titanium'
) {
  ctx.save();
  ctx.translate(x, y);
  if (!horizontal) ctx.rotate(Math.PI / 2);

  const grad = ctx.createLinearGradient(-length / 2, 0, length / 2, 0);
  if (variant === 'iron') {
    grad.addColorStop(0, '#0f172a');
    grad.addColorStop(0.28, '#475569');
    grad.addColorStop(0.5, '#64748b');
    grad.addColorStop(0.75, '#334155');
    grad.addColorStop(1, '#090d16');
  } else if (variant === 'titanium') {
    grad.addColorStop(0, '#1e293b');
    grad.addColorStop(0.24, '#64748b');
    grad.addColorStop(0.46, '#e2e8f0');
    grad.addColorStop(0.72, '#475569');
    grad.addColorStop(1, '#0f172a');
  } else if (variant === 'chrome') {
    grad.addColorStop(0, '#0369a1');
    grad.addColorStop(0.25, '#7dd3fc');
    grad.addColorStop(0.5, '#f0f9ff');
    grad.addColorStop(0.78, '#38bdf8');
    grad.addColorStop(1, '#0c4a6e');
  } else if (variant === 'copper') {
    grad.addColorStop(0, '#7c2d12');
    grad.addColorStop(0.25, '#fb923c');
    grad.addColorStop(0.5, '#fed7aa');
    grad.addColorStop(0.78, '#ea580c');
    grad.addColorStop(1, '#431407');
  } else if (variant === 'emerald') {
    grad.addColorStop(0, '#065f46');
    grad.addColorStop(0.3, '#34d399');
    grad.addColorStop(0.5, '#a7f3d0');
    grad.addColorStop(0.78, '#10b981');
    grad.addColorStop(1, '#064e3b');
  } else {
    grad.addColorStop(0, '#78350f');
    grad.addColorStop(0.24, '#f59e0b');
    grad.addColorStop(0.45, '#fef08a');
    grad.addColorStop(0.74, '#d97706');
    grad.addColorStop(1, '#451a03');
  }

  ctx.fillStyle = grad;
  drawRoundedRect(ctx, -length / 2, -thickness / 2, length, thickness, thickness * 0.34);
  ctx.fill();

  // Machined bevel specular
  ctx.strokeStyle = 'rgba(255,255,255,0.34)';
  ctx.lineWidth = 0.9;
  ctx.beginPath();
  ctx.moveTo(-length / 2 + 2, -thickness / 2 + 1);
  ctx.lineTo(length / 2 - 2, -thickness / 2 + 1);
  ctx.stroke();

  ctx.strokeStyle = 'rgba(0,0,0,0.48)';
  ctx.lineWidth = 1;
  ctx.beginPath();
  ctx.moveTo(-length / 2 + 2, thickness / 2 - 0.5);
  ctx.lineTo(length / 2 - 2, thickness / 2 - 0.5);
  ctx.stroke();

  const boltOffsets = variant === 'iron' || variant === 'titanium' ? [-0.36, -0.12, 0.12, 0.36] : [-0.32, 0.32];
  const boltR = Math.max(1.25, thickness * 0.22);
  for (const frac of boltOffsets) {
    const bx = frac * length;
    ctx.fillStyle = 'rgba(15,23,42,0.75)';
    ctx.beginPath();
    ctx.arc(bx, 0.5, boltR + 0.45, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = variant === 'iron' ? '#94a3b8' : variant === 'chrome' ? '#e0f2fe' : '#fef3c7';
    ctx.beginPath();
    ctx.arc(bx - 0.3, -0.25, boltR * 0.65, 0, Math.PI * 2);
    ctx.fill();
  }
  ctx.restore();
}

function drawSteelCylinder(
  ctx: CanvasRenderingContext2D,
  x1: number,
  y1: number,
  x2: number,
  y2: number,
  radius: number,
  style: 'steel' | 'iron' | 'titanium' = 'steel',
  metalPattern: CanvasPattern | null = null
) {
  const dx = x2 - x1;
  const dy = y2 - y1;
  const len = Math.hypot(dx, dy);
  if (len < 0.5) return;

  const nx = -dy / len;
  const ny = dx / len;
  const grad = ctx.createLinearGradient(
    x1 + nx * radius,
    y1 + ny * radius,
    x1 - nx * radius,
    y1 - ny * radius
  );

  if (style === 'iron') {
    grad.addColorStop(0, '#1e293b');
    grad.addColorStop(0.28, '#475569');
    grad.addColorStop(0.45, '#94a3b8');
    grad.addColorStop(0.76, '#334155');
    grad.addColorStop(1, '#0f172a');
  } else if (style === 'titanium') {
    grad.addColorStop(0, '#272f3d');
    grad.addColorStop(0.22, '#6b7a90');
    grad.addColorStop(0.39, '#e2e8f0');
    grad.addColorStop(0.62, '#475569');
    grad.addColorStop(0.88, '#1e293b');
    grad.addColorStop(1, '#0f141c');
  } else {
    grad.addColorStop(0, '#475569');
    grad.addColorStop(0.2, '#cbd5e1');
    grad.addColorStop(0.36, '#ffffff');
    grad.addColorStop(0.58, '#94a3b8');
    grad.addColorStop(0.84, '#475569');
    grad.addColorStop(1, '#1e293b');
  }

  ctx.save();
  ctx.lineCap = 'butt';
  ctx.lineWidth = radius * 2;
  ctx.strokeStyle = grad;
  ctx.beginPath();
  ctx.moveTo(x1, y1);
  ctx.lineTo(x2, y2);
  ctx.stroke();

  if (metalPattern) {
    ctx.globalAlpha = style === 'titanium' ? 0.36 : 0.28;
    ctx.strokeStyle = metalPattern;
    ctx.beginPath();
    ctx.moveTo(x1, y1);
    ctx.lineTo(x2, y2);
    ctx.stroke();
    ctx.globalAlpha = 1;
  }
  ctx.restore();
}

function drawFluidChannelSegment(
  ctx: CanvasRenderingContext2D,
  x1: number,
  y1: number,
  x2: number,
  y2: number,
  radius: number,
  fluid: CellFluidState,
  timeSec: number,
  phaseOffset: number,
  reducedMotion: boolean
) {
  ctx.save();
  ctx.lineCap = 'round';
  ctx.lineWidth = radius * 2;
  ctx.strokeStyle = 'rgba(5, 14, 26, 0.84)';
  ctx.beginPath();
  ctx.moveTo(x1, y1);
  ctx.lineTo(x2, y2);
  ctx.stroke();

  if (fluid !== 'none') {
    const fc = FLUID_COLORS[fluid];
    const grad = ctx.createLinearGradient(x1, y1 - radius, x1, y1 + radius);
    grad.addColorStop(0, fc.edge);
    grad.addColorStop(0.36, fc.core);
    grad.addColorStop(0.56, fc.hi);
    grad.addColorStop(0.84, fc.core);
    grad.addColorStop(1, fc.edge);

    ctx.shadowColor = fc.glow;
    ctx.shadowBlur = radius * 1.65;
    ctx.lineWidth = radius * 1.7;
    ctx.strokeStyle = grad;
    ctx.beginPath();
    ctx.moveTo(x1, y1);
    ctx.lineTo(x2, y2);
    ctx.stroke();
    ctx.shadowBlur = 0;

    if (!reducedMotion) {
      ctx.strokeStyle = fc.bubble;
      ctx.lineWidth = Math.max(1.5, radius * 0.54);
      ctx.setLineDash([radius * 1.2, radius * 2.1]);
      ctx.lineDashOffset = -(timeSec * 38 + phaseOffset * 11);
      ctx.beginPath();
      ctx.moveTo(x1, y1);
      ctx.lineTo(x2, y2);
      ctx.stroke();
      ctx.setLineDash([]);
    }
  }

  // Dual specular glass reflection
  ctx.strokeStyle = 'rgba(255,255,255,0.34)';
  ctx.lineWidth = Math.max(1, radius * 0.34);
  ctx.beginPath();
  ctx.moveTo(x1 - radius * 0.14, y1 - radius * 0.44);
  ctx.lineTo(x2 - radius * 0.14, y2 - radius * 0.44);
  ctx.stroke();
  ctx.restore();
}

/**
 * Draws a glowing, bubbling, steaming Corrosive Acid Vat hazard cell (no placement!)
 */
function drawAcidVat(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  cellSize: number,
  r: number,
  c: number,
  timeSec: number,
  reducedMotion: boolean,
  hazardPattern: CanvasPattern | null
) {
  const pad = Math.max(3, cellSize * 0.06);
  const wx = x + pad;
  const wy = y + pad;
  const ww = cellSize - pad * 2;
  const wh = cellSize - pad * 2;
  const rad = Math.max(7, cellSize * 0.16);

  ctx.save();

  // Outer drop glow of toxic vat
  ctx.shadowColor = 'rgba(132, 204, 22, 0.42)';
  ctx.shadowBlur = 12;
  drawRoundedRect(ctx, wx, wy, ww, wh, rad);
  ctx.fillStyle = hazardPattern ?? '#1c1917';
  ctx.fill();
  ctx.shadowBlur = 0;

  // Rim bevel highlight
  ctx.strokeStyle = 'rgba(217, 249, 157, 0.52)';
  ctx.lineWidth = 1.4;
  drawRoundedRect(ctx, wx, wy, ww, wh, rad);
  ctx.stroke();

  // Inner recessed acid basin
  const rim = Math.max(4.5, cellSize * 0.1);
  const ix = wx + rim;
  const iy = wy + rim;
  const iw = ww - rim * 2;
  const ih = wh - rim * 2;

  const acidPulse = reducedMotion ? 0 : Math.sin(timeSec * 3.1 + r * 1.7 + c * 2.3) * 0.08;
  const aGrad = ctx.createRadialGradient(
    ix + iw * 0.45,
    iy + ih * 0.42,
    iw * 0.06,
    ix + iw * 0.5,
    iy + ih * 0.5,
    iw * 0.72
  );
  aGrad.addColorStop(0, '#ecfccb');
  aGrad.addColorStop(0.28 + acidPulse * 0.3, '#a3e635');
  aGrad.addColorStop(0.68, '#4d7c0f');
  aGrad.addColorStop(1, '#1a2e05');

  drawRoundedRect(ctx, ix, iy, iw, ih, Math.max(4, rad * 0.6));
  ctx.fillStyle = aGrad;
  ctx.fill();

  // Clip bubbling caustic details inside vat basin
  ctx.save();
  drawRoundedRect(ctx, ix, iy, iw, ih, Math.max(4, rad * 0.6));
  ctx.clip();

  // Etched subtle hazard triangle emblem submerged under acid
  const cx = ix + iw / 2;
  const cy = iy + ih / 2;
  const tr = iw * 0.28;
  ctx.strokeStyle = 'rgba(26, 46, 5, 0.55)';
  ctx.lineWidth = 2.2;
  ctx.beginPath();
  ctx.moveTo(cx, cy - tr * 0.9);
  ctx.lineTo(cx + tr, cy + tr * 0.75);
  ctx.lineTo(cx - tr, cy + tr * 0.75);
  ctx.closePath();
  ctx.stroke();
  ctx.fillStyle = 'rgba(26, 46, 5, 0.6)';
  ctx.font = `800 ${Math.max(9, Math.round(tr * 1.1))}px "Outfit", sans-serif`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('!', cx, cy + tr * 0.22);

  // Rising caustic bubbles
  for (let i = 0; i < 4; i++) {
    const phase = (timeSec * (0.7 + i * 0.18) + r * 1.9 + c * 3.1 + i * 0.61) % 1;
    const bx = ix + iw * (0.2 + ((i * 0.27 + (r + c) * 0.11) % 0.62));
    const by = iy + ih * (0.85 - phase * 0.68);
    const br = (2 + (i % 2) * 1.4) * Math.sin(phase * Math.PI);
    if (br > 0.4) {
      ctx.fillStyle = 'rgba(236, 252, 203, 0.72)';
      ctx.beginPath();
      ctx.arc(bx, by, br, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.85)';
      ctx.lineWidth = 0.7;
      ctx.stroke();
    }
  }
  ctx.restore();

  // Inner basin top shadow rim for recessed 3D depth
  ctx.strokeStyle = 'rgba(0,0,0,0.55)';
  ctx.lineWidth = 2;
  drawRoundedRect(ctx, ix, iy, iw, ih, Math.max(4, rad * 0.6));
  ctx.stroke();

  ctx.restore();
}

function drawHandwheelValve(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  radius: number,
  angle: number,
  fluid: FluidType,
  connected: boolean,
  wrongFluid: boolean,
  decoy: boolean
) {
  ctx.save();
  ctx.translate(x, y);
  ctx.fillStyle = 'rgba(0,0,0,0.5)';
  ctx.beginPath();
  ctx.arc(2, 3, radius * 1.04, 0, Math.PI * 2);
  ctx.fill();

  if (decoy) {
    const capGrad = ctx.createRadialGradient(-radius * 0.3, -radius * 0.3, 1, 0, 0, radius);
    capGrad.addColorStop(0, '#64748b');
    capGrad.addColorStop(0.65, '#334155');
    capGrad.addColorStop(1, '#0f172a');
    ctx.fillStyle = capGrad;
    ctx.beginPath();
    ctx.arc(0, 0, radius * 0.92, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = '#94a3b8';
    ctx.lineWidth = 1.5;
    ctx.stroke();
    ctx.strokeStyle = '#0f172a';
    ctx.lineWidth = 2.6;
    ctx.beginPath();
    ctx.moveTo(-radius * 0.45, -radius * 0.45);
    ctx.lineTo(radius * 0.45, radius * 0.45);
    ctx.moveTo(radius * 0.45, -radius * 0.45);
    ctx.lineTo(-radius * 0.45, radius * 0.45);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (connected) {
    ctx.strokeStyle = fluid === 'amber' ? 'rgba(251,191,36,0.85)' : 'rgba(52,211,153,0.9)';
    ctx.lineWidth = 2.8;
    ctx.beginPath();
    ctx.arc(0, 0, radius * 1.24, 0, Math.PI * 2);
    ctx.stroke();
  } else if (wrongFluid) {
    ctx.strokeStyle = 'rgba(244,63,94,0.95)';
    ctx.lineWidth = 3;
    ctx.beginPath();
    ctx.arc(0, 0, radius * 1.24, 0, Math.PI * 2);
    ctx.stroke();
  }

  ctx.rotate(angle);
  const rimOuter = fluid === 'amber' ? '#b45309' : '#991b1b';
  const rimMid = fluid === 'amber' ? '#f59e0b' : '#ef4444';
  const rimHi = fluid === 'amber' ? '#fef08a' : '#fca5a5';

  ctx.strokeStyle = rimOuter;
  ctx.lineWidth = Math.max(2.6, radius * 0.28);
  ctx.lineCap = 'round';
  for (let i = 0; i < 6; i++) {
    const a = (i * Math.PI) / 3;
    ctx.beginPath();
    ctx.moveTo(0, 0);
    ctx.lineTo(Math.cos(a) * radius * 0.85, Math.sin(a) * radius * 0.85);
    ctx.stroke();
  }
  ctx.strokeStyle = rimMid;
  ctx.lineWidth = Math.max(1.4, radius * 0.14);
  for (let i = 0; i < 6; i++) {
    const a = (i * Math.PI) / 3;
    ctx.beginPath();
    ctx.moveTo(0, 0);
    ctx.lineTo(Math.cos(a) * radius * 0.82, Math.sin(a) * radius * 0.82);
    ctx.stroke();
  }

  ctx.lineWidth = Math.max(3.6, radius * 0.34);
  ctx.strokeStyle = rimOuter;
  ctx.beginPath();
  ctx.arc(0, 0, radius * 0.88, 0, Math.PI * 2);
  ctx.stroke();

  ctx.lineWidth = Math.max(1.8, radius * 0.18);
  ctx.strokeStyle = rimMid;
  ctx.beginPath();
  ctx.arc(0, 0, radius * 0.9, 0, Math.PI * 2);
  ctx.stroke();

  ctx.strokeStyle = rimHi;
  ctx.lineWidth = 1.25;
  ctx.beginPath();
  ctx.arc(0, 0, radius * 0.91, -Math.PI * 0.82, -Math.PI * 0.26);
  ctx.stroke();

  ctx.fillStyle = '#d97706';
  ctx.beginPath();
  ctx.arc(0, 0, radius * 0.32, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = '#fef08a';
  ctx.beginPath();
  ctx.arc(-radius * 0.08, -radius * 0.08, radius * 0.14, 0, Math.PI * 2);
  ctx.fill();
  ctx.restore();
}

function drawManifolds(
  ctx: CanvasRenderingContext2D,
  layout: BoardLayout,
  state: RenderContextState,
  metalPattern: CanvasPattern | null
) {
  const { width, gridX, cellSize, topManifoldY, botManifoldY, manifoldH, gridY, gridH } = layout;
  const { level, sim, valveAngles, drainValveAngles, timeSec, reducedMotion } = state;

  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.55)';
  ctx.shadowBlur = 16;
  ctx.shadowOffsetY = 6;
  drawSteelCylinder(ctx, 0, topManifoldY, width, topManifoldY, manifoldH * 0.56, 'steel', metalPattern);
  ctx.restore();

  if (level.sources.length > 0) {
    const fc = FLUID_COLORS[level.sources[0].fluid];
    ctx.save();
    ctx.fillStyle = 'rgba(7, 17, 30, 0.58)';
    ctx.fillRect(0, topManifoldY - 2.5, width, 5);
    ctx.fillStyle = fc.core;
    ctx.globalAlpha = 0.7;
    ctx.fillRect(0, topManifoldY - 1.6, width, 3.2);
    ctx.restore();
  }

  const leftCollarX = Math.max(20, gridX - cellSize * 0.18);
  const rightCollarX = Math.min(width - 20, gridX + layout.gridW + cellSize * 0.18);
  drawFlange(ctx, leftCollarX, topManifoldY, 10, manifoldH * 1.48, false, 'brass');
  drawFlange(ctx, rightCollarX, topManifoldY, 10, manifoldH * 1.48, false, 'brass');

  level.sources.forEach((src, i) => {
    const cx = gridX + (src.col + 0.5) * cellSize;
    const connected = sim.sourceConnected[i];
    const pipeR = cellSize * 0.22;

    drawSteelCylinder(ctx, cx, topManifoldY, cx, gridY + 2, pipeR, 'steel', metalPattern);
    drawFluidChannelSegment(
      ctx, cx, topManifoldY + manifoldH * 0.2, cx, gridY + 1, pipeR * 0.34,
      connected ? src.fluid : 'none', timeSec, 0, reducedMotion
    );
    drawFlange(ctx, cx, gridY - 2, pipeR * 2.55, Math.max(6, cellSize * 0.12), true, 'brass');
    drawHandwheelValve(ctx, cx, topManifoldY, manifoldH * 0.72, valveAngles[i] ?? 0, src.fluid, connected, false, false);
  });

  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.55)';
  ctx.shadowBlur = 16;
  ctx.shadowOffsetY = 6;
  drawSteelCylinder(ctx, 0, botManifoldY, width, botManifoldY, manifoldH * 0.56, 'steel', metalPattern);
  ctx.restore();

  drawFlange(ctx, leftCollarX, botManifoldY, 10, manifoldH * 1.48, false, 'brass');
  drawFlange(ctx, rightCollarX, botManifoldY, 10, manifoldH * 1.48, false, 'brass');

  sim.drainStatus.forEach((ds, i) => {
    const cx = gridX + (ds.col + 0.5) * cellSize;
    const pipeR = cellSize * 0.22;

    if (!ds.decoy) {
      drawSteelCylinder(ctx, cx, gridY + gridH - 2, cx, botManifoldY, pipeR, 'steel', metalPattern);
      drawFluidChannelSegment(
        ctx, cx, gridY + gridH - 1, cx, botManifoldY - manifoldH * 0.18, pipeR * 0.34,
        ds.connected ? ds.fluid : ds.wrongFluid ? 'mixed' : 'none',
        timeSec, sim.maxDist, reducedMotion
      );
      drawFlange(ctx, cx, gridY + gridH + 2, pipeR * 2.55, Math.max(6, cellSize * 0.12), true, ds.connected ? 'emerald' : 'brass');
    }

    drawSteelCylinder(ctx, cx, botManifoldY, cx, botManifoldY + manifoldH * 0.72, pipeR * 0.9, 'steel', metalPattern);
    drawFlange(ctx, cx, botManifoldY + manifoldH * 0.68, pipeR * 2.25, Math.max(5, cellSize * 0.095), true, ds.connected ? 'emerald' : 'brass');

    if (ds.connected && !ds.decoy) {
      const fc = FLUID_COLORS[ds.fluid];
      const streamTop = botManifoldY + manifoldH * 0.74;
      const streamW = pipeR * (1.12 + Math.sin(timeSec * 15 + i) * 0.12);
      const sGrad = ctx.createLinearGradient(cx - streamW, 0, cx + streamW, 0);
      sGrad.addColorStop(0, fc.edge);
      sGrad.addColorStop(0.5, fc.hi);
      sGrad.addColorStop(1, fc.edge);
      ctx.save();
      ctx.fillStyle = sGrad;
      ctx.globalAlpha = 0.88;
      ctx.fillRect(cx - streamW / 2, streamTop, streamW, layout.height - streamTop);
      ctx.restore();
    }

    drawHandwheelValve(ctx, cx, botManifoldY, manifoldH * 0.72, drainValveAngles[i] ?? 0, ds.fluid, ds.connected, ds.wrongFluid, Boolean(ds.decoy));

    if (!ds.decoy && level.sources.some((s) => s.fluid === 'amber')) {
      ctx.save();
      ctx.font = `700 ${Math.max(9, Math.round(cellSize * 0.16))}px "JetBrains Mono", monospace`;
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillStyle = ds.connected ? '#6ee7b7' : ds.fluid === 'amber' ? '#fde68a' : '#bae6fd';
      ctx.fillText(ds.fluid === 'amber' ? 'OIL' : 'H2O', cx, botManifoldY + manifoldH * 1.16);
      ctx.restore();
    }
  });
}

function drawDiverterTile(
  ctx: CanvasRenderingContext2D,
  tile: TileState,
  info: { fluid: CellFluidState; ewFluid?: CellFluidState; dist: number; corroding?: boolean },
  anim: TileAnimState,
  cx: number,
  cy: number,
  cellSize: number,
  timeSec: number,
  reducedMotion: boolean,
  metalPattern: CanvasPattern | null
) {
  const half = cellSize / 2;
  const pipeR = cellSize * 0.21;
  const glassR = pipeR * 0.34;
  const flangeLen = pipeR * 2.45;
  const flangeThick = Math.max(6, cellSize * 0.12);
  const flangePos = half - flangeThick * 0.56;
  const pairs = getDiverterPairs(Boolean(tile.inverted));
  const flipScale = Math.cos(anim.flipAnim * Math.PI); // smoothly squeezes through 0 on invert!

  ctx.save();
  ctx.translate(cx, cy);
  ctx.scale(Math.abs(flipScale) * 0.92 + 0.08, 1 + anim.bounce * 0.07);

  // Subtle shadow
  ctx.save();
  ctx.fillStyle = 'rgba(0,0,0,0.44)';
  ctx.beginPath();
  ctx.arc(3, 5, cellSize * 0.43, 0, Math.PI * 2);
  ctx.fill();
  ctx.restore();

  // Four connecting stubs
  const mat: 'steel' | 'titanium' = tile.reinforced ? 'titanium' : 'steel';
  drawSteelCylinder(ctx, 0, -half, 0, half, pipeR, mat, metalPattern);
  drawSteelCylinder(ctx, -half, 0, half, 0, pipeR, mat, metalPattern);

  // Central machined circular housing
  const hr = cellSize * 0.41;
  const hGrad = ctx.createRadialGradient(-hr * 0.3, -hr * 0.3, 2, 0, 0, hr);
  hGrad.addColorStop(0, '#f0f9ff');
  hGrad.addColorStop(0.45, '#64748b');
  hGrad.addColorStop(1, '#1e293b');
  ctx.fillStyle = hGrad;
  ctx.beginPath();
  ctx.arc(0, 0, hr, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = '#7dd3fc';
  ctx.lineWidth = 2;
  ctx.stroke();

  // Inner dark recessed cavity
  ctx.fillStyle = '#071220';
  ctx.beginPath();
  ctx.arc(0, 0, hr * 0.84, 0, Math.PI * 2);
  ctx.fill();

  const dirPoint = (d: Direction): [number, number] =>
    d === DIR_N ? [0, -half] : d === DIR_S ? [0, half] : d === DIR_E ? [half, 0] : [-half, 0];

  const drawArcChannel = (pair: [Direction, Direction], fluid: CellFluidState) => {
    const [p1, p2] = pair;
    const [x1, y1] = dirPoint(p1);
    const [x2, y2] = dirPoint(p2);

    ctx.save();
    ctx.lineCap = 'round';
    // Steel curved channel
    ctx.strokeStyle = fluid !== 'none' ? FLUID_COLORS[fluid].core : 'rgba(100,116,139,0.45)';
    ctx.lineWidth = glassR * 2.1;
    if (fluid !== 'none') {
      ctx.shadowColor = FLUID_COLORS[fluid].glow;
      ctx.shadowBlur = 10;
    }
    ctx.beginPath();
    ctx.moveTo(x1 * 0.78, y1 * 0.78);
    ctx.quadraticCurveTo(0, 0, x2 * 0.78, y2 * 0.78);
    ctx.stroke();
    ctx.shadowBlur = 0;

    if (fluid !== 'none' && !reducedMotion) {
      ctx.strokeStyle = FLUID_COLORS[fluid].hi;
      ctx.lineWidth = Math.max(1.4, glassR * 0.52);
      ctx.setLineDash([4, 7]);
      ctx.lineDashOffset = -timeSec * 30;
      ctx.beginPath();
      ctx.moveTo(x1 * 0.78, y1 * 0.78);
      ctx.quadraticCurveTo(0, 0, x2 * 0.78, y2 * 0.78);
      ctx.stroke();
      ctx.setLineDash([]);
    }
    ctx.restore();
  };

  drawArcChannel(pairs.a, info.fluid);
  drawArcChannel(pairs.b, info.ewFluid ?? 'none');

  // Bold metallic diagonal baffle wall dividing the two channels!
  ctx.save();
  ctx.rotate(tile.inverted ? Math.PI / 4 : -Math.PI / 4);
  const bw = hr * 1.56;
  const bh = Math.max(5, cellSize * 0.09);
  const bGrad = ctx.createLinearGradient(0, -bh / 2, 0, bh / 2);
  bGrad.addColorStop(0, '#f0f9ff');
  bGrad.addColorStop(0.5, '#38bdf8');
  bGrad.addColorStop(1, '#0c4a6e');
  ctx.fillStyle = bGrad;
  drawRoundedRect(ctx, -bw / 2, -bh / 2, bw, bh, bh / 2);
  ctx.fill();
  ctx.restore();

  // Chrome flip badge center cap
  ctx.fillStyle = '#0c4a6e';
  ctx.beginPath();
  ctx.arc(0, 0, cellSize * 0.125, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = '#bae6fd';
  ctx.lineWidth = 1.4;
  ctx.stroke();
  ctx.fillStyle = '#e0f2fe';
  ctx.font = `700 ${Math.max(8, Math.round(cellSize * 0.15))}px "JetBrains Mono", monospace`;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText('⇄', 0, 0.5);

  const fv: 'chrome' | 'titanium' = tile.reinforced ? 'titanium' : 'chrome';
  drawFlange(ctx, 0, -flangePos, flangeLen, flangeThick, true, fv);
  drawFlange(ctx, 0, flangePos, flangeLen, flangeThick, true, fv);
  drawFlange(ctx, flangePos, 0, flangeLen, flangeThick, false, fv);
  drawFlange(ctx, -flangePos, 0, flangeLen, flangeThick, false, fv);
  ctx.restore();
}

function drawPipeTile(
  ctx: CanvasRenderingContext2D,
  tile: TileState,
  flow: {
    fluid: CellFluidState;
    ewFluid?: CellFluidState;
    blockedBackflow?: boolean;
    isTurbinePowered?: boolean;
    corroding?: boolean;
  },
  anim: TileAnimState,
  cx: number,
  cy: number,
  cellSize: number,
  timeSec: number,
  reducedMotion: boolean,
  metalPattern: CanvasPattern | null,
  fluidDist: number
) {
  if (tile.kind === 'diverter') {
    drawDiverterTile(ctx, tile, { ...flow, dist: fluidDist }, anim, cx, cy, cellSize, timeSec, reducedMotion, metalPattern);
    return;
  }

  const half = cellSize / 2;
  const pipeR = cellSize * 0.22;
  const glassR = pipeR * 0.34;
  const flangeLen = pipeR * 2.55;
  const flangeThick = Math.max(6, cellSize * 0.125);
  const flangePos = half - flangeThick * 0.56;
  const isLocked = Boolean(tile.locked && tile.kind !== 'bridge');
  const isCoupled = tile.coupledGroup !== undefined;
  const isFlipper = tile.kind === 'flipper';
  const matStyle: 'steel' | 'iron' | 'titanium' = isLocked
    ? 'iron'
    : tile.reinforced
      ? 'titanium'
      : 'steel';
  const flangeVariant: 'brass' | 'iron' | 'copper' | 'chrome' | 'titanium' = isLocked
    ? 'iron'
    : isCoupled
      ? 'copper'
      : isFlipper
        ? 'chrome'
        : tile.reinforced
          ? 'titanium'
          : 'brass';

  const scale = 1 + anim.bounce * 0.08;
  const flipScaleX = isFlipper ? Math.abs(Math.cos(anim.flipAnim * Math.PI)) * 0.9 + 0.1 : 1;
  const shakeX = anim.lockShake > 0.01 ? Math.sin(timeSec * 65) * anim.lockShake * 3.5 : 0;

  if (tile.kind === 'bridge') {
    ctx.save();
    ctx.translate(cx + shakeX, cy);
    ctx.save();
    ctx.translate(3, 5);
    ctx.fillStyle = 'rgba(0,0,0,0.44)';
    ctx.fillRect(-half, -pipeR, cellSize, pipeR * 2);
    ctx.restore();

    drawSteelCylinder(ctx, -half, 0, half, 0, pipeR * 0.94, 'iron', metalPattern);
    drawFluidChannelSegment(ctx, -half, 0, half, 0, glassR * 0.92, flow.ewFluid ?? 'none', timeSec, fluidDist, reducedMotion);
    drawFlange(ctx, -flangePos, 0, flangeLen * 0.92, flangeThick * 0.9, false, 'iron');
    drawFlange(ctx, flangePos, 0, flangeLen * 0.92, flangeThick * 0.9, false, 'iron');

    ctx.fillStyle = 'rgba(2, 6, 18, 0.6)';
    ctx.fillRect(-pipeR * 1.38, -pipeR * 1.05, pipeR * 2.76, pipeR * 2.1);

    drawSteelCylinder(ctx, 0, -half, 0, half, pipeR * 1.08, tile.reinforced ? 'titanium' : 'steel', metalPattern);
    drawFluidChannelSegment(ctx, 0, -half, 0, half, glassR * 1.02, flow.fluid, timeSec, fluidDist, reducedMotion);
    drawFlange(ctx, 0, -flangePos, flangeLen * 1.04, flangeThick, true, tile.reinforced ? 'titanium' : 'brass');
    drawFlange(ctx, 0, flangePos, flangeLen * 1.04, flangeThick, true, tile.reinforced ? 'titanium' : 'brass');

    ctx.fillStyle = '#0f172a';
    for (const bx of [-pipeR * 0.95, pipeR * 0.95]) {
      for (const by of [-pipeR * 0.72, pipeR * 0.72]) {
        ctx.beginPath();
        ctx.arc(bx, by, 2.2, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#e2e8f0';
        ctx.beginPath();
        ctx.arc(bx - 0.5, by - 0.5, 1, 0, Math.PI * 2);
        ctx.fill();
        ctx.fillStyle = '#0f172a';
      }
    }
    ctx.restore();
    return;
  }

  const effRot = getEffectiveRotation(tile);
  const solvedMask = getTileMask(tile, tile.rot, tile.inverted);
  const visualAngleOffset = isFlipper ? 0 : anim.angle - anim.targetAngle;

  ctx.save();
  ctx.translate(cx + shakeX, cy);

  // Subtle diagonal chrome flip rail beneath flipper elbows
  if (isFlipper) {
    ctx.save();
    const diag = tile.rot % 2 === 0 ? -Math.PI / 4 : Math.PI / 4;
    ctx.rotate(diag);
    ctx.strokeStyle = 'rgba(125, 211, 252, 0.34)';
    ctx.lineWidth = 4;
    ctx.lineCap = 'round';
    ctx.beginPath();
    ctx.moveTo(-cellSize * 0.42, 0);
    ctx.lineTo(cellSize * 0.42, 0);
    ctx.stroke();
    ctx.restore();
  }

  ctx.scale(scale * flipScaleX, scale);

  // Ambient cast shadow locked to top-left studio lighting
  ctx.save();
  ctx.translate(3.5, 5.5);
  ctx.rotate(visualAngleOffset);
  ctx.strokeStyle = 'rgba(2, 8, 20, 0.46)';
  ctx.lineWidth = pipeR * 2.04;
  ctx.lineCap = 'round';
  ctx.lineJoin = 'round';
  for (const d of ALL_DIRS) {
    if ((solvedMask & d) === 0) continue;
    const ex = d === DIR_E ? half : d === DIR_W ? -half : 0;
    const ey = d === DIR_S ? half : d === DIR_N ? -half : 0;
    ctx.beginPath();
    ctx.moveTo(0, 0);
    ctx.lineTo(ex, ey);
    ctx.stroke();
  }
  ctx.restore();

  ctx.rotate(visualAngleOffset);

  const arms: Array<{ dir: Direction; ex: number; ey: number }> = [];
  for (const d of ALL_DIRS) {
    if ((solvedMask & d) === 0) continue;
    arms.push({
      dir: d,
      ex: d === DIR_E ? half : d === DIR_W ? -half : 0,
      ey: d === DIR_S ? half : d === DIR_N ? -half : 0,
    });
  }

  if (arms.length >= 2) {
    const hubGrad = ctx.createRadialGradient(-pipeR * 0.35, -pipeR * 0.35, 1, 0, 0, pipeR * 1.15);
    if (isLocked) {
      hubGrad.addColorStop(0, '#94a3b8');
      hubGrad.addColorStop(0.55, '#475569');
      hubGrad.addColorStop(1, '#1e293b');
    } else if (tile.reinforced) {
      hubGrad.addColorStop(0, '#e2e8f0');
      hubGrad.addColorStop(0.45, '#475569');
      hubGrad.addColorStop(1, '#0f172a');
    } else {
      hubGrad.addColorStop(0, '#ffffff');
      hubGrad.addColorStop(0.45, '#94a3b8');
      hubGrad.addColorStop(1, '#334155');
    }
    ctx.fillStyle = hubGrad;
    ctx.beginPath();
    ctx.arc(0, 0, pipeR * 1.02, 0, Math.PI * 2);
    ctx.fill();
  }

  for (const arm of arms) {
    drawSteelCylinder(ctx, 0, 0, arm.ex, arm.ey, pipeR, matStyle, metalPattern);
  }
  for (const arm of arms) {
    drawFluidChannelSegment(ctx, 0, 0, arm.ex, arm.ey, glassR, flow.fluid, timeSec, fluidDist, reducedMotion);
  }

  // Acid corrosion scorch ring when actively corroded!
  if (flow.corroding) {
    ctx.save();
    ctx.strokeStyle = 'rgba(163, 230, 53, 0.85)';
    ctx.lineWidth = 3;
    ctx.setLineDash([4, 3]);
    ctx.beginPath();
    ctx.arc(0, 0, pipeR * 1.25, 0, Math.PI * 2);
    ctx.stroke();
    ctx.setLineDash([]);
    ctx.restore();
  }

  if (tile.kind === 'cross') {
    ctx.strokeStyle = 'rgba(15, 23, 42, 0.58)';
    ctx.lineWidth = 2.2;
    ctx.beginPath();
    ctx.moveTo(-pipeR * 0.78, -pipeR * 0.78);
    ctx.lineTo(pipeR * 0.78, pipeR * 0.78);
    ctx.moveTo(pipeR * 0.78, -pipeR * 0.78);
    ctx.lineTo(-pipeR * 0.78, pipeR * 0.78);
    ctx.stroke();
    ctx.fillStyle = flow.fluid !== 'none' ? FLUID_COLORS[flow.fluid].core : '#475569';
    ctx.beginPath();
    ctx.arc(0, 0, glassR * 1.25, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = 'rgba(255,255,255,0.5)';
    ctx.lineWidth = 1;
    ctx.stroke();
  }

  if (isFlipper) {
    // Chrome diagonal invert emblem right on the elbow hub
    ctx.fillStyle = '#0c4a6e';
    ctx.beginPath();
    ctx.arc(0, 0, pipeR * 0.6, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = '#7dd3fc';
    ctx.lineWidth = 1.4;
    ctx.stroke();
    ctx.fillStyle = '#e0f2fe';
    ctx.font = `700 ${Math.max(8, Math.round(cellSize * 0.16))}px "JetBrains Mono", monospace`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText('⇄', 0, 0.5);
  }

  if (tile.kind === 'turbine') {
    const housingR = pipeR * 1.46;
    const powered = Boolean(flow.isTurbinePowered);
    const ringGrad = ctx.createRadialGradient(-housingR * 0.3, -housingR * 0.3, 2, 0, 0, housingR);
    ringGrad.addColorStop(0, '#fef08a');
    ringGrad.addColorStop(0.5, '#d97706');
    ringGrad.addColorStop(1, '#78350f');
    ctx.fillStyle = ringGrad;
    ctx.beginPath();
    ctx.arc(0, 0, housingR, 0, Math.PI * 2);
    ctx.fill();

    ctx.fillStyle = powered ? (flow.fluid === 'amber' ? '#78350f' : '#083344') : '#0f172a';
    ctx.beginPath();
    ctx.arc(0, 0, housingR * 0.76, 0, Math.PI * 2);
    ctx.fill();

    if (powered) {
      const fc = FLUID_COLORS[flow.fluid === 'none' ? 'water' : flow.fluid];
      ctx.save();
      ctx.shadowColor = fc.glow;
      ctx.shadowBlur = 14;
      ctx.strokeStyle = fc.core;
      ctx.lineWidth = 2.4;
      ctx.beginPath();
      ctx.arc(0, 0, housingR * 0.72, 0, Math.PI * 2);
      ctx.stroke();
      ctx.restore();
    }

    ctx.save();
    ctx.rotate(anim.turbineAngle);
    for (let i = 0; i < 6; i++) {
      ctx.rotate(Math.PI / 3);
      ctx.fillStyle = powered ? '#fde68a' : '#b45309';
      ctx.beginPath();
      ctx.moveTo(0, -1.8);
      ctx.lineTo(housingR * 0.68, -3.2);
      ctx.lineTo(housingR * 0.68, 2.2);
      ctx.lineTo(0, 1.8);
      ctx.closePath();
      ctx.fill();
    }
    ctx.fillStyle = powered ? '#34d399' : '#f59e0b';
    ctx.beginPath();
    ctx.arc(0, 0, housingR * 0.24, 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();

    ctx.strokeStyle = 'rgba(255,255,255,0.48)';
    ctx.lineWidth = 1.6;
    ctx.beginPath();
    ctx.arc(0, 0, housingR * 0.64, -Math.PI * 0.85, -Math.PI * 0.35);
    ctx.stroke();
  }

  if (tile.kind === 'check') {
    const { outDir } = getCheckValveDirs(effRot, Boolean(tile.inverted));
    const arrowAngle =
      outDir === DIR_N ? -Math.PI / 2 : outDir === DIR_E ? 0 : outDir === DIR_S ? Math.PI / 2 : Math.PI;
    ctx.save();
    ctx.rotate(arrowAngle);
    const boxW = pipeR * 2.18;
    const boxH = pipeR * 2.48;
    const bodyGrad = ctx.createLinearGradient(0, -boxH / 2, 0, boxH / 2);
    if (tile.invertible) {
      bodyGrad.addColorStop(0, '#bae6fd');
      bodyGrad.addColorStop(0.5, '#0284c7');
      bodyGrad.addColorStop(1, '#0c4a6e');
    } else {
      bodyGrad.addColorStop(0, '#fef08a');
      bodyGrad.addColorStop(0.5, '#d97706');
      bodyGrad.addColorStop(1, '#78350f');
    }
    ctx.fillStyle = bodyGrad;
    drawRoundedRect(ctx, -boxW / 2, -boxH / 2, boxW, boxH, 5);
    ctx.fill();

    ctx.fillStyle = flow.blockedBackflow ? '#450a0a' : '#0f172a';
    drawRoundedRect(ctx, -boxW * 0.38, -boxH * 0.36, boxW * 0.76, boxH * 0.72, 3);
    ctx.fill();

    ctx.fillStyle = flow.blockedBackflow ? '#fb7185' : flow.fluid !== 'none' ? '#6ee7b7' : '#fef3c7';
    ctx.beginPath();
    ctx.moveTo(boxW * 0.25, 0);
    ctx.lineTo(-boxW * 0.16, -boxH * 0.23);
    ctx.lineTo(-boxW * 0.05, 0);
    ctx.lineTo(-boxW * 0.16, boxH * 0.23);
    ctx.closePath();
    ctx.fill();

    if (flow.blockedBackflow) {
      ctx.strokeStyle = '#ef4444';
      ctx.lineWidth = 2.8;
      ctx.beginPath();
      ctx.moveTo(boxW * 0.28, -boxH * 0.26);
      ctx.lineTo(boxW * 0.28, boxH * 0.26);
      ctx.stroke();
    }
    ctx.restore();
  }

  if (isCoupled) {
    const gr = pipeR * 1.15;
    ctx.save();
    ctx.strokeStyle = '#fb923c';
    ctx.lineWidth = 2;
    ctx.beginPath();
    for (let i = 0; i < 10; i++) {
      const a = (i * Math.PI * 2) / 10;
      ctx.moveTo(Math.cos(a) * gr * 0.88, Math.sin(a) * gr * 0.88);
      ctx.lineTo(Math.cos(a) * gr * 1.12, Math.sin(a) * gr * 1.12);
    }
    ctx.stroke();
    ctx.fillStyle = '#7c2d12';
    ctx.beginPath();
    ctx.arc(0, 0, gr * 0.56, 0, Math.PI * 2);
    ctx.fill();
    ctx.strokeStyle = '#fed7aa';
    ctx.lineWidth = 1.2;
    ctx.stroke();
    ctx.fillStyle = '#ffedd5';
    ctx.font = `700 ${Math.max(9, Math.round(cellSize * 0.17))}px "JetBrains Mono", monospace`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(String(tile.coupledGroup), 0, 0.5);
    ctx.restore();
  }

  if (isLocked && tile.kind !== 'turbine' && tile.kind !== 'check') {
    ctx.fillStyle = '#0f172a';
    ctx.beginPath();
    ctx.arc(0, 0, pipeR * 0.34, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = '#94a3b8';
    ctx.beginPath();
    ctx.arc(-0.5, -0.5, pipeR * 0.18, 0, Math.PI * 2);
    ctx.fill();
  }

  for (const arm of arms) {
    if (arm.dir === DIR_N) drawFlange(ctx, 0, -flangePos, flangeLen, flangeThick, true, flangeVariant);
    if (arm.dir === DIR_S) drawFlange(ctx, 0, flangePos, flangeLen, flangeThick, true, flangeVariant);
    if (arm.dir === DIR_E) drawFlange(ctx, flangePos, 0, flangeLen, flangeThick, false, flangeVariant);
    if (arm.dir === DIR_W) drawFlange(ctx, -flangePos, 0, flangeLen, flangeThick, false, flangeVariant);
  }
  ctx.restore();
}

function drawReservoir(ctx: CanvasRenderingContext2D, layout: BoardLayout, state: RenderContextState) {
  const { width, height, reservoirTopY } = layout;
  const { timeSec, waterFillProgress, sim, level, reducedMotion } = state;
  const baseLine = reservoirTopY + (height - reservoirTopY) * (0.48 - waterFillProgress * 0.32);

  const hasAmberConnected = sim.drainStatus.some((d) => !d.decoy && d.fluid === 'amber' && d.connected);
  const topCol = hasAmberConnected && level.sources.length === 1 ? '#fbbf24' : '#38bdf8';
  const botCol = hasAmberConnected && level.sources.length === 1 ? '#78350f' : '#034c8a';

  ctx.save();
  ctx.beginPath();
  ctx.moveTo(0, height);
  for (let x = 0; x <= width; x += 8) {
    const wave = reducedMotion ? 0 : Math.sin(x * 0.025 + timeSec * 1.9) * 4 + Math.cos(x * 0.012 - timeSec * 1.3) * 2.5;
    ctx.lineTo(x, baseLine - 3 + wave);
  }
  ctx.lineTo(width, height);
  ctx.closePath();
  ctx.fillStyle = 'rgba(14, 116, 144, 0.56)';
  ctx.fill();

  ctx.beginPath();
  ctx.moveTo(0, height);
  for (let x = 0; x <= width; x += 6) {
    const wave = reducedMotion ? 0 : Math.sin(x * 0.032 - timeSec * 2.6) * 3.8 + Math.sin(x * 0.014 + timeSec * 1.5) * 2;
    ctx.lineTo(x, baseLine + 3 + wave);
  }
  ctx.lineTo(width, height);
  ctx.closePath();
  const wg = ctx.createLinearGradient(0, baseLine, 0, height);
  wg.addColorStop(0, topCol);
  wg.addColorStop(0.28, '#0284c7');
  wg.addColorStop(1, botCol);
  ctx.fillStyle = wg;
  ctx.fill();

  ctx.strokeStyle = 'rgba(224, 242, 254, 0.76)';
  ctx.lineWidth = 2;
  ctx.beginPath();
  for (let x = 0; x <= width; x += 6) {
    const wave = reducedMotion ? 0 : Math.sin(x * 0.032 - timeSec * 2.6) * 3.8 + Math.sin(x * 0.014 + timeSec * 1.5) * 2;
    if (x === 0) ctx.moveTo(x, baseLine + 3 + wave);
    else ctx.lineTo(x, baseLine + 3 + wave);
  }
  ctx.stroke();
  ctx.restore();
}

export function renderBoard(ctx: CanvasRenderingContext2D, layout: BoardLayout, state: RenderContextState) {
  const { width, height, cellSize, gridX, gridY, gridW, gridH } = layout;
  const {
    level,
    tiles,
    sim,
    anims,
    hoveredCell,
    focusedCell,
    hintCell,
    theme,
    timeSec,
    reducedMotion,
    shakeX,
    shakeY,
  } = state;
  const pal = getThemePalette(theme);
  const textures = getProceduralTextures(ctx);

  ctx.save();
  ctx.translate(shakeX, shakeY);

  // 1. Rich Ultra HD Textured Background
  const bgGrad = ctx.createLinearGradient(0, 0, 0, height);
  bgGrad.addColorStop(0, pal.bgTop);
  bgGrad.addColorStop(1, pal.bgBottom);
  ctx.fillStyle = bgGrad;
  ctx.fillRect(-10, -10, width + 20, height + 20);

  const bgNoise =
    theme === 'blueprint'
      ? textures.blueprintNoiseCanvas
      : theme === 'titanium'
        ? textures.titaniumNoiseCanvas
        : textures.slateNoiseCanvas;
  const noisePat = ctx.createPattern(bgNoise, 'repeat');
  if (noisePat) {
    ctx.save();
    ctx.globalAlpha = 0.45;
    ctx.fillStyle = noisePat;
    ctx.fillRect(0, 0, width, height);
    ctx.restore();
  }

  // Studio volumetric spotlight
  const spot = ctx.createRadialGradient(width * 0.5, height * 0.36, cellSize * 0.5, width * 0.5, height * 0.44, Math.max(width, height) * 0.72);
  spot.addColorStop(0, pal.spotGlow);
  spot.addColorStop(1, 'rgba(0,0,0,0.48)');
  ctx.fillStyle = spot;
  ctx.fillRect(0, 0, width, height);

  // OEM chamber corner rivets
  const cornerPts = [
    [16, 16],
    [width - 16, 16],
    [16, height - 16],
    [width - 16, height - 16],
  ];
  for (const [rx, ry] of cornerPts) {
    ctx.fillStyle = 'rgba(0,0,0,0.5)';
    ctx.beginPath();
    ctx.arc(rx + 1, ry + 1, 4.5, 0, Math.PI * 2);
    ctx.fill();
    ctx.fillStyle = pal.chassisEdge;
    ctx.beginPath();
    ctx.arc(rx, ry, 4, 0, Math.PI * 2);
    ctx.fill();
  }

  // 2. Recessed blueprint grid & mounting wells
  ctx.save();
  ctx.strokeStyle = pal.gridLine;
  ctx.lineWidth = 1;
  for (let r = 0; r <= level.rows; r++) {
    ctx.beginPath();
    ctx.moveTo(gridX, gridY + r * cellSize);
    ctx.lineTo(gridX + gridW, gridY + r * cellSize);
    ctx.stroke();
  }
  for (let c = 0; c <= level.cols; c++) {
    ctx.beginPath();
    ctx.moveTo(gridX + c * cellSize, gridY);
    ctx.lineTo(gridX + c * cellSize, gridY + gridH);
    ctx.stroke();
  }
  ctx.restore();

  for (let r = 0; r < level.rows; r++) {
    for (let c = 0; c < level.cols; c++) {
      if (tiles[r][c].kind === 'acid') continue;
      const cx = gridX + (c + 0.5) * cellSize;
      const cy = gridY + (r + 0.5) * cellSize;
      const dotR = Math.max(4, cellSize * 0.105);
      ctx.fillStyle = pal.wellBg;
      ctx.beginPath();
      ctx.arc(cx, cy, dotR, 0, Math.PI * 2);
      ctx.fill();
      ctx.strokeStyle = pal.wellRim;
      ctx.lineWidth = 1;
      ctx.beginPath();
      ctx.arc(cx, cy, dotR, Math.PI * 0.15, Math.PI * 1.15);
      ctx.stroke();
      ctx.fillStyle = pal.gridDot;
      ctx.beginPath();
      ctx.arc(cx, cy, dotR * 0.36, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  // 3. Coupled Gear linkage arcs
  const activeHover = hoveredCell ?? focusedCell;
  if (activeHover) {
    const ht = tiles[activeHover.r]?.[activeHover.c];
    if (ht && ht.coupledGroup !== undefined) {
      const grp = ht.coupledGroup;
      const twins: Array<{ x: number; y: number }> = [];
      for (let rr = 0; rr < level.rows; rr++) {
        for (let cc = 0; cc < level.cols; cc++) {
          if (tiles[rr][cc].coupledGroup === grp) {
            twins.push({ x: gridX + (cc + 0.5) * cellSize, y: gridY + (rr + 0.5) * cellSize });
          }
        }
      }
      if (twins.length >= 2) {
        ctx.save();
        ctx.strokeStyle = 'rgba(251, 146, 60, 0.78)';
        ctx.lineWidth = 2.5;
        ctx.setLineDash([6, 5]);
        ctx.lineDashOffset = reducedMotion ? 0 : -timeSec * 24;
        ctx.beginPath();
        ctx.moveTo(twins[0].x, twins[0].y);
        for (let i = 1; i < twins.length; i++) {
          const mx = (twins[i - 1].x + twins[i].x) / 2;
          const my = (twins[i - 1].y + twins[i].y) / 2 - 24;
          ctx.quadraticCurveTo(mx, my, twins[i].x, twins[i].y);
        }
        ctx.stroke();
        ctx.restore();
      }
    }
  }

  // 4. Water Reservoir & Manifolds
  drawReservoir(ctx, layout, state);
  drawManifolds(ctx, layout, state, textures.metalPattern);

  // 5. Render Glowing Corrosive Acid Hazard Vats FIRST (recessed into chamber floor!)
  for (let r = 0; r < level.rows; r++) {
    for (let c = 0; c < level.cols; c++) {
      if (tiles[r][c].kind === 'acid') {
        drawAcidVat(ctx, gridX + c * cellSize, gridY + r * cellSize, cellSize, r, c, timeSec, reducedMotion, textures.hazardPattern);
      }
    }
  }

  // 6. Hover / Cursor Reticle
  if (activeHover) {
    const t = tiles[activeHover.r]?.[activeHover.c];
    if (t && t.kind !== 'empty' && t.kind !== 'acid') {
      const hx = gridX + activeHover.c * cellSize;
      const hy = gridY + activeHover.r * cellSize;
      const isInv = t.kind === 'diverter' || t.kind === 'flipper';
      ctx.save();
      ctx.fillStyle = t.locked && !isInv ? 'rgba(148,163,184,0.08)' : isInv ? 'rgba(56,189,248,0.14)' : 'rgba(245,158,11,0.12)';
      drawRoundedRect(ctx, hx + 2, hy + 2, cellSize - 4, cellSize - 4, 8);
      ctx.fill();
      ctx.strokeStyle = t.locked && !isInv ? 'rgba(148,163,184,0.45)' : isInv ? 'rgba(125,211,252,0.85)' : 'rgba(251,191,36,0.75)';
      ctx.lineWidth = 1.6;
      const bLen = Math.max(8, cellSize * 0.18);
      const pad = 2.5;
      ctx.beginPath();
      ctx.moveTo(hx + pad, hy + pad + bLen); ctx.lineTo(hx + pad, hy + pad); ctx.lineTo(hx + pad + bLen, hy + pad);
      ctx.moveTo(hx + cellSize - pad - bLen, hy + pad); ctx.lineTo(hx + cellSize - pad, hy + pad); ctx.lineTo(hx + cellSize - pad, hy + pad + bLen);
      ctx.moveTo(hx + pad, hy + cellSize - pad - bLen); ctx.lineTo(hx + pad, hy + cellSize - pad); ctx.lineTo(hx + pad + bLen, hy + cellSize - pad);
      ctx.moveTo(hx + cellSize - pad - bLen, hy + cellSize - pad); ctx.lineTo(hx + cellSize - pad, hy + cellSize - pad); ctx.lineTo(hx + cellSize - pad, hy + cellSize - pad - bLen);
      ctx.stroke();
      ctx.restore();
    }
  }

  // 7. Pipe Grid
  for (let r = 0; r < level.rows; r++) {
    for (let c = 0; c < level.cols; c++) {
      const tile = tiles[r][c];
      if (tile.kind === 'empty' || tile.kind === 'acid') continue;
      const cx = gridX + (c + 0.5) * cellSize;
      const cy = gridY + (r + 0.5) * cellSize;
      const info = sim.cells[r][c];
      drawPipeTile(
        ctx, tile, info, anims[r][c], cx, cy, cellSize, timeSec, reducedMotion, textures.metalPattern,
        info.dist >= 0 ? info.dist : 0
      );
    }
  }

  // 8. Hint Reticle (shows "FLIP" badge if invertible hint, else rotating arrow!)
  if (hintCell) {
    const cx = gridX + (hintCell.c + 0.5) * cellSize;
    const cy = gridY + (hintCell.r + 0.5) * cellSize;
    const pulse = reducedMotion ? 0.5 : 0.5 + 0.5 * Math.sin(timeSec * 6.5);
    const ringR = cellSize * (0.45 + pulse * 0.05);
    ctx.save();
    ctx.strokeStyle = hintCell.needsInvert
      ? `rgba(125, 211, 252, ${0.7 + pulse * 0.3})`
      : `rgba(251, 191, 36, ${0.7 + pulse * 0.3})`;
    ctx.lineWidth = 3;
    ctx.beginPath();
    ctx.arc(cx, cy, ringR, -Math.PI * 0.7, Math.PI * 1.15);
    ctx.stroke();

    if (hintCell.needsInvert) {
      ctx.fillStyle = '#0c4a6e';
      drawRoundedRect(ctx, cx - 18, cy - ringR - 16, 36, 16, 4);
      ctx.fill();
      ctx.fillStyle = '#e0f2fe';
      ctx.font = '700 9px "JetBrains Mono", monospace';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText('FLIP', cx, cy - ringR - 8);
    }
    ctx.restore();
  }

  // 9. Leak & Acid Spill Nozzles
  for (const lk of sim.leaks) {
    const cx = gridX + (lk.c + 0.5) * cellSize;
    const cy = gridY + (lk.r + 0.5) * cellSize;
    const half = cellSize * 0.48;
    const lx = lk.dir === DIR_E ? cx + half : lk.dir === DIR_W ? cx - half : cx;
    const ly = lk.dir === DIR_S ? cy + half : lk.dir === DIR_N ? cy - half : cy;
    ctx.save();
    ctx.fillStyle = lk.intoAcid ? '#ecfccb' : FLUID_COLORS[lk.fluid === 'none' ? 'water' : lk.fluid].hi;
    ctx.shadowColor = lk.intoAcid ? '#a3e635' : FLUID_COLORS[lk.fluid === 'none' ? 'water' : lk.fluid].core;
    ctx.shadowBlur = lk.intoAcid ? 16 : 10;
    ctx.beginPath();
    ctx.arc(lx, ly, Math.max(3.5, cellSize * (lk.intoAcid ? 0.11 : 0.075)), 0, Math.PI * 2);
    ctx.fill();
    ctx.restore();
  }

  // 10. Particles
  for (const p of state.particles) {
    const alpha = Math.max(0, Math.min(1, p.life / p.maxLife));
    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.fillStyle = p.color;
    if (p.kind === 'confetti') {
      ctx.translate(p.x, p.y);
      ctx.rotate(p.life * 8);
      ctx.fillRect(-p.size, -p.size * 0.45, p.size * 2, p.size * 0.9);
    } else {
      ctx.beginPath();
      ctx.arc(p.x, p.y, p.size * (p.kind === 'steam' ? 1.65 - alpha * 0.55 : 1), 0, Math.PI * 2);
      ctx.fill();
    }
    ctx.restore();
  }

  // 11. Floating Popups
  for (const pop of state.popups) {
    const alpha = Math.max(0, Math.min(1, pop.life / pop.maxLife));
    ctx.save();
    ctx.globalAlpha = alpha;
    ctx.font = '700 12px "JetBrains Mono", monospace';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillStyle = '#020617';
    ctx.fillText(pop.text, pop.x + 1, pop.y + 1);
    ctx.fillStyle = pop.color;
    ctx.fillText(pop.text, pop.x, pop.y);
    ctx.restore();
  }

  ctx.restore(); // undo shake translate

  // Screen edge flashes (victory emerald / acid lime-red vignette)
  if (state.victoryFlash > 0.01) {
    ctx.save();
    ctx.fillStyle = `rgba(52, 211, 153, ${state.victoryFlash * 0.16})`;
    ctx.fillRect(0, 0, width, height);
    ctx.restore();
  }
  if (state.acidAlertFlash > 0.01) {
    ctx.save();
    const eg = ctx.createRadialGradient(width / 2, height / 2, Math.min(width, height) * 0.25, width / 2, height / 2, Math.max(width, height) * 0.65);
    eg.addColorStop(0, 'rgba(132,204,22,0)');
    eg.addColorStop(1, `rgba(163,230,53,${state.acidAlertFlash * 0.28})`);
    ctx.fillStyle = eg;
    ctx.fillRect(0, 0, width, height);
    ctx.restore();
  }
}
