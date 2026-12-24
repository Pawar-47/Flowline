interface PressureGaugeProps {
  percent: number; // 0..100
  hasLeaks: boolean;
  isWon: boolean;
}

export function PressureGauge({ percent, hasLeaks, isWon }: PressureGaugeProps) {
  const clamped = Math.max(0, Math.min(100, percent));
  // Needle sweeps -125deg (0%) to +125deg (100%)
  const angle = -125 + (clamped / 100) * 250;
  const psi = Math.round(clamped * 1.2);
  const accent = isWon ? '#10b981' : hasLeaks ? '#f43f5e' : '#f59e0b';

  return (
    <div className="flex items-center gap-4">
      <svg
        width="88"
        height="72"
        viewBox="0 0 88 72"
        className="shrink-0"
        aria-label={`Hydraulic pressure ${clamped} percent`}
      >
        {/* Outer machined brass bezel */}
        <defs>
          <linearGradient id="brassRim" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stopColor="#fde68a" />
            <stop offset="50%" stopColor="#d97706" />
            <stop offset="100%" stopColor="#78350f" />
          </linearGradient>
        </defs>
        <circle cx="44" cy="42" r="34" fill="#071221" stroke="url(#brassRim)" strokeWidth="4" />
        <circle cx="44" cy="42" r="29" fill="none" stroke="rgba(148,184,224,0.16)" strokeWidth="1" />

        {/* Arc track */}
        <path
          d="M 21 57 A 28 28 0 1 1 67 57"
          fill="none"
          stroke="rgba(148,163,184,0.22)"
          strokeWidth="4.5"
          strokeLinecap="round"
        />
        {/* Active pressure arc */}
        <path
          d="M 21 57 A 28 28 0 1 1 67 57"
          fill="none"
          stroke={accent}
          strokeWidth="4.5"
          strokeLinecap="round"
          strokeDasharray="124"
          strokeDashoffset={124 - (124 * clamped) / 100}
          style={{ transition: 'stroke-dashoffset 260ms cubic-bezier(0.16, 1, 0.3, 1), stroke 200ms ease' }}
        />

        {/* Dial ticks */}
        {[-125, -75, -25, 25, 75, 125].map((deg) => (
          <line
            key={deg}
            x1="44"
            y1="17"
            x2="44"
            y2="21.5"
            stroke="rgba(226,232,240,0.55)"
            strokeWidth="1.5"
            transform={`rotate(${deg} 44 42)`}
          />
        ))}

        {/* Animated Needle */}
        <g
          transform={`rotate(${angle} 44 42)`}
          style={{ transition: 'transform 280ms cubic-bezier(0.16, 1, 0.3, 1)' }}
        >
          <line x1="44" y1="45" x2="44" y2="20" stroke="#fef3c7" strokeWidth="2.4" strokeLinecap="round" />
          <line x1="44" y1="42" x2="44" y2="24" stroke={accent} strokeWidth="1.2" strokeLinecap="round" />
        </g>

        {/* Center cap */}
        <circle cx="44" cy="42" r="4.5" fill="url(#brassRim)" />
        <circle cx="44" cy="42" r="1.8" fill="#071221" />
      </svg>

      <div className="min-w-0">
        <div className="font-mono text-2xl font-bold leading-none text-slate-100 tabular-nums">
          {psi} <span className="text-xs font-medium text-slate-400">PSI</span>
        </div>
        <div className="mt-1.5 text-xs text-slate-400 tabular-nums">
          {isWon ? 'Sealed' : hasLeaks ? 'Pressure leak' : clamped === 0 ? 'Standby' : `${clamped}% charged`}
        </div>
      </div>
    </div>
  );
}
