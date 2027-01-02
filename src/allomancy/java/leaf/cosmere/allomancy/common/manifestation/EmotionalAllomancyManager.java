package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.network.packets.SyncEmotionalStateMessage;
import leaf.cosmere.allomancy.common.registries.AllomancyEffects;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.registry.AttributesRegistry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public final class EmotionalAllomancyManager {
	private EmotionalAllomancyManager() {}

	private static final class Key {
		final UUID caster;
		final UUID target;
		final boolean riot; // true=zinc, false=brass
		Key(UUID c, UUID t, boolean r) { caster = c; target = t; riot = r; }
		@Override public boolean equals(Object o){ if(!(o instanceof Key k)) return false; return riot==k.riot && caster.equals(k.caster) && target.equals(k.target); }
		@Override public int hashCode(){ return Objects.hash(caster,target,riot); }
	}

	private static final class EffectState {
		int originalAmp;
		int appliedDelta; // +1/+2 for riot, -1/-2 for soothe
		int lastSeenDuration;
	}
	private static final class Entry {
		int lastTick;
		final Map<MobEffect, EffectState> effects = new HashMap<>();
	}

	private static final Map<Key, Entry> ENTRIES = new HashMap<>();
	private static final Map<Key, Set<UUID>> TOGGLED = new HashMap<>();
	private static final Map<Key, Set<MobEffect>> SELECTED_EFFECTS = new HashMap<>();
	private static final Map<Key, Set<UUID>> MARKED = new HashMap<>(); // Alt-marked targets (zinc redesign)
	private static final Set<UUID> INCLUDE_MARKED_FLARE = new HashSet<>(); // global per caster
	private static final Set<UUID> ALT_HELD = new HashSet<>();
	public static void setAltHeld(UUID casterId, boolean held) { if (held) ALT_HELD.add(casterId); else ALT_HELD.remove(casterId); }
	public static boolean isAltHeld(UUID casterId) { return ALT_HELD.contains(casterId); }

	private static final Set<UUID> ABILITY_ACTIVE_RIOT = new HashSet<>();
	private static final Set<UUID> ABILITY_ACTIVE_SOOTHE = new HashSet<>();
	public static boolean isAbilityActive(UUID casterId, boolean riot) { return (riot ? ABILITY_ACTIVE_RIOT : ABILITY_ACTIVE_SOOTHE).contains(casterId); }
	public static void setAbilityActive(UUID casterId, boolean riot, boolean active) { Set<UUID> s = riot ? ABILITY_ACTIVE_RIOT : ABILITY_ACTIVE_SOOTHE; if (active) s.add(casterId); else s.remove(casterId); }
	public static void toggleAbilityActive(UUID casterId, boolean riot) { Set<UUID> s = riot ? ABILITY_ACTIVE_RIOT : ABILITY_ACTIVE_SOOTHE; if (!s.remove(casterId)) s.add(casterId); }

	public static void toggleSelectedEffect(boolean riot, UUID casterId, MobEffect effect) {
		Key casterKey = new Key(casterId, casterId, riot);
		Set<MobEffect> set = SELECTED_EFFECTS.computeIfAbsent(casterKey, k -> new HashSet<>());
		if (!set.remove(effect)) set.add(effect);
	}

	public static void toggleSelectedEffectAndSync(boolean riot, ISpiritweb data, MobEffect effect) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (!(sw.getLiving() instanceof ServerPlayer sp)) return;
		toggleSelectedEffect(riot, sp.getUUID(), effect);
		syncToPlayer(riot, sp);
	}

	public static boolean isIncludeMarkedTargets(UUID casterId) { return INCLUDE_MARKED_FLARE.contains(casterId); }
	public static void toggleIncludeMarkedTargets(UUID casterId) {
		if (!INCLUDE_MARKED_FLARE.remove(casterId)) INCLUDE_MARKED_FLARE.add(casterId);
	}

	public static void toggleMarkedTarget(boolean riot, ISpiritweb data, LivingEntity target) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (target == null || !target.isAlive()) return;
		UUID casterId = sw.getLiving().getUUID();
		Key casterKey = new Key(casterId, casterId, riot);
		Set<UUID> set = MARKED.computeIfAbsent(casterKey, k -> new HashSet<>());
		if (!set.remove(target.getUUID())) set.add(target.getUUID());
		if (sw.getLiving() instanceof ServerPlayer sp) syncToPlayer(riot, sp);
	}

	public static Set<UUID> getMarked(boolean riot, UUID casterId) {
		Key casterKey = new Key(casterId, casterId, riot);
		return MARKED.getOrDefault(casterKey, Collections.emptySet());
	}

	public static Set<MobEffect> getSelectedEffects(boolean riot, UUID casterId) {
		Key casterKey = new Key(casterId, casterId, riot);
		return SELECTED_EFFECTS.getOrDefault(casterKey, Collections.emptySet());
	}

	public static void clearSelectedEffects(boolean riot, UUID casterId) {
		Key casterKey = new Key(casterId, casterId, riot);
		SELECTED_EFFECTS.remove(casterKey);
	}

	public static void toggleTarget(boolean riot, ISpiritweb data, LivingEntity target) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (target == null || !target.isAlive()) return;
		UUID casterId = sw.getLiving().getUUID();
		Key casterKey = new Key(casterId, casterId, riot);
		Set<UUID> set = TOGGLED.computeIfAbsent(casterKey, k -> new HashSet<>());
		if (!set.remove(target.getUUID())) {
			set.add(target.getUUID());
		}
		if (sw.getLiving() instanceof ServerPlayer sp) syncToPlayer(riot, sp);
	}

	public static boolean isToggled(boolean riot, UUID casterId, UUID targetId) {
		Key casterKey = new Key(casterId, casterId, riot);
		Set<UUID> set = TOGGLED.get(casterKey);
		return set != null && set.contains(targetId);
	}

	public static Set<UUID> getToggled(boolean riot, UUID casterId) {
		Key casterKey = new Key(casterId, casterId, riot);
		return TOGGLED.getOrDefault(casterKey, Collections.emptySet());
	}

	public static void tick(boolean riot, ISpiritweb data, Manifestation manifestation, List<LivingEntity> targets) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (!(sw.getLiving().level() instanceof ServerLevel level)) return;
		LivingEntity caster = sw.getLiving();
		UUID casterId = caster.getUUID();
		int nowTick = caster.tickCount;
		boolean flaring = Math.abs(manifestation.getMode(data)) > 1;
		double strength = ((AllomancyManifestation) manifestation).getStrength(data, false);
		int delta = riot ? (flaring ? 2 : 1) : (flaring ? -2 : -1);

		Set<Key> seenThisTick = new HashSet<>();

		// include toggled targets that are still in range
		int range = riot ? ((AllomancyManifestation) manifestation).getRange(data) : ((AllomancyManifestation) manifestation).getRange(data);
		Set<UUID> toggled = getToggled(riot, casterId);
		if (!toggled.isEmpty()) {
			for (UUID tid : new ArrayList<>(toggled)) {
				var e = level.getEntity(tid);
				if (e instanceof LivingEntity le && le.isAlive() && le.distanceTo(caster) <= range + 1.0) {
					boolean exists = false;
					for (LivingEntity t : targets) if (t.getUUID().equals(tid)) { exists = true; break; }
					if (!exists) targets = new ArrayList<>(targets); // ensure mutable
					if (!exists) targets.add(le);
				} else if (e == null) {
					Key casterKey = new Key(casterId, casterId, riot);
					Set<UUID> set = TOGGLED.get(casterKey);
					if (set != null) set.remove(tid);
				} else if (e instanceof LivingEntity le2 && (!le2.isAlive() || le2.distanceTo(caster) > range + 2.0)) {
					Key casterKey = new Key(casterId, casterId, riot);
					Set<UUID> set = TOGGLED.get(casterKey);
					if (set != null) set.remove(tid);
				}
			}
		}

		for (LivingEntity target : targets) {
			if (target == null || !target.isAlive()) continue;
			Key key = new Key(casterId, target.getUUID(), riot);
			seenThisTick.add(key);
			Entry entry = ENTRIES.computeIfAbsent(key, k -> new Entry());
			entry.lastTick = nowTick;

			// apply emotional fortitude-gated effects
			double fort = getFortitude(target);
			if (flaring && strength > fort) {
				if (riot) {
					target.addEffect(new MobEffectInstance(AllomancyEffects.FRENZY.get(), 40, 0, false, false, true));
					applyFrenzyAggression(target, targets);
				} else {
					target.addEffect(new MobEffectInstance(AllomancyEffects.NUMB.get(), 40, 0, false, false, true));
				}
			}

			// snapshot current effects (copy to avoid CME)
			List<MobEffectInstance> current = new ArrayList<>(target.getActiveEffects());
			Set<MobEffect> currentSet = new HashSet<>();
			Set<MobEffect> selected = getSelectedEffects(riot, casterId);
			for (MobEffectInstance inst : current) {
				if (inst == null) continue;
				MobEffect effect = inst.getEffect();
				if (effect == null) continue;
				if (effect == AllomancyEffects.FRENZY.get() || effect == AllomancyEffects.NUMB.get()) continue;
				if (!selected.isEmpty() && !selected.contains(effect)) continue;
				currentSet.add(effect);

				EffectState st = entry.effects.get(effect);
				if (st == null) {
					st = new EffectState();
					st.originalAmp = inst.getAmplifier();
					st.appliedDelta = delta;
					st.lastSeenDuration = inst.getDuration();
					entry.effects.put(effect, st);
				} else {
					st.appliedDelta = delta; // update if burn/flare changed
					st.lastSeenDuration = inst.getDuration();
				}

				applyAdjustedEffect(target, inst, st, riot, flaring);
			}

			// revert effects no longer present
			Iterator<Map.Entry<MobEffect, EffectState>> it = entry.effects.entrySet().iterator();
			while (it.hasNext()) {
				var e = it.next();
				if (!currentSet.contains(e.getKey())) {
					// effect ended naturally; nothing to revert
					it.remove();
				}
			}
		}

		// cleanup stale entries for this caster/mode
		Iterator<Map.Entry<Key, Entry>> it = ENTRIES.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Key k = e.getKey();
			if (!k.caster.equals(casterId) || k.riot != riot) continue;
			Entry entry = e.getValue();
			if (seenThisTick.contains(k) && nowTick - entry.lastTick <= 2) continue;
			// target left range / no longer affected: revert
			LivingEntity target = level.getEntity(k.target) instanceof LivingEntity le ? le : null;
			if (target != null) revertAll(target, entry);
			it.remove();
		}

		// occasional stale cleanup for disconnected casters
		if ((nowTick % 100) == 0) {
			ENTRIES.entrySet().removeIf(e -> (nowTick - e.getValue().lastTick) > 600);
			TOGGLED.entrySet().removeIf(e -> e.getValue().isEmpty());
			SELECTED_EFFECTS.entrySet().removeIf(e -> e.getValue().isEmpty());
		}
	}

	public static void clearCaster(boolean riot, ISpiritweb data) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (!(sw.getLiving().level() instanceof ServerLevel level)) return;
		UUID casterId = sw.getLiving().getUUID();
		Iterator<Map.Entry<Key, Entry>> it = ENTRIES.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Key k = e.getKey();
			if (!k.caster.equals(casterId) || k.riot != riot) continue;
			LivingEntity target = level.getEntity(k.target) instanceof LivingEntity le ? le : null;
			if (target != null) revertAll(target, e.getValue());
			it.remove();
		}
		TOGGLED.remove(new Key(casterId, casterId, riot));
		SELECTED_EFFECTS.remove(new Key(casterId, casterId, riot));
		MARKED.remove(new Key(casterId, casterId, riot));
		if (sw.getLiving() instanceof ServerPlayer sp) syncToPlayer(riot, sp);
	}

	public static void revertEffectsOnly(boolean riot, ISpiritweb data) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (!(sw.getLiving().level() instanceof ServerLevel level)) return;
		UUID casterId = sw.getLiving().getUUID();
		Iterator<Map.Entry<Key, Entry>> it = ENTRIES.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Key k = e.getKey();
			if (!k.caster.equals(casterId) || k.riot != riot) continue;
			LivingEntity target = level.getEntity(k.target) instanceof LivingEntity le ? le : null;
			if (target != null) revertAll(target, e.getValue());
			it.remove();
		}
		// Keep marks/selection while burning; only pause active emotional effects.
		if (sw.getLiving() instanceof ServerPlayer sp) syncToPlayer(riot, sp);
	}

	public static void syncToPlayer(boolean riot, ServerPlayer player) {
		Set<UUID> toggled = getToggled(riot, player.getUUID());
		Set<UUID> marked = getMarked(riot, player.getUUID());
		List<Integer> ids = new ArrayList<>();
		List<Integer> markedIds = new ArrayList<>();
		if (player.level() instanceof ServerLevel sl) {
			for (UUID uuid : toggled) {
				var e = sl.getEntity(uuid);
				if (e != null) ids.add(e.getId());
			}
			for (UUID uuid : marked) {
				var e = sl.getEntity(uuid);
				if (e != null) markedIds.add(e.getId());
			}
		}
		Set<MobEffect> selected = getSelectedEffects(riot, player.getUUID());
		List<String> eff = new ArrayList<>();
		for (MobEffect me : selected) {
			ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(me);
			if (id != null) eff.add(id.toString());
		}
		Allomancy.packetHandler().sendTo(new SyncEmotionalStateMessage(riot, ids, eff, markedIds, isIncludeMarkedTargets(player.getUUID())), player);
	}

	private static void applyAdjustedEffect(LivingEntity target, MobEffectInstance inst, EffectState st, boolean riot, boolean flaring) {
		MobEffect effect = inst.getEffect();
		int baseAmp = st.originalAmp;
		if (riot) {
			int desired = baseAmp + st.appliedDelta;
			if (inst.getAmplifier() != desired) {
				target.removeEffect(effect);
				target.addEffect(copyWith(inst, desired, inst.getDuration()));
			}
		} else {
			// soothe
			int reduced = baseAmp + st.appliedDelta; // delta negative
			if (baseAmp <= 0 && reduced < 0) {
				// quicken remaining duration instead
				int drain = flaring ? 3 : 2;
				int newDur = Math.max(1, inst.getDuration() - (drain - 1));
				if (newDur <= 1) {
					target.removeEffect(effect);
				} else if (newDur != inst.getDuration()) {
					target.removeEffect(effect);
					target.addEffect(copyWith(inst, 0, newDur));
				}
			} else {
				int desired = Math.max(0, reduced);
				if (inst.getAmplifier() != desired) {
					target.removeEffect(effect);
					target.addEffect(copyWith(inst, desired, inst.getDuration()));
				}
			}
		}
	}

	private static void revertAll(LivingEntity target, Entry entry) {
		for (var e : entry.effects.entrySet()) {
			MobEffect effect = e.getKey();
			EffectState st = e.getValue();
			MobEffectInstance cur = target.getEffect(effect);
			if (cur == null) continue;
			// only revert if it still looks like our modified value
			int expected = st.originalAmp + st.appliedDelta;
			if (st.appliedDelta < 0) expected = Math.max(0, expected);
			if (cur.getAmplifier() == expected || (st.appliedDelta < 0 && st.originalAmp <= 0)) {
				target.removeEffect(effect);
				// restore original (if original amp was valid)
				if (st.originalAmp >= 0) {
					target.addEffect(copyWith(cur, st.originalAmp, cur.getDuration()));
				}
			}
		}
		// clear zinc riot damage bonus
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			var atk = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
			if (atk != null) atk.removeModifier(UUID.fromString("6f9a8e7a-2d2e-4a2a-9d48-2b7f7d9a1001"));
		}
	}

	private static MobEffectInstance copyWith(MobEffectInstance src, int amp, int duration) {
		return new MobEffectInstance(src.getEffect(), duration, amp, src.isAmbient(), src.isVisible(), src.showIcon());
	}

	private static double getFortitude(LivingEntity target) {
		try {
			var attr = target.getAttribute(AttributesRegistry.EMOTIONAL_FORTITUDE.get());
			if (attr != null) return attr.getValue();
		} catch (Throwable ignored) {}
		return 10.0D;
	}

	private static void applyFrenzyAggression(LivingEntity target, List<LivingEntity> peers) {
		if (!(target instanceof net.minecraft.world.entity.Mob mob)) return;
		mob.setAggressive(true);
		mob.setNoAi(false);
		// chaotic retargeting: if no target, or occasionally, pick a random nearby living entity
		boolean shouldRetarget = mob.getTarget() == null || !mob.getTarget().isAlive() || mob.getRandom().nextInt(40) == 0;
		if (!shouldRetarget) return;

		List<LivingEntity> candidates = new ArrayList<>();
		if (peers != null) {
			for (LivingEntity p : peers) {
				if (p != target && p.isAlive()) candidates.add(p);
			}
		}
		// also look around for any nearby living entities (chaotic)
		if (candidates.size() < 2) {
			AABB box = mob.getBoundingBox().inflate(12);
			List<LivingEntity> nearby = mob.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != mob && e.isAlive());
			for (LivingEntity p : nearby) {
				if (p != target && p.isAlive()) candidates.add(p);
			}
		}
		if (candidates.isEmpty()) return;
		LivingEntity pick = candidates.get(mob.getRandom().nextInt(candidates.size()));
		mob.setTarget(pick);
		mob.setLastHurtByMob(pick);
	}

	// --- Zinc redesign v1 (burn/flared, alt split, marks) ---
	public static void tickZincRedesigned(ISpiritweb data, Manifestation manifestation, Player player, int state, int range, List<LivingEntity> scopeTargets) {
		if (!(data instanceof SpiritwebCapability sw)) return;
		if (!(sw.getLiving().level() instanceof ServerLevel level)) return;
		UUID casterId = player.getUUID();
		boolean flaring = Math.abs(manifestation.getMode(data)) > 1;
		boolean altHeld = isAltHeld(casterId);
		boolean includeMarked = isIncludeMarkedTargets(casterId);

		// collect marked targets (alive, in range)
		List<LivingEntity> markedTargets = new ArrayList<>();
		for (UUID tid : new ArrayList<>(getMarked(true, casterId))) {
			var e = level.getEntity(tid);
			if (e instanceof LivingEntity le && le.isAlive() && le.distanceTo(player) <= range + 1.0) {
				markedTargets.add(le);
			} else if (e == null || (e instanceof LivingEntity le2 && (!le2.isAlive() || le2.distanceTo(player) > range + 2.0))) {
				Key casterKey = new Key(casterId, casterId, true);
				Set<UUID> set = MARKED.get(casterKey);
				if (set != null) set.remove(tid);
			}
		}

		// determine affected targets
		List<LivingEntity> affected = new ArrayList<>();
		if (!flaring) {
			// Burn: subtle riot on scope targets only. Marked targets are setup only.
			affected.addAll(scopeTargets);
		} else {
			// Flare: scope targets + marked targets outside scope when toggle ON (or all marked for single/blanket as locked)
			affected.addAll(scopeTargets);
			if (includeMarked) {
				for (LivingEntity m : markedTargets) {
					boolean exists = false;
					for (LivingEntity t : affected) if (t.getUUID().equals(m.getUUID())) { exists = true; break; }
					if (!exists) affected.add(m);
				}
			}
		}

		// apply per target
		Set<Key> seenThisTick = new HashSet<>();
		int nowTick = player.tickCount;
		for (LivingEntity target : affected) {
			if (target == null || !target.isAlive()) continue;
			Key key = new Key(casterId, target.getUUID(), true);
			seenThisTick.add(key);
			Entry entry = ENTRIES.computeIfAbsent(key, k -> new Entry());
			entry.lastTick = nowTick;

			if (!flaring) {
				// Subtle riot: +1 amp, small damage bonus, aggression nudge; passive panic
				applyZincSubtleRiot(target, entry, 1, 1.0D, false, player, scopeTargets);
			} else if (altHeld) {
				// Flare+Alt: chaos retarget takeover (prefer marked). Passive panic.
				applyZincSubtleRiot(target, entry, 2, 2.0D, true, player, scopeTargets);
				applyZincChaosRetarget(target, player, markedTargets, range);
			} else {
				// Flare no Alt: emotional shift, stronger. No forced retarget.
				applyZincSubtleRiot(target, entry, 2, 2.0D, true, player, scopeTargets);
				applyZincEmotionalShift(target, player);
			}
		}

		// cleanup stale zinc entries for this caster
		Iterator<Map.Entry<Key, Entry>> it = ENTRIES.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Key k = e.getKey();
			if (!k.caster.equals(casterId) || !k.riot) continue;
			Entry entry = e.getValue();
			if (seenThisTick.contains(k) && nowTick - entry.lastTick <= 2) continue;
			LivingEntity target = level.getEntity(k.target) instanceof LivingEntity le ? le : null;
			if (target != null) revertAll(target, entry);
			it.remove();
		}

		if ((nowTick % 100) == 0) {
			ENTRIES.entrySet().removeIf(e -> (nowTick - e.getValue().lastTick) > 600);
			TOGGLED.entrySet().removeIf(e -> e.getValue().isEmpty());
			SELECTED_EFFECTS.entrySet().removeIf(e -> e.getValue().isEmpty());
			MARKED.entrySet().removeIf(e -> e.getValue().isEmpty());
		}
	}

	private static void applyZincSubtleRiot(LivingEntity target, Entry entry, int ampBoost, double damageBonus, boolean stronger, Player caster, List<LivingEntity> peers) {
		// effect amp boost (refresh/revert) - similar to existing riot but controlled
		List<MobEffectInstance> current = new ArrayList<>(target.getActiveEffects());
		Set<MobEffect> currentSet = new HashSet<>();
		for (MobEffectInstance inst : current) {
			if (inst == null) continue;
			MobEffect effect = inst.getEffect();
			if (effect == null) continue;
			if (effect == AllomancyEffects.FRENZY.get() || effect == AllomancyEffects.NUMB.get()) continue;
			currentSet.add(effect);
			EffectState st = entry.effects.get(effect);
			if (st == null) {
				st = new EffectState();
				st.originalAmp = inst.getAmplifier();
				st.appliedDelta = ampBoost;
				st.lastSeenDuration = inst.getDuration();
				entry.effects.put(effect, st);
			} else {
				st.appliedDelta = ampBoost;
				st.lastSeenDuration = inst.getDuration();
			}
			int desired = st.originalAmp + st.appliedDelta;
			if (inst.getAmplifier() != desired) {
				target.removeEffect(effect);
				target.addEffect(copyWith(inst, desired, inst.getDuration()));
			}
		}
		// cleanup missing effects
		entry.effects.entrySet().removeIf(e -> !currentSet.contains(e.getKey()));

		// small attack damage bonus (attribute) - simple persistent via NBT tag marker
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			var atk = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
			if (atk != null) {
				UUID id = UUID.fromString("6f9a8e7a-2d2e-4a2a-9d48-2b7f7d9a1001");
				atk.removeModifier(id);
				atk.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(id, "allomancy_riot_bonus", damageBonus, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION));
			}
			// aggression nudge (no retarget)
			mob.setAggressive(true);
		}

		// passive mob panic/agitation
		if (!(target instanceof net.minecraft.world.entity.Mob) || isPassiveMob(target)) {
			if (target instanceof net.minecraft.world.entity.PathfinderMob pm) {
				pm.getNavigation().stop();
				// light panic by nudging random movement via velocity
				if (pm.getRandom().nextInt(20) == 0) {
					double dx = (pm.getRandom().nextDouble() - 0.5D) * 0.3D;
					double dz = (pm.getRandom().nextDouble() - 0.5D) * 0.3D;
					pm.push(dx, 0.02D, dz);
				}
			}
		}
	}

	private static void applyZincChaosRetarget(LivingEntity target, Player caster, List<LivingEntity> markedTargets, int range) {
		if (!(target instanceof net.minecraft.world.entity.Mob mob)) {
			// passive panic/flee handled elsewhere
			if (target instanceof net.minecraft.world.entity.PathfinderMob pm) {
				double dx = (pm.getRandom().nextDouble() - 0.5D) * 0.6D;
				double dz = (pm.getRandom().nextDouble() - 0.5D) * 0.6D;
				pm.push(dx, 0.03D, dz);
			}
			return;
		}
		// pick preferred marked target, else nearby non-rioter
		LivingEntity victim = null;
		for (LivingEntity m : markedTargets) {
			if (m != target && m.isAlive() && m.getUUID() != caster.getUUID()) { victim = m; break; }
		}
		if (victim == null) {
			List<LivingEntity> nearby = mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(16.0D), e -> e.isAlive() && e != mob && e.getUUID() != caster.getUUID());
			nearby.sort(Comparator.comparingDouble(mob::distanceToSqr));
			if (!nearby.isEmpty()) victim = nearby.get(0);
		}
		if (victim != null) {
			mob.setAggressive(true);
			mob.setTarget(victim);
			mob.setLastHurtByMob(victim);
		}
	}

	private static void applyZincEmotionalShift(LivingEntity target, Player caster) {
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			// neutral mobs: auto-aggro any nearby non-rioter
			if (isNeutralMob(mob)) {
				List<LivingEntity> nearby = mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(12.0D), e -> e.isAlive() && e != mob && e.getUUID() != caster.getUUID());
				if (!nearby.isEmpty()) {
					LivingEntity victim = nearby.get(mob.getRandom().nextInt(nearby.size()));
					mob.setAggressive(true);
					if (mob.getTarget() == null || !mob.getTarget().isAlive()) {
						mob.setTarget(victim);
						mob.setLastHurtByMob(victim);
					}
				}
			}
			// hostile mobs get buff via subtle riot already
			return;
		}
		// passive: retaliate if hurt - approximate by making them panic slightly and mark via no-op (true retaliation requires AI goals)
		if (target instanceof net.minecraft.world.entity.PathfinderMob pm) {
			if (pm.getLastHurtByMob() != null && pm.getLastHurtByMob().isAlive() && pm.getLastHurtByMob().getUUID() != caster.getUUID()) {
				// no direct attack AI for passives; push toward attacker as minimal retaliation
				var attacker = pm.getLastHurtByMob();
				var dir = attacker.position().subtract(pm.position()).normalize().scale(0.2D);
				pm.push(dir.x, 0.02D, dir.z);
			}
		}
	}

	private static boolean isPassiveMob(LivingEntity e) {
		return e instanceof net.minecraft.world.entity.animal.Animal || e instanceof net.minecraft.world.entity.npc.AbstractVillager || e instanceof net.minecraft.world.entity.animal.WaterAnimal;
	}

	private static boolean isNeutralMob(LivingEntity e) {
		return e instanceof net.minecraft.world.entity.NeutralMob;
	}
}
