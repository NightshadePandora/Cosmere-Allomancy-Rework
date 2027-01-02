package leaf.cosmere.allomancy.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import leaf.cosmere.allomancy.common.manifestation.AllomancyZinc;
import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancy;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.*;

@Mod.EventBusSubscriber(modid = leaf.cosmere.allomancy.common.Allomancy.MODID, value = Dist.CLIENT)
public final class EmotionalOverlayHandler {
	private EmotionalOverlayHandler() {}

	private static final Set<Integer> CLIENT_TOGGLED_ZINC = new HashSet<>();
	private static final Set<Integer> CLIENT_TOGGLED_BRASS = new HashSet<>();
	private static final Set<Integer> CLIENT_MARKED_ZINC = new HashSet<>();
	private static final Set<Integer> CLIENT_MARKED_BRASS = new HashSet<>();
	private static final Set<Integer> CURRENT_TARGETS_ZINC = new HashSet<>();
	private static final Set<Integer> CURRENT_TARGETS_BRASS = new HashSet<>();
	private static final Set<String> CLIENT_SELECTED_EFFECTS_ZINC = new HashSet<>();
	private static final Set<String> CLIENT_SELECTED_EFFECTS_BRASS = new HashSet<>();
	private static boolean includeMarkedFlare = false;
	private static boolean zincBurning = false;
	private static boolean brassBurning = false;
	private static double zincRangeCached = 8;
	private static double brassRangeCached = 8;

	public static void toggleClientTarget(boolean riot, int entityId) {
		Set<Integer> set = riot ? CLIENT_TOGGLED_ZINC : CLIENT_TOGGLED_BRASS;
		if (!set.remove(entityId)) set.add(entityId);
	}

	public static void setSyncedState(boolean riot, Set<Integer> toggled, Set<String> selectedEffects, Set<Integer> marked, boolean includeMarked) {
		Set<Integer> t = riot ? CLIENT_TOGGLED_ZINC : CLIENT_TOGGLED_BRASS;
		Set<String> s = riot ? CLIENT_SELECTED_EFFECTS_ZINC : CLIENT_SELECTED_EFFECTS_BRASS;
		Set<Integer> m = riot ? CLIENT_MARKED_ZINC : CLIENT_MARKED_BRASS;
		t.clear(); t.addAll(toggled);
		s.clear(); s.addAll(selectedEffects);
		m.clear(); m.addAll(marked);
		includeMarkedFlare = includeMarked;
	}

	public static boolean isIncludeMarkedFlare() { return includeMarkedFlare; }
	public static void setIncludeMarkedFlare(boolean v) { includeMarkedFlare = v; }
	public static Set<Integer> getClientMarked(boolean riot) { return riot ? CLIENT_MARKED_ZINC : CLIENT_MARKED_BRASS; }

	public static Set<String> getClientSelectedEffects(boolean riot) {
		return riot ? CLIENT_SELECTED_EFFECTS_ZINC : CLIENT_SELECTED_EFFECTS_BRASS;
	}

	/** Mob-silhouette glow (vanilla outline) for rioter only. */
	public static boolean isEmotionallyGlowing(int entityId) {
		if (zincBurning && (CURRENT_TARGETS_ZINC.contains(entityId) || CLIENT_TOGGLED_ZINC.contains(entityId))) return true;
		if (brassBurning && (CURRENT_TARGETS_BRASS.contains(entityId) || CLIENT_TOGGLED_BRASS.contains(entityId))) return true;
		return false;
	}

	public static boolean isToggledTarget(int entityId) {
		return (zincBurning && CLIENT_TOGGLED_ZINC.contains(entityId)) || (brassBurning && CLIENT_TOGGLED_BRASS.contains(entityId));
	}

