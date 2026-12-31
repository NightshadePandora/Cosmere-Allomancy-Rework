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
		for (int v : buf) {
			if (v > 0) { any = true; break; }
		}
		if (!any) return;
		final int max = 4; // 4 health stages always; burning deals 2 per hit, flaring 1, regen heals 1

		int left = screenWidth / 2 - 91;
		// PLAYER_HEALTH renders at (screenHeight - leftHeightBeforeHealth) then adds +10 to leftHeight.
		// This overlay is registered above PLAYER_HEALTH, so it runs after health has incremented leftHeight.
		int top = screenHeight - gui.leftHeight + 10;

		for (int i = 0; i < 10; i++) {
			int stages = buf[i];
			if (stages <= 0) continue; // broken: reveal vanilla heart
			int x = left + i * 8;
			int y = top;
			drawPewterHeart(guiGraphics, x, y);
			int damage = max - stages; // 0 = full/no crack
			drawCracks(guiGraphics, x, y, damage, max);
		}
	}

	private void drawPewterHeart(GuiGraphics g, int x, int y) {
		// Vanilla heart shape (9x9) with pewter-block-like palette
		int outline = 0xFF2A2A2A;
		int dark = 0xFF6E6E6E;
		int base = 0xFF9A9A9A;
		int light = 0xFFCFCFCF;
		int shine = 0xFFE7E7E7;

		// Row 0 (top)
		p(g,x+1,y,outline); p(g,x+2,y,outline); p(g,x+5,y,outline); p(g,x+6,y,outline);
		// Row 1
		p(g,x+0,y+1,outline); p(g,x+1,y+1,light); p(g,x+2,y+1,base); p(g,x+3,y+1,outline);
		p(g,x+4,y+1,outline); p(g,x+5,y+1,base); p(g,x+6,y+1,dark); p(g,x+7,y+1,outline);
		// Row 2
		p(g,x+0,y+2,outline); p(g,x+1,y+2,shine); p(g,x+2,y+2,light); p(g,x+3,y+2,base); p(g,x+4,y+2,base); p(g,x+5,y+2,base); p(g,x+6,y+2,dark); p(g,x+7,y+2,outline);
		// Row 3
		p(g,x+0,y+3,outline); p(g,x+1,y+3,light); p(g,x+2,y+3,base); p(g,x+3,y+3,base); p(g,x+4,y+3,base); p(g,x+5,y+3,base); p(g,x+6,y+3,dark); p(g,x+7,y+3,outline);
		// Row 4
		p(g,x+0,y+4,outline); p(g,x+1,y+4,base); p(g,x+2,y+4,base); p(g,x+3,y+4,base); p(g,x+4,y+4,base); p(g,x+5,y+4,base); p(g,x+6,y+4,dark); p(g,x+7,y+4,outline);
		// Row 5
		p(g,x+1,y+5,outline); p(g,x+2,y+5,base); p(g,x+3,y+5,base); p(g,x+4,y+5,base); p(g,x+5,y+5,dark); p(g,x+6,y+5,outline);
		// Row 6
		p(g,x+2,y+6,outline); p(g,x+3,y+6,base); p(g,x+4,y+6,dark); p(g,x+5,y+6,outline);
		// Row 7
		p(g,x+3,y+7,outline); p(g,x+4,y+7,outline);
	}

	private void drawCracks(GuiGraphics g, int x, int y, int damage, int max) {
		if (damage <= 0) return;
		int crack = 0xFF1E1E1E;
		int crack2 = 0xFF3A3A3A;

		// Progressive crack stages. Burning max=2 => 1 stage before break.
		// Flaring max=4 => 3 stages before break.
		if (max <= 2) {
			// 1 hit: small crack
			p(g,x+4,y+2,crack); p(g,x+3,y+3,crack); p(g,x+4,y+4,crack2);
		} else {
			if (damage >= 1) { // first crack
				p(g,x+4,y+2,crack); p(g,x+3,y+3,crack);
			}
			if (damage >= 2) { // second crack
				p(g,x+2,y+4,crack); p(g,x+4,y+4,crack); p(g,x+3,y+5,crack2);
			}
			if (damage >= 3) { // heavy crack (next breaks)
				p(g,x+2,y+2,crack2); p(g,x+5,y+3,crack); p(g,x+5,y+5,crack2);
			}
		}
	}

	private void p(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y, x + 1, y + 1, color);
	}
}
