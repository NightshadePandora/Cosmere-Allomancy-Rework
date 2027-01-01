/*
 * File updated ~ 12 - 11 - 2023 ~ Leaf
 * File updated ~ 5 - 2 - 2025 ~ SoaringEaqle
 */

package leaf.cosmere.client;

import com.mojang.blaze3d.platform.InputConstants;
import leaf.cosmere.api.Activator;
import leaf.cosmere.api.CosmereAPI;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.client.gui.SpiritwebHud;
import leaf.cosmere.client.gui.ManifestationStateRadialScreen;
import leaf.cosmere.client.gui.SpiritwebMenu;
import leaf.cosmere.client.gui.SpiritwebRegistry;
import leaf.cosmere.common.Cosmere;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.fog.FogManager;
import leaf.cosmere.common.network.packets.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.InputEvent.MouseScrollingEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Cosmere.MODID, value = Dist.CLIENT)
public class ClientForgeEvents
{
	private static int stateCyclePressTicks = -1;
	private static boolean stateCycleRadialOpened = false;

	@SubscribeEvent
	public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event)
	{
		if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
		final Minecraft mc = Minecraft.getInstance();
		final LocalPlayer player = mc.player;
		if (player == null) return;
		if (mc.screen instanceof ManifestationStateRadialScreen) return;
		if (mc.screen != null) {
			stateCyclePressTicks = -1;
			stateCycleRadialOpened = false;
			return;
		}

		boolean down = Keybindings.MANIFESTATION_STATE_CYCLE.isDown();

		if (down) {
			if (stateCyclePressTicks < 0) stateCyclePressTicks = 0;
			stateCyclePressTicks++;
			if (!stateCycleRadialOpened && stateCyclePressTicks >= 6) {
				SpiritwebCapability.get(player).ifPresent(spiritweb -> {
					Manifestation selected = getActiveSelectedManifestation(spiritweb);
					if (selected != null && selected.getMaxState() > 1) {
						mc.setScreen(new ManifestationStateRadialScreen(selected));
						stateCycleRadialOpened = true;
					}
				});
			}
		} else {
			if (stateCyclePressTicks >= 0 && !stateCycleRadialOpened) {
				SpiritwebCapability.get(player).ifPresent(spiritweb -> {
					Manifestation selected = getActiveSelectedManifestation(spiritweb);
					if (selected == null || selected.getMaxState() <= 1) {
						player.displayClientMessage(Component.literal("No stateable manifestation selected"), true);
						return;
					}
					int next = spiritweb.getState(selected) + 1;
					if (next >= selected.getMaxState()) next = 0;
					// Mist Flight disabled/gated for Iron/Steel only
					net.minecraft.resources.ResourceLocation id = selected.getRegistryName();
					boolean isIronSteel = id != null && ("iron".equals(id.getPath()) || "steel".equals(id.getPath()));
					if (isIronSteel && next == 2) next = 0;
					Cosmere.packetHandler().sendToServer(new ChangeManifestationStateMessage(selected, next));
					spiritweb.setState(selected, next);
					player.displayClientMessage(Component.literal(selected.getStateName(next)), true);
				});
			}
			stateCyclePressTicks = -1;
			stateCycleRadialOpened = false;
		}
	}

	@SubscribeEvent
	public static void handleScroll(MouseScrollingEvent event)
	{
		final LocalPlayer player = Minecraft.getInstance().player;
		final ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);

		SpiritwebCapability.get(player).ifPresent(spiritweb ->
		{

			if (held.isEmpty() && player.isCrouching() && event.isRightDown())
			{
				final int delta = Mth.clamp((int) Math.round(event.getScrollDelta()), -1, 1);

				Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(spiritweb.getSelectedManifestation(), delta));

				event.setCanceled(true);

			}
		});
	}

	@SubscribeEvent
	public static void onInput(InputEvent event)
	{
		final LocalPlayer player = Minecraft.getInstance().player;

		if (player == null)
		{
			return;
		}

		SpiritwebCapability.get(player).ifPresent(spiritweb ->
		{
			if (Keybindings.MANIFESTATION_MENU.consumeClick())
			{
				SpiritwebRegistry.getInstance().clear();
				SpiritwebCapability.get(player).ifPresent( (iSpiritweb ->
				{
					iSpiritweb.getSubmodules().forEach( ((manifestationTypes, iSpiritwebSubmodule) -> {
						iSpiritwebSubmodule.registerMenu();
					}));
				}));
				Minecraft.getInstance().setScreen(new SpiritwebMenu(Component.literal("Spiritweb Menu"), spiritweb));
			}

			Manifestation selected = spiritweb.getSelectedManifestation();
			if (Keybindings.MANIFESTATIONS_DEACTIVATE.consumeClick())
			{
				// just deactivate
				Cosmere.packetHandler().sendToServer(new DeactivateManifestationsMessage());
				//if all powers are deactivated, the power save state is off.

			}

			//check keybinds with modifiers first?
			if (Keybindings.MANIFESTATION_PREVIOUS.consumeClick())
			{
				Cosmere.packetHandler().sendToServer(new ChangeSelectedManifestationMessage(-1));
			}
			else if (Keybindings.MANIFESTATION_NEXT.consumeClick())
			{
				Cosmere.packetHandler().sendToServer(new ChangeSelectedManifestationMessage(1));
			}

			final boolean modeIncreasePressed = Keybindings.MANIFESTATION_MODE_INCREASE.consumeClick();
			final boolean modeDecreasedPressed = Keybindings.MANIFESTATION_MODE_DECREASE.consumeClick();

			if (modeIncreasePressed || modeDecreasedPressed)
			{
				int modifier;
				if (Screen.hasShiftDown())
				{
					modifier = 5;
				}
				else if (Screen.hasControlDown())
				{
					modifier = 10;
				}
				else
				{
					modifier = 1;
				}
				Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(selected, modeIncreasePressed ? modifier : -modifier));
			}

			for (Activator activator : Keybindings.activators)
			{
				boolean isHoldAllomancyEmotional = false;
				if (activator.getCategory().equals("allomancy")) {
					String path = activator.getManifestation().getRegistryName() != null ? activator.getManifestation().getRegistryName().getPath() : "";
					if ("zinc".equals(path) || "brass".equals(path)) {
						// <14 strength: hold-to-use. >=14: keep toggle (used with tap/hold target/radial features)
						double str = activator.getManifestation().getStrength(spiritweb, false);
						if (str < 14) {
							// Only enforce hold-to-use for this specific key if it is bound; otherwise Riot/Soothe key handler owns it.
							if (!activator.getKeyMapping().isUnbound()) {
								isHoldAllomancyEmotional = true;
								boolean held = activator.getKeyMapping().isDown();
								boolean active = activator.getManifestation().isActive(spiritweb);
								if (held && !active) {
									Manifestation manifestation = activator.getManifestation();
									Cosmere.packetHandler().sendToServer(new SetSelectedManifestationMessage(manifestation));
									selected = manifestation;
									Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(selected, (-selected.getMode(spiritweb)) + 1));
								} else if (!held && active) {
									Manifestation manifestation = activator.getManifestation();
									Cosmere.packetHandler().sendToServer(new SetSelectedManifestationMessage(manifestation));
									selected = manifestation;
									Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(selected, -selected.getMode(spiritweb)));
								}
							}
						}
					}
				}
				if (isHoldAllomancyEmotional) {
					// consume clicks to avoid toggle spam
					while (activator.getKeyMapping().consumeClick()) {}
					continue;
				}
				if (activator.getKeyMapping().consumeClick())
				{
					Manifestation manifestation = activator.getManifestation();
					Cosmere.packetHandler().sendToServer(new SetSelectedManifestationMessage(manifestation));
					selected = manifestation;
					//not changing sandmastery mode because ribbon allotment. no need for the rest. might be implemented later.
					if (activator.getCategory().equals("sandmastery"))
					{
						break;
					}
					int modifier = -selected.getMode(spiritweb);

					//if inactive turn on
					if (!selected.isActive(spiritweb))
					{
						//if inactive and feruchemic ability tap 5
						//else level one
						modifier += activator.getCategory().equals("feruchemy")? -5: 1;
						Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(selected,modifier));
						spiritweb.getLiving().sendSystemMessage(Component.literal("Activated " +
								Component.translatable(selected.getTranslationKey())));

					}
					else
					{
                        Cosmere.packetHandler().sendToServer(new ChangeManifestationModeMessage(selected,modifier));
						spiritweb.getLiving().sendSystemMessage(Component.literal("Deactivated " +
								Component.translatable(selected.getTranslationKey())));
                    }
                }
			}

			//PowerSaveActivator/Saver
			boolean activateSave = Keybindings.ACTIVATE_POWER_SAVE.isDown();
			boolean savePowerState = Keybindings.SAVE_POWER_SAVE.isDown();
			if (activateSave || savePowerState)
			{
				for (ClientPowerSaveState.PowerSaves powerSave : ClientPowerSaveState.PowerSaves.values())
				{
					boolean numKeyPressed = Keybindings.getKey(powerSave.getNum()).consumeClick();
					if (numKeyPressed)
					{
						if (activateSave)
						{
							Cosmere.packetHandler().sendToServer(new TogglePowerStateMessage(powerSave.getNum()));
						}
						else if (savePowerState)
						{
							Cosmere.packetHandler().sendToServer(new SavePowerStateMessage(powerSave.getNum()));
						}
					}
				}
			}
		});
	}

	private static Manifestation getActiveSelectedManifestation(leaf.cosmere.api.spiritweb.ISpiritweb spiritweb)
	{
		Manifestation hudSelected = getHudSelectedManifestation();
		if (hudSelected != null) {
			// Sync spiritweb -> matches HUD selection so server-side/other systems agree
			Manifestation current = spiritweb.getSelectedManifestation();
			if (current != hudSelected) {
				spiritweb.setSelectedManifestation(hudSelected);
			}
			return hudSelected;
		}
		return spiritweb.getSelectedManifestation();
	}

	private static Manifestation getHudSelectedManifestation()
	{
		try {
			Class<?> hud = Class.forName("me.verdi_shade.alternative_cosmere_hud.HudPersistentData");
			java.lang.reflect.Method m = hud.getMethod("getSelectedManifestation");
			Object result = m.invoke(null);
			if (result instanceof Manifestation man) {
				if (man.getRegistryName() == null || !"none".equals(man.getRegistryName().getPath())) {
					return man;
				}
			}
		} catch (Throwable ignored) {
		}
		return null;
	}
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onRenderLevelLastEvent(final RenderLevelStageEvent event)
	{
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES)
		{
			return;
		}

		Minecraft mc = Minecraft.getInstance();
		ProfilerFiller profiler = mc.getProfiler();
		LocalPlayer playerEntity = mc.player;
		{
			profiler.push("cosmere-world-effects");
			{
				SpiritwebCapability.get(playerEntity).ifPresent(spiritweb ->
				{
					spiritweb.renderWorldEffects(event);
				});
			}
			profiler.pop();
		}

	}

	@SubscribeEvent
	public static void onRenderGuiOverlayPost(RenderGuiOverlayEvent.Post event)
	{
		// make sure it only renders once per frame
		if (event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()))
		{
			Minecraft mc = Minecraft.getInstance();
			ProfilerFiller profiler = mc.getProfiler();
			LocalPlayer playerEntity = mc.player;
			profiler.push("cosmere-spiritweb-hud");
			{
				SpiritwebCapability.get(playerEntity).ifPresent(spiritweb ->
				{
					// Shouldn't need mouse location, will only render as a HUD element
					spiritweb.getSpiritwebHud().render(event.getGuiGraphics(), 0, 0, event.getPartialTick());
				});
			}
			profiler.pop();
		}
	}


	@SubscribeEvent
	public static void onClientPlayerClone(ClientPlayerNetworkEvent.Clone event)
	{
		FogManager.resetFog();
	}
}
