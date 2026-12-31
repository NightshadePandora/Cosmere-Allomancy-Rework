/*
 * File updated ~ 2026
 */
package leaf.cosmere.allomancy.client.gui;

import leaf.cosmere.allomancy.common.capabilities.AllomancySpiritwebSubmodule;
import leaf.cosmere.api.Manifestations;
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
		for (int v : buf) { if (v > 0) { any = true; break; } }
		if (!any) return;

		int left = screenWidth / 2 - 91;
		int top = screenHeight - gui.leftHeight; // same row as hearts
		// gui.leftHeight includes hearts row; vanilla hearts are drawn at top
		// draw 10 hearts
		for (int i = 0; i < 10; i++) {
			int x = left + i * 8;
			int y = top;
			int stages = buf[i];
			if (stages <= 0) continue; // broken/revealed
			// pewter heart overlay
			int color = 0xFFB9B0A2; // pewter
			int dark = 0xFF6F665A;
			// simple heart-ish shape (7x7)
			fillHeart(guiGraphics, x, y, color, dark);
			// cracks based on remaining stages (max 4). If remaining==max no cracks.
			// We don't know max from here; show cracks when not full by stage count heuristic
			// stages 1 means heavily cracked, higher means less cracked
			// draw crack overlay
			drawCracks(guiGraphics, x, y, stages);
		}
	}

	private void fillHeart(GuiGraphics g, int x, int y, int color, int dark) {
		// rough 9x9 heart pixels
		// row by row
		p(g,x+1,y+1,color); p(g,x+2,y+1,color); p(g,x+4,y+1,color); p(g,x+5,y+1,color);
		p(g,x+0,y+2,color); p(g,x+1,y+2,color); p(g,x+2,y+2,color); p(g,x+3,y+2,color); p(g,x+4,y+2,color); p(g,x+5,y+2,color); p(g,x+6,y+2,color);
		p(g,x+0,y+3,color); p(g,x+1,y+3,color); p(g,x+2,y+3,color); p(g,x+3,y+3,color); p(g,x+4,y+3,color); p(g,x+5,y+3,color); p(g,x+6,y+3,color);
		p(g,x+1,y+4,color); p(g,x+2,y+4,color); p(g,x+3,y+4,color); p(g,x+4,y+4,color); p(g,x+5,y+4,color);
		p(g,x+2,y+5,color); p(g,x+3,y+5,color); p(g,x+4,y+5,color);
		p(g,x+3,y+6,color);
		// outline shadow
		p(g,x+0,y+1,dark); p(g,x+3,y+1,dark); p(g,x+6,y+1,dark);
		p(g,x+0,y+4,dark); p(g,x+6,y+4,dark); p(g,x+1,y+5,dark); p(g,x+5,y+5,dark); p(g,x+2,y+6,dark); p(g,x+4,y+6,dark); p(g,x+3,y+7,dark);
	}

	private void drawCracks(GuiGraphics g, int x, int y, int stagesRemaining) {
		// fewer stages remaining = more cracks
		int crack = 0xFF3A2F28;
		if (stagesRemaining <= 3) { p(g,x+3,y+2,crack); p(g,x+3,y+3,crack); }
		if (stagesRemaining <= 2) { p(g,x+2,y+3,crack); p(g,x+4,y+4,crack); }
		if (stagesRemaining <= 1) { p(g,x+1,y+2,crack); p(g,x+4,y+2,crack); p(g,x+2,y+5,crack); }
	}

	private void p(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y, x + 1, y + 1, color);
	}
}
