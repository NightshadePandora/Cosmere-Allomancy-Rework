/*
 * File updated ~ 2026
 */
package leaf.cosmere.allomancy.client;

import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import leaf.cosmere.allomancy.common.Allomancy;

@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = Allomancy.MODID, value = Dist.CLIENT)
public class TinVisionHandler {
	private static boolean active = false;
	private static double originalGamma = -1.0D;
	private static double currentBoost = 0.0D;

	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			forceRestore(mc);
			return;
		}

		boolean tinActive = isTinActive(mc);
		if (tinActive) {
			if (!active) {
				originalGamma = mc.options.gamma().get();
				active = true;
			}
			// target boost: enough to lift darkness, but conservative
			currentBoost = Mth.lerp(0.15D, currentBoost, 0.65D);
			applyGamma(mc, originalGamma + currentBoost);
		} else {
			if (active) {
				currentBoost = Mth.lerp(0.20D, currentBoost, 0.0D);
				applyGamma(mc, originalGamma + currentBoost);
				if (Math.abs(currentBoost) < 0.01D) {
					forceRestore(mc);
				}
			} else {
				// conservative cleanup: if somehow gamma was left boosted, do nothing destructive
			}
		}
	}

	@SubscribeEvent
	public static void onRenderGui(RenderGuiEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		if (currentBoost <= 0.01D) return;
		float brightness = mc.level.getSkyDarken(1.0F);
		// brighter environment => more glare; darkness still gets gamma lift
		float env = Mth.clamp((1.0F - brightness) * 0.8F + mc.level.getMaxLocalRawBrightness(mc.player.blockPosition()) / 15.0F * 0.2F, 0.0F, 1.0F);
		float alpha = (float) (0.03D + (currentBoost * 0.05D) + (env * 0.06D));
		alpha = Mth.clamp(alpha, 0.0F, 0.18F);
		int a = ((int) (alpha * 255.0F) & 0xFF) << 24;
		int color = a | 0xFFF7E7; // warm pale glare
		GuiGraphics g = event.getGuiGraphics();
		g.fill(0, 0, g.guiWidth(), g.guiHeight(), color);
	}

	public static void reset() {
		forceRestore(Minecraft.getInstance());
	}

	private static boolean isTinActive(Minecraft mc) {
		try {
			var opt = SpiritwebCapability.get(mc.player);
			if (opt == null || !opt.isPresent()) return false;
			var data = opt.resolve().orElse(null);
			if (data == null) return false;
			var tin = AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.TIN).get();
			return tin != null && tin.isActive(data);
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static void applyGamma(Minecraft mc, double value) {
		try {
			double clamped = Mth.clamp(value, 0.0D, 1.5D);
			mc.options.gamma().set(clamped);
		} catch (Throwable ignored) {}
	}

	private static void forceRestore(Minecraft mc) {
		try {
			if (active && mc != null && mc.options != null && originalGamma >= 0.0D) {
				mc.options.gamma().set(Mth.clamp(originalGamma, 0.0D, 1.5D));
			}
		} catch (Throwable ignored) {}
		active = false;
		currentBoost = 0.0D;
		originalGamma = -1.0D;
	}
}
