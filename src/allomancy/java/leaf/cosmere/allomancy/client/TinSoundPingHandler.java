/*
 * File updated ~ 2026
 */
package leaf.cosmere.allomancy.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import org.lwjgl.opengl.GL11;
import leaf.cosmere.allomancy.common.capabilities.AllomancySpiritwebSubmodule;
import leaf.cosmere.allomancy.common.manifestation.AllomancyTin;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

@Mod.EventBusSubscriber(modid = leaf.cosmere.allomancy.common.Allomancy.MODID, value = Dist.CLIENT)
public final class TinSoundPingHandler {
	private static final List<Ping> PINGS = new ArrayList<>();
	private static final int LIFETIME_TICKS = 40; // 2s
	private static Matrix4f lastModelView = null;
	private static Matrix4f lastProjection = null;

	private static final class Ping {
		final Vec3 pos;
		final ItemStack iconItem;
		final Entity entityIcon; // if non-null, render mob/player head
		final long createdTick;
		final int color;

		private Ping(Vec3 pos, ItemStack iconItem, Entity entityIcon, long createdTick, int color) {
			this.pos = pos;
			this.iconItem = iconItem;
			this.entityIcon = entityIcon;
			this.createdTick = createdTick;
			this.color = color;
		}
	}

	private TinSoundPingHandler() {}

	@SubscribeEvent
	public static void onPlaySound(PlaySoundEvent event) {
		final Minecraft mc = Minecraft.getInstance();
		final Player player = mc.player;
		final ClientLevel level = mc.level;
		if (player == null || level == null) return;
		SoundInstance sound = event.getSound();
		if (sound == null) return;

		TinState tin = getTinState(player);
		if (!tin.active) return;

		if (!isGameplayRelevant(sound)) return;

		Vec3 pos = new Vec3(sound.getX(), sound.getY(), sound.getZ());
		double distSqr = pos.distanceToSqr(player.getX(), player.getY(), player.getZ());
		double range = tin.flaring ? 32.0D : 16.0D;
		if (distSqr > range * range) return;

		Entity source = findSourceEntity(level, pos, sound);
		ItemStack icon = source != null ? ItemStack.EMPTY : iconForSound(sound, level, pos);
		Entity entityIcon = source instanceof LivingEntity ? source : null;
		if (entityIcon == null && icon.isEmpty()) icon = new ItemStack(Items.ECHO_SHARD);

		int color = colorForSound(sound, source);
		synchronized (PINGS) {
			PINGS.add(new Ping(pos, icon, entityIcon, level.getGameTime(), color));
			trimToCap(getMaxPings(player, tin));
		}
	}

