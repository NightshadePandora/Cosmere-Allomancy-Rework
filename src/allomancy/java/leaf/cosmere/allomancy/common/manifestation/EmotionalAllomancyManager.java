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
		if (sw.getLiving() instanceof ServerPlayer sp) syncToPlayer(riot, sp);
	}

	public static void syncToPlayer(boolean riot, ServerPlayer player) {
		Set<UUID> toggled = getToggled(riot, player.getUUID());
		List<Integer> ids = new ArrayList<>();
		if (player.level() instanceof ServerLevel sl) {
			for (UUID uuid : toggled) {
				var e = sl.getEntity(uuid);
				if (e != null) ids.add(e.getId());
			}
		}
		Set<MobEffect> selected = getSelectedEffects(riot, player.getUUID());
		List<String> eff = new ArrayList<>();
		for (MobEffect me : selected) {
			ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(me);
			if (id != null) eff.add(id.toString());
		}
		Allomancy.packetHandler().sendTo(new SyncEmotionalStateMessage(riot, ids, eff), player);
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
}
