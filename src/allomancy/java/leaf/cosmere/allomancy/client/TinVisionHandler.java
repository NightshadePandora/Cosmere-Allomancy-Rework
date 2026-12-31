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
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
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
	private static float gain = 0.0F;
	private static float glare = 0.0F;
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
		float targetGain = 0.0F;
		float targetGlare = 0.0F;
		if (tin.active) {
			double light = sampleLocalLight(mc); // 0..15 (block+sky), trilinear
			// Constraint: light level 0 stays the same for both burning and flaring.
			if (light > 0.001D) {
				float sense = tin.flaring ? 2.0F : 1.0F;
				double lightNorm = Mth.clamp(light, 0.0D, 15.0D) / 15.0D;
				double exposure = sense * lightNorm;
				targetGain = (float) (sense * (0.20D + 0.80D * lightNorm));
				targetGlare = (float) Mth.clamp((exposure - 0.25D) / 0.75D, 0.0D, 1.0D);
			}
		}

		gain = approach(gain, targetGain, 0.15F);
		glare = approach(glare, targetGlare, 0.04F);

		if (gain >= 0.01F || glare >= 0.01F || active) {
			if (gain < 0.01F && glare < 0.01F) {
				disable(mc);
			} else {
				enableOrUpdate(mc);
			}
		}
	}

	private static float approach(float current, float target, float step) {
		if (current < target) return Math.min(target, current + step);
		if (current > target) return Math.max(target, current - step);
		return current;
	}

	// Trilinear local light sample (Invested-style), based on actual local light.
	private static double sampleLocalLight(Minecraft mc) {
		Vec3 eye = mc.player.getEyePosition();
		double x = eye.x - 0.5D;
		double y = eye.y - 0.5D;
		double z = eye.z - 0.5D;
		int x0 = Mth.floor(x);
		int y0 = Mth.floor(y);
		int z0 = Mth.floor(z);
		double dx = x - x0;
		double dy = y - y0;
		double dz = z - z0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double total = 0.0D;
		for (int ix = 0; ix <= 1; ix++) {
			double wx = ix == 0 ? 1.0D - dx : dx;
			for (int iy = 0; iy <= 1; iy++) {
				double wy = iy == 0 ? 1.0D - dy : dy;
				for (int iz = 0; iz <= 1; iz++) {
					double w = wx * wy * (iz == 0 ? 1.0D - dz : dz);
					if (w <= 0.0D) continue;
					pos.set(x0 + ix, y0 + iy, z0 + iz);
					// Use max local raw brightness (like Invested). 0 = no effect (same for burning/flaring).
					int bl = mc.level.getMaxLocalRawBrightness(pos);
					total += w * bl;
				}
			}
		}
		return total;
	}

	public static void reset() {
		disable(Minecraft.getInstance());
	}

	private static void enableOrUpdate(Minecraft mc) {
		try {
			PostChain chain = mc.gameRenderer.currentEffect();
			if (chain == null || !active) {
				if (chain == null) {
					mc.gameRenderer.loadEffect(TIN_SHADER);
					chain = mc.gameRenderer.currentEffect();
					active = chain != null;
					lastW = -1;
					lastH = -1;
				} else {
					active = false;
					return;
				}
			}
			if (chain == null) {
				active = false;
				return;
			}
			int w = mc.getWindow().getWidth();
			int h = mc.getWindow().getHeight();
			if (w != lastW || h != lastH) {
				chain.resize(w, h);
				lastW = w;
				lastH = h;
			}
			setUniform(chain, "Gain", gain);
			setUniform(chain, "Glare", glare);
			setUniform(chain, "Floor", 0.08F);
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
					Object effect = invokeNoArg(pass, "getEffect", "m_110074_");
					if (effect == null) continue;
					Object uniform = invokeString(effect, "safeGetUniform", "m_110083_", name);
					if (uniform == null) continue;
					invokeFloat(uniform, value, "set", "m_5805_", "m_5673_");
				} catch (Throwable ignored) {}
			}
		} catch (Throwable ignored) {}
	}

	private static Object invokeNoArg(Object obj, String... names) throws Exception {
		for (String n : names) {
			try {
				java.lang.reflect.Method m = obj.getClass().getMethod(n);
				m.setAccessible(true);
				return m.invoke(obj);
			} catch (NoSuchMethodException ignored) {}
		}
		for (java.lang.reflect.Method m : obj.getClass().getMethods()) {
			if (m.getParameterCount() == 0 && m.getReturnType().getName().contains("EffectInstance")) {
				m.setAccessible(true);
				return m.invoke(obj);
			}
		}
		return null;
	}

	private static Object invokeString(Object obj, String name1, String name2, String arg) throws Exception {
		for (String n : new String[]{name1, name2}) {
			try {
				java.lang.reflect.Method m = obj.getClass().getMethod(n, String.class);
				m.setAccessible(true);
				return m.invoke(obj, arg);
			} catch (NoSuchMethodException ignored) {}
		}
		for (java.lang.reflect.Method m : obj.getClass().getMethods()) {
			if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class && m.getReturnType().getName().contains("Uniform")) {
				m.setAccessible(true);
				return m.invoke(obj, arg);
			}
		}
		return null;
	}

	private static void invokeFloat(Object obj, float value, String... names) throws Exception {
		for (String n : names) {
			try {
				java.lang.reflect.Method m = obj.getClass().getMethod(n, float.class);
				m.setAccessible(true);
				m.invoke(obj, value);
				return;
			} catch (NoSuchMethodException ignored) {}
		}
		for (java.lang.reflect.Method m : obj.getClass().getMethods()) {
			if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == float.class && m.getReturnType() == void.class) {
				m.setAccessible(true);
				m.invoke(obj, value);
				return;
			}
		}
	}

	private static void disable(Minecraft mc) {
		try {
			if (active && mc != null && mc.gameRenderer != null) {
				PostChain chain = mc.gameRenderer.currentEffect();
				if (chain != null) {
					mc.gameRenderer.shutdownEffect();
				}
			}
		} catch (Throwable ignored) {}
		active = false;
		gain = 0.0F;
		glare = 0.0F;
		lastW = -1;
		lastH = -1;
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
