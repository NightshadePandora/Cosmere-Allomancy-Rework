/*
 * File updated ~ 15 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.api.CosmereAPI;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.List;

public class AllomancyZinc extends AllomancyManifestation
{
	public AllomancyZinc(Metals.MetalType metalType)
	{
		super(metalType);
	}

	@Override
	public int getMaxState()
	{
		return 3; // 0=Single, 1=Blanket, 2=Crowd
	}

	@Override
	public String getStateName(int state)
	{
		return switch (state) {
			case 1 -> "Blanket";
			case 2 -> "Crowd";
			default -> "Single";
		};
	}

	public static int getEmotionalRange(double strength)
	{
		// Zinc redesign: 12 at 0-1, +1 per 2 strength, cap 24 (no limit-breaking yet)
		int s = (int) Math.floor(strength);
		int range = 12 + (Math.max(0, s) / 2);
		return Math.min(24, Math.max(12, range));
	}

	@Override
	public int getRange(ISpiritweb data)
	{
		if (!isActive(data)) return 0;
		return getEmotionalRange(getStrength(data, false));
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode)
	{
		super.onModeChange(data, lastMode);
		if (getMode(data) == 0 && data.getLiving() != null && !data.getLiving().level().isClientSide()) {
			EmotionalAllomancyManager.clearCaster(true, data);
			EmotionalAllomancyManager.setAbilityActive(data.getLiving().getUUID(), true, false);
		}
	}

	@Override
	public void applyEffectTick(ISpiritweb data)
	{
		// Client visuals handled by EmotionalOverlayHandler.
		if (data.getLiving().level().isClientSide()) return;
		if (!(data.getLiving() instanceof Player player)) {
			return;
		}
		// Ability must be active (Riot key) while burning. Burning alone does nothing.
		if (!EmotionalAllomancyManager.isAbilityActive(player.getUUID(), true)) {
			EmotionalAllomancyManager.revertEffectsOnly(true, data);
			return;
		}

		int state = data.getState(this);
		int range = getRange(data);
		List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);
		EmotionalAllomancyManager.tickZincRedesigned(data, this, player, state, range, targets);
	}
}
