package leaf.cosmere.allomancy.client;

import leaf.cosmere.allomancy.client.gui.BurningMetalsHudOverlay;
import leaf.cosmere.allomancy.client.gui.PewterHealthOverlay;
import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.config.AllomancyConfigs;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = Allomancy.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public class AllomancyClientModEvents
{
	@SubscribeEvent
	public static void registerGuiOverlays(RegisterGuiOverlaysEvent event)
	{
		event.registerAbove(VanillaGuiOverlay.HOTBAR.id(), "burning_metals_hud", (gui, graphics, partialTick, screenWidth, screenHeight) -> {
			if (AllomancyConfigs.CLIENT.alternateHud.get())
			{
				BurningMetalsHudOverlay.INSTANCE.render(gui, graphics, partialTick, screenWidth, screenHeight);
			}
		});
		event.registerAbove(VanillaGuiOverlay.PLAYER_HEALTH.id(), "pewter_health_overlay", (gui, graphics, partialTick, screenWidth, screenHeight) -> {
			PewterHealthOverlay.INSTANCE.render(gui, graphics, partialTick, screenWidth, screenHeight);
		});
	}
}