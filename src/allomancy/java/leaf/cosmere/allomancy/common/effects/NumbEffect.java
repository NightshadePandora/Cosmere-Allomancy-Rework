package leaf.cosmere.allomancy.common.effects;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

public class NumbEffect extends MobEffect
{
	public NumbEffect(MobEffectCategory category, int color)
	{
		super(category, color);
		this.addAttributeModifier(Attributes.MOVEMENT_SPEED, "b8f0e9d2-3e1a-4f2c-9c0d-6f7a1b2c3d4e", -0.15D, AttributeModifier.Operation.MULTIPLY_TOTAL);
		this.addAttributeModifier(Attributes.ATTACK_DAMAGE, "d1a2b3c4-5e6f-4a7b-8c9d-0e1f2a3b4c5d", -0.15D, AttributeModifier.Operation.ADDITION);
	}
}