	@SubscribeEvent
	public static void onRenderLevelStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
		try {
			lastModelView = new Matrix4f(event.getPoseStack().last().pose());
			lastProjection = new Matrix4f(event.getProjectionMatrix());
		} catch (Throwable ignored) {}
	}

	@SubscribeEvent
	public static void onClientTick(TickEvent.ClientTickEvent event) {
		if (event.phase != TickEvent.Phase.END) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			synchronized (PINGS) { PINGS.clear(); }
			return;
		}
		long now = mc.level.getGameTime();
		synchronized (PINGS) {
			PINGS.removeIf(p -> now - p.createdTick > LIFETIME_TICKS);
		}
	}

	@SubscribeEvent
	public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
		if (!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null) return;
		TinState tin = getTinState(player);
		if (!tin.active) {
			return;
		}

		List<Ping> snapshot;
		synchronized (PINGS) {
			if (PINGS.isEmpty()) return;
			snapshot = new ArrayList<>(PINGS);
		}

		long now = level.getGameTime();
		float partial = event.getPartialTick();
		GuiGraphics g = event.getGuiGraphics();
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		int cx = sw / 2;
		int cy = sh / 2;
		float edgePad = 18f;

		// sort farthest first so closer pips draw on top
		Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
		snapshot.sort(Comparator.comparingDouble((Ping p) -> -p.pos.distanceToSqr(camPos)));

		for (Ping ping : snapshot) {
			float age = (now - ping.createdTick) + partial;
			if (age < 0 || age > LIFETIME_TICKS) continue;
			float life = 1.0f - (age / (float) LIFETIME_TICKS);
			float alpha = Mth.clamp(life * 1.4f, 0.0f, 1.0f);
			if (alpha <= 0.02f) continue;

			ScreenPos sp = worldToScreen(ping.pos, partial);
			if (sp == null) continue;
			float x = sp.x;
			float y = sp.y;
			boolean offscreen = !sp.inFront || x < edgePad || y < edgePad || x > sw - edgePad || y > sh - edgePad;

			if (offscreen) {
				// clamp to edge in direction from center
				float dx = x - cx;
				float dy = y - cy;
				if (!sp.inFront) { dx = -dx; dy = -dy; }
				float len = Mth.sqrt(dx * dx + dy * dy);
				if (len < 0.001f) { dx = 0; dy = -1; len = 1; }
				dx /= len; dy /= len;
				float maxX = (sw * 0.5f) - edgePad;
				float maxY = (sh * 0.5f) - edgePad;
				float scale = Math.min(maxX / Math.abs(dx), maxY / Math.abs(dy));
				x = cx + dx * scale;
				y = cy + dy * scale;
			}

			int xi = Math.round(x);
			int yi = Math.round(y);
			int a = ((int) (alpha * 255)) << 24;
			int baseColor = (ping.color & 0x00FFFFFF) | a;

			// background marker
			g.fill(xi - 6, yi - 6, xi + 6, yi + 6, ((int)(alpha * 90) << 24) | 0x000000);
			g.fill(xi - 6, yi - 6, xi + 6, yi - 5, baseColor);
			g.fill(xi - 6, yi + 5, xi + 6, yi + 6, baseColor);
			g.fill(xi - 6, yi - 6, xi - 5, yi + 6, baseColor);
			g.fill(xi + 5, yi - 6, xi + 6, yi + 6, baseColor);

			// icon
			if (ping.entityIcon instanceof LivingEntity le && le.isAlive()) {
				renderEntityFace(g, le, xi - 4, yi - 4, 8);
			} else if (!ping.iconItem.isEmpty()) {
				PoseStack pose = g.pose();
				pose.pushPose();
				pose.translate(xi - 8, yi - 8, 0);
				// small scale
				pose.scale(1.0f, 1.0f, 1.0f);
				g.renderFakeItem(ping.iconItem, 0, 0);
				pose.popPose();
			} else {
				g.fill(xi - 2, yi - 2, xi + 2, yi + 2, baseColor);
			}

			// edge pointer
			if (offscreen) {
				float dx = cx - xi;
				float dy = cy - yi;
				float len = Mth.sqrt(dx * dx + dy * dy);
				if (len > 0.001f) {
					dx /= len; dy /= len;
					int px = xi + Math.round(dx * 8);
					int py = yi + Math.round(dy * 8);
					g.fill(px - 1, py - 1, px + 2, py + 2, baseColor);
				}
			}
		}
	}

	private static void trimToCap(int cap) {
		if (cap < 1) cap = 1;
		while (PINGS.size() > cap) {
			PINGS.remove(0); // oldest
		}
	}

	private static int getMaxPings(Player player, TinState tin) {
		// attribute strength * 4
		int strength = 0;
		try {
			var opt = SpiritwebCapability.get(player);
			var data = (opt != null && opt.isPresent()) ? opt.resolve().orElse(null) : null;
			Manifestation tinMan = getTinManifestationSafe();
			if (data != null && tinMan instanceof leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation am) {
				strength = (int) Math.round(am.getStrength(data, false));
			}
		} catch (Throwable ignored) {}
		if (strength <= 0) strength = tin.flaring ? 16 : 9;
		return Mth.clamp(strength * 4, 4, 256);
	}

	private static Manifestation getTinManifestationSafe() {
		try {
			return (Manifestation) leaf.cosmere.allomancy.common.registries.AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.TIN).get();
		} catch (Throwable t) {
			return null;
		}
	}

	private static TinState getTinState(Player player) {
		var opt = SpiritwebCapability.get(player);
		if (opt == null || !opt.isPresent()) return new TinState(false, false);
		var data = opt.resolve().orElse(null);
		if (data == null) return new TinState(false, false);
		Manifestation tinMan = getTinManifestationSafe();
		if (tinMan == null) return new TinState(false, false);
		boolean active = tinMan.isActive(data);
		int mode = tinMan.getMode(data);
		boolean flaring = Math.abs(mode) > 1;
		return new TinState(active, flaring);
	}

	private static final class TinState { final boolean active; final boolean flaring; TinState(boolean a, boolean f){active=a;flaring=f;} }

	private static boolean isGameplayRelevant(SoundInstance sound) {
		SoundSource src = sound.getSource();
		// gameplay relevant: mobs, players, footsteps/movement, projectiles, explosions/combat hits, blocks/doors/chests/interactables
		if (src == SoundSource.HOSTILE || src == SoundSource.PLAYERS || src == SoundSource.NEUTRAL
				|| src == SoundSource.BLOCKS || src == SoundSource.AMBIENT) {
			// ambient can be caves etc; filter by name below
		}
		String path = "";
		try {
			ResourceLocation loc = sound.getLocation();
			if (loc != null) path = loc.getPath().toLowerCase(Locale.ROOT);
		} catch (Throwable ignored) {}

		if (path.isEmpty()) return false;

		// include sculk-relevant/gameplay cues by keywords
		if (path.contains("sculk_sensor") || path.contains("sculk_shrieker") || path.contains("vibration") || path.contains("warden")) return true;
		if (src == SoundSource.HOSTILE || src == SoundSource.NEUTRAL || src == SoundSource.PLAYERS) return true;
		if (path.contains("step") || path.contains("swim") || path.contains("splash") || path.contains("jump") || path.contains("land")) return true;
		if (path.contains("chest") || path.contains("door") || path.contains("button") || path.contains("lever") || path.contains("gate")
				|| path.contains("barrel") || path.contains("trapdoor") || path.contains("note_block") || path.contains("bell") || path.contains("anvil")
				|| path.contains("grindstone") || path.contains("container") || path.contains("lectern")) return true;
		if (path.contains("explode") || path.contains("explosion") || path.contains("tnt") || path.contains("firework") || path.contains("lightning")) return true;
		if (path.contains("arrow") || path.contains("bow") || path.contains("crossbow") || path.contains("trident") || path.contains("projectile") || path.contains("throw")) return true;
		if (path.contains("hit") || path.contains("hurt") || path.contains("attack") || path.contains("crit") || path.contains("break") || path.contains("place")) return true;
		if (path.contains("eat") || path.contains("drink") || path.contains("burp") || path.contains("equip")) return false; // ignore self-noise a bit
		if (src == SoundSource.BLOCKS) return true;
		return false;
	}

	private static Entity findSourceEntity(ClientLevel level, Vec3 pos, SoundInstance sound) {
		// best-effort: nearest living entity to sound location
		AABB box = new AABB(pos, pos).inflate(1.5D);
		List<LivingEntity> entities = level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive());
		if (entities.isEmpty()) {
			box = new AABB(pos, pos).inflate(3.0D);
			entities = level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive());
		}
		if (entities.isEmpty()) return null;
		entities.sort(Comparator.comparingDouble(e -> e.distanceToSqr(pos)));
		return entities.get(0);
	}

	private static ItemStack iconForSound(SoundInstance sound, ClientLevel level, Vec3 pos) {
		String path = sound.getLocation() != null ? sound.getLocation().getPath().toLowerCase(Locale.ROOT) : "";

		// For block-related sounds, prefer the actual block at the sound position.
		SoundSource src = sound.getSource();
		boolean isStep = path.contains("footstep") || path.contains("step") || path.contains("walk") || path.contains("run");
		boolean blockSound = src == SoundSource.BLOCKS || path.contains("block.") || path.contains("break") || path.contains("place")
				|| path.contains("chest") || path.contains("door") || path.contains("button") || path.contains("lever") || path.contains("anvil")
				|| path.contains("bell") || path.contains("note_block") || path.contains("barrel") || path.contains("trapdoor") || path.contains("grindstone");
		if (blockSound && !isStep) {
			ItemStack blockStack = blockItemAt(level, pos);
			if (!blockStack.isEmpty()) return blockStack;
		}

		if (path.contains("explode") || path.contains("explosion") || path.contains("tnt")) return new ItemStack(Items.TNT);
		if (path.contains("arrow") || path.contains("bow") || path.contains("crossbow")) return new ItemStack(Items.ARROW);
		if (path.contains("trident")) return new ItemStack(Items.TRIDENT);
		if (path.contains("chest") || path.contains("barrel")) return new ItemStack(Items.CHEST);
		if (path.contains("door") || path.contains("gate") || path.contains("trapdoor")) return new ItemStack(Items.OAK_DOOR);
		if (path.contains("lever")) return new ItemStack(Items.LEVER);
		if (path.contains("button")) return new ItemStack(Items.STONE_BUTTON);
		if (path.contains("bell")) return new ItemStack(Items.BELL);
		if (path.contains("note_block")) return new ItemStack(Items.NOTE_BLOCK);
		if (path.contains("anvil")) return new ItemStack(Items.ANVIL);
		if (path.contains("sculk")) return new ItemStack(Items.ECHO_SHARD);
		if (path.contains("footstep") || path.contains("step") || path.contains("walk") || path.contains("run")) return new ItemStack(Items.LEATHER_BOOTS);
		if (path.contains("splash") || path.contains("swim") || path.contains("water")) return new ItemStack(Items.WATER_BUCKET);
		if (path.contains("firework")) return new ItemStack(Items.FIREWORK_ROCKET);
		if (path.contains("lightning") || path.contains("thunder")) return new ItemStack(Items.LIGHTNING_ROD);
		if (path.contains("break") || path.contains("place") || path.contains("hit")) return new ItemStack(Items.IRON_PICKAXE);
		if (src == SoundSource.HOSTILE) return new ItemStack(Items.IRON_SWORD);
		if (src == SoundSource.PLAYERS) return new ItemStack(Items.PLAYER_HEAD);
		if (src == SoundSource.BLOCKS) return new ItemStack(Items.BRICKS);
		return new ItemStack(Items.ECHO_SHARD);
	}

	private static ItemStack blockItemAt(ClientLevel level, Vec3 pos) {
		try {
			net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(pos.x, pos.y, pos.z);
			// try exact, above, below (step sounds can report slightly offset)
			net.minecraft.core.BlockPos[] candidates = new net.minecraft.core.BlockPos[] { bp, bp.below(), bp.above() };
			for (net.minecraft.core.BlockPos p : candidates) {
				var state = level.getBlockState(p);
				if (state == null || state.isAir()) continue;
				ItemStack stack = state.getBlock().asItem() != null ? new ItemStack(state.getBlock().asItem()) : ItemStack.EMPTY;
				if (!stack.isEmpty()) return stack;
			}
		} catch (Throwable ignored) {}
		return ItemStack.EMPTY;
	}

	private static int colorForSound(SoundInstance sound, Entity source) {
		if (source instanceof Player) return 0xFF55FF55;
		if (source != null) {
			String path = sound.getLocation() != null ? sound.getLocation().getPath().toLowerCase(Locale.ROOT) : "";
			if (sound.getSource() == SoundSource.HOSTILE || path.contains("hurt") || path.contains("attack")) return 0xFFFF5555;
			return 0xFF66CCFF;
		}
		String path = sound.getLocation() != null ? sound.getLocation().getPath().toLowerCase(Locale.ROOT) : "";
		if (path.contains("sculk") || path.contains("warden")) return 0xFF00B7C3;
		if (path.contains("explode") || path.contains("tnt")) return 0xFFFFAA33;
		return 0xFFE6D7A8;
	}

	private static void renderEntityFace(GuiGraphics g, LivingEntity entity, int x, int y, int size) {
		try {
			// Data-driven/mod-proof: render the actual entity model front-facing.
			float oldBodyRot = entity.yBodyRot;
			float oldYRot = entity.getYRot();
			float oldYHeadRot = entity.yHeadRot;
			float oldYHeadRotO = entity.yHeadRotO;
			float oldXRot = entity.getXRot();
			float oldXRotO = entity.xRotO;

			entity.yBodyRot = 0.0F;
			entity.setYRot(0.0F);
			entity.yHeadRot = 0.0F;
			entity.yHeadRotO = 0.0F;
			entity.setXRot(0.0F);
			entity.xRotO = 0.0F;

			int scale = 6;
			int drawX = x + (size / 2);
			int drawY = y + size + 5; // feet anchor
			// mouse coords control look direction; keep centered to face forward
			net.minecraft.client.gui.screens.inventory.InventoryScreen.renderEntityInInventoryFollowsMouse(
					g, drawX, drawY, scale, (float) drawX, (float) (drawY - (scale * 2)), entity);

			entity.yBodyRot = oldBodyRot;
			entity.setYRot(oldYRot);
			entity.yHeadRot = oldYHeadRot;
			entity.yHeadRotO = oldYHeadRotO;
			entity.setXRot(oldXRot);
			entity.xRotO = oldXRotO;
		} catch (Throwable t) {
			// fallback to texture UV
			try {
				var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
				var renderer = dispatcher.getRenderer(entity);
				ResourceLocation tex = renderer.getTextureLocation(entity);
				if (tex == null) return;
				Minecraft.getInstance().getTextureManager().bindForSetup(tex);
				int tw = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
				int th = GlStateManager._getTexLevelParameter(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
				if (tw <= 0) tw = 64;
				if (th <= 0) th = 64;
				RenderSystem.enableBlend();
				g.blit(tex, x, y, size, size, 8.0F, 8.0F, 8, 8, tw, th);
				g.blit(tex, x, y, size, size, 40.0F, 8.0F, 8, 8, tw, th);
				RenderSystem.disableBlend();
			} catch (Throwable ignored) {}
		}
	}

	private static final class ScreenPos {
		final float x; final float y; final boolean inFront;
		ScreenPos(float x, float y, boolean inFront) { this.x = x; this.y = y; this.inFront = inFront; }
	}

	private static ScreenPos worldToScreen(Vec3 worldPos, float partialTick) {
		Minecraft mc = Minecraft.getInstance();
		if (lastModelView == null || lastProjection == null) return null;
		var camera = mc.gameRenderer.getMainCamera();
		Vec3 cam = camera.getPosition();

		float rx = (float) (worldPos.x - cam.x);
		float ry = (float) (worldPos.y - cam.y);
		float rz = (float) (worldPos.z - cam.z);

		Vector4f clip = new Vector4f(rx, ry, rz, 1.0f);
		lastModelView.transform(clip);
		lastProjection.transform(clip);

		if (Math.abs(clip.w()) < 0.0001f) return null;
		boolean inFront = clip.w() > 0.0f;

		float ndcX = clip.x() / clip.w();
		float ndcY = clip.y() / clip.w();

		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		float sx = (ndcX * 0.5f + 0.5f) * sw;
		float sy = (1.0f - (ndcY * 0.5f + 0.5f)) * sh;
		return new ScreenPos(sx, sy, inFront);
	}
}
