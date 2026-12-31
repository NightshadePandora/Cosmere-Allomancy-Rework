/*
 * File updated ~ 2026
 */
package leaf.cosmere.allomancy.client;

import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.util.List;

@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = Allomancy.MODID, value = Dist.CLIENT)
public class TinVisionHandler {
	private static final ResourceLocation TIN_SHADER = Allomancy.rl("shaders/post/tin.json");
	private static boolean active = false;
	private static float currentStrength = 0.0F;
	private static float currentFlaring = 0.0F;
	private static int lastW = -1;
	private static int lastH = -1;

	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			disable(mc);
			return;
		}

		TinState tin = getTinState(mc);
		if (tin.active) {
			float brightness = mc.level.getSkyDarken(1.0F);
			float local = mc.level.getMaxLocalRawBrightness(mc.player.blockPosition()) / 15.0F;
			float lightLevel = Mth.clamp((1.0F - brightness) * 0.7F + local * 0.3F, 0.0F, 1.0F);
			float ramp = (float) Math.pow(lightLevel, 0.35D);
			float targetStrength = (0.30F + (ramp * 4.80F));
			// Block-light driven scaling (global): keep light level 0 exactly as before; boost 1+.
			int blockLight = 0;
			try { blockLight = mc.level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, mc.player.blockPosition()); } catch (Throwable ignored) {}
			if (blockLight > 0) {
				float bl = Mth.clamp(blockLight / 15.0F, 0.0F, 1.0F);
				float blRamp = (float) Math.pow(bl, 0.60D);
				targetStrength = (0.30F + (ramp * 4.80F)) * (1.0F + (0.35F * blRamp) + (1.25F * bl));
			}
			if (tin.flaring) targetStrength *= 2.0F; // flaring = double
			float targetFlaring = tin.flaring ? 1.0F : 0.0F;
			currentStrength = Mth.lerp(0.18F, currentStrength, targetStrength);
			currentFlaring = Mth.lerp(0.20F, currentFlaring, targetFlaring);
			enableOrUpdate(mc);
		} else {
			currentStrength = Mth.lerp(0.20F, currentStrength, 0.0F);
			currentFlaring = Mth.lerp(0.20F, currentFlaring, 0.0F);
			if (active && currentStrength < 0.02F) {
				disable(mc);
			} else if (active) {
				enableOrUpdate(mc);
			}
		}
	}

	public static void reset() {
		disable(Minecraft.getInstance());
	}

	private static void enableOrUpdate(Minecraft mc) {
		try {
			PostChain chain = mc.gameRenderer.currentEffect();
			if (chain == null || !active) {
				// only load if no other effect is active
				if (chain == null) {
					mc.gameRenderer.loadEffect(TIN_SHADER);
					chain = mc.gameRenderer.currentEffect();
					active = chain != null;
					lastW = -1; lastH = -1;
				} else {
					// another shader active; don't override
					active = false;
					return;
				}
			}
			if (chain == null) { active = false; return; }
			// resize if needed
			int w = mc.getWindow().getWidth();
			int h = mc.getWindow().getHeight();
			if (w != lastW || h != lastH) {
				chain.resize(w, h);
				lastW = w; lastH = h;
			}
			setUniform(chain, "Strength", currentStrength);
			setUniform(chain, "Flaring", currentFlaring);
		} catch (Throwable ignored) {
			active = false;
		}
	}

	@SuppressWarnings("unchecked")
	private static void setUniform(PostChain chain, String name, float value) {
		try {
			Field passesField = null;
			Class<?> c = chain.getClass();
			while (c != null && passesField == null) {
				try { passesField = c.getDeclaredField("passes"); } catch (NoSuchFieldException ignored) { c = c.getSuperclass(); }
			}
			if (passesField == null) {
				// try SRG-ish name fallback
				c = chain.getClass();
				while (c != null && passesField == null) {
					try { passesField = c.getDeclaredField("f_110009_"); } catch (NoSuchFieldException ignored) { c = c.getSuperclass(); }
				}
			}
			if (passesField == null) return;
			passesField.setAccessible(true);
			Object passesObj = passesField.get(chain);
			if (!(passesObj instanceof List<?> passes)) return;
			for (Object pass : passes) {
				if (pass == null) continue;
				try {
					// PostPass.getEffect().safeGetUniform(name).set(value)
					java.lang.reflect.Method getEffect = pass.getClass().getMethod("getEffect");
					Object effect = getEffect.invoke(pass);
					if (effect == null) continue;
					java.lang.reflect.Method safeGetUniform = effect.getClass().getMethod("safeGetUniform", String.class);
					Object uniform = safeGetUniform.invoke(effect, name);
					if (uniform == null) continue;
					java.lang.reflect.Method set = uniform.getClass().getMethod("set", float.class);
					set.invoke(uniform, value);
				} catch (Throwable ignored) {
					// try SRG names
					try {
						java.lang.reflect.Method getEffect = pass.getClass().getMethod("m_110074_");
						Object effect = getEffect.invoke(pass);
						if (effect == null) continue;
						java.lang.reflect.Method safeGetUniform = effect.getClass().getMethod("m_110083_", String.class);
						Object uniform = safeGetUniform.invoke(effect, name);
						if (uniform == null) continue;
						java.lang.reflect.Method set = uniform.getClass().getMethod("m_5673_", float.class);
						set.invoke(uniform, value);
					} catch (Throwable ignored2) {}
				}
			}
		} catch (Throwable ignored) {}
	}

	private static void disable(Minecraft mc) {
		try {
			if (active && mc != null && mc.gameRenderer != null) {
				PostChain chain = mc.gameRenderer.currentEffect();
				// only shut down if it's ours (or we think it is)
				if (chain != null) {
					mc.gameRenderer.shutdownEffect();
				}
			}
		} catch (Throwable ignored) {}
		active = false;
		currentStrength = 0.0F;
		currentFlaring = 0.0F;
		lastW = -1; lastH = -1;
	}

	private static TinState getTinState(Minecraft mc) {
		try {
			var opt = SpiritwebCapability.get(mc.player);
			if (opt == null || !opt.isPresent()) return new TinState(false, false);
			var data = opt.resolve().orElse(null);
			if (data == null) return new TinState(false, false);
			var tin = AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.TIN).get();
			boolean activeTin = tin != null && tin.isActive(data);
			boolean flaring = activeTin && tin.getMode(data) > 1;
			return new TinState(activeTin, flaring);
		} catch (Throwable ignored) {
			return new TinState(false, false);
		}
	}

	private record TinState(boolean active, boolean flaring) {}
}
