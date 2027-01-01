package leaf.cosmere.allomancy.client;

import leaf.cosmere.allomancy.common.registries.AllomancyEffects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = leaf.cosmere.allomancy.common.Allomancy.MODID, value = Dist.CLIENT)
public final class EmotionalVignetteOverlay {
    private EmotionalVignetteOverlay() {}

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean frenzy = mc.player.hasEffect(AllomancyEffects.FRENZY.get());
        boolean numb = mc.player.hasEffect(AllomancyEffects.NUMB.get());
        if (!frenzy && !numb) return;

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        GuiGraphics g = event.getGuiGraphics();
        int color = frenzy ? 0x33CC2A1A : 0x2A8A7A55; // red for frenzy, brass/gray for numb
        int edge = frenzy ? 0x66CC2A1A : 0x558A7A55;
        int t = 18;
        // top/bottom/left/right vignette strips
        g.fill(0, 0, w, t, edge);
        g.fill(0, h - t, w, h, edge);
        g.fill(0, 0, t, h, edge);
        g.fill(w - t, 0, w, h, edge);
        g.fill(0, 0, w, h, color & 0x11FFFFFF);
    }
}
