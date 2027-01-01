package leaf.cosmere.allomancy.common.effects;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;

public class FrenzyEffect extends MobEffect
{
	public FrenzyEffect(MobEffectCategory category, int color)
	{
		super(category, color);
	}

	@Override
	public boolean isDurationEffectTick(int duration, int amplifier)
	{
		return true;
	}

	@Override
	public void applyEffectTick(LivingEntity livingEntity, int amplifier)
	{
		// Behavior wiring is added in Zinc/Brass slices (mob aggression / player effects).
	}
}
