/*
 * File updated ~ 7 - 10 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.api.Metals;
import leaf.cosmere.api.spiritweb.ISpiritweb;

public class AllomancyTin extends AllomancyManifestation
{
	public AllomancyTin(Metals.MetalType metalType)
	{
		super(metalType);
	}

	@Override
	public void onModeChange(ISpiritweb data, int lastMode) {
		super.onModeChange(data, lastMode);
		// Tin visuals are handled client-side; sound effects will be revisited later.
	}

	@Override
	public void applyEffectTick(ISpiritweb data)
	{
		// Intentionally no gameplay-side effect here. Tin is a client-side brightness/glare visual for now.
	}
}
