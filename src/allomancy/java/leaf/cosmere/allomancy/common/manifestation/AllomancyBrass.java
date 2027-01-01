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
	public void applyEffectTick(ISpiritweb data)
	{
		if (data.getLiving().level().isClientSide()) return;
		if (!(data.getLiving() instanceof Player player)) return;

		int state = data.getState(this);
		int range = getRange(data);
		List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);

		// Slice 2: targeting only. Slice 3: apply soothing (status effect reduction / numb).
		for (LivingEntity e : targets) {
			if (e instanceof Mob mob) {
				mob.setNoAi(false);
			}
		}
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode)
	{
		super.onModeChange(data, lastMode);
	}
}