	public static int getEmotionalGlowColor(int entityId) {
		boolean zinc = zincBurning && (CURRENT_TARGETS_ZINC.contains(entityId) || CLIENT_TOGGLED_ZINC.contains(entityId));
		boolean brass = brassBurning && (CURRENT_TARGETS_BRASS.contains(entityId) || CLIENT_TOGGLED_BRASS.contains(entityId));
		if (zinc && brass) return 0xC9A86A; // blended
		if (zinc) return 0xA8D4F0; // zinc tint (pale blue-silver)
		if (brass) return 0xD9942A; // brass tint (warm brass)
		return -1;
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.level == null) {
			clearTargets();
			return;
		}
		updateTargets(mc, player);
	}

	private static void clearTargets() {
		CURRENT_TARGETS_ZINC.clear();
		CURRENT_TARGETS_BRASS.clear();
		zincBurning = false;
		brassBurning = false;
		CLIENT_SELECTED_EFFECTS_ZINC.clear();
		CLIENT_SELECTED_EFFECTS_BRASS.clear();
		CLIENT_MARKED_ZINC.clear();
		CLIENT_MARKED_BRASS.clear();
	}

	private static void updateTargets(Minecraft mc, Player player) {
		CURRENT_TARGETS_ZINC.clear();
		CURRENT_TARGETS_BRASS.clear();
		zincBurning = false;
		brassBurning = false;

		var opt = SpiritwebCapability.get(player);
		if (opt == null || !opt.isPresent()) return;
		var data = opt.resolve().orElse(null);
		if (data == null) return;

		Manifestation zinc = getManifestation(Metals.MetalType.ZINC);
		Manifestation brass = getManifestation(Metals.MetalType.BRASS);
		boolean zincActive = zinc != null && zinc.isActive(data);
		boolean brassActive = brass != null && brass.isActive(data);
		if (!zincActive && !brassActive) {
			CLIENT_TOGGLED_ZINC.clear();
			CLIENT_TOGGLED_BRASS.clear();
			return;
		}
		zincBurning = zincActive;
		brassBurning = brassActive;

		if (zincActive && zinc instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation zam) {
			int zr = zam.getRange(data);
			if (zr <= 0) zr = AllomancyZinc.getEmotionalRange(zam.getStrength(data, false));
			zincRangeCached = zr;
			for (LivingEntity t : EmotionalAllomancy.getTargets(player, data.getState(zinc), zr)) CURRENT_TARGETS_ZINC.add(t.getId());
		}
		if (brassActive && brass instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation bam) {
			int br = bam.getRange(data);
			if (br <= 0) br = AllomancyZinc.getEmotionalRange(bam.getStrength(data, false));
			brassRangeCached = br;
			for (LivingEntity t : EmotionalAllomancy.getTargets(player, data.getState(brass), br)) CURRENT_TARGETS_BRASS.add(t.getId());
		}

		pruneToggled(mc, player, CLIENT_TOGGLED_ZINC, zincActive, zincRangeCached);
		pruneToggled(mc, player, CLIENT_TOGGLED_BRASS, brassActive, brassRangeCached);
		pruneToggled(mc, player, CLIENT_MARKED_ZINC, zincActive, zincRangeCached);
		pruneToggled(mc, player, CLIENT_MARKED_BRASS, brassActive, brassRangeCached);
		if (!zincActive) { CLIENT_SELECTED_EFFECTS_ZINC.clear(); CLIENT_MARKED_ZINC.clear(); }
		if (!brassActive) { CLIENT_SELECTED_EFFECTS_BRASS.clear(); CLIENT_MARKED_BRASS.clear(); }
	}

	private static void pruneToggled(Minecraft mc, Player player, Set<Integer> set, boolean burning, double range) {
		if (!burning) { set.clear(); return; }
		set.removeIf(id -> {
			var e = mc.level != null ? mc.level.getEntity(id) : null;
			if (!(e instanceof LivingEntity le) || !le.isAlive()) return true;
			return le.distanceTo(player) > range + 2.0;
		});
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.level == null) return;
		if (!zincBurning && !brassBurning) return;

		var opt = SpiritwebCapability.get(player);
		if (opt == null || !opt.isPresent()) return;
		var data = opt.resolve().orElse(null);
		if (data == null) return;

		Manifestation zinc = getManifestation(Metals.MetalType.ZINC);
		Manifestation brass = getManifestation(Metals.MetalType.BRASS);

		Manifestation active = null;
		Manifestation selected = data.getSelectedManifestation();
		if (selected == zinc && zincBurning) active = zinc;
		else if (selected == brass && brassBurning) active = brass;
		else if (zincBurning) active = zinc;
		else if (brassBurning) active = brass;
		if (active == null) return;

		boolean isZinc = active == zinc;
		int state = data.getState(active);
		int range = (int) (isZinc ? zincRangeCached : brassRangeCached);

		PoseStack poseStack = event.getPoseStack();
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

		float r = isZinc ? 0.66f : 0.85f;
		float g = isZinc ? 0.83f : 0.63f;
		float b = isZinc ? 0.94f : 0.23f;

		poseStack.pushPose();
		poseStack.translate(-cam.x, -cam.y, -cam.z);

		// Shape indicators only. Mob outlines are mob-silhouette glowing via EntityMixin (isCurrentlyGlowing/getTeamColor).
		RenderSystem.disableDepthTest();
		VertexConsumer xray = buffer.getBuffer(RenderType.lines());
		// Always show range bounding box while active (zinc redesign general)
		renderRangeBox(poseStack, xray, player, range, r * 0.20f, g * 0.20f, b * 0.20f, 0.18f);
		if (state == 2) {
			renderCrowdCubeLines(poseStack, xray, player, range, r * 0.25f, g * 0.25f, b * 0.25f, 0.20f);
		} else if (state == 1) {
			renderConeIndicator(poseStack, xray, player, range, r * 0.35f, g * 0.35f, b * 0.35f, 0.20f);
		}
		// Second outline for toggled targets (outer wireframe) - permanent while in range+burning
		if (zincBurning) drawToggledOuterWireframes(mc, poseStack, xray, CLIENT_TOGGLED_ZINC, 0.66f * 0.35f, 0.83f * 0.35f, 0.94f * 0.35f, 0.35f);
		if (brassBurning) drawToggledOuterWireframes(mc, poseStack, xray, CLIENT_TOGGLED_BRASS, 0.85f * 0.35f, 0.63f * 0.35f, 0.23f * 0.35f, 0.35f);
		drawMarkedSymbols(mc, poseStack, xray, isZinc ? CLIENT_MARKED_ZINC : CLIENT_MARKED_BRASS, r * 0.4f, g * 0.4f, b * 0.4f, 0.35f);
		buffer.endBatch(RenderType.lines());

		RenderSystem.enableDepthTest();
		VertexConsumer visible = buffer.getBuffer(RenderType.lines());
		renderRangeBox(poseStack, visible, player, range, r * 0.35f, g * 0.35f, b * 0.35f, 0.25f);
		// Forcefield cube shows in every state (range cube)
		renderCrowdCubeFaces(poseStack, buffer, player, range, r, g, b);
		if (state == 2) {
			renderCrowdCubeLines(poseStack, visible, player, range, r, g, b, 0.85f);
		} else if (state == 1) {
			renderConeIndicator(poseStack, visible, player, range, r, g, b, 0.35f);
		}
		if (zincBurning) drawToggledOuterWireframes(mc, poseStack, visible, CLIENT_TOGGLED_ZINC, 0.66f, 0.83f, 0.94f, 0.75f);
		if (brassBurning) drawToggledOuterWireframes(mc, poseStack, visible, CLIENT_TOGGLED_BRASS, 0.85f, 0.63f, 0.23f, 0.75f);
		drawMarkedSymbols(mc, poseStack, visible, isZinc ? CLIENT_MARKED_ZINC : CLIENT_MARKED_BRASS, r, g, b, 0.9f);
		buffer.endBatch(RenderType.lines());

		poseStack.popPose();
	}

	private static void drawToggledOuterWireframes(Minecraft mc, PoseStack poseStack, VertexConsumer vc, Set<Integer> toggled, float r, float g, float b, float a) {
		if (mc.level == null) return;
		for (int id : toggled) {
			var e = mc.level.getEntity(id);
			if (e instanceof LivingEntity le && le.isAlive()) {
				// Double geometric wireframe (inner + outer)
				AABB inner = le.getBoundingBox().inflate(0.18D);
				AABB outer = le.getBoundingBox().inflate(0.38D);
				LevelRenderer.renderLineBox(poseStack, vc, inner, r, g, b, a);
				LevelRenderer.renderLineBox(poseStack, vc, outer, r, g, b, a * 0.85f);
			}
		}
	}

	private static Manifestation getManifestation(Metals.MetalType metal) {
		try {
			return AllomancyManifestations.ALLOMANCY_POWERS.get(metal).get();
		} catch (Throwable t) {
			return null;
		}
	}

	private static void renderConeIndicator(PoseStack poseStack, VertexConsumer vc, Player player, int range, float r, float g, float b, float a) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		double dist = range * 0.7D;
		Vec3 center = eye.add(look.scale(dist));
		Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 right = look.cross(up).normalize();
		Vec3 up2 = right.cross(look).normalize();
		double radius = Math.tan(Math.toRadians(40.0)) * dist; // 40 degrees half-angle
		int segments = 56;
		for (int i = 0; i < segments; i++) {
			double a0 = (Math.PI * 2D) * i / segments;
			double a1 = (Math.PI * 2D) * (i + 1) / segments;
			Vec3 p0 = center.add(right.scale(Math.cos(a0) * radius)).add(up2.scale(Math.sin(a0) * radius));
			Vec3 p1 = center.add(right.scale(Math.cos(a1) * radius)).add(up2.scale(Math.sin(a1) * radius));
			line(vc, poseStack, p0, p1, r, g, b, a);
		}
		// circle only (no cone lines)
	}

	private static void renderRangeBox(PoseStack poseStack, VertexConsumer vc, Player player, int range, float r, float g, float b, float a) {
		Vec3 center = player.position();
		AABB box = new AABB(center.x - range, center.y - range, center.z - range, center.x + range, center.y + range, center.z + range);
		LevelRenderer.renderLineBox(poseStack, vc, box, r, g, b, a);
	}

	private static void drawMarkedSymbols(Minecraft mc, PoseStack poseStack, VertexConsumer vc, Set<Integer> marked, float r, float g, float b, float a) {
		if (mc.level == null) return;
		var cam = mc.gameRenderer.getMainCamera();
		Vec3 camPos = cam.getPosition();
		for (int id : marked) {
			var e = mc.level.getEntity(id);
			if (e instanceof LivingEntity le && le.isAlive()) {
				double x = le.getX();
				double y = le.getY() + le.getBbHeight() + 0.55D;
				double z = le.getZ();
				drawTargetMark(poseStack, vc, camPos, x, y, z, r, g, b, a, mc.level.getGameTime());
			}
		}
	}

	private static void drawTargetMark(PoseStack poseStack, VertexConsumer vc, Vec3 camPos, double x, double y, double z, float r, float g, float b, float a, long gameTime) {
		// Billboard marker facing camera (rioter-only). Stylized: outer ring, inner ring, X, cardinal ticks.
		Vec3 center = new Vec3(x, y, z);
		Vec3 toCam = camPos.subtract(center);
		double len = toCam.length();
		if (len < 0.001D) return;
		Vec3 forward = toCam.scale(1.0D / len);
		Vec3 worldUp = new Vec3(0, 1, 0);
		Vec3 right = forward.cross(worldUp);
		double rLen = right.length();
		if (rLen < 0.001D) right = new Vec3(1, 0, 0);
		else right = right.scale(1.0D / rLen);
		Vec3 up = right.cross(forward);
		double uLen = up.length();
		if (uLen > 0.001D) up = up.scale(1.0D / uLen);

		float pulse = 0.88f + 0.12f * (float) (0.5D + 0.5D * Math.sin(gameTime * 0.25D));
		float aMain = Math.min(1.0f, a * pulse);
		float aSoft = Math.min(1.0f, a * 0.70f * pulse);
		double outer = 0.34D;
		double inner = 0.20D;
		int segments = 32;

		// Dark outline pass for readability on bright backgrounds
		drawTargetMarkPass(poseStack, vc, center, right, up, outer + 0.03D, inner + 0.03D, segments, 0.02f, 0.02f, 0.03f, Math.min(1.0f, aMain * 0.85f), 0.02f, 0.02f, 0.03f, Math.min(1.0f, aSoft * 0.85f));
		// Zinc-colored pass
		drawTargetMarkPass(poseStack, vc, center, right, up, outer, inner, segments, r, g, b, aMain, r * 0.85f, g * 0.95f, b, aSoft);
	}

	private static void drawTargetMarkPass(PoseStack poseStack, VertexConsumer vc, Vec3 center, Vec3 right, Vec3 up,
	                                       double outer, double inner, int segments,
	                                       float r, float g, float b, float aMain,
	                                       float r2, float g2, float b2, float aSoft) {
		for (int i = 0; i < segments; i++) {
			double t0 = (Math.PI * 2D) * i / segments;
			double t1 = (Math.PI * 2D) * (i + 1) / segments;
			Vec3 p0o = bill(center, right, up, Math.cos(t0) * outer, Math.sin(t0) * outer);
			Vec3 p1o = bill(center, right, up, Math.cos(t1) * outer, Math.sin(t1) * outer);
			line(vc, poseStack, p0o, p1o, r, g, b, aMain);
			Vec3 p0i = bill(center, right, up, Math.cos(t0) * inner, Math.sin(t0) * inner);
			Vec3 p1i = bill(center, right, up, Math.cos(t1) * inner, Math.sin(t1) * inner);
			line(vc, poseStack, p0i, p1i, r2, g2, b2, aSoft);
		}
		// X
		double d = outer * 0.72D;
		line(vc, poseStack, bill(center, right, up, -d, -d), bill(center, right, up, d, d), r, g, b, aMain);
		line(vc, poseStack, bill(center, right, up, -d, d), bill(center, right, up, d, -d), r, g, b, aMain);
		// cardinal ticks
		double t0 = inner * 0.35D;
		double t1 = outer + 0.10D;
		line(vc, poseStack, bill(center, right, up, 0, t0), bill(center, right, up, 0, t1), r, g, b, aSoft);
		line(vc, poseStack, bill(center, right, up, 0, -t0), bill(center, right, up, 0, -t1), r, g, b, aSoft);
		line(vc, poseStack, bill(center, right, up, t0, 0), bill(center, right, up, t1, 0), r, g, b, aSoft);
		line(vc, poseStack, bill(center, right, up, -t0, 0), bill(center, right, up, -t1, 0), r, g, b, aSoft);
	}

	private static Vec3 bill(Vec3 center, Vec3 right, Vec3 up, double x, double y) {
		return center.add(right.scale(x)).add(up.scale(y));
	}

	private static void renderCrowdCubeLines(PoseStack poseStack, VertexConsumer vc, Player player, int range, float r, float g, float b, float a) {
		Vec3 center = player.position();
		AABB box = new AABB(center.x - range, center.y - range, center.z - range, center.x + range, center.y + range, center.z + range);
		LevelRenderer.renderLineBox(poseStack, vc, box, r, g, b, a);
	}

	private static void renderCrowdCubeFaces(PoseStack poseStack, MultiBufferSource.BufferSource buffer, Player player, int range, float r, float g, float b) {
		// Actual forcefield texture with scrolling UVs (worldborder-like), tinted zinc/brass.
		Vec3 center = player.position();
		AABB box = new AABB(center.x - range, center.y - range, center.z - range, center.x + range, center.y + range, center.z + range);
		float time = (player.tickCount + Minecraft.getInstance().getFrameTime());
		float scroll = (time * 0.01f) % 1.0f;
		float alpha = 0.30f + 0.12f * (float) (0.5D + 0.5D * Math.sin(time * 0.10D));
		alpha = Math.max(alpha, 0.35f);
		float uMax = (range * 2) / 16.0f;
		float vMax = (range * 2) / 16.0f;

		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.disableCull();
		RenderSystem.depthMask(false);
		RenderSystem.setShader(GameRenderer::getPositionColorTexShader);
		RenderSystem.setShaderTexture(0, new ResourceLocation("minecraft", "textures/misc/forcefield.png"));

		Tesselator tesselator = Tesselator.getInstance();
		BufferBuilder bb = tesselator.getBuilder();
		bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
		var mat = poseStack.last().pose();

		// bottom
		facePosTex(bb, mat, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, box.minX, box.minY, box.maxZ, scroll, uMax, vMax, r, g, b, alpha);
		// top
		facePosTex(bb, mat, box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ, box.minX, box.maxY, box.maxZ, scroll, uMax, vMax, r, g, b, alpha);
		// north
		facePosTex(bb, mat, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ, box.minX, box.maxY, box.minZ, scroll, uMax, vMax, r, g, b, alpha);
		// south
		facePosTex(bb, mat, box.minX, box.minY, box.maxZ, box.maxX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, box.minX, box.maxY, box.maxZ, scroll, uMax, vMax, r, g, b, alpha);
		// west
		facePosTex(bb, mat, box.minX, box.minY, box.minZ, box.minX, box.minY, box.maxZ, box.minX, box.maxY, box.maxZ, box.minX, box.maxY, box.minZ, scroll, uMax, vMax, r, g, b, alpha);
		// east
		facePosTex(bb, mat, box.maxX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, box.maxX, box.maxY, box.minZ, scroll, uMax, vMax, r, g, b, alpha);

		tesselator.end();

		RenderSystem.depthMask(true);
		RenderSystem.enableCull();
		RenderSystem.disableBlend();
	}

	private static void facePosTex(BufferBuilder bb, org.joml.Matrix4f mat,
	                               double x1, double y1, double z1,
	                               double x2, double y2, double z2,
	                               double x3, double y3, double z3,
	                               double x4, double y4, double z4,
	                               float scroll, float uMax, float vMax,
	                               float r, float g, float b, float a) {
		bb.vertex(mat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).uv(scroll, scroll).endVertex();
		bb.vertex(mat, (float) x2, (float) y2, (float) z2).color(r, g, b, a).uv(scroll + uMax, scroll).endVertex();
		bb.vertex(mat, (float) x3, (float) y3, (float) z3).color(r, g, b, a).uv(scroll + uMax, scroll + vMax).endVertex();
		bb.vertex(mat, (float) x4, (float) y4, (float) z4).color(r, g, b, a).uv(scroll, scroll + vMax).endVertex();
	}

	private static void drawFace(VertexConsumer vc, PoseStack poseStack, double x1, double y, double z1, double x2, double y2, double z2, float r, float g, float b, float a) {
		var mat = poseStack.last().pose();
		vc.vertex(mat, (float) x1, (float) y, (float) z1).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x2, (float) y, (float) z1).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x2, (float) y2, (float) z2).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x1, (float) y2, (float) z2).color(r, g, b, a).endVertex();
	}

	private static void drawFaceVertical(VertexConsumer vc, PoseStack poseStack, double x1, double y1, double z1, double x2, double y2, double z2, float r, float g, float b, float a) {
		var mat = poseStack.last().pose();
		vc.vertex(mat, (float) x1, (float) y1, (float) z1).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x2, (float) y1, (float) z2).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x2, (float) y2, (float) z2).color(r, g, b, a).endVertex();
		vc.vertex(mat, (float) x1, (float) y2, (float) z1).color(r, g, b, a).endVertex();
	}

	private static void line(VertexConsumer vc, PoseStack poseStack, Vec3 a, Vec3 b, float r, float g, float bl, float al) {
		var mat = poseStack.last().pose();
		var normal = poseStack.last().normal();
		vc.vertex(mat, (float) a.x, (float) a.y, (float) a.z).color(r, g, bl, al).normal(normal, 0, 1, 0).endVertex();
		vc.vertex(mat, (float) b.x, (float) b.y, (float) b.z).color(r, g, bl, al).normal(normal, 0, 1, 0).endVertex();
	}
}
