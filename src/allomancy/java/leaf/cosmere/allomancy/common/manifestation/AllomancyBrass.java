/*
 * File updated ~ 15 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.api.Metals;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.List;

public class AllomancyBrass extends AllomancyManifestation
{
	public AllomancyBrass(Metals.MetalType metalType)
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

	@Override
	public int getRange(ISpiritweb data)
	{
		if (!isActive(data)) return 0;
		return AllomancyZinc.getEmotionalRange(getStrength(data, false));
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode)
	{
		super.onModeChange(data, lastMode);
		if (getMode(data) == 0 && data.getLiving() != null && !data.getLiving().level().isClientSide()) {
			EmotionalAllomancyManager.clearCaster(false, data);
			EmotionalAllomancyManager.setAbilityActive(data.getLiving().getUUID(), false, false);
		}
	}

	@Override
	public void applyEffectTick(ISpiritweb data)
	{
		if (data.getLiving().level().isClientSide()) return;
		if (!(data.getLiving() instanceof Player player)) return;
		// Ability must be active (Soothe key) while burning. Burning alone does nothing.
		if (!EmotionalAllomancyManager.isAbilityActive(player.getUUID(), false)) {
			EmotionalAllomancyManager.revertEffectsOnly(false, data);
			return;
		}

		int state = data.getState(this);
		int range = getRange(data);
		List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);
		EmotionalAllomancyManager.tick(false, data, this, targets);
	}
}
