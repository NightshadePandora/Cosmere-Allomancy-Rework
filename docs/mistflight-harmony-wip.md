# Mist Flight / Ability Harmonies WIP (disabled)

Status: **Temporarily disabled** (state 2 gated off in radial/cycle/set-state). Code kept in place for later “ability harmonies” work.

## Locked design (from session)
- Mist Flight is **state 2** in existing Iron/Steel radial/state system (not a separate manifestation).
- Only unlocked when **both Iron and Steel are burning**.
- Must not interfere with states 0/1.
- Selecting Mist Flight links Iron+Steel: **mode + on/off mirrored bidirectionally**.
- Turning either metal off breaks Mist Flight (no longer unlocked).
- Deselecting Mist Flight (either side) unlinks and restores previous states/modes.
- Not flared = **Mist Dance**; flared = **Mist Soar**.
- Hybrid single cooperative solver: auto baseline + manual bias/override (one output per tick).
- Ctrl disables push/pull assist for regular running/parkour but allows slingshot-style burst (no distance restriction).
- Hold Push = Mist-Catapult (cooperative push+pull launch on release).
- Hold Pull = Drift (smooth markerless station-keeping).
- RMB (valid metal anchor) = pull-rope swing. LMB (valid metal anchor) = push-rope swing.
- RMB+LMB = lock distance (fixed-radius rope constraint).
- Alt + rope = brace (mostly held in place, small movement/aim adjust).
- Mist Soar: same abilities, faster soaring feel, elytra-like visual tilt/pose (own movement, not vanilla elytra).
- Mistcloak cosmetic only when Mist Flight active; visible to others via synced state + client-side fixed-tick simulation (no real entities, no heavy server sim).
- Mistcloak: 16 tassels × 32 segments (target), dust-particle visuals, gray/silver, ~half-particle spacing, drape over shoulders, wave/flare around middle, slow fall + drag, visual block collision, body-avoidance.
- User requested: at least double tassels, staggered in 2 layers (inner closer, less bulge, more length; outer farther, more bulge).

## Implemented (baseline, needs rework)
- State 2 gating/selection + server link/restore logic (`AllomancyIronSteel`, `SpiritwebCapability`, `ChangeManifestationStateMessage`, radial screen).
- Basic Mist Flight client handler (anchor scan, drift/catapult/rope/brace/movement) — **jittery / not true flight**.
- Mistcloak renderer (`MistcloakTasselRenderer`) — dust particles, basic chain sim; needs visual redesign (C-shape wrap, layering, gravity/droop feel).

## Known issues / TODO
- Convert Mist Flight to Iron-Climb/Steel-Flight-style anchor selection + server-applied combined push+pull (approved direction).
- Fix true flight feel (Mist Dance/Mist Soar), no jitter.
- Implement elytra-like visual tilt/pose for Mist Soar.
- Rework mistcloak visuals per latest feedback (double/staggered layers, stronger gravity, natural droop while moving).
- Revisit impact/crash damage system separately (currently disabled).
