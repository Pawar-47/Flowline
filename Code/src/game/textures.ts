import type { SurfaceTheme } from './types';

export interface ProceduralTextures {
  metalPattern: CanvasPattern | null;
  hazardPattern: CanvasPattern | null;
  slateNoiseCanvas: HTMLCanvasElement;
  blueprintNoiseCanvas: HTMLCanvasElement;
  titaniumNoiseCanvas: HTMLCanvasElement;
  brushedSteelCanvas: HTMLCanvasElement;
}

function createOffscreen(w: number, h: number): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const c = document.createElement('canvas');
  c.width = w;
  c.height = h;
  return [c, c.getContext('2d')!];
}

function mulberry(seed: number): () => number {
  let a = seed >>> 0;
  return () => {
    a |= 0;
    a = (a + 0x6d2b79f5) | 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

let cached: ProceduralTextures | null = null;

export function getProceduralTextures(ctx: CanvasRenderingContext2D): ProceduralTextures {
  if (cached) return cached;

  // 1. Ultra-fine anisotropic brushed stainless steel
  const [brushedSteelCanvas, bsCtx] = createOffscreen(256, 256);
  const rng1 = mulberry(7711);
  for (let y = 0; y < 256; y++) {
    const alpha = rng1() * 0.09;
    const bright = rng1() > 0.5;
    bsCtx.fillStyle = bright ? `rgba(255,255,255,${alpha})` : `rgba(8,14,24,${alpha * 1.25})`;
    bsCtx.fillRect(0, y, 256, 1);
    if (rng1() > 0.65) {
      const start = Math.floor(rng1() * 180);
      const len = 28 + Math.floor(rng1() * 72);
      bsCtx.fillStyle = `rgba(255,255,255,${rng1() * 0.14})`;
      bsCtx.fillRect(start, y, len, 1);
    }
  }

  // 2. Marine Vault machined dark anodized slate
  const [slateNoiseCanvas, slCtx] = createOffscreen(256, 256);
  const rng2 = mulberry(3344);
  slCtx.fillStyle = '#0d1c32';
  slCtx.fillRect(0, 0, 256, 256);
  for (let i = 0; i < 6500; i++) {
    const x = rng2() * 256;
    const y = rng2() * 256;
    const a = rng2() * 0.044;
    slCtx.fillStyle = rng2() > 0.45 ? `rgba(148,197,255,${a})` : `rgba(0,0,0,${a * 1.7})`;
    slCtx.fillRect(x, y, 1.5, 1.5);
  }
  for (let i = -256; i < 512; i += 8) {
    slCtx.strokeStyle = 'rgba(255,255,255,0.014)';
    slCtx.lineWidth = 1;
    slCtx.beginPath();
    slCtx.moveTo(i, 0);
    slCtx.lineTo(i + 256, 256);
    slCtx.stroke();
  }

  // 3. Cyanotype Blueprint rich grain
  const [blueprintNoiseCanvas, bpCtx] = createOffscreen(256, 256);
  const rng3 = mulberry(9922);
  bpCtx.fillStyle = '#124687';
  bpCtx.fillRect(0, 0, 256, 256);
  for (let i = 0; i < 6500; i++) {
    const x = rng3() * 256;
    const y = rng3() * 256;
    const a = rng3() * 0.05;
    bpCtx.fillStyle = rng3() > 0.5 ? `rgba(219,234,254,${a})` : `rgba(7,25,52,${a * 1.3})`;
    bpCtx.fillRect(x, y, 1.5, 1.5);
  }

  // 4. Brushed OEM Titanium Obsidian Vault
  const [titaniumNoiseCanvas, tiCtx] = createOffscreen(256, 256);
  const rng4 = mulberry(5566);
  tiCtx.fillStyle = '#181c24';
  tiCtx.fillRect(0, 0, 256, 256);
  for (let y = 0; y < 256; y++) {
    tiCtx.fillStyle =
      rng4() > 0.5 ? `rgba(226,232,240,${rng4() * 0.032})` : `rgba(0,0,0,${rng4() * 0.05})`;
    tiCtx.fillRect(0, y, 256, 1);
  }
  for (let i = 0; i < 4200; i++) {
    tiCtx.fillStyle = `rgba(255,255,255,${rng4() * 0.025})`;
    tiCtx.fillRect(rng4() * 256, rng4() * 256, 2, 1);
  }

  // 5. Industrial diagonal acid hazard chevron stripe pattern
  const [hazardCanvas, hzCtx] = createOffscreen(24, 24);
  hzCtx.fillStyle = '#1c1917';
  hzCtx.fillRect(0, 0, 24, 24);
  hzCtx.fillStyle = '#a3e635';
  hzCtx.beginPath();
  hzCtx.moveTo(-6, 24);
  hzCtx.lineTo(12, 0);
  hzCtx.lineTo(20, 0);
  hzCtx.lineTo(2, 24);
  hzCtx.closePath();
  hzCtx.fill();
  hzCtx.beginPath();
  hzCtx.moveTo(18, 24);
  hzCtx.lineTo(36, 0);
  hzCtx.lineTo(44, 0);
  hzCtx.lineTo(26, 24);
  hzCtx.closePath();
  hzCtx.fill();

  cached = {
    metalPattern: ctx.createPattern(brushedSteelCanvas, 'repeat'),
    hazardPattern: ctx.createPattern(hazardCanvas, 'repeat'),
    slateNoiseCanvas,
    blueprintNoiseCanvas,
    titaniumNoiseCanvas,
    brushedSteelCanvas,
  };
  return cached;
}

export function getThemePalette(theme: SurfaceTheme) {
  if (theme === 'blueprint') {
    return {
      bgTop: '#144d94',
      bgBottom: '#0a2a54',
      gridLine: 'rgba(219, 234, 254, 0.12)',
      gridDot: 'rgba(186, 230, 253, 0.3)',
      wellBg: 'rgba(6, 24, 52, 0.5)',
      wellRim: 'rgba(147, 197, 253, 0.25)',
      spotGlow: 'rgba(96, 165, 250, 0.18)',
      chassisEdge: 'rgba(147, 197, 253, 0.28)',
    };
  }
  if (theme === 'titanium') {
    return {
      bgTop: '#1f242e',
      bgBottom: '#0f1218',
      gridLine: 'rgba(203, 213, 225, 0.06)',
      gridDot: 'rgba(226, 232, 240, 0.18)',
      wellBg: 'rgba(5, 7, 10, 0.65)',
      wellRim: 'rgba(203, 213, 225, 0.14)',
      spotGlow: 'rgba(251, 191, 36, 0.09)',
      chassisEdge: 'rgba(203, 213, 225, 0.22)',
    };
  }
  return {
    bgTop: '#10243d',
    bgBottom: '#061120',
    gridLine: 'rgba(125, 169, 219, 0.08)',
    gridDot: 'rgba(148, 197, 255, 0.24)',
    wellBg: 'rgba(3, 10, 20, 0.6)',
    wellRim: 'rgba(148, 184, 224, 0.16)',
    spotGlow: 'rgba(56, 189, 248, 0.12)',
    chassisEdge: 'rgba(148, 184, 224, 0.2)',
  };
}
