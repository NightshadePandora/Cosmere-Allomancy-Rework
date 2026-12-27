# Allomancy Rework Reconstruction Proposal (Full Pass)

**Purpose:** Reconstruct the lost "working" Allomancy rework build/spec as precisely as possible from this chat's available history (checkpoint + reports), in-repo notes, current rebuilt source, and the decompiled 2026-12-20 snapshot jar.

**Status legend used below**
- **[CONFIRMED-SPEC]** Explicitly stated in chat/checkpoint as intended behavior.
- **[SNAPSHOT]** Present in decompiled recycle-bin snapshot (`CosmereAllomancy-1.20.1-47.3.0-0.7.1.jar`, 2026-12-20 19:49:21, 482,910 bytes). Useful reference, not guaranteed identical to lost 3:32 PM build.
- **[CURRENT]** Present in current rebuilt source in this workspace (may be incomplete/tuned differently).
- **[UNKNOWN/LOST]** Not recoverable from available evidence; needs re-deciding during reconstruction.

## 0. Scope / Guardrails
- **[CONFIRMED-SPEC]** Scope is **Allomancy rework only**, except HUD integration.
- **[CONFIRMED-SPEC]** Do **not** make Feruchemy gameplay/source changes; fix issues via Allomancy/main where possible.
- **[CONFIRMED-SPEC]** Deploy/test target: Modrinth profile `C:\Users\Andys\AppData\Roaming\ModrinthApp\profiles\Allomancy Rework\mods` (only that profile's jars).
- **[CONFIRMED-SPEC]** Jar pair to deploy: `Cosmere-1.20.1-47.3.0-0.7.1.jar` + `CosmereAllomancy-1.20.1-47.3.0-0.7.1.jar`.
- **[CONFIRMED-SPEC]** Lost 3:32 PM "known good" build not recoverable from checked locations. Decompile is reference-only/non-compilable.

## 1. Shared Foundation (Allomancy Iron/Steel)

### 1.1 Persistent manifestation state system
- **[CONFIRMED-SPEC]** Add persistent manifestation **State** system (`manifestation_states`) in Spiritweb/capability; exposed through `Manifestation`/`ISpiritweb`/`SpiritwebCapability`.
- **[CONFIRMED-SPEC]** Network packet: `ChangeManifestationStateMessage` (registered) for state cycle/set.
- **[CONFIRMED-SPEC]** Keybind: “Cycle Metallic Art State”, default **MB3** (mouse button 3).
- **[CONFIRMED-SPEC]** Behavior: **Tap = quick cycle** state; **Hold = open radial wheel**, release applies hovered state. If manifestation has no states => no-op.
- **[CONFIRMED-SPEC]** Actionbar feedback on state change.
- **[CURRENT]** `SpiritwebCapability` stores mode/state and serializes it (`manifestation_modes` NBT). `getState/setState/cycleState/getMaxState` path exists.
- **[CURRENT]** `ChangeManifestationStateMessage` handles set-state; MB3 hold/tap handled in `ClientForgeEvents`.
- **[UNKNOWN/LOST]** Exact tap/hold threshold timing from lost build (current code uses press/release hold behavior; verify feel).

### 1.2 State definitions
- **[CONFIRMED-SPEC]** Iron: `0 = Precision`, `1 = Iron Climb`.
- **[CONFIRMED-SPEC]** Steel: `0 = Precision`, `1 = Steel Flight`.
- **[CONFIRMED-SPEC]** Mist Flight was `2` in the same state system but is **disabled/gated** for now (stored for later “ability harmonies”). Must not affect states 0/1.
- **[CURRENT]** `AllomancyIronSteel.getMaxState()` returns 2 (Precision + Climb/Flight). Mist Flight gated off.

### 1.3 Shared input/strength rules
- **[CONFIRMED-SPEC]** Shared push/pull strength concept: **5–100%**, default **100**. Scroll step **5**, Alt step **1**. Adjustable via push-key+scroll or right-click+scroll in Steel Flight; right-click in sustained Steel Flight = basic precision pushing.
- **[CONFIRMED-SPEC]** Iron right-click pull (later mapping) migrated to **LMB rope-pull**; hold on valid anchor to aach until release; release detaches; no "click no anchor to release" rule. Scroll while held adjusts pull strength.
- **[CONFIRMED-SPEC]** Aach only when a valid targeted anchor is selected (**no nearest-anchor fallback**) for rope pull/push.
- **[CURRENT]** Rope pull/push strength fields exist client+server (`ropePullStrengthClient/ropePushStrengthClient`, `SpiritwebCapability.ropePullStrength/ropePushStrength`). Scroll adjusts while rope held.
- **[SNAPSHOT]** Separate `flightPushStrengthPct` / `precisionPushStrengthPct` (5–100), scroll-adjusted, synced via `SyncPushPullMessage` strength payload (`strengthOnly`, `flightPushPct`, `precisionPushPct`).
- **[UNKNOWN/LOST]** Exact UI message text/format from lost build.

### 1.4 Burn/flare semantics
- **[CONFIRMED-SPEC]** Regular burn = close-quarters/precise/weaker. Flaring = open-air/stronger.
- **[CONFIRMED-SPEC]** Steel Flight: regular burn close/precise/weaker; flaring open-air/stronger.
- **[CONFIRMED-SPEC]** A later request clarified "burn/flare rescale" as **Iron only**; Steel burn range regression must not happen (Steel keeps full sustained range).
- **[CURRENT/NEEDS VERIFY]** Strength/range scaling still needs in-game validation against old feel.

### 1.5 Visual rules (lines/cubes)
- **[CONFIRMED-SPEC]** Metal line opacity must never fall below **5%** (passive/dark blue lines keep min floor; selected blue lines keep previous opacity behavior).
- **[CONFIRMED-SPEC]** Anchor cube overlay **20% opacity** and only shown when actually in allomantic pull/push range.
- **[CONFIRMED-SPEC]** Blue line range can be greater than cube/pull range.
- **[CONFIRMED-SPEC]** Blue lines/cubes rule must be synced for Steel same as Iron.
- **[UNKNOWN/LOST]** Exact render implementation location/values in lost build (not fully recovered in current source pass).

## 2. Steel (Push) - Intended Design

### 2.1 States
- **[CONFIRMED-SPEC]** `Precision` (0): normal precise steelpush.
- **[CONFIRMED-SPEC]** `Steel Flight` (1): smooth, floaty, dynamic sustained movement.

### 2.2 Steel Flight feel (locked defaults)
- **[CONFIRMED-SPEC]** Slingshot = launch within ~1.5 blocks of ground/surface trigger.
- **[CONFIRMED-SPEC]** Sustained flight = after-slingshot flight mode (smooth, floaty, dynamic).
- **[CONFIRMED-SPEC]** Ctrl (sprint key) + fresh movement-key press => Slingshot only when within 1.5 blocks of player center mass relative to any nearby surface.
- **[CONFIRMED-SPEC]** Not holding Ctrl => Sustained flight regardless of range.
- **[CONFIRMED-SPEC]** Slingshot is server-authoritative, anchor-combined burst, explosive-feeling (front-loaded), flaring stronger than regular.
- **[CONFIRMED-SPEC]** Sustained flight uses momentum accumulation (not per-tick velocity reapply), preserves momentum, limited braking on reversal.
- **[CONFIRMED-SPEC]** 75% normal gravity (25% reduction) only when airborne and >1.5 blocks above ground; no hover toggle; stays up while moving with anchors.
- **[CONFIRMED-SPEC]** Regular burn = close/precise/weaker; flaring = open-air/stronger.
- **[SNAPSHOT]** Slingshot trigger: fresh movement press + near-ground (`onGround()` or no collision 1.5 below) + cooldown 10 ticks (`level.getGameTime() - lastSlingshoick > 10`). Burst sent via `SteelSlingshotMessage(dir.x, dir.y, dir.z, true, burst)`.
- **[SNAPSHOT]** Burst baseline `1.8 * (flightPushStrengthPct / 100.0)`.
- **[SNAPSHOT]** `STEEL_FLIGHT_GRAVITY_UUID = 7f2e5a8a-2f6c-4d6a-9c1b-4d9f0b4b8a11`; gravity modifier applied when push active + climb-flight state + not on ground and no collision 1.5 below; value `-0.25 * (1 - resistance)` clamped [-0.25, 0].
- **[SNAPSHOT]** Server slingshot (`SteelSlingshotMessage`): requires active steel, rejects when state==0, uses push range*0.75, selects up to 6 metal anchors with align > 0.15, solves weights, blends side component (0.15), applies launch velocity (adds `v + dir*burst`, y += dir.y*burst*0.9, min y bump if launchDir.y>0.2), resets fallDistance.
- **[CURRENT]** Has basic flight-state gravity reduction and slingshot trigger/packet, but sustained anchor-solve movement feel not fully ported to old solver quality. Needs validation.

### 2.3 Steel controls (final intended mapping)
- **[CONFIRMED-SPEC]** `RMB = rope-push` (+ strength adjust), valid targeted anchor only, hold aach/release detach.
- **[CONFIRMED-SPEC]** `Ctrl alone = disable pushing` for running/parkour.
- **[CONFIRMED-SPEC]** `Ctrl + Jump = steel-jump`.
- **[CONFIRMED-SPEC]** `Push keybind + sustained-flight = Drift`.
- **[CONFIRMED-SPEC]** `Alt + RMB = braced push`.
- **[CONFIRMED-SPEC]** Right-click in sustained Steel Flight = basic precision pushing.
- **[CURRENT]** Ctrl+Jump steel-jump gated to Steel Flight state 1 + valid anchor and sends control flag; drift/braced push/rope push partially implemented. Needs exact old feel/behavior verification.

## 3. Iron (Pull) - Intended Design

### 3.1 States
- **[CONFIRMED-SPEC]** `Precision` (0): normal precise ironpull.
- **[CONFIRMED-SPEC]** `Iron Climb` (1): climbing/control-focused mode (not flight/freedom).

### 3.2 Iron Climb feel
- **[CONFIRMED-SPEC]** Smooth, slidy/floaty but **controlled/stable**.
- **[CONFIRMED-SPEC]** “Tethers/ropes you can dangle from”: gravity reduced but still felt (not free flight).
- **[CONFIRMED-SPEC]** Very small control nudge when no anchors.
- **[CONFIRMED-SPEC]** Catapult = Steel-slinghot analog but pull-based and **no 1.5-block surface-distance requirement**; burst pulls toward anchors; shared strength/flaring rules.
- **[CURRENT]** State-1 tether-feel base + gravity reduction exists; not validated to match lost feel.

### 3.3 Iron controls (final intended mapping)
- **[CONFIRMED-SPEC]** `LMB = rope-pull` (previous RMB migrated to LMB) + strength adjust.
- **[CONFIRMED-SPEC]** Hold LMB on valid metal anchor to aach; release detaches. Only valid targeted anchor (no nearest-anchor fallback).
- **[CONFIRMED-SPEC]** Scroll while LMB held adjusts pull strength 5–100% (step 5, Alt step 1).
- **[CONFIRMED-SPEC]** `Ctrl alone = disable pulling` for running/parkour.
- **[CONFIRMED-SPEC]** `Ctrl + Iron Pull = charged catapult` (hold to charge, release Pull to fire).
- **[CONFIRMED-SPEC]** Pressing any movement key cancels charge.
- **[CONFIRMED-SPEC]** Releasing Ctrl freezes charge (does not cancel) so it can be aimed/fired on pull release.
- **[CONFIRMED-SPEC]** Charge shown as actionbar progress; multiplier is charge-based (+1 step per full 20-tick charge), capped by aribute strength steps, max power `strength/2` (16/16 = 8x).
- **[CONFIRMED-SPEC]** Shows iron-colored client-only particle line preview of actual solved direction (look-biased, anchor-solved).
- **[CONFIRMED-SPEC]** Works from ground (not only 1.5 blocks from surface).
- **[CONFIRMED-SPEC]** On charged launch release, turn off tethers to avoid conflict.
- **[CONFIRMED-SPEC]** `Alt + LMB = braced pull`.
- **[CURRENT]** Ctrl+Pull charge/freeze/release implemented with 20-tick steps/16 cap and actionbar progress; uses selected anchors; turns tether off on release. Preview line is **not fully implemented/polished**. Ground-validity and anchor solving need in-game validation.

### 3.4 Iron Tethers (Iron Climb)
- **[CONFIRMED-SPEC]** Tap pull key to latch/unlatch in Iron Climb; persists without holding key.
- **[CONFIRMED-SPEC]** While active, pull persists even if movement keys released (swing/centrifugal momentum). Movement keys still work including Catapult.
- **[CONFIRMED-SPEC]** Right-click pull also acts as tether/swing while active.
- **[CONFIRMED-SPEC]** Marker-based tether hold:
  - On tether ON / movement release set primary marker at player position.
  - Movement press removes marker.
  - Hold to marker with no overshoot (PD hold), counter gravity, allow movement adjustment.
  - If primary not achievable pin secondary nearest physically achievable marker.
  - Both cleared on tether OFF.
  - Markers cleared on death/dimension change etc.
- **[CURRENT]** Latch toggle implemented (tap pull key in Iron Climb, actionbar ON/OFF). Latched pull stays active without holding key. Marker fields exist (`ironTetherMarkerPos`, `ironTetherHasMarker` in capability) and movement-press clears marker client-side; server PD-hold uses current marker pos. **Gap:** full primary/secondary achievable-marker selection and all clear conditions need completion/verification.

## 4. Both Metals Burning (Cooperative / No-Conflict)

- **[CONFIRMED-SPEC]** New direction superseding separate Mist Flight mode for now: disable combined Mist Flight mode, store progress, and backward-integrate intended abilities into normal Iron/Steel so burning both together has no conflicts/no combined mode needed.
- **[CONFIRMED-SPEC]** `LMB + RMB = lock`.
- **[CONFIRMED-SPEC]** `Alt + LMB + RMB = braced lock`.
- **[CONFIRMED-SPEC]** Steel-jump uses both push/pull anchors when appropriate.
- **[CONFIRMED-SPEC]** Charged catapult uses both push+pull anchors.
- **[CURRENT]** Lock/braced-lock flags synced (`SyncPushPullMessage` / `SpiritwebCapability` fields: `ironSteelLockActive`, `ironSteelBraceActive`, `ironSteelDriftActive`, `ironSteelSteelJumpActive` etc.). Server applies simple radial constraint/damping for lock. Cooperative anchor use in catapult/jump is partially present and needs validation.

## 5. Mist Flight (Disabled / Stored for Later "Ability Harmonies")

- **[CONFIRMED-SPEC]** Separate selectable 3rd state in existing Iron/Steel radial/state system (`2 = Mist Flight`), only unlocked/available when both Iron and Steel are burning.
- **[CONFIRMED-SPEC]** Must not affect states 0/1 behavior at all.
- **[CONFIRMED-SPEC]** Selected via either radial menu; when selected Iron+Steel linked (mode + on/off mirrored bidirectionally).
- **[CONFIRMED-SPEC]** Turning either off breaks Mist Flight (no longer unlocked). Deselecting/unlinking restores previous states/modes.
- **[CONFIRMED-SPEC]** Mist Dance = not flared, Mist Soar = flared.
- **[CONFIRMED-SPEC]** Hybrid single cooperative solver (auto baseline + manual bias/override, one output per tick).
- **[CONFIRMED-SPEC]** Mistcloak cosmetic only when Mist Flight active; visible to others via synced state + client-side fixed-tick simulation (no real entities, no heavy server sim).
- **[CONFIRMED-SPEC]** Mistcloak visuals target: 16 tassels * 32 segments, dust particles, gray/silver, ~half-particle spacing, drape over shoulders, wave/flare around middle, slow fall + drag, visual block collision, body-avoidance. User requested at least double tassels, staggered in 2 layers (inner closer/less bulge/more length; outer farther/more bulge).
- **[CONFIRMED-SPEC]** Mist Soar should have elytra-like visual tilt/pose (own movement, not vanilla elytra).
- **[CURRENT]** Gated off; see `docs/mistflight-harmony-wip.md`. Keep code dormant and non-interfering.

## 6. Impact / Crash Damage / Kinetic Meter

- **[CONFIRMED-SPEC]** Elytra-like crash damage for Iron + Steel (and later Mist Flight if re-enabled).
- **[CONFIRMED-SPEC]** Moving fast enough for long enough, impacting a steep surface (45–50°) => damage.
- **[CONFIRMED-SPEC]** Combine angle with speed comparison: trigger on sudden speed loss in short time (crash), not bouncing off.
- **[CONFIRMED-SPEC]** 0° = glancing along surface, 90° = straight/head-on; damage applies at >=45–50°.
- **[CONFIRMED-SPEC]** Damage = speed above threshold / speed lost (scaled).
- **[CONFIRMED-SPEC]** Self damage taken on crash; damage dealt to impacted entity uses same calculation but **centered on the entity**.
- **[CONFIRMED-SPEC]** Risk/kinetic buildup uses **average speed** (smoothed/rolling, e.g. last ~1s window) feeding smooth ramp/decay; quick but not instant; configurable; no flicker from instant-speed recalculation.
- **[CONFIRMED-SPEC]** Fall damage must be possible for Iron/Steel/Mist Flight (retune).
- **[CONFIRMED-SPEC]** Latest clarification: meter tracks/works properly; ramp 75% faster so slightly more responsive. Once full, apply damage on impact with a surface/block only if speed drops too quickly; entity impacts only slow player down and apply damage to entity (no player self-damage). Impact damage was temporarily disabled during testing, then re-enabled with this gate.
- **[CURRENT]** Implemented in `AllomancyIronSteel.performEffectServer` as server-owned smoothed speed/risk meter (`kineticSpeedEma`, `kineticRisk`, `KINETIC_*` constants). Uses risk build/decay, crash on full risk + sudden speed loss + horizontal collision; entity impacts damage entity and slow player slightly (no player self-damage). Constants present (tuning still needs in-game validation):
  - `KINETIC_SPEED_EMA_ALPHA = 0.35`
  - `KINETIC_SPEED_THRESHOLD = 0.65`
  - `KINETIC_RAMP_PER_TICK = 0.028 * 1.75` (75% faster)
  - `KINETIC_DECAY_PER_TICK = 0.012`
  - `KINETIC_IMPACT_MIN_LOSS = 0.35`
  - `KINETIC_CRASH_REF_SPEED = 1.2`
  - `KINETIC_CRASH_DAMAGE_SCALE = 10.0`
- **[UNKNOWN/LOST]** Exact original threshold/scale values from lost 3:32 PM build.

## 7. HUD / UI

### 7.1 Alternate HUD integration (mini-mod)
- **[CONFIRMED-SPEC]** Config on by default. ON swaps default HUD for integrated system. OFF behaves as if mini-mod not added (do not force/stick `disableSelectedManifestationHud`).
- **[CONFIRMED-SPEC]** Allomancy CLIENT config toggle named “Alternate Hud” (default ON) controls whole integrated mini-mod.
- **[CONFIRMED-SPEC]** Keep mini-mod extra seings (`extras_x_offset`, `extras_y_offset`, `background_color`, `bar_color`).
- **[CONFIRMED-SPEC]** Keep original `alternative_cosmere_hud` namespace/IDs where practical.
- **[CONFIRMED-SPEC]** Bundled `alternative_cosmere_hud` in Allomancy jar (JarJar).
- **[CONFIRMED-SPEC]** Add null-safety patch in bundled HUD / Cosmere integration to prevent NPEs (crash seen: `SpiritwebCapability.hasManifestation` NPE from `ControllingMetallicHUD.onMouseScroll` when manifestation null).
- **[CURRENT]** `AllomancyClientConfig.alternateHud` default ON + extras offsets/colors exist. `AllomancyClientModEvents` registers overlay only when enabled. `SpiritwebCapability.hasManifestation` now null-safe.
- **[CURRENT ISSUE]** Bundled HUD malatium support is unstable across patch aempts. Source jar currently replaced with stormward-fix + Malatium-patched `HudPersistentData`/`SpiritwebHandling` classes; needs in-game verification.

### 7.2 HUD refresh / respawn freeze fix
- **[CONFIRMED-SPEC]** Dying/respawn caused Alternate HUD freeze; must not freeze.
- **[CURRENT]** Client login/respawn refresh + 60-tick retry and reflective hard reset of Alternate HUD state/arrays (`AllomancyClientEvents`).

### 7.3 Burning-metals radial HUD (part of Alternate Hud)
- **[CONFIRMED-SPEC]** Below the Alternate Hud, low enough that its text isn’t obstructed; left-side position below Alternate Hud accepted.
- **[CONFIRMED-SPEC]** Only shows currently burning metals, stable canonical order.
- **[CONFIRMED-SPEC]** Bigger to fit metal icon and leave side space for charge-up bars.
- **[CONFIRMED-SPEC]** Use **allomantic metal symbol glyphs** (`allomancy:textures/icon/allomancy/<metal>.png`, same set as selection/Malatium HUD icon).
- **[CONFIRMED-SPEC]** Iron/Steel slices: speedometer fill center-out + risk tint shifts to red as sustained-speed risk builds.
- **[CONFIRMED-SPEC]** Side charge display shows **discrete steps** (not smooth % bar) — e.g. full = 16/16 (or 8x strength equivalent); for charge states made for Iron/Steel and intended Mist Flight charge features.
- **[CONFIRMED-SPEC]** True radial/finished product (not bar/placeholder).
- **[CURRENT]** `BurningMetalsHudOverlay` renders circular radial (burning metals in canonical order, metal glyphs, center ring, Iron/Steel center-out speed fill + risk tint, 16-step segmented bar). Position/size tuned iteratively; latest uses fixed top-left-ish position (`x=58+offset`, `y=110+offset`) and gold separators. **Needs visual verification against “below Alternate HUD text” requirement.**

### 7.4 State radial menu
- **[CONFIRMED-SPEC]** Radial menu replaces “Cycle Metallic Art State”: **Hold = open radial wheel, release applies hovered state; Tap = quick cycle**. Full polished version.
- **[CONFIRMED-SPEC]** Must reuse/leave door open for later features (e.g. Mist Flight fused slices). Allomancy-themed colors (red/gold).
- **[CURRENT]** `ManifestationStateRadialScreen` exists (red/gold). ClientForgeEvents handles tap/hold. **Needs UX polish verification (size, glyph display expectations if any, selection feel).**

## 8. Controls / Mappings (Canonical)

### 8.1 Iron
- **LMB:** rope-pull (aach valid targeted anchor while held) + strength adjust by scroll while held.
- **Ctrl (alone):** disable pulling assist (parkour/run).
- **Ctrl + Pull:** charged catapult (hold charge, release pull to fire; Ctrl release freezes; movement key cancels).
- **Alt + LMB:** braced pull.
- **Tap Pull key (Iron Climb):** toggle iron tether latch on/off.

### 8.2 Steel
- **RMB:** rope-push (+ strength adjust).
- **Ctrl (alone):** disable pushing assist.
- **Ctrl + Jump:** steel-jump.
- **Push keybind + sustained-flight:** drift.
- **Alt + RMB:** braced push.
- **Sustained Steel Flight + RMB:** basic precision pushing.

### 8.3 Both burning
- **LMB + RMB:** lock.
- **Alt + LMB + RMB:** braced lock.
- **Catapult:** may use both push+pull anchors.
- **Steel-jump:** may use both push+pull anchors.

## 9. Networking / Data (Current + Intended)

- **[CURRENT]** `ChangeManifestationStateMessage` (client->server): set state.
- **[CURRENT]** `SyncPushPullMessage` extended with transient control flags (`ropePull`, `ropePush`, `ropePullAnchorBlock/Entity`, `ropePushAnchorBlock/Entity`, `ropePullStrength`, `ropePushStrength`, `ironTetherActive`, `lockActive`, `braceActive`, `driftActive`, `steelJumpActive`) and `strengthOnly` support.
- **[SNAPSHOT]** `SteelSlingshotMessage` exists for server-authoritative slingshot burst.
- **[CONFIRMED-SPEC]** HUD scroll priority fix: when Alternate HUD control keybind is held, do not consume/handle scroll for allomancy strength logic.
- **[UNKNOWN/LOST]** Exact packet payloads/fields used by lost 3:32 PM build.

## 10. Known Gaps / Reconstruction TODO (Priority)

### P0 - Must restore for "working" feel
1. **Steel sustained-flight movement solver**: port snapshot anchor-selection/weight-solve/intended-direction application so flight feels like the lost build (momentum accumulation, no per-tick hard reapply feel). 
2. **Iron Climb tether + rope-pull feel**: complete latch/marker/PD-hold/no-overshoot/secondary marker behavior exactly per spec.
3. **Charged catapult**: add/restore client iron-colored particle preview line of actual solved direction; verify ground launch, freeze-on-Ctrl-release, cancel-on-movement, and tether-off on release.
4. **State/radial behavior correctness**: verify MB3 tap vs hold, no-op when no states, and radial selection UX.

### P1 - HUD/visual correctness
5. **Burning-metals radial polish**: position below Alternate HUD text (not too low), gold edges, distinct separators, glyph rendering reliability, Malatium visibility when burning/available.
6. **Alternate HUD Malatium**: make bundled Alt HUD truly support Malatium slot/render/selection without crash (current jar is a reconstructed patch; verify).
7. **Metal line/cube visuals**: enforce min 5% line opacity floor, cube 20% only in pull/push range, line range > cube range, Steel/Iron parity.

### P2 - Damage/edge cases
8. **Crash meter validation/tuning**: confirm 75% faster ramp feel, full-meter gate, block-surface-only self-damage, entity-only damage + slight slow, no self-damage on entity impact.
9. **Cleanup rules**: tether/marker clears on death/dimension change/tether off/catapult launch.
10. **Config pass**: ensure all tuning values exposed/confirmed as intended (or locked defaults documented).

## 11. Evidence Map (Where to Look)

- **Checkpoint/spec source:** this conversation checkpoint (authoritative intent summary).
- **WIP design note:** `docs/mistflight-harmony-wip.md`.
- **Current core logic:** `src/allomancy/java/leaf/cosmere/allomancy/common/manifestation/AllomancyIronSteel.java`.
- **Current client input/HUD:** `src/allomancy/java/leaf/cosmere/allomancy/client/eventHandlers/AllomancyClientEvents.java`, `src/main/java/leaf/cosmere/client/ClientForgeEvents.java`.
- **Current radial/HUD:** `src/main/java/leaf/cosmere/client/gui/ManifestationStateRadialScreen.java`, `src/allomancy/java/leaf/cosmere/allomancy/client/gui/BurningMetalsHudOverlay.java`.
- **State/capability/network:** `src/main/java/leaf/cosmere/common/cap/entity/SpiritwebCapability.java`, `src/main/java/leaf/cosmere/common/network/packets/ChangeManifestationStateMessage.java`, `src/main/java/leaf/cosmere/common/network/packets/SyncPushPullMessage.java`.
- **Snapshot reference decompile:** `C:\Users\Andys\AppData\Local\Temp\opencode\cfr_recycle_allomancy\leaf\cosmere\allomancy\common\manifestation\AllomancyIronSteel.java` and related packet/client classes.

## 12. Resolved Decisions (locked)

1. **Malatium baseline/regression point:** Use the build right before the one we lost as the expected Malatium behavior baseline.
2. **Burning-metals radial charge indicator:** Use a **16-step bar** (discrete/segmented, not smooth), rather than individual pips.
3. **Bundled Alternate HUD Malatium visibility:** Show Malatium **only when available/burnable**.
4. **State gating:** **Slingshot** is Steel Flight (state 1) only; **sustained flight** is Steel Flight (state 1) only.
5. **Strength model:** Keep separate **Flight %** and **Precision %** tunables (snapshot model).


## Appendix A - Snapshot specifics (decompiled 2026-12-20 jar, reference only)

Source: `C:\Users\Andys\AppData\Local\Temp\opencode\cfr_recycle_allomancy\leaf\cosmere\allomancy\common\manifestation\AllomancyIronSteel.java`

### A1. Fields/constants seen
- `isPush = (metalType == Metals.MetalType.STEEL)`
- `lastMovePressed`, `lastSlingshoick = -999L`
- `flightPushStrengthPct = 100`, `precisionPushStrengthPct = 100` (clamped 5..100)
- `lastAnchorStrengths = ConcurrentHashMap<BlockPos, Double>()`
- `lastFlightModeActive`, `lastSteelPushActive` volatile flags
- `lastIntendedDirX/Y/Z`
- `STEEL_FLIGHT_GRAVITY_UUID = 7f2e5a8a-2f6c-4d6a-9c1b-4d9f0b4b8a11`
- `materialResistanceMap` (block tag resistance): values include 0.5, 0.2, 0.25 (from tags seen in decompile; exact tag mapping to verify)

### A2. State API (snapshot)
- `stateMax()` => 1 (meaning states 0..1)
- `getStateName(1)` => `Steel Flight` / `Iron Climb`; else `Precision`
- `isPrecisionState = data.getState(this)==0`
- `isClimbFlightState = data.getState(this)==1`
- `isPrecisionVariant2Unlocked` uses `AllomancyConfigs.SERVER.IRON_STEEL_PRECISION_UNLOCK_THRESHOLD`

### A3. Gravity (snapshot)
- When push active + climb/flight state: apply `AributeModifier(STEEL_FLIGHT_GRAVITY_UUID, "Steel flight gravity", -0.25, MULTIPLY_TOTAL)` to `ForgeMod.ENTITY_GRAVITY` if absent; remove when not.
- (Comment in chat said "75% normal gravity (25% reduction) only when airborne and >1.5 blocks above ground" - snapshot method details around this need full read; verify exact condition.)

### A4. Precision mode (snapshot)
- When precision (or push right-click precision behavior) and key held and not emotional-priority key conflict:
  - Finds closest metal object from `IronSteelLinesThread`.
  - If entity target: `trackValidEntity`.
  - If block target: adds block pos to list, max 5 (`if (blocks.size() > 5) blocks.remove(0)`), `hasChanged=true`.
- When released (and not rightClickPush): clears blocks/entities.

### A5. Slingshot (snapshot)
- Client: detects fresh movement press in push+climb/flight state; requires near ground (`player.onGround() || !level.noCollision(player, bb.move(0,-1.5,0))`) and cooldown `> 10 ticks`.
- Sends `SteelSlingshotMessage(dir.x, dir.y, dir.z, true, burst)` with burst `1.8 * (flightPushStrengthPct/100.0)`.
- Server: rejects if inactive or state==0. Uses range*0.75. Scans metal blocks/entities, excludes anchors almost directly under/above close horizontal (<0.15 horiz and |dy|<0.5), computes moveDir toward/away depending push/pull, keeps candidates with align > 0.15 (up to 6), solves weights, applies launch with side blend 0.15 and min upward bump.

### A6. Weight/anchor solving (snapshot)
- Uses intended direction (from persisted push direction on entity). Solves anchor weights against intended direction, with residual correction for underrepresented components and boost `min(1.25, 0.9 + 0.08*n)`.
- Applies combined/solved block force with distance factor and weight/strength multipliers (`getPushStrengthMultiplier`, `getPlayerWeightMovementMultiplier` hooks exist).

## Appendix B - Current rebuilt source specifics (workspace)

### B1. Iron/Steel class (`AllomancyIronSteel.java`)
- States: max 2 (`Precision`, `Iron Climb`/`Steel Flight`).
- Tether latch: tap pull key (<=6 ticks) toggles in Iron Climb when not ctrl; actionbar "Iron tether: ON/OFF".
- Rope pull (Iron LMB) / rope push (Steel RMB): valid targeted anchor only, hold aach/release detach, scroll adjusts strength 5-100 (Alt=1, else 5).
- Charged catapult: Ctrl+Pull hold charges; movement key cancels; Ctrl release freezes; pull release fires; 20-tick step (`CHARGE_TICKS_PER_STEP=20`), cap 16; strength factor scales by `min(chargeSteps, strengthSteps)*2/strengthSteps`; uses both anchors when both burning.
- Drift: push keybind + steel flight (state 1) + not ctrl.
- Steel jump: ctrl+jump in steel flight state 1 with anchor; sets `steelJumpActive`.
- Lock/braced-lock: both burning and LMB+RMB; brace adds Alt.
- Kinetic meter constants: see section 6.

### B2. Capability/network
- `SpiritwebCapability` transient control fields: rope anchors/strengths, tether active/marker, lock/brace/drift/steelJump flags.
- `SyncPushPullMessage` syncs those flags and supports strength-only updates.
- `ChangeManifestationStateMessage` sets manifestation state.

### B3. HUD
- `AllomancyClientConfig`: `alternateHud` default true + extras offsets/colors.
- `BurningMetalsHudOverlay`: true radial, stable metal order, metal glyphs `allomancy:textures/icon/allomancy/<metal>.png`, center-out speed/risk fill for iron/steel, 16 step pips.
- `AllomancyClientEvents`: refresh bundled Alternate HUD on login/respawn/tick retry (3s) via reflection; scroll guarded when HUD_CONTROL held.

## Appendix C - "Lost build" behavior not fully recoverable (must re-decide/retest)
- Exact sustained-flight solver tuning and "feel" numbers from 3:32 PM build.
- Exact tether marker selection (primary/secondary reachable-point algorithm) as implemented in lost build.
- Exact charged-catapult preview line rendering/style and whether it predicted final solved vector identically.
- Exact Malatium HUD behavior in the bundled Alternate HUD in the "working" build.
- Exact radial menu visuals (glyphs, size, spacing) from lost build.
- Any hidden config defaults changed during tuning and not recorded.

## Appendix D - Pushing/Pulling mechanics (as understood)

### D1. Precision (state 0)
- **Intent:** normal/precise push/pull (close-quarters, controlled, weaker baseline). Regular burn weaker/precise; flaring stronger.
- **Snapshot evidence:** key-held selects closest metal object (line-scan result from `IronSteelLinesThread.getClosestMetalObject()`), tracks entity or stores block (max 5 recent), clears on release.
- **Rebuild direction:** preserve normal push/pull and do not regress range/feel.

### D2. Steel Flight sustained movement (state 1)
- **Intent (confirmed):** momentum accumulation (not per-tick velocity reapply), preserves momentum, limited braking on reversal, 75% normal gravity (25% reduction) only when airborne and >1.5 blocks above ground; no hover toggle; stays up while moving with anchors.
- **Snapshot evidence:** separate flight/precision strength %, gravity modifier UUID, anchor solver (`solveAnchorWeights`), intended direction from stored push dir, combined force application. (Full method logic exists in decompile but needs careful manual port.)
- **Current gap:** rebuilt code has basic gravity/trigger/rope helpers but not full snapshot solver parity.

### D3. Rope pull/push (new mapped control)
- **Intent (confirmed):** LMB (iron)=rope-pull, RMB (steel)=rope-push. Hold valid targeted anchor to aach, release detaches. No nearest-anchor fallback. Scroll while held adjusts strength 5-100.
- **Current:** implemented with `ropePullActive/ropePushActive` and anchor stored in capability; server applies rope pull/push force toward anchor while active.

### D4. Catapult / slingshot family
- **Steel slingshot (snapshot/confirmed):** Ctrl+fresh movement-key press near surface (within ~1.5 blocks) => slingshot burst; anchor-combined, explosive front-loaded.
- **Iron charged catapult (confirmed):** Ctrl+Pull hold to charge, release Pull to fire; movement cancels; Ctrl release freezes charge. Ground-valid. No 1.5-block requirement. Uses pull anchors (and both anchors when both burning per final mapping). Turns tethers off on release.
- **Current:** iron catapult implemented; steel slingshot packet/trigger present (ported snapshot style).

### D5. Tether (iron)
- **Intent (confirmed):** tap pull key toggles latch in Iron Climb. Latched = pull persists without holding key; swing/centrifugal momentum preserved; movement keys still work. Marker hold: on tether ON/movement release set primary marker at player position; movement press removes marker; PD hold to marker with no overshoot, counter gravity; if primary not achievable pin secondary nearest physically achievable marker; both cleared on tether OFF; cleared on death/dimension change.
- **Current gap:** latch + basic marker/PD damping exists; full primary/secondary achievable-point logic and all clear rules need verification/completion.

### D6. Weight/strength config hooks
- **[CURRENT/SNAPSHOT]** `getPushStrengthMultiplier()` / `getPlayerWeightMovementMultiplier()` hooks exist (snapshot names); current has simple weight factor hook returning 1.0 (TODO for Feruchemy weight integration) and uses aribute strength/mode scaling.
- **[CONFIRMED-SPEC]** "Weight configurations" were part of intended tuning; Feruchemy weight integration must be via hook/compat, not Feruchemy gameplay changes.

## Appendix E - Concrete validation checklist (for rebuild)

1. MB3 tap cycles Precision<->Climb/Flight; hold opens red/gold radial; release applies hovered; no-op if no states.
2. Iron Precision normal pull works (no regression).
3. Iron Climb LMB rope-pull aaches only to valid targeted anchor; release detaches; scroll adjusts 5-100 (Alt=1).
4. Ctrl alone disables pull assist; movement works normally.
5. Ctrl+Pull charges catapult (actionbar progress, 20-tick steps, 16 cap); movement cancels; Ctrl release freezes; pull release fires; works from ground; tether turns off on launch.
6. Catapult preview line shows iron-colored solved direction.
7. Tether tap toggles latch; latched pull persists without key; movement press/removal/marker hold behaves; no overshoot; clears on death/dimension/off.
8. Steel Precision push works.
9. Steel Flight: Ctrl+fresh movement-key near surface triggers slingshot; otherwise sustained flight; no 1.5 block requirement for sustained; gravity reduction only airborne/>1.5 blocks above ground; momentum preserved.
10. RMB rope-push aaches valid anchor only; scroll strength works.
11. Ctrl+Jump steel-jump (valid anchor/state rules).
12. Drift works (push keybind + sustained flight).
13. Both burning: LMB+RMB lock, Alt+LMB+RMB braced lock; no control conflicts.
14. Crash meter ramps 75% faster; only full-meter + sudden speed drop + steep surface collision damages player; entity impact damages entity only and slightly slows player.
15. Alternate HUD ON default; OFF no forced disableSelectedManifestationHud; extras offsets/colors work.
16. Burning-metals radial below Alternate HUD text, red/gold theme, glyphs visible (including Malatium when burning), center-out fill, discrete 16-step indicators.
17. No respawn HUD freeze.

## Appendix F - Recommended rebuild order

1. Restore/lock down **control mapping + state machine** (no ambiguous inputs).
2. Port **snapshot movement solver** for Steel Flight / Iron Climb (feel first).
3. Implement **tether marker PD-hold** fully.
4. Implement **catapult preview + final cooperative anchor rules**.
5. Fix **visuals/HUD polish** (radial position/glyphs/malatium/lines+cubes).
6. Re-tune **kinetic meter** with config values and in-game validation.
7. Regression pass (respawn, death/dimension clears, both-burning conflicts).
