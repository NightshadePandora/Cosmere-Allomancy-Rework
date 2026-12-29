package leaf.cosmere.allomancy.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.CosmereAPI;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.ArrayList;
import java.util.List;

public class BurningMetalsHudOverlay implements IGuiOverlay
{
	public static final BurningMetalsHudOverlay INSTANCE = new BurningMetalsHudOverlay();
	private static final Metals.MetalType[] ORDER = Metals.MetalType.values();
	private static double smoothedSpeed = 0.0D;

	@Override
	public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight)
	{
		final Minecraft mc = Minecraft.getInstance();
		final Player player = mc.player;
		if (player == null || mc.options.hideGui) return;

		SpiritwebCapability.get(player).ifPresent(data -> {
			List<Metals.MetalType> burning = new ArrayList<>();
			for (Metals.MetalType metal : ORDER)
			{
				final var maniObj = AllomancyManifestations.ALLOMANCY_POWERS.get(metal);
				if (maniObj == null) continue;
				AllomancyManifestation m = maniObj.get();
				if (m != null && m.isActive(data))
				{
					burning.add(metal);
				}
			}
			if (burning.isEmpty()) return;

			int cx = 58 + leaf.cosmere.allomancy.common.config.AllomancyConfigs.CLIENT.extrasXOffset.get();
			int cy = 110 + leaf.cosmere.allomancy.common.config.AllomancyConfigs.CLIENT.extrasYOffset.get(); // below alternate hud text
			int outerR = 38; // ~15% smaller
			int innerR = 12;

			// red/semi-transparent background
			drawSlice(graphics, cx, cy, 0, outerR + 2, 0, Math.PI * 2, 0x88401010);
			drawSlice(graphics, cx, cy, outerR + 1, outerR + 3, 0, Math.PI * 2, 0xFFDAA520);

			int count = burning.size();
			for (int i = 0; i < count; i++)
			{
				Metals.MetalType metal = burning.get(i);
				double start = -Math.PI / 2 + (Math.PI * 2) * i / count;
				double end = -Math.PI / 2 + (Math.PI * 2) * (i + 1) / count;
				double mid = (start + end) / 2.0;

				// slice base
				drawSlice(graphics, cx, cy, innerR, outerR, start + 0.02, end - 0.02, 0x66331818);

				// iron/steel: fill from center outward based on speed/risk
				if (metal == Metals.MetalType.IRON || metal == Metals.MetalType.STEEL)
				{
					double speed = player.getDeltaMovement().length();
					smoothedSpeed += (speed - smoothedSpeed) * 0.12D; // gradual ramp
					float fill = (float) Mth.clamp(smoothedSpeed / 1.0D, 0.0D, 1.0D); // slightly lower cap
					int fillR = innerR + Math.round((outerR - innerR) * fill);
					int g = (int) Mth.clamp(190 - (fill * 150), 30, 190);
					int rv = (int) Mth.clamp(130 + (fill * 125), 100, 255);
					int color = (0xAA << 24) | (rv << 16) | (g << 8) | 50;
					drawSlice(graphics, cx, cy, innerR, fillR, start + 0.03, end - 0.03, color);

					// 16-step segmented charge bar (catapult charge, discrete)
					int steps = 16;
					int chargeTicks = leaf.cosmere.allomancy.common.manifestation.AllomancyIronSteel.getIronCatapultChargeTicks();
					int chargeSteps = Mth.clamp((chargeTicks / 20) + (chargeTicks > 0 ? 1 : 0), 0, steps);
					// show on iron slice (catapult is iron); steel shows 0
					int filledSteps = (metal == Metals.MetalType.IRON) ? chargeSteps : 0;
					double barStart = start + 0.06;
					double barEnd = end - 0.06;
					double segSpan = (barEnd - barStart) / steps;
					for (int s = 0; s < steps; s++)
					{
						double s0 = barStart + segSpan * s + 0.01;
						double s1 = barStart + segSpan * (s + 1) - 0.01;
						int segColor = s < filledSteps ? 0xFFE0B050 : 0xAA3A2A22;
						drawSlice(graphics, cx, cy, outerR + 4, outerR + 7, s0, s1, segColor);
					}
				}

				// slice divider (distinct)
				drawSlice(graphics, cx, cy, innerR, outerR, start - 0.015, start + 0.015, 0xFFDAA520);

				// metal glyph icon (25% smaller), tinted by metal color
				ResourceLocation icon = new ResourceLocation("allomancy", "textures/icon/allomancy/" + metal.getName() + ".png");
				int iconR = innerR + ((outerR - innerR) / 2);
				int iconSize = 12;
				int iconHalf = iconSize / 2;
				int ix = cx + (int) (Math.cos(mid) * iconR) - iconHalf;
				int iy = cy + (int) (Math.sin(mid) * iconR) - iconHalf;
				try {
					java.awt.Color c = metal.getColor();
					float rr = c.getRed() / 255.0F;
					float gg = c.getGreen() / 255.0F;
					float bb = c.getBlue() / 255.0F;
					RenderSystem.enableBlend();
					RenderSystem.defaultBlendFunc();
					RenderSystem.setShaderColor(rr, gg, bb, 1.0F);
					graphics.blit(icon, ix, iy, 0, 0, iconSize, iconSize, iconSize, iconSize);
					RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
				} catch (Throwable t) {
					RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
					String s = metal.getName().substring(0, 1).toUpperCase();
					graphics.drawString(mc.font, s, ix + 3, iy + 2, 0xFFE7D7B0, false);
				}
			}

			// center
			drawSlice(graphics, cx, cy, 0, innerR - 1, 0, Math.PI * 2, 0xCC3A1616);
			drawSlice(graphics, cx, cy, innerR - 2, innerR, 0, Math.PI * 2, 0xFFDAA520);
		});
	}

	private static void drawLine(GuiGraphics gui, int cx, int cy, double angle, int innerR, int outerR, int argb)
	{
		float a = ((argb >> 24) & 0xFF) / 255f;
		float r = ((argb >> 16) & 0xFF) / 255f;
		float g = ((argb >> 8) & 0xFF) / 255f;
		float b = (argb & 0xFF) / 255f;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		Tesselator t = Tesselator.getInstance();
		BufferBuilder buf = t.getBuilder();
		buf.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
		float cos = (float) Math.cos(angle);
		float sin = (float) Math.sin(angle);
		buf.vertex(cx + cos * innerR, cy + sin * innerR, 0).color(r, g, b, a).endVertex();
		buf.vertex(cx + cos * outerR, cy + sin * outerR, 0).color(r, g, b, a).endVertex();
		t.end();
		RenderSystem.disableBlend();
	}

	private static void drawSlice(GuiGraphics gui, int cx, int cy, int innerR, int outerR, double start, double end, int argb)
	{
		if (innerR < 0) innerR = 0;
		if (outerR <= innerR) return;
		float a = ((argb >> 24) & 0xFF) / 255f;
		float r = ((argb >> 16) & 0xFF) / 255f;
		float g = ((argb >> 8) & 0xFF) / 255f;
		float b = (argb & 0xFF) / 255f;
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.setShader(GameRenderer::getPositionColorShader);
		Tesselator t = Tesselator.getInstance();
		BufferBuilder buf = t.getBuilder();
		buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
		int steps = Math.max(10, (int) Math.ceil(Math.abs(end - start) * 32));
		for (int i = 0; i <= steps; i++)
		{
			double ang = start + (end - start) * i / steps;
			float cos = (float) Math.cos(ang);
			float sin = (float) Math.sin(ang);
			buf.vertex(cx + cos * outerR, cy + sin * outerR, 0).color(r, g, b, a).endVertex();
			buf.vertex(cx + cos * innerR, cy + sin * innerR, 0).color(r, g, b, a).endVertex();
		}
		t.end();
		RenderSystem.disableBlend();
	}
}