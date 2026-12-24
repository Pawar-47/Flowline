# Flowline — native Android port

A complete, native port of the Flowline web game (`../src`): Kotlin + hardware-accelerated
Canvas, no WebView and no runtime JavaScript. Every screen, mechanic, generator, sound,
haptic, theme, texture and string of the web build is implemented here.

## Build & run
1. Open **this `android` folder** in Android Studio (Ladybug / 2024.2 or newer).
2. Let Gradle sync (JDK 17, Android SDK 35).
3. Run ▶ on a device or emulator (API 24+).

Command line (CI does the same):
```
gradle testDebugUnitTest assembleDebug
```

## What is ported
- **Engine** (`PipeLogic.kt`, `Levels.kt`, `Storage.kt`, `Models.kt`): identical hydraulic BFS
  (bridges, diverters, flippers, check valves, acid vats, dual fluids), par/star maths, the
  16 handcrafted chambers with their seeds and scrambles, daily + four endless generators,
  save data and the eight medals.
- **Screens** (`MainActivity.kt`, `Screens.kt`): title menu with live Level 16 showcase,
  chamber index, play screen with mobile strip + thumb bar and the full desktop-style rail
  (shown on wide screens, reachable through the hardware panel on phones), round summary,
  hull breach, mechanics guide and medals.
- **Renderer** (`BoardRenderer.kt`, `Textures.kt`): brushed steel / slate / blueprint /
  titanium procedural surfaces, acid hazard stripes, flanges, glass fluid channels with
  animated bubbles, manifolds with handwheels, diverter arcs, turbines, check valves,
  coupled gear badges, reservoir and every particle effect.
- **Audio/haptics** (`AudioSynth.kt`): the WebAudio graphs rebuilt as PCM through
  `AudioTrack` and the same `VibrationEffect` patterns.
- **Assets**: bundled Outfit / Plus Jakarta Sans / JetBrains Mono fonts, the 24 Lucide
  0.546.0 icons used by the UI as vector drawables, the original launcher icon, and the
  reference photo under `app/src/main/assets/reference/`.

## Flagship gameplay loop
- **Move budget**: every rotation/invert spends a move from a per-chamber cap.
  Running out before sealing fails the chamber ("Out of Moves"). Undo restores
  the board but the spent move stays committed, so undo cannot farm attempts.
- **System pressure**: 100% at start; bleeds continuously while the valve is
  open and the circuit leaks, mixes fluids, sprays acid or is unsealed. 0%
  fails the chamber. New leaks/spills/corrosion also take an instant spike.
- **Hold valve**: the dock's HOLD button freezes pressure bleed while planning;
  resume FLOW to test and seal (winning requires open flow).
- **Live star thresholds** on the HUD moves card, score rewards moves saved and
  pressure remaining, and failure overlays explain the exact reason with a
  one-tap retry.
- **Coaching**: chambers 1–6 show contextual one-line tips in the alert ribbon;
  the guide and rail explain the budget, pressure and valve loop.

## Game UI & progression
- **Mission console HUD**: level badge header with chamber tile + tier meta;
  four goal cards (stars/chain, moves vs par, sealed drains, conduit coverage
  or hull), plus a status alert ribbon for acid flood / unpressurized conduits.
- **Control deck**: glowing gradient tray with raised amber/cyan tool core,
  undo, hint, theme and hardware-panel buttons; machined bezel frames the board.
- **Safe areas**: edge-to-edge layout with system-bar and cutout insets applied.
- **Motion**: press/pop/shake animations respect the system reduce-motion setting.
- **Acid back-flood**: spraying steel into acid ruptures the fitting and acid
  eats backwards through every mated pipe — corroded drains reject fluid,
  turbines seize, pressure collapses and hull drains faster. Titanium fittings
  are acid-proof and act as fire breaks.
- **Full-network pressure rule**: every conduit must be pressurized (no dead
  pipe) in addition to sealed drains, powered turbines, no leaks or mixing.
- **Endless ladder**: chambers 1–16 are the handcrafted campaign; 17 and up are
  deterministic generated chambers that escalate quickly through Hard, Master,
  Expert, Insane and Nightmare tiers (dual fluids, acid, coupled gears, decoys,
  98% scramble, tight par). Completing a chamber unlocks the next — indefinitely.

## Tests
`app/src/test/java/com/flowline/game/EngineParityTest.kt` checks that all 16 chambers are
solvable, that solved states win with full pressure, the chamber mechanics, token parsing,
coupled rotation, procedural generation, daily determinism, acid back-flood/titanium
behavior, the no-dead-pipe rule, and that ladder chambers 17–44 are deterministic,
solvable and escalate by tier.
