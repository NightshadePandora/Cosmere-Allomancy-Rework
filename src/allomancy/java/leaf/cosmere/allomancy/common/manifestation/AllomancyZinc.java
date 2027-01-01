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
		int s = (int) Math.floor(strength);
		if (s <= 4) return 8;
		return 8 + 2 * ((s - 1) / 4);
	}

	@Override
	public int getRange(ISpiritweb data)
	{
		if (!isActive(data)) return 0;
		return getEmotionalRange(getStrength(data, false));
	}

	@Override
	public void applyEffectTick(ISpiritweb data)
	{
		// Client visuals handled by EmotionalOverlayHandler.
		if (data.getLiving().level().isClientSide()) return;
		if (!(data.getLiving() instanceof Player player)) {
			// mobs-as-casters not supported for now
			return;
		}

		int state = data.getState(this);
		int range = getRange(data);
		List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);

		// Slice 2: targeting only. Slice 3: apply rioting (status effect amplification / frenzy).
		for (LivingEntity e : targets) {
			if (e instanceof Mob mob) {
				mob.setNoAi(false);
			}
		}
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode)
	{
		// Slice 3 will handle revert/cleanup when burning stops.
		super.onModeChange(data, lastMode);
	}
}
