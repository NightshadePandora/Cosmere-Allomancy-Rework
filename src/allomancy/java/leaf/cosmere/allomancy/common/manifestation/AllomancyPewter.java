/*
 * File updated ~ 15 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.allomancy.common.capabilities.AllomancySpiritwebSubmodule;
import leaf.cosmere.allomancy.common.registries.AllomancyEffects;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.helpers.EffectsHelper;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import java.util.UUID;

//Increases Physical Abilities
public class AllomancyPewter extends AllomancyManifestation
{
	private static final UUID PEWTER_SPEED_UUID = UUID.fromString("6f8f2e8d-4e7f-4d34-9f6e-7a4f7f0f1a11");
	private static final UUID PEWTER_STEP_UUID = UUID.fromString("c7b3dd5f-3a5a-4e21-9a8a-2b4a0f3d9c22");
	private static final UUID PEWTER_ATTACK_UUID = UUID.fromString("2a8d4d5e-1b1c-4f6e-9f2a-7d9b2f1a3c44");

	public AllomancyPewter(Metals.MetalType metalType)
	{
		super(metalType);
	}

	@Override
	protected void applyEffectTick(ISpiritweb data)
	{
		LivingEntity livingEntity = data.getLiving();
		boolean flaring = isFlaring(data);

		// Replace old pewter buff with direct, controlled effects.
		data.removeEffect(EffectsHelper.getEffectUUID(AllomancyEffects.ALLOMANTIC_PEWTER.getEffect(), livingEntity));
		// No vanilla Resistance effect (kept hidden/explicit via direct damage reduction in hurt handler).

		// Ensure buffer exists while active (handles activation/flares without fake cracks)
		AllomancySpiritwebSubmodule asm = AllomancySpiritwebSubmodule.getSubmodule(data);
		normalizePewterBuffer(asm, flaring, false);

		// Slow regen while burning; flaring ~2x faster
		if (data instanceof SpiritwebCapability cap) {
			int interval = flaring ? 40 : 80;
			if (getActiveTick(data) % interval == 0) {
				if (regenPewterBuffer(asm, flaring)) {
					cap.syncToClients(null);
				}
			}
		}

		applyMovementModifiers(livingEntity, flaring);
		if (livingEntity instanceof Player player) {
			applyCornerTolerance(player, flaring);
		}
	}

	/**
	 * @param refillIfEmpty when true (activation), fill an empty buffer. When false, allow slow regen to recover it.
	 */
	private static void normalizePewterBuffer(AllomancySpiritwebSubmodule asm, boolean flaring, boolean refillIfEmpty) {
		if (asm == null) return;
		int max = asm.getPewterBufferMax(flaring); // always 4
		int[] buf = asm.getPewterBuffer();
		boolean any = false;
		for (int v : buf) { if (v > 0) { any = true; break; } }
		if (!any) {
			if (refillIfEmpty) {
				asm.fillPewterBuffer(flaring);
			}
			return;
		}
		for (int i = 0; i < buf.length; i++) {
			int v = buf[i];
			if (v <= 0) continue;
			if (v > max) v = max;
			buf[i] = v;
		}
	}

	private static boolean regenPewterBuffer(AllomancySpiritwebSubmodule asm, boolean flaring) {
		if (asm == null) return false;
		int max = asm.getPewterBufferMax(flaring);
		int[] buf = asm.getPewterBuffer();

		// Regen left-to-right (opposite of damage). Prefer partially-damaged hearts, then broken hearts.
		for (int i = 0; i < buf.length; i++) {
			if (buf[i] > 0 && buf[i] < max) {
				buf[i] = Math.min(max, buf[i] + 1);
				return true;
			}
		}
		for (int i = 0; i < buf.length; i++) {
			if (buf[i] == 0) {
				buf[i] = 1;
				return true;
			}
		}
		return false;
	}

	private static void applyMovementModifiers(LivingEntity entity, boolean flaring) {
		AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			double amount = flaring ? 0.20D : 0.10D;
			AttributeModifier existing = speed.getModifier(PEWTER_SPEED_UUID);
			if (existing == null || Math.abs(existing.getAmount() - amount) > 0.0001D) {
				if (existing != null) speed.removeModifier(PEWTER_SPEED_UUID);
				speed.addTransientModifier(new AttributeModifier(PEWTER_SPEED_UUID, "Pewter speed", amount, AttributeModifier.Operation.MULTIPLY_TOTAL));
			}
		}

		AttributeInstance step = entity.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
		if (step != null) {
			double amount = 0.4D; // step assist (not stronger when flaring)
			AttributeModifier existing = step.getModifier(PEWTER_STEP_UUID);
			if (existing == null || Math.abs(existing.getAmount() - amount) > 0.0001D) {
				if (existing != null) step.removeModifier(PEWTER_STEP_UUID);
				step.addTransientModifier(new AttributeModifier(PEWTER_STEP_UUID, "Pewter step assist", amount, AttributeModifier.Operation.ADDITION));
			}
		}

		AttributeInstance attack = entity.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack != null) {
			double amount = flaring ? 4.0D : 2.0D;
			AttributeModifier existing = attack.getModifier(PEWTER_ATTACK_UUID);
			if (existing == null || Math.abs(existing.getAmount() - amount) > 0.0001D) {
				if (existing != null) attack.removeModifier(PEWTER_ATTACK_UUID);
				attack.addTransientModifier(new AttributeModifier(PEWTER_ATTACK_UUID, "Pewter strength", amount, AttributeModifier.Operation.ADDITION));
			}
		}
	}

	public static void removeMovementModifiers(LivingEntity entity) {
		AttributeInstance speed = entity.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null && speed.getModifier(PEWTER_SPEED_UUID) != null) speed.removeModifier(PEWTER_SPEED_UUID);
		AttributeInstance step = entity.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
		if (step != null && step.getModifier(PEWTER_STEP_UUID) != null) step.removeModifier(PEWTER_STEP_UUID);
		AttributeInstance attack = entity.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack != null && attack.getModifier(PEWTER_ATTACK_UUID) != null) attack.removeModifier(PEWTER_ATTACK_UUID);
	}

	private static void applyCornerTolerance(Player player, boolean flaring) {
		if (player.onGround()) return;
		if (player.isCrouching() || player.isFallFlying() || player.isSwimming()) return;
		Vec3 motion = player.getDeltaMovement();
		if (motion.horizontalDistanceSqr() < 0.0025D) return;
		if (!player.horizontalCollision) return;
		double scale = flaring ? 0.35D : 0.20D;
		Vec3 nudge = new Vec3(motion.x, 0, motion.z).normalize().scale(scale);
		// small nudge to mimic balance/flow around corners
		player.setDeltaMovement(motion.x + nudge.x * 0.05D, motion.y, motion.z + nudge.z * 0.05D);
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode)
	{
		super.onModeChange(data, lastMode);
		AllomancySpiritwebSubmodule asm = AllomancySpiritwebSubmodule.getSubmodule(data);

		if (isActive(data)) {
			boolean flaring = isFlaring(data);
			// Fresh activation: fill buffer. Burn<->flare switch: scale/cap (no fake cracks).
			boolean wasActive = lastMode != 0;
			normalizePewterBuffer(asm, flaring, !wasActive);
			return;
		}

		LivingEntity living = data.getLiving();
		data.removeEffect(EffectsHelper.getEffectUUID(AllomancyEffects.ALLOMANTIC_PEWTER.getEffect(), living));
		living.removeEffect(MobEffects.DAMAGE_RESISTANCE);
		removeMovementModifiers(living);
		if (asm != null) asm.clearPewterBuffer();
	}

	public static int getJumpBoostBlocks(ISpiritweb data) {
		AllomancyPewter pewter = (AllomancyPewter) leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.PEWTER).get();
		if (pewter == null || !pewter.isActive(data)) return 0;
		return pewter.isFlaring(data) ? 3 : 2;
	}

	public static void onLivingHurtEvent(LivingHurtEvent event)
	{
		if (event.isCanceled() || event.getAmount() <= 0) return;
		LivingEntity living = event.getEntity();
		var dataOpt = SpiritwebCapability.get(living);
		if (dataOpt == null || !dataOpt.isPresent()) return;
		var data = dataOpt.resolve().orElse(null);
		if (data == null) return;

		AllomancyPewter pewter = (AllomancyPewter) leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.PEWTER).get();
		if (pewter == null || !pewter.isActive(data)) return;
		AllomancySpiritwebSubmodule asm = AllomancySpiritwebSubmodule.getSubmodule(data);
		if (asm == null) return;

		boolean flaring = pewter.isFlaring(data);
		normalizePewterBuffer(asm, flaring, false);

		// Vanilla-like resistance without showing the potion effect.
		// Resistance I = 20%, Resistance II = 40%.
		float original = event.getAmount();
		float resist = flaring ? 0.40F : 0.20F;
		float damage = original * (1.0F - resist);
		// Determine how many hearts affected by the (post-resistance) damage
		int heartsAffected = (int) Math.ceil(Math.max(0.0F, damage) / 2.0F);
		if (heartsAffected < 0) heartsAffected = 0;
		heartsAffected = Math.min(10, heartsAffected);

		int[] buf = asm.getPewterBuffer();
		int cracked = 0;
		int hitDamage = flaring ? 1 : 2; // burning = 2 damage per hit, flaring = 1
		// Damage breaks from right to left (like vanilla health).
		for (int i = buf.length - 1; i >= 0 && cracked < heartsAffected; i--) {
			if (buf[i] > 0) {
				buf[i] = Math.max(0, buf[i] - hitDamage);
				cracked++;
			}
		}

		float remaining = damage;
		if (cracked > 0) {
			// Absorb the portion of damage corresponding to cracked hearts
			float absorbed = Math.min(damage, cracked * 2.0F);
			remaining = Math.max(0.0F, damage - absorbed);
			if (data instanceof SpiritwebCapability cap) {
				cap.syncToClients(null);
			}
		}
		event.setAmount(remaining);
	}
}
