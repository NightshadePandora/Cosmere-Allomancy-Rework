package leaf.cosmere.allomancy.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(modid = leaf.cosmere.allomancy.common.Allomancy.MODID, value = Dist.CLIENT)
public final class EmotionalOverlayHandler {
	private EmotionalOverlayHandler() {}

	private static final java.util.Set<Integer> CLIENT_TOGGLED_ZINC = new java.util.HashSet<>();
	private static final java.util.Set<Integer> CLIENT_TOGGLED_BRASS = new java.util.HashSet<>();

	public static void toggleClientTarget(boolean riot, int entityId) {
		java.util.Set<Integer> set = riot ? CLIENT_TOGGLED_ZINC : CLIENT_TOGGLED_BRASS;
		if (!set.remove(entityId)) set.add(entityId);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.level == null) return;

		var opt = SpiritwebCapability.get(player);
		if (opt == null || !opt.isPresent()) return;
		var data = opt.resolve().orElse(null);
		if (data == null) return;

		Manifestation zinc = getManifestation(Metals.MetalType.ZINC);
		Manifestation brass = getManifestation(Metals.MetalType.BRASS);
		boolean zincActive = zinc != null && zinc.isActive(data);
		boolean brassActive = brass != null && brass.isActive(data);
		if (!zincActive && !brassActive) return;

		Manifestation active = null;
		Manifestation selected = data.getSelectedManifestation();
		if (selected == zinc && zincActive) active = zinc;
		else if (selected == brass && brassActive) active = brass;
		else if (zincActive) active = zinc;
		else active = brass;
		if (active == null) return;

		boolean isZinc = active == zinc;
		int state = data.getState(active);
		int range = 8;
		if (active instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation am) {
			range = am.getRange(data);
			if (range <= 0) {
				// if not active by mode/range gate, still show using strength formula
				range = AllomancyZinc.getEmotionalRange(10);
			}
		}

		List<LivingEntity> targets = EmotionalAllomancy.getTargets(player, state, range);

		PoseStack poseStack = event.getPoseStack();
		Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
		MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

		float r = isZinc ? 0.95f : 0.85f;
		float g = isZinc ? 0.75f : 0.68f;
		float b = isZinc ? 0.25f : 0.35f;

		poseStack.pushPose();
		poseStack.translate(-cam.x, -cam.y, -cam.z);

		java.util.Set<Integer> toggled = isZinc ? CLIENT_TOGGLED_ZINC : CLIENT_TOGGLED_BRASS;

		// X-ray pass (through walls) - dim
		RenderSystem.disableDepthTest();
		VertexConsumer xray = buffer.getBuffer(RenderType.lines());
		for (LivingEntity target : targets) {
			AABB aabb = target.getBoundingBox().inflate(0.15D);
			LevelRenderer.renderLineBox(poseStack, xray, aabb, r * 0.25f, g * 0.25f, b * 0.25f, 0.25f);
			if (toggled.contains(target.getId())) {
				LevelRenderer.renderLineBox(poseStack, xray, aabb.inflate(0.12D), r * 0.35f, g * 0.35f, b * 0.35f, 0.25f);
			}
		}
		if (state == 2) {
			renderCrowdCubeLines(poseStack, xray, player, range, r * 0.25f, g * 0.25f, b * 0.25f, 0.20f);
		} else if (state == 1) {
			renderConeIndicator(poseStack, xray, player, range, r * 0.35f, g * 0.35f, b * 0.35f, 0.20f);
		}
		buffer.endBatch(RenderType.lines());

		// Visible pass - bright
		RenderSystem.enableDepthTest();
		VertexConsumer visible = buffer.getBuffer(RenderType.lines());
		for (LivingEntity target : targets) {
			AABB aabb = target.getBoundingBox().inflate(0.15D);
			LevelRenderer.renderLineBox(poseStack, visible, aabb, r, g, b, 0.95f);
			if (toggled.contains(target.getId())) {
				LevelRenderer.renderLineBox(poseStack, visible, aabb.inflate(0.12D), r, g, b, 0.85f);
			}
		}
		if (state == 2) {
			renderCrowdCubeLines(poseStack, visible, player, range, r, g, b, 0.85f);
			renderCrowdCubeFaces(poseStack, buffer, player, range, r, g, b);
		} else if (state == 1) {
			renderConeIndicator(poseStack, visible, player, range, r, g, b, 0.35f);
		}
		buffer.endBatch(RenderType.lines());

		poseStack.popPose();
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
		Vec3 center = eye.add(look.scale(range * 0.7D));
		Vec3 up = Math.abs(look.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 right = look.cross(up).normalize();
		Vec3 up2 = right.cross(look).normalize();
		double radius = Math.tan(Math.toRadians(30.0)) * range * 0.7D;
		int segments = 48;
		for (int i = 0; i < segments; i++) {
			double a0 = (Math.PI * 2D) * i / segments;
			double a1 = (Math.PI * 2D) * (i + 1) / segments;
			Vec3 p0 = center.add(right.scale(Math.cos(a0) * radius)).add(up2.scale(Math.sin(a0) * radius));
			Vec3 p1 = center.add(right.scale(Math.cos(a1) * radius)).add(up2.scale(Math.sin(a1) * radius));
			line(vc, poseStack, p0, p1, r, g, b, a);
		}
		// cone lines from eye to ring edge (4 directions)
		for (int i = 0; i < 4; i++) {
			double a0 = (Math.PI / 2D) * i;
			Vec3 p = center.add(right.scale(Math.cos(a0) * radius)).add(up2.scale(Math.sin(a0) * radius));
			line(vc, poseStack, eye, p, r, g, b, a * 0.6f);
		}
	}

	private static void renderCrowdCubeLines(PoseStack poseStack, VertexConsumer vc, Player player, int range, float r, float g, float b, float a) {
		Vec3 center = player.position();
		AABB box = new AABB(center.x - range, center.y - range, center.z - range, center.x + range, center.y + range, center.z + range);
		LevelRenderer.renderLineBox(poseStack, vc, box, r, g, b, a);
	}

	private static void renderCrowdCubeFaces(PoseStack poseStack, MultiBufferSource.BufferSource buffer, Player player, int range, float r, float g, float b) {
		// Translucent animated faces (worldborder-like approximation: pulsing alpha)
		Vec3 center = player.position();
		AABB box = new AABB(center.x - range, center.y - range, center.z - range, center.x + range, center.y + range, center.z + range);
		float pulse = 0.06f + 0.04f * (float)(0.5D + 0.5D * Math.sin((player.tickCount + Minecraft.getInstance().getFrameTime()) * 0.15D));
		VertexConsumer q = buffer.getBuffer(RenderType.debugQuads());
		drawFace(q, poseStack, box.minX, box.minY, box.minZ, box.maxX, box.minY, box.maxZ, r, g, b, pulse);
		drawFace(q, poseStack, box.minX, box.maxY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, pulse);
		drawFaceVertical(q, poseStack, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.minZ, r, g, b, pulse);
		drawFaceVertical(q, poseStack, box.minX, box.minY, box.maxZ, box.maxX, box.maxY, box.maxZ, r, g, b, pulse);
		drawFaceVertical(q, poseStack, box.minX, box.minY, box.minZ, box.minX, box.maxY, box.maxZ, r, g, b, pulse);
		drawFaceVertical(q, poseStack, box.maxX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ, r, g, b, pulse);
		buffer.endBatch(RenderType.debugQuads());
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
