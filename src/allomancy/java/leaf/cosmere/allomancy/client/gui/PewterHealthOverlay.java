/*
 * File updated ~ 2026
 */
package leaf.cosmere.allomancy.client.gui;

import leaf.cosmere.allomancy.common.capabilities.AllomancySpiritwebSubmodule;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

public class PewterHealthOverlay implements IGuiOverlay {
	public static final PewterHealthOverlay INSTANCE = new PewterHealthOverlay();

	@Override
	public void render(ForgeGui gui, GuiGraphics guiGraphics, float partialTick, int screenWidth, int screenHeight) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui) return;
		if (!mc.gameMode.canHurtPlayer()) return;

		var opt = SpiritwebCapability.get(mc.player);
		if (opt == null || !opt.isPresent()) return;
		var data = opt.resolve().orElse(null);
		if (data == null) return;
		AllomancySpiritwebSubmodule asm = AllomancySpiritwebSubmodule.getSubmodule(data);
		if (asm == null) return;
		int[] buf = asm.getPewterBuffer();
		boolean any = false;
		int max = 2;
		for (int v : buf) { if (v > 0) any = true; if (v > 2) max = 4; }
		if (!any) return;

		int left = screenWidth / 2 - 91;
		int top = screenHeight - gui.leftHeight;

		for (int i = 0; i < 10; i++) {
			int x = left + i * 8;
			int y = top;
			int stages = buf[i];
			if (stages <= 0) continue;
			drawHeart(guiGraphics, x, y);
			int damage = max - stages; // 0 means full
			drawCracks(guiGraphics, x, y, damage, max);
		}
	}

	private void drawHeart(GuiGraphics g, int x, int y) {
		// Pewter-colored vanilla-heart-like shape (9x9)
		int base = 0xFFB7B0A8;
		int light = 0xFFD8D2CB;
		int dark = 0xFF7A726A;
		int outline = 0xFF3E3A36;

		// outline
		p(g,x+1,y+0,outline); p(g,x+2,y+0,outline); p(g,x+5,y+0,outline); p(g,x+6,y+0,outline);
		p(g,x+0,y+1,outline); p(g,x+3,y+1,outline); p(g,x+4,y+1,outline); p(g,x+7,y+1,outline);
		p(g,x+0,y+2,outline); p(g,x+7,y+2,outline);
		p(g,x+0,y+3,outline); p(g,x+7,y+3,outline);
		p(g,x+1,y+4,outline); p(g,x+6,y+4,outline);
		p(g,x+2,y+5,outline); p(g,x+5,y+5,outline);
		p(g,x+3,y+6,outline); p(g,x+4,y+6,outline);
		// fill
		p(g,x+1,y+1,light); p(g,x+2,y+1,base);
		p(g,x+5,y+1,base); p(g,x+6,y+1,base);
		for (int xx=1; xx<=6; xx++) p(g,x+xx,y+2,base);
		p(g,x+1,y+2,light); p(g,x+2,y+2,light);
		for (int xx=1; xx<=6; xx++) p(g,x+xx,y+3,base);
		p(g,x+1,y+3,light); p(g,x+6,y+3,dark);
		for (int xx=2; xx<=5; xx++) p(g,x+xx,y+4,base);
		p(g,x+5,y+4,dark);
		p(g,x+3,y+5,base); p(g,x+4,y+5,dark);
	}

	private void drawCracks(GuiGraphics g, int x, int y, int damage, int max) {
		if (damage <= 0) return; // full, no crack
		int crack = 0xFF2E2A27;
		// scale cracks by damage/max
		if (damage >= 1) { p(g,x+4,y+2,crack); p(g,x+3,y+3,crack); }
		if ((max == 2 && damage >= 2) || (max == 4 && damage >= 2)) { p(g,x+2,y+3,crack); p(g,x+4,y+4,crack); }
		if (max == 4 && damage >= 3) { p(g,x+5,y+3,crack); p(g,x+3,y+4,crack); }
		if (max == 4 && damage >= 4) { p(g,x+2,y+2,crack); p(g,x+4,y+5,crack); }
		// burning: 2 hits => fully broken on 2nd (so never shown as damage>=2 while alive), but just in case
		if (max == 2 && damage >= 1) { p(g,x+5,y+2,crack); }
	}

	private void p(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y, x + 1, y + 1, color);
	}
}
