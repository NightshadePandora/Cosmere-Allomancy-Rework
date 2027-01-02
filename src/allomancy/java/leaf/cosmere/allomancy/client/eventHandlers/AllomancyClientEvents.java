/*
 * File updated ~ 8 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.client.eventHandlers;

import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.capabilities.world.IScadrial;
import leaf.cosmere.allomancy.common.capabilities.world.ScadrialCapability;
import leaf.cosmere.allomancy.common.manifestation.AllomancyIronSteel;
import leaf.cosmere.allomancy.client.TinVisionHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.client.event.ViewportEvent;

import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.Optional;

@Mod.EventBusSubscriber(modid = Allomancy.MODID, value = Dist.CLIENT)
public class AllomancyClientEvents
{
	private static int hudRefreshTicks = 0;
	private static boolean wasDead = false;

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRecipesUpdated(final RecipesUpdatedEvent event)
	{
		AllomancyIronSteel.invalidateWhitelist();
	}

	@SubscribeEvent
	public static void onRenderFog(ViewportEvent.RenderFog event)
	{
		final Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		Level level = mc.level;

		//check dimension -
		if (player == null || event.getCamera().getFluidInCamera() != FogType.NONE)
		{
			return;
		}

		//check capability
		// todo - check this only happens to whatever dimension scadrial is attached to. currently overworld.
		LazyOptional<IScadrial> cap = ScadrialCapability.get(level);
		final Optional<IScadrial> resolve = cap.resolve();

		if (!cap.isPresent() || resolve.isEmpty())
		{
			return;
		}

		//must exist
		ScadrialCapability scadrial = (ScadrialCapability) resolve.get();

		scadrial.tickFog(event, player);
	}

	

	@SubscribeEvent
	public static void onClientLogin(ClientPlayerNetworkEvent.LoggingIn event)
	{
		TinVisionHandler.reset();
		scheduleHudRefresh(true);
	}

	@SubscribeEvent
	public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event)
	{
		TinVisionHandler.reset();
	}

	@SubscribeEvent
	public static void onClientRespawn(ClientPlayerNetworkEvent.Clone event)
	{
		TinVisionHandler.reset();
		scheduleHudRefresh(true);
	}

	private static boolean lastAltHeldSent = false;

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event)
	{
		TinVisionHandler.onClientTick(event);
		if (event.phase != TickEvent.Phase.END) return;
		handleEmotionalToggleKeys();
		Minecraft mc = Minecraft.getInstance();
		boolean alt = net.minecraft.client.gui.screens.Screen.hasAltDown();
		if (alt != lastAltHeldSent && mc.player != null) {
			lastAltHeldSent = alt;
			leaf.cosmere.allomancy.common.Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.SetEmotionalAltHeldMessage(alt));
		}
		enforceEmotionalHoldForLowStrength(mc);
		boolean dead = (mc.player != null && mc.player.isDeadOrDying()) || mc.screen instanceof net.minecraft.client.gui.screens.DeathScreen;
		if (dead) {
			wasDead = true;
			if (hudRefreshTicks <= 0) scheduleHudRefresh(true);
		} else if (wasDead && mc.player != null) {
			wasDead = false;
			scheduleHudRefresh(true);
		}
		if (hudRefreshTicks <= 0) return;
		hudRefreshTicks--;
		// refresh every tick while recovering to fight HUD freeze after respawn/death screen
		refreshHud(true);
	}

	@SubscribeEvent
	public static void onMouseScroll(InputEvent.MouseScrollingEvent event)
	{
		// HUD scroll priority fix: return early when alternate HUD control keybind is held
		try {
			Class<?> kb = Class.forName("me.verdi_shade.alternative_cosmere_hud.Keybindings");
			java.lang.reflect.Field f = kb.getField("HUD_CONTROL");
			Object key = f.get(null);
			if (key instanceof net.minecraft.client.KeyMapping km && km.isDown()) return;
		} catch (Throwable ignored) {}

		final Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		double delta = event.getScrollDelta();
		if (delta == 0) return;
		int step = net.minecraft.client.gui.screens.Screen.hasAltDown() ? 1 : 5;
		int change = delta > 0 ? step : -step;

		boolean handled = false;
		if (AllomancyIronSteel.isRopePullHeldClient) {
			AllomancyIronSteel.adjustRopeStrength(false, change);
			mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("Iron pull strength: " + AllomancyIronSteel.getRopeStrength(false) + "%"), true);
			handled = true;
		}
		if (AllomancyIronSteel.isRopePushHeldClient) {
			AllomancyIronSteel.adjustRopeStrength(true, change);
			mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("Steel push strength: " + AllomancyIronSteel.getRopeStrength(true) + "%"), true);
			handled = true;
		}

		// Ported: flight/precision push strength scroll (Steel Flight state, not near-ground only for flight)
		if (!handled) {
			// simple: when steel push key held in steel flight state, adjust flight strength
			try {
				boolean pushHeld = leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_STEEL_PUSH.isDown();
				boolean rightClickHeld = mc.options.keyUse.isDown();
				if (pushHeld || rightClickHeld) {
					leaf.cosmere.allomancy.common.manifestation.AllomancyIronSteel steel =
						(leaf.cosmere.allomancy.common.manifestation.AllomancyIronSteel) leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(leaf.cosmere.api.Metals.MetalType.STEEL).get();
					if (steel != null) {
						boolean changed = false;
						if (pushHeld) { AllomancyIronSteel.adjustFlightPushStrengthPct(change); changed = true; }
						if (rightClickHeld && !AllomancyIronSteel.isRopePushHeldClient) { AllomancyIronSteel.adjustPrecisionPushStrengthPct(change); changed = true; }
						if (changed) {
							mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("Steel push: Flight " + AllomancyIronSteel.getFlightPushStrengthPct() + "% | Precision " + AllomancyIronSteel.getPrecisionPushStrengthPct() + "%"), true);
							net.minecraft.nbt.CompoundTag nbt = new net.minecraft.nbt.CompoundTag();
							nbt.putBoolean("strengthOnly", true);
							nbt.putInt("flightPushPct", AllomancyIronSteel.getFlightPushStrengthPct());
							nbt.putInt("precisionPushPct", AllomancyIronSteel.getPrecisionPushStrengthPct());
							Allomancy.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.SyncPushPullMessage(nbt));
							Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.SetPushStrengthMessage(AllomancyIronSteel.getFlightPushStrengthPct(), AllomancyIronSteel.getPrecisionPushStrengthPct()));
							event.setCanceled(true);
						}
					}
				}
			} catch (Throwable ignored) {}
			return;
		}

		if (handled) event.setCanceled(true);
	}

	private static void scheduleHudRefresh(boolean hardReset)
	{
		hudRefreshTicks = 60; // retry over 3 seconds; spiritweb sync can arrive after respawn
		refreshHud(hardReset);
	}

	private static void refreshHud()
	{
		refreshHud(false);
	}

	private static void refreshHud(boolean hardReset)
	{
		try {
			if (hardReset) {
				// Root cause of freeze: SpiritwebHandling caches stale spiritweb across death/respawn.
				try {
					Class<?> sh = Class.forName("me.verdi_shade.alternative_cosmere_hud.SpiritwebHandling");
					tryResetHudField(sh, "spiritweb", null);
				} catch (Throwable ignored) {}
			}
			Class<?> c = Class.forName("me.verdi_shade.alternative_cosmere_hud.HudPersistentData");
			if (hardReset) {
				try { c.getMethod("setAllomancySelectedPair", int.class).invoke(null, 0); } catch (Throwable ignored) {}
				try { c.getMethod("setFeruchemySelectedPair", int.class).invoke(null, 0); } catch (Throwable ignored) {}
				try { tryResetHudField(c, "is_feruchemy", false); } catch (Throwable ignored) {}
			}
			// Avoid destructive array resets; they can leave the HUD in an invalid frozen state.
			c.getMethod("update_availability_arrays").invoke(null);
			if (hardReset) {
				try { c.getMethod("update_availability_arrays").invoke(null); } catch (Throwable ignored) {}
			}
		} catch (Throwable ignored) {
			// optional HUD not present
		}
	}

	private static void tryResetHudField(Class<?> c, String name, Object value)
	{
		try {
			java.lang.reflect.Field f = c.getDeclaredField(name);
			f.setAccessible(true);
			f.set(null, value);
		} catch (Throwable ignored) {}
	}

	private static void tryResetHudIntArray(Class<?> c, String name)
	{
		try {
			java.lang.reflect.Field f = c.getDeclaredField(name);
			f.setAccessible(true);
			Object v = f.get(null);
			if (v instanceof int[] arr) Arrays.fill(arr, 0);
		} catch (Throwable ignored) {}
	}

	private static int riotHoldTicks = 0;
	private static int sootheHoldTicks = 0;
	private static boolean riotRadialOpened = false;
	private static boolean sootheRadialOpened = false;

	private static void enforceEmotionalHoldForLowStrength(Minecraft mc) {
		if (mc.player == null) return;
		leaf.cosmere.common.cap.entity.SpiritwebCapability.get(mc.player).ifPresent(data -> {
			for (leaf.cosmere.api.Metals.MetalType metal : new leaf.cosmere.api.Metals.MetalType[]{leaf.cosmere.api.Metals.MetalType.ZINC, leaf.cosmere.api.Metals.MetalType.BRASS}) {
				var manifestation = leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(metal).get();
				if (manifestation == null || !manifestation.isActive(data)) continue;
				double strength = manifestation.getStrength(data, false);
				if (strength >= 14) continue;
				boolean riot = metal == leaf.cosmere.api.Metals.MetalType.ZINC;
				boolean heldRiotKey = (riot ? leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_RIOT : leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_SOOTHE).isDown();
				var activatorKey = leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_POWER.get(metal);
				boolean heldActivator = activatorKey != null && !activatorKey.isUnbound() && activatorKey.isDown();
				if (!heldRiotKey && !heldActivator) {
					leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.SetSelectedManifestationMessage(manifestation));
					leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.ChangeManifestationModeMessage(manifestation, -manifestation.getMode(data)));
				}
			}
		});
	}

	private static void handleEmotionalToggleKeys() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		if (mc.screen instanceof leaf.cosmere.allomancy.client.gui.EmotionalEffectRadialScreen) {
			riotHoldTicks = 0; sootheHoldTicks = 0; riotRadialOpened = false; sootheRadialOpened = false;
			return;
		}
		handleEmotionalHoldTap(mc, leaf.cosmere.api.Metals.MetalType.ZINC, leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_RIOT, true);
		handleEmotionalHoldTap(mc, leaf.cosmere.api.Metals.MetalType.BRASS, leaf.cosmere.allomancy.client.AllomancyKeybindings.ALLOMANCY_SOOTHE, false);
	}

	private static void handleEmotionalHoldTap(Minecraft mc, leaf.cosmere.api.Metals.MetalType metal, net.minecraft.client.KeyMapping key, boolean riot) {
		boolean down = key.isDown();
		int hold = riot ? riotHoldTicks : sootheHoldTicks;
		boolean opened = riot ? riotRadialOpened : sootheRadialOpened;
		final boolean openedBefore = opened;
		if (down) {
			hold++;
			final int holdNow = hold;
			leaf.cosmere.common.cap.entity.SpiritwebCapability.get(mc.player).ifPresent(data -> {
				var manifestation = leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(metal).get();
				if (manifestation == null) return;
				double strength = manifestation.getStrength(data, false);
				if (strength < 14) {
					// <14: hold-to-use (active while held)
					if (!manifestation.isActive(data)) {
						leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.SetSelectedManifestationMessage(manifestation));
						leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.ChangeManifestationModeMessage(manifestation, (-manifestation.getMode(data)) + 1));
					}
					return;
				}
				if (!manifestation.isActive(data)) return;
				if (!openedBefore && holdNow >= 8) {
					boolean zincActive = leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(leaf.cosmere.api.Metals.MetalType.ZINC).get().isActive(data);
					boolean brassActive = leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(leaf.cosmere.api.Metals.MetalType.BRASS).get().isActive(data);
					mc.setScreen(new leaf.cosmere.allomancy.client.gui.EmotionalEffectRadialScreen(zincActive, brassActive));
				}
			});
			opened = openedBefore || mc.screen instanceof leaf.cosmere.allomancy.client.gui.EmotionalEffectRadialScreen;
		} else {
			if (hold > 0) {
				final int holdNow = hold;
				leaf.cosmere.common.cap.entity.SpiritwebCapability.get(mc.player).ifPresent(data -> {
					var manifestation = leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(metal).get();
					if (manifestation == null) return;
					double strength = manifestation.getStrength(data, false);
					if (strength < 14) {
						// Alt+tap while burning (<14 hold-to-use): mark toggle (will apply if released quickly)
						if (holdNow < 8 && net.minecraft.client.gui.screens.Screen.hasAltDown() && manifestation.isActive(data)) {
							int state = data.getState(manifestation);
							boolean batch = state == 1 || state == 2;
							int id = -1;
							if (!batch) {
								int range = leaf.cosmere.allomancy.common.manifestation.AllomancyZinc.getEmotionalRange(strength);
								var hit = leaf.cosmere.api.helpers.PlayerHelper.pickWithRange(mc.player, range);
								if (hit instanceof net.minecraft.world.phys.EntityHitResult ehr) id = ehr.getEntity().getId();
							}
							leaf.cosmere.allomancy.common.Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.ToggleMarkedEmotionalTargetMessage(metal, id, batch));
						}
						// release = deactivate
						if (manifestation.isActive(data)) {
							leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.SetSelectedManifestationMessage(manifestation));
							leaf.cosmere.common.Cosmere.packetHandler().sendToServer(new leaf.cosmere.common.network.packets.ChangeManifestationModeMessage(manifestation, -manifestation.getMode(data)));
						}
						return;
					}
					// 14+: Alt+tap marks. Sneak+tap toggles 14+ target (legacy). Hold opens radial.
					if (holdNow < 8 && !openedBefore && manifestation.isActive(data) && net.minecraft.client.gui.screens.Screen.hasAltDown()) {
						int state = data.getState(manifestation);
						boolean batch = state == 1 || state == 2;
						int id = -1;
						if (!batch) {
							int range = leaf.cosmere.allomancy.common.manifestation.AllomancyZinc.getEmotionalRange(strength);
							var hit = leaf.cosmere.api.helpers.PlayerHelper.pickWithRange(mc.player, range);
							if (hit instanceof net.minecraft.world.phys.EntityHitResult ehr) id = ehr.getEntity().getId();
						}
						leaf.cosmere.allomancy.common.Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.ToggleMarkedEmotionalTargetMessage(metal, id, batch));
						return;
					}
					if (holdNow < 8 && !openedBefore && manifestation.isActive(data) && mc.player.isShiftKeyDown()) {
						int range = leaf.cosmere.allomancy.common.manifestation.AllomancyZinc.getEmotionalRange(strength);
						var hit = leaf.cosmere.api.helpers.PlayerHelper.pickWithRange(mc.player, range);
						if (hit instanceof net.minecraft.world.phys.EntityHitResult ehr) {
							int id = ehr.getEntity().getId();
							leaf.cosmere.allomancy.client.EmotionalOverlayHandler.toggleClientTarget(riot, id);
							leaf.cosmere.allomancy.common.Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.EntityAllomancyActivateMessage(metal, true, id));
						}
					}
				});
			}
			hold = 0;
			opened = false;
		}
		if (riot) { riotHoldTicks = hold; riotRadialOpened = opened; }
		else { sootheHoldTicks = hold; sootheRadialOpened = opened; }
	}
}
