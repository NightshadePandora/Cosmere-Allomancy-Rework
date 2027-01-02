package leaf.cosmere.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.client.Keybindings;
import leaf.cosmere.common.Cosmere;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.packets.ChangeManifestationStateMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class ManifestationStateRadialScreen extends Screen
{
	private final Manifestation manifestation;
	private int hovered = -1;

	public ManifestationStateRadialScreen(Manifestation manifestation)
	{
		super(Component.literal("Select State"));
		this.manifestation = manifestation;
	}

	@Override
	public boolean isPauseScreen()
	{
		return false;
	}

	@Override
	public void render(GuiGraphics gui, int mouseX, int mouseY, float partialTick)
	{
		int cx = this.width / 2;
		int cy = this.height / 2;
		int count = Math.max(1, manifestation.getMaxState());
		// Mist Flight disabled for Iron/Steel only
		net.minecraft.resources.ResourceLocation id = manifestation.getRegistryName();
		boolean isIronSteel = id != null && ("iron".equals(id.getPath()) || "steel".equals(id.getPath()));
		if (isIronSteel) {
			count = Math.min(count, 2);
		}

		double angle = Math.atan2(mouseY - cy, mouseX - cx);
		double dist = Math.sqrt((mouseX - cx) * (mouseX - cx) + (mouseY - cy) * (mouseY - cy));
		hovered = -1;
		if (dist > 18 && dist < 76)
		{
			double a = (angle + Math.PI * 2) % (Math.PI * 2);
			hovered = Mth.clamp((int) Math.floor((a / (Math.PI * 2)) * count), 0, count - 1);
		}

		gui.fill(0, 0, this.width, this.height, 0x448B1E1E);

		for (int i = 0; i < count; i++)
		{
			double start = (Math.PI * 2) * i / count;
			double end = (Math.PI * 2) * (i + 1) / count;
			boolean isHovered = i == hovered;
			int color = isHovered ? 0xCCDAA520 : 0xAA8B1E1E;
			drawSlice(gui, cx, cy, 26, 72, start, end, color);
			drawSlice(gui, cx, cy, 70, 73, start, end, 0xFFCCAA66);
			drawSlice(gui, cx, cy, 24, 27, start, end, 0xFFCCAA66);

			double mid = (start + end) / 2.0;
			int tx = cx + (int) (Math.cos(mid) * 50);
			int ty = cy + (int) (Math.sin(mid) * 50);
			String name = manifestation.getStateName(i);
			int tw = this.font.width(name);
			gui.drawString(this.font, name, tx - tw / 2, ty - 4, isHovered ? 0xFFFFFFFF : 0xFFE7D7B0, false);
		}

		boolean emotional = isEmotionalMetal();
		boolean includeMarked = emotional && getIncludeMarkedFlareSafe();
		int centerFill = emotional ? (includeMarked ? 0xCC6A93B8 : 0xCC2A1A12) : 0xCC2A1A12;
		int centerRing = emotional ? (includeMarked ? 0xFFB9D7F2 : 0x88CCAA66) : 0x66CCAA66;
		drawCircle(gui, cx, cy, 20, centerFill);
		drawCircle(gui, cx, cy, 22, centerRing);
		if (emotional) {
			drawCircle(gui, cx, cy, 6, includeMarked ? 0xFFEAF6FF : 0x88555555);
		}
		String center = emotional ? (includeMarked ? "Marks" : "State") : "State";
		int centerColor = emotional ? (includeMarked ? 0xFFF4FAFF : 0xFFE7D7B0) : 0xFFE7D7B0;
		gui.drawString(this.font, center, cx - this.font.width(center) / 2, cy - 4, centerColor, false);

		super.render(gui, mouseX, mouseY, partialTick);
	}

	private void apply(int state)
	{
		if (state < 0) return;
		Cosmere.packetHandler().sendToServer(new ChangeManifestationStateMessage(manifestation, state));
		SpiritwebCapability.get(Minecraft.getInstance().player).ifPresent(sw -> {
			sw.setState(manifestation, state);
			Minecraft.getInstance().player.displayClientMessage(Component.literal(manifestation.getStateName(state)), true);
		});
		this.onClose();
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button)
	{
		if (button == 0 && hovered >= 0)
		{
			apply(hovered);
			return true;
		}
		if (button == 0 && hovered < 0) {
			int cx = this.width / 2;
			int cy = this.height / 2;
			double dist = Math.sqrt((mouseX - cx) * (mouseX - cx) + (mouseY - cy) * (mouseY - cy));
			if (dist <= 20 && isEmotionalMetal()) {
				boolean toggled = false;
				boolean newVal = false;
				try {
					Class<?> overlay = Class.forName("leaf.cosmere.allomancy.client.EmotionalOverlayHandler");
					boolean cur = (boolean) overlay.getMethod("isIncludeMarkedFlare").invoke(null);
					newVal = !cur;
					overlay.getMethod("setIncludeMarkedFlare", boolean.class).invoke(null, newVal);
					toggled = true;
					Class<?> pktCls = Class.forName("leaf.cosmere.allomancy.common.network.packets.ToggleMarkedTargetsFlareMessage");
					Object pkt = pktCls.getConstructor().newInstance();
					Class<?> allo = Class.forName("leaf.cosmere.allomancy.common.Allomancy");
					Object handler = allo.getMethod("packetHandler").invoke(null);
					handler.getClass().getMethod("sendToServer", Object.class).invoke(handler, pkt);
				} catch (Throwable ignored) {}
				Minecraft.getInstance().player.displayClientMessage(Component.literal("Include marked targets in flare: " + (toggled ? (newVal ? "ON" : "OFF") : "TOGGLE FAILED")), true);
				return true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	private boolean isEmotionalMetal() {
		net.minecraft.resources.ResourceLocation id = manifestation.getRegistryName();
		if (id == null) return false;
		String p = id.getPath();
		return "zinc".equals(p) || "brass".equals(p);
	}

	private boolean getIncludeMarkedFlareSafe() {
		try {
			Class<?> overlay = Class.forName("leaf.cosmere.allomancy.client.EmotionalOverlayHandler");
			return (boolean) overlay.getMethod("isIncludeMarkedFlare").invoke(null);
		} catch (Throwable ignored) {
			return false;
		}
	}

	@Override
	public boolean keyReleased(int keyCode, int scanCode, int modifiers)
	{
		if (Keybindings.MANIFESTATION_STATE_CYCLE.matches(keyCode, scanCode))
		{
			if (hovered >= 0) apply(hovered);
			else this.onClose();
			return true;
		}
		return super.keyReleased(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button)
	{
		if (Keybindings.MANIFESTATION_STATE_CYCLE.matchesMouse(button))
		{
			if (hovered >= 0) apply(hovered);
			else this.onClose();
			return true;
		}
		if (button == 0 && hovered >= 0)
		{
			apply(hovered);
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private static void drawSlice(GuiGraphics gui, int cx, int cy, int innerR, int outerR, double start, double end, int argb)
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
		buf.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
		int steps = Math.max(8, (int) Math.ceil((end - start) * 24));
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

	private static void drawCircle(GuiGraphics gui, int cx, int cy, int radius, int argb)
	{
		drawSlice(gui, cx, cy, 0, radius, 0, Math.PI * 2, argb);
	}
}