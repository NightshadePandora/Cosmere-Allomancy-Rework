/*
 * File updated ~ 30 - 4 - 2025 ~ Leaf
 */

package leaf.cosmere.allomancy.common.manifestation;

import leaf.cosmere.allomancy.client.metalScanning.IronSteelLinesThread;
import leaf.cosmere.allomancy.client.metalScanning.ScanResult;
import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.config.AllomancyConfigs;
import leaf.cosmere.allomancy.common.entities.CoinProjectile;
import leaf.cosmere.allomancy.common.items.CoinPouchItem;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.CosmereAPI;
import leaf.cosmere.api.CosmereTags;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.helpers.CodecHelper;
import leaf.cosmere.api.helpers.RegistryHelper;
import leaf.cosmere.api.math.VectorHelper;
import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.packets.SyncPushPullMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import java.util.*;

public class AllomancyIronSteel extends AllomancyManifestation
{
	public static final HashMap<TagKey<Block>, Double> materialResistanceMap = initHashMap();

	private final boolean isPush;
	private static Set<String> s_whiteList = null;
	private static Set<String> s_blackList = null;

	// Kinetic impact meter (server-owned)
	private static final Map<UUID, KineticMeter> KINETIC_METERS = new HashMap<>();
	private static final Map<UUID, Vec3> SMOOTHED_ANCHOR_DIR = new HashMap<>();
	private static final double METER_SPEED_THRESHOLD = 0.45D;
	private static final double METER_RAMP_UP = 0.04D * 1.75D; // 75% faster
	private static final double METER_RAMP_DOWN = 0.03D;
	private static final double CRASH_SPEED_DROP = 0.25D;
	private static final float CRASH_DAMAGE_SCALE = 10.0F;

	private static final class KineticMeter {
		double avgSpeed = 0.0D;
		double risk = 0.0D;
		double prevSpeed = 0.0D;
	}

	// client-side control state
	private static int ironCatapultChargeTicks = 0;
	public static int getIronCatapultChargeTicks() { return ironCatapultChargeTicks; }
	private static int ironCatapultReleaseTicks = 0;
	private static int ropePullStrengthClient = 100;
	private static int ropePushStrengthClient = 100;
	public static boolean isRopePullHeldClient = false;
	public static boolean isRopePushHeldClient = false;
	private static boolean wasRopePullHeldClient = false;
	private static boolean wasRopePushHeldClient = false;
	private static BlockPos ropePullLatchedBlock = null;
	private static int ropePullLatchedEntity = -1;
	private static BlockPos ropePushLatchedBlock = null;
	private static int ropePushLatchedEntity = -1;
	private static int ropeReelDirClient = 0;
	private static int rmbHoldTicksClient = 0;
	private static boolean wasMoveKeyDownClient = false;
	private static boolean wasCtrlDownClient = false;
	private static boolean wasUpDownClient = false;
	private static boolean wasDownDownClient = false;
	private static boolean wasLeftDownClient = false;
	private static boolean wasRightDownClient = false;
	private static boolean wasJumpDownClient = false;
	private static boolean wasShiftDownClient = false;
	private static long lastFlightAnchorSelectionTick = -999L;
	private static long lastFlightAnchorFoundTick = -999L;

	// ported flight/strength state (from session snapshot)
	private boolean lastMovePressed = false;
	private long lastSlingshotTick = -999L;
	private static int flightPushStrengthPct = 100;
	private static int precisionPushStrengthPct = 100;
	private static final java.util.Map<java.util.UUID, Integer> serverFlightPushStrengthPct = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<java.util.UUID, Integer> serverPrecisionPushStrengthPct = new java.util.concurrent.ConcurrentHashMap<>();
	public static volatile boolean lastFlightModeActive = false;
	public static volatile boolean lastSteelPushActive = false;
	private static final UUID STEEL_FLIGHT_GRAVITY_UUID = UUID.fromString("7f2e5a8a-2f6c-4d6a-9c1b-4d9f0b4b8a11");

	public AllomancyIronSteel(Metals.MetalType metalType)
	{
		super(metalType);
		this.isPush = metalType == Metals.MetalType.STEEL;
	}

	@Override
	public int getMaxState()
	{
		return 2; // 0=Precision, 1=Iron Climb/Steel Flight (Mist Flight disabled)
	}

	@Override
	public String getStateName(int state)
	{
		if (isPush)
		{
			return state == 1 ? "Steel Flight" : "Precision";
		}
		return state == 1 ? "Iron Climb" : "Precision";
	}

	// --- Iron tether (state 1) ---
	private static boolean ironTetherLatchedClient = false;
	private static boolean wasPullKeyDownClient = false;
	private static int ironTetherTapTicksClient = 0;
	private static Vec3 ironTetherMarkerClient = null;

	/**
	 * Weight multiplier for Steel push movement. Hook for future Feruchemy integration.
	 */
	public static double getSteelMovementWeightFactor(Player player)
	{
		return 1.0D;
	}

	public static void adjustRopeStrength(boolean push, int delta)
	{
		if (push) ropePushStrengthClient = Mth.clamp(ropePushStrengthClient + delta, 5, 100);
		else ropePullStrengthClient = Mth.clamp(ropePullStrengthClient + delta, 5, 100);
	}

	@OnlyIn(Dist.CLIENT)
	private static void spawnCatapultDirectionPreview(Minecraft mc, Player player, Vec3 intendedLook, Vec3 actualDir)
	{
		if (mc.level == null) return;
		Vec3 eye = player.getEyePosition();
		org.joml.Vector3f ironColor = new org.joml.Vector3f(0.65f, 0.72f, 0.82f);
		org.joml.Vector3f goldColor = new org.joml.Vector3f(0.95f, 0.82f, 0.35f);
		net.minecraft.core.particles.DustParticleOptions actualDust = new net.minecraft.core.particles.DustParticleOptions(ironColor, 1.0f);
		net.minecraft.core.particles.DustParticleOptions intendedDust = new net.minecraft.core.particles.DustParticleOptions(goldColor, 0.6f);
		for (int i = 1; i <= 18; i++) {
			Vec3 p = eye.add(actualDir.normalize().scale(i * 0.6));
			mc.level.addParticle(actualDust, p.x, p.y, p.z, 0.0, 0.0, 0.0);
			if (i % 3 == 0) {
				Vec3 p2 = eye.add(intendedLook.normalize().scale(i * 0.6));
				mc.level.addParticle(intendedDust, p2.x, p2.y, p2.z, 0.0, 0.0, 0.0);
			}
		}
	}

	public static int getRopeStrength(boolean push)
	{
		return push ? ropePushStrengthClient : ropePullStrengthClient;
	}

	public double getAllomanticStrength(leaf.cosmere.common.cap.entity.SpiritwebCapability data) { return Math.max(1.0D, getStrength(data, false)); }
	public double getBurnMultiplierPublic(leaf.cosmere.common.cap.entity.SpiritwebCapability data) { return getBurnMultiplier(data); }

	public static int getFlightPushStrengthPct() { return flightPushStrengthPct; }
	public static int getPrecisionPushStrengthPct() { return precisionPushStrengthPct; }
	public static void adjustFlightPushStrengthPct(int delta) { flightPushStrengthPct = Mth.clamp(flightPushStrengthPct + delta, 5, 100); }
	public static void adjustPrecisionPushStrengthPct(int delta) { precisionPushStrengthPct = Mth.clamp(precisionPushStrengthPct + delta, 5, 100); }

	public static void setServerPushStrengthPct(java.util.UUID id, int flightPct, int precisionPct) {
		serverFlightPushStrengthPct.put(id, Mth.clamp(flightPct, 5, 100));
		serverPrecisionPushStrengthPct.put(id, Mth.clamp(precisionPct, 5, 100));
	}
	public static int getServerFlightPushStrengthPct(java.util.UUID id) {
		return serverFlightPushStrengthPct.getOrDefault(id, 23);
	}
	public static int getServerPrecisionPushStrengthPct(java.util.UUID id) {
		return serverPrecisionPushStrengthPct.getOrDefault(id, 23);
	}

	private double getPushStrengthMultiplierFor(SpiritwebCapability data) {
		int pct = getMode(data) == 1 ? getServerFlightPushStrengthPct(data.getLiving().getUUID()) : getServerPrecisionPushStrengthPct(data.getLiving().getUUID());
		return Mth.clamp(pct, 5, 100) / 100.0D;
	}

	private double getBurnMultiplier(SpiritwebCapability data) {
		// Burning should feel like flaring but reduced strength; flaring is full strength.
		return isFlaring((ISpiritweb) data) ? 1.0D : 0.95D;
	}

	public boolean isClimbFlightState(ISpiritweb data)
	{
		return data.getState(this) == 1;
	}

	private boolean isOtherMetalBurning(ISpiritweb cap)
	{
		final Metals.MetalType other = isPush ? Metals.MetalType.IRON : Metals.MetalType.STEEL;
		final Manifestation otherMani = AllomancyManifestations.ALLOMANCY_POWERS.get(other).get();
		return otherMani.isActive(cap);
	}

	private static HashMap<TagKey<Block>, Double> initHashMap()
	{
		HashMap<TagKey<Block>, Double> output = new HashMap<>();

		output.put(BlockTags.MINEABLE_WITH_PICKAXE, 0.5);
		output.put(BlockTags.MINEABLE_WITH_SHOVEL, 0.2);
		output.put(BlockTags.MINEABLE_WITH_AXE, 0.25);

		return output;
	}

	public static Double getResistance(BlockState blockState)
	{
		Double retValue = 0D;

		for (TagKey<Block> tagKey : materialResistanceMap.keySet())
		{
			if (blockState.is(tagKey))
			{
				retValue = materialResistanceMap.get(tagKey);
				break;
			}
		}

		return retValue;
	}

	@Override
	public void applyEffectTick(ISpiritweb data)
	{
		if (data.getLiving().level().isClientSide)
		{
			performEffectClient(data);
		}
		else
		{
			updateKineticMeter(data);
			if (data instanceof SpiritwebCapability sw) {
				handleSpecialMovement(sw);
			}
			performEffectServer(data);
		}
	}

	@Override
	public void onModeChange(ISpiritweb cap, int lastMode)
	{
		if (cap.getLiving().level().isClientSide)
		{

			super.onModeChange(cap, lastMode);

			if (getMode(cap) != 0)
			{
				if (getMode(cap) > 0)
				{
					IronSteelLinesThread.startThread();
				}
				else if (getMode(cap) <= 0)
				{
					IronSteelLinesThread.stopThread(false);
				}
				return;
			}

			SpiritwebCapability data = (SpiritwebCapability) cap;

			List<BlockPos> blocks = isPush ? data.pushBlocks : data.pullBlocks;
			List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;

			blocks.clear();
			entities.clear();
		}
	}

	@OnlyIn(Dist.CLIENT)
	private void performEffectClient(ISpiritweb cap)
	{
		boolean hasChanged = false;
		SpiritwebCapability data = (SpiritwebCapability) cap;
		List<BlockPos> blocks = isPush ? data.pushBlocks : data.pullBlocks;
		List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;

		if (s_whiteList == null)
		{
			createWhitelist(cap.getLiving());
		}

		final Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		Level level = mc.level;
		if (player == null || level == null) return;
		if (IronSteelLinesThread.getInstance() == null) {
			IronSteelLinesThread.startThread();
		}

		final boolean ctrlDown = Screen.hasControlDown();
		final boolean altDown = Screen.hasAltDown();
		final boolean keyDown = getKeyBinding().isDown();
		final boolean jumpDown = mc.options.keyJump.isDown();
		final boolean otherBurning = isOtherMetalBurning(cap);

		final int state = cap.getState(this);
		final boolean ironClimb = !isPush && state == 1;
		final boolean steelFlight = isPush && state == 1;

		final boolean attackDown = mc.options.keyAttack.isDown();
		final boolean useDown = mc.options.keyUse.isDown();
		// Ctrl alone disables pulling/pushing for running/parkour (mapping).
		boolean suppressAssist = ctrlDown; // ctrl disables sustained push/pull movement (slingshot/catapult handled separately)
		// Steel: Ctrl+Jump = steel-jump (only when steel active in Steel Flight state and anchors exist).
		boolean steelJump = isPush && ctrlDown && jumpDown && steelFlight
				&& IronSteelLinesThread.getInstance() != null
				&& IronSteelLinesThread.getInstance().getClosestMetalObject() != null;
		// Iron: Ctrl+Pull keybind = charged catapult (hold to charge).
		boolean catapultCharging = !isPush && ctrlDown && keyDown;
		// Drift removed for now (will revisit).
		boolean brace = altDown && (keyDown || (isPush ? mc.options.keyUse.isDown() : mc.options.keyAttack.isDown()));
		boolean lock = otherBurning && mc.options.keyAttack.isDown() && mc.options.keyUse.isDown();

		// Iron tether: tap pull key to latch/unlatch in Iron Climb
		if (!isPush && ironClimb) {
			if (keyDown && !wasPullKeyDownClient && !ctrlDown) {
				// potential tap start; actual toggle on release handled below
			}
			if (!keyDown && wasPullKeyDownClient && !ctrlDown) {
				// tap (short) toggles tether latch
				if (ironTetherTapTicksClient <= 6) {
					ironTetherLatchedClient = !ironTetherLatchedClient;
					ironTetherMarkerClient = ironTetherLatchedClient ? player.position() : null;
					player.displayClientMessage(Component.literal("Iron tether: " + (ironTetherLatchedClient ? "ON" : "OFF")), true);
				}
				ironTetherTapTicksClient = 0;
			}
			if (keyDown && !ctrlDown) ironTetherTapTicksClient++;
			if (!keyDown) { /* keep counter reset handled */ }
		} else {
			ironTetherTapTicksClient = 0;
		}
		wasPullKeyDownClient = keyDown;

		// Movement press removes tether marker (client)
		boolean movePressedNow = mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown() || mc.options.keyJump.isDown();
		if (ironClimb && ironTetherLatchedClient && movePressedNow) {
			ironTetherMarkerClient = null;
		}
		// If tether is latched in Iron Climb, keep pull active even without holding key
		boolean effectiveKeyDown = keyDown;
		if (ironClimb && ironTetherLatchedClient && !ctrlDown && !catapultCharging) {
			effectiveKeyDown = true;
		}

		// Pushes/Pulls on Nearby Metals (normal keybind behavior preserved)
		Vec3 intendedDir = ((!isPush && ironClimb) || (isPush && steelFlight)) ? computeClientIntendedDirection(player) : Vec3.ZERO;


		boolean steelFlightControl = isPush && steelFlight && intendedDir.lengthSqr() > 1.0E-6 && !ctrlDown;
		boolean ropePullMovementBlock = !isPush && mc.options.keyAttack.isDown() && !ctrlDown;
		boolean ironClimbControl = ironClimb && !isPush && intendedDir.lengthSqr() > 1.0E-6 && !ctrlDown && !ropePullMovementBlock;
		boolean ironTetherAnchorMode = ironClimb && !isPush && ironTetherLatchedClient && !ctrlDown && !ropePullMovementBlock;
		if ((effectiveKeyDown && !suppressAssist && !ropePullMovementBlock) || steelFlightControl || ironClimbControl || ironTetherAnchorMode)
		{
			boolean didMovementSelection = false;
			if ((ironClimbControl || steelFlightControl || ironTetherAnchorMode) && IronSteelLinesThread.getInstance() != null) {
				ScanResult scanResult = IronSteelLinesThread.getInstance().requestScanResult();
				try {
					List<ScoredAnchor> scored = new ArrayList<>();
					double maxRange = getRange(cap);
					double keepRange = maxRange * 0.9;
					double applyRange = maxRange * 0.75;
					Vec3 origin = player.position().add(0, player.getBbHeight() * 0.5D, 0);
					boolean ironTetherNoDir = ironTetherAnchorMode && intendedDir.lengthSqr() < 1.0E-6;
					for (BlockPos pos : scanResult.foundBlocks) {
						Vec3 target = pos.getCenter();
						double dist = target.distanceTo(origin);
						boolean already = blocks.contains(pos);
						double allowed = already ? keepRange : applyRange;
						if (dist > allowed) continue;
						Vec3 moveDir = isPush ? origin.subtract(target) : target.subtract(origin);
						if (moveDir.lengthSqr() < 1.0E-6) continue;
						moveDir = moveDir.normalize();
						double dot = moveDir.dot(intendedDir);
						boolean pureVertical = Math.abs(intendedDir.y) > 0.7 && Math.abs(intendedDir.x) < 0.2 && Math.abs(intendedDir.z) < 0.2;
						double threshold = pureVertical ? 0.20 : 0.30;
						if (ironClimbControl) threshold = pureVertical ? 0.05D : 0.10D; // include more anchors for steady tether climb
						if (ironTetherNoDir) { dot = 1.0D; threshold = -999D; }
						if (dot < threshold) continue;
						scored.add(new ScoredAnchor(pos, null, dot, moveDir));
					}
					// entities
					AABB box = player.getBoundingBox().inflate(maxRange);
					for (Entity ent : level.getEntities(player, box, e -> !e.isSpectator())) {
						if (!entityContainsMetal(ent)) continue;
						Vec3 target = ent.position().add(0, ent.getBbHeight() * 0.5D, 0);
						double dist = target.distanceTo(origin);
						if (dist > keepRange) continue;
						Vec3 moveDir = isPush ? origin.subtract(target) : target.subtract(origin);
						if (moveDir.lengthSqr() < 1.0E-6) continue;
						moveDir = moveDir.normalize();
						double dot = moveDir.dot(intendedDir);
						boolean pureVertical = Math.abs(intendedDir.y) > 0.7 && Math.abs(intendedDir.x) < 0.2 && Math.abs(intendedDir.z) < 0.2;
						double threshold = pureVertical ? 0.20 : 0.30;
						if (ironClimbControl) threshold = pureVertical ? 0.05D : 0.10D; // include more anchors for steady tether climb
						if (ironTetherNoDir) { dot = 1.0D; threshold = -999D; }
						if (dot < threshold) continue;
						scored.add(new ScoredAnchor(null, ent.getId(), dot, moveDir));
					}
					if (scored.isEmpty() && !scanResult.foundBlocks.isEmpty()) {
						BlockPos nearest = null; double bestD = Double.MAX_VALUE; double bestDot = -999;
						for (BlockPos pos : scanResult.foundBlocks) {
							Vec3 target = pos.getCenter();
							Vec3 moveDir = isPush ? origin.subtract(target) : target.subtract(origin);
							if (moveDir.lengthSqr() < 1.0E-6) continue;
							double dot = moveDir.normalize().dot(intendedDir);
							double d = target.distanceToSqr(origin);
							if (dot > bestDot || (Math.abs(dot - bestDot) < 0.001 && d < bestD)) { bestDot = dot; bestD = d; nearest = pos; }
						}
						if (nearest != null && bestDot > 0.10) {
							Vec3 target = nearest.getCenter();
							Vec3 moveDir = isPush ? origin.subtract(target) : target.subtract(origin);
							if (moveDir.lengthSqr() > 1.0E-6) scored.add(new ScoredAnchor(nearest, null, bestDot, moveDir.normalize()));
						}
					}
					scored.sort((a,b) -> Double.compare(b.score, a.score));
					List<BlockPos> newBlocks = new ArrayList<>();
					List<Integer> newEntities = new ArrayList<>();
					int max = 16; // more anchors contributing together
					for (ScoredAnchor a : scored) {
						if (a.blockPos != null && newBlocks.size() < max) newBlocks.add(a.blockPos);
						if (a.entityId != null && newEntities.size() < max) newEntities.add(a.entityId);
						if (newBlocks.size() >= max && newEntities.size() >= max) break;
					}
					if (!newBlocks.isEmpty() || !newEntities.isEmpty()) {
						long now = player.level().getGameTime();
						lastFlightAnchorFoundTick = now;
						boolean canReplace = (now - lastFlightAnchorSelectionTick) >= 4 || (blocks.isEmpty() && entities.isEmpty());
						if (canReplace) {
							blocks.clear(); blocks.addAll(newBlocks);
							entities.clear(); entities.addAll(newEntities);
							lastFlightAnchorSelectionTick = now;
							hasChanged = true;
						}
						didMovementSelection = true;
					} else if ((steelFlightControl || ironClimbControl) && (!blocks.isEmpty() || !entities.isEmpty())) {
						// hysteresis: keep previous anchors briefly to avoid random full-stops/drops
						long now = player.level().getGameTime();
						if (now - lastFlightAnchorFoundTick <= 12) {
							didMovementSelection = true; // keep using last good anchors
						} else {
							if (!blocks.isEmpty()) { blocks.clear(); hasChanged = true; }
							if (!entities.isEmpty()) { entities.clear(); hasChanged = true; }
							didMovementSelection = true;
						}
					} else if (steelFlightControl || ironClimbControl) {
						// no supporting anchors and none cached
						didMovementSelection = true;
					}
					// if nothing matched intended direction, fall back to normal closest-target selection
				} catch (Throwable t) {
					// fallback to normal
				} finally {
					IronSteelLinesThread.getInstance().releaseScanResult();
				}
			}

			// Small client-side steering nudge for mid-air responsiveness (server remains authoritative).
			if (steelFlightControl && didMovementSelection && (!blocks.isEmpty() || !entities.isEmpty()) && intendedDir.lengthSqr() > 1.0E-6) {
				Vec3 cur = player.getDeltaMovement();
				player.setDeltaMovement(cur.add(intendedDir.normalize().scale(0.012D * ((double) flightPushStrengthPct / 100.0D))));
			}

			// State 0 (Precision) only: legacy crosshair-target push/pull. State 1 uses movement/rope anchors.
			if (!didMovementSelection && cap.getState(this) == 0)
			{
				boolean hitEntity = false;
				Entity entityHitResult = null;

				Vec3 closestMetalObjectVec3 = IronSteelLinesThread.getInstance() != null ? IronSteelLinesThread.getInstance().getClosestMetalObject() : null;
				BlockPos closestMetalObject = null;
				if (closestMetalObjectVec3 != null)
				{
					closestMetalObject = BlockPos.containing(closestMetalObjectVec3);
				}

				if (closestMetalObject != null)
				{
					BlockState blockAtPos = level.getBlockState(closestMetalObject);

					if (blockAtPos.isAir())
					{
						try
						{
							AABB aabb = new AABB(closestMetalObject);
							Entity firstMetalEntity = null;
							for (Entity ent : level.getEntities(player, aabb, potentialEntityHit -> !potentialEntityHit.isSpectator()))
							{
								if (entityContainsMetal(ent))
								{
									firstMetalEntity = ent;
									break;
								}
							}
							hitEntity = firstMetalEntity != null && entityContainsMetal(firstMetalEntity);
							if (hitEntity)
							{
								entityHitResult = firstMetalEntity;
							}
						}
						catch (Exception e)
						{
							e.printStackTrace();
							hitEntity = false;
						}
					}

					if (hitEntity)
					{
						hasChanged = trackValidEntity(data, entityHitResult);
					}
					else
					{
						blocks.add(closestMetalObject);

						if (blocks.size() > 5)
						{
							blocks.remove(0);
						}
						hasChanged = true;
					}
				}
			}
		}
		else
		{
			if (!blocks.isEmpty())
			{
				blocks.clear();
				hasChanged = true;
			}
			if (!entities.isEmpty())
			{
				entities.clear();
				hasChanged = true;
			}
		}
		// Rope mapping: Iron LMB = rope-pull, Steel RMB = rope-push.
		// Ctrl disables pull/push; Ctrl+LMB on iron is catapult (handled separately).
		boolean ropePullHeld = !isPush && mc.options.keyAttack.isDown() && !ctrlDown && !(ironClimb && ironTetherLatchedClient);
		if (!isPush && ironClimb && ironTetherLatchedClient) { ropePullLatchedBlock = null; ropePullLatchedEntity = -1; }
		boolean rmbDown = isPush && mc.options.keyUse.isDown() && !ctrlDown;
		if (rmbDown) rmbHoldTicksClient++; else rmbHoldTicksClient = 0;
		// RMB precision push in steel flight should require holding, not a tap/click
		boolean ropePushHeld = rmbDown && (steelFlight ? rmbHoldTicksClient > 4 : true);
		isRopePullHeldClient = ropePullHeld;
		isRopePushHeldClient = ropePushHeld;
		BlockPos ropeAnchorBlock = null;
		int ropeAnchorEntity = -1;
		// No ratchet: hold to attach, release to detach. Fresh press selects anchor (no hover-retarget).
		if (!ropePullHeld) { ropePullLatchedBlock = null; ropePullLatchedEntity = -1; }
		if (!ropePushHeld) { ropePushLatchedBlock = null; ropePushLatchedEntity = -1; }
		boolean ropePullFresh = ropePullHeld && !wasRopePullHeldClient;
		boolean ropePushFresh = ropePushHeld && !wasRopePushHeldClient;
		boolean ropePullNeedsAnchor = ropePullHeld && ropePullLatchedBlock == null && ropePullLatchedEntity == -1;
		boolean ropePushNeedsAnchor = ropePushHeld && ropePushLatchedBlock == null && ropePushLatchedEntity == -1;
		if ((ropePullFresh || ropePushFresh || ropePullNeedsAnchor || ropePushNeedsAnchor))
		{
			Vec3 closestMetalObjectVec3 = IronSteelLinesThread.getInstance() != null ? IronSteelLinesThread.getInstance().getClosestMetalObject() : null;
			Vec3 playerCenter = player.position().add(0, player.getBbHeight() * 0.5D, 0);
			if (closestMetalObjectVec3 != null && closestMetalObjectVec3.distanceTo(playerCenter) <= getRange(cap))
			{
				BlockPos bp = BlockPos.containing(closestMetalObjectVec3);
				BlockState bs = level.getBlockState(bp);
				if (bs.isAir())
				{
					AABB aabb = new AABB(bp);
					for (Entity ent : level.getEntities(player, aabb, potentialEntityHit -> !potentialEntityHit.isSpectator()))
					{
						if (entityContainsMetal(ent))
						{
							ropeAnchorEntity = ent.getId();
							break;
						}
					}
				}
				if (ropeAnchorEntity == -1)
				{
					ropeAnchorBlock = bp;
				}
				if (!isPush) { ropePullLatchedBlock = ropeAnchorBlock; ropePullLatchedEntity = ropeAnchorEntity; }
				else { ropePushLatchedBlock = ropeAnchorBlock; ropePushLatchedEntity = ropeAnchorEntity; }
				hasChanged = true;
			}
			// no valid anchor -> do not attach (no fallback)
		}
		// keep selected anchor while held (no retarget on hover)
		if (!isPush && ropePullHeld) { ropeAnchorBlock = ropePullLatchedBlock; ropeAnchorEntity = ropePullLatchedEntity; }
		if (isPush && ropePushHeld) { ropeAnchorBlock = ropePushLatchedBlock; ropeAnchorEntity = ropePushLatchedEntity; }
		// reel in/out while actively tethered (Space = in, Sneak = out)
		ropeReelDirClient = 0;
		int ropeReelDir = 0;
		boolean tetherActiveForReel = (!isPush && ropePullHeld && (ropeAnchorBlock != null || ropeAnchorEntity != -1) && !ctrlDown)
				|| (isPush && ropePushHeld && (ropeAnchorBlock != null || ropeAnchorEntity != -1) && !ctrlDown);
		if (tetherActiveForReel) {
			hasChanged = true;
			boolean reelIn = mc.options.keyJump.isDown();
			boolean reelOut = mc.options.keyShift.isDown();
			if (reelIn && !reelOut) { ropeReelDir = 1; ropeReelDirClient = 1; }
			else if (reelOut && !reelIn) { ropeReelDir = -1; ropeReelDirClient = -1; }
		}
		if (!isPush && wasRopePullHeldClient != ropePullHeld) hasChanged = true;
		if (isPush && wasRopePushHeldClient != ropePushHeld) hasChanged = true;
		wasRopePullHeldClient = ropePullHeld;
		wasRopePushHeldClient = ropePushHeld;

		// charged catapult: hold Ctrl+Pull to charge; release Ctrl = pause charge (hold), release Pull = launch
		boolean catapultInputDown = catapultCharging;
		boolean catapultPausedHold = !isPush && ironCatapultChargeTicks > 0 && keyDown && !ctrlDown;
		if (catapultInputDown || catapultPausedHold)
		{
			if (catapultInputDown) ironCatapultChargeTicks++;
			// select anchors closest to look direction and show actual launch direction preview
			Vec3 intendedLook = player.getLookAngle().normalize();
			Vec3 actualDir = intendedLook;
			List<BlockPos> catapultBlocks = new ArrayList<>();
			List<Integer> catapultEntities = new ArrayList<>();
			if (IronSteelLinesThread.getInstance() != null) {
				ScanResult scanResult = IronSteelLinesThread.getInstance().requestScanResult();
				List<ScoredAnchor> scored = new ArrayList<>();
				Vec3 origin = player.position().add(0, player.getBbHeight() * 0.5D, 0);
				double maxRange = getRange(cap);
				for (BlockPos pos : scanResult.foundBlocks) {
					Vec3 target = pos.getCenter();
					Vec3 moveDir = target.subtract(origin); // pull toward anchor
					double dist = moveDir.length();
					if (dist < 1.0E-6 || dist > maxRange) continue;
					moveDir = moveDir.scale(1.0 / dist);
					double dot = moveDir.dot(intendedLook);
					if (dot < -0.2D) continue;
					scored.add(new ScoredAnchor(pos, null, dot, moveDir));
				}
				AABB box = player.getBoundingBox().inflate(maxRange);
				for (Entity ent : level.getEntities(player, box, e -> !e.isSpectator())) {
					if (!entityContainsMetal(ent)) continue;
					Vec3 target = ent.position().add(0, ent.getBbHeight() * 0.5D, 0);
					Vec3 moveDir = target.subtract(origin);
					double dist = moveDir.length();
					if (dist < 1.0E-6 || dist > maxRange) continue;
					moveDir = moveDir.scale(1.0 / dist);
					double dot = moveDir.dot(intendedLook);
					if (dot < -0.2D) continue;
					scored.add(new ScoredAnchor(null, ent.getId(), dot, moveDir));
				}
				scored.sort((a, b) -> Double.compare(b.score, a.score));
				int limit = Math.min(6, scored.size());
				Vec3 weighted = Vec3.ZERO;
				for (int i = 0; i < limit; i++) {
					ScoredAnchor a = scored.get(i);
					double w = Math.max(0.0D, a.score);
					weighted = weighted.add(a.moveDir.scale(w));
					if (a.blockPos != null) catapultBlocks.add(a.blockPos); else if (a.entityId != null) catapultEntities.add(a.entityId);
				}
				if (weighted.lengthSqr() > 1.0E-6) actualDir = weighted.normalize();
			}
			// store selected anchors for packet send
			blocks.clear(); entities.clear();
			blocks.addAll(catapultBlocks);
			entities.addAll(catapultEntities);
			spawnCatapultDirectionPreview(mc, player, intendedLook, actualDir);
			hasChanged = true;
		}
		else if (ironCatapultChargeTicks > 0)
		{
			// Pull released -> launch
			ironCatapultReleaseTicks = ironCatapultChargeTicks;
			ironCatapultChargeTicks = 0;
			// turn off tethers to avoid conflict
			ironTetherLatchedClient = false;
			ironTetherMarkerClient = null;
			blocks.clear();
			entities.clear();
			hasChanged = true;
		}

		if (steelJump) hasChanged = true;
		if (brace || lock) hasChanged = true;

		// Ported slingshot trigger (Steel Flight state, fresh movement press near ground)
		if (isPush && cap.getState(this) == 1) {
			boolean up = mc.options.keyUp.isDown();
			boolean down = mc.options.keyDown.isDown();
			boolean left = mc.options.keyLeft.isDown();
			boolean right = mc.options.keyRight.isDown();
			boolean jump = mc.options.keyJump.isDown();
			boolean shift = mc.options.keyShift.isDown();
			boolean movePressed = up || down || left || right || jump || shift;
			boolean freshMovePress = (up && !wasUpDownClient) || (down && !wasDownDownClient) || (left && !wasLeftDownClient) || (right && !wasRightDownClient) || (jump && !wasJumpDownClient) || (shift && !wasShiftDownClient);
			wasMoveKeyDownClient = movePressed;
			wasUpDownClient = up; wasDownDownClient = down; wasLeftDownClient = left; wasRightDownClient = right; wasJumpDownClient = jump; wasShiftDownClient = shift;
			wasCtrlDownClient = ctrlDown;
			boolean nearGround = true; // ground restriction removed
			// Ctrl must be held; slingshot triggers on fresh movement-key press.
			if (ctrlDown && freshMovePress && level.getGameTime() - lastSlingshotTick > 10L) {
				if (!nearGround) {
					CosmereAPI.logger.info("[AllomancyDebug] slingshot blocked: not near ground");
				} else {
					Vec3 dir = computeClientIntendedDirection(player);
					if (dir.lengthSqr() < 1.0E-6) {
						// fallback to look direction if movement input wasn't readable
						dir = player.getLookAngle();
						if (dir.lengthSqr() > 1.0E-6) dir = new Vec3(dir.x, 0.0, dir.z);
					}
					if (dir.lengthSqr() > 1.0E-6) {
						dir = dir.normalize();
						lastSlingshotTick = level.getGameTime();
						double burst = 2.2 * ((double) flightPushStrengthPct / 100.0);
						CosmereAPI.logger.info("[AllomancyDebug] slingshot send dir=" + dir + " burst=" + burst);
						Allomancy.packetHandler().sendToServer(new leaf.cosmere.allomancy.common.network.packets.SteelSlingshotMessage(dir.x, dir.y, dir.z, true, burst));
					} else {
						CosmereAPI.logger.info("[AllomancyDebug] slingshot blocked: no intended dir");
					}
				}
			}
		} else {
			wasMoveKeyDownClient = mc.options.keyUp.isDown() || mc.options.keyDown.isDown() || mc.options.keyLeft.isDown() || mc.options.keyRight.isDown() || mc.options.keyJump.isDown() || mc.options.keyShift.isDown();
			wasUpDownClient = mc.options.keyUp.isDown();
			wasDownDownClient = mc.options.keyDown.isDown();
			wasLeftDownClient = mc.options.keyLeft.isDown();
			wasRightDownClient = mc.options.keyRight.isDown();
			wasJumpDownClient = mc.options.keyJump.isDown();
			wasShiftDownClient = mc.options.keyShift.isDown();
			wasCtrlDownClient = ctrlDown;
		}

		if (hasChanged)
		{
			CompoundTag nbt = new CompoundTag();
			if ((!isPush && ironClimb) || (isPush && steelFlight) || (!isPush && ropePullHeld) || (!isPush && (catapultCharging || ironCatapultReleaseTicks > 0))) {
				Vec3 intendedDirSend = computeClientIntendedDirection(player);


				if (intendedDirSend.lengthSqr() > 1.0E-6) {
					nbt.putDouble("intendedDirX", intendedDirSend.x);
					nbt.putDouble("intendedDirY", intendedDirSend.y);
					nbt.putDouble("intendedDirZ", intendedDirSend.z);
				}
			}
			CodecHelper.BlockPosListCodec.encodeStart(NbtOps.INSTANCE, blocks)
					.resultOrPartial(CosmereAPI.logger::error)
					.ifPresent(inbt1 -> nbt.put(isPush ? "pushBlocks" : "pullBlocks", inbt1));
			nbt.putIntArray(isPush ? "pushEntities" : "pullEntities", entities);
			nbt.putInt("weight", IronSteelLinesThread.getInstance() != null ? IronSteelLinesThread.getInstance().getWeight() : 0);
			nbt.putBoolean("brace", brace);
			nbt.putBoolean("lock", lock);
			if (!isPush) nbt.putBoolean("ironTether", ironTetherLatchedClient);
			nbt.putBoolean("steelJump", steelJump);
			if (catapultCharging || (ironCatapultChargeTicks > 0 && keyDown && !ctrlDown))
			{
				nbt.putInt("catapultCharge", ironCatapultChargeTicks);
			}
			if (ironCatapultReleaseTicks > 0)
			{
				nbt.putBoolean("catapultRelease", true);
				nbt.putInt("catapultCharge", ironCatapultReleaseTicks);
				ironCatapultReleaseTicks = 0;
			}
			boolean ropePullActive = !isPush && ropePullHeld && !ctrlDown && (ropeAnchorBlock != null || ropeAnchorEntity != -1);
			boolean ropePushActive = isPush && ropePushHeld && !ctrlDown && (ropeAnchorBlock != null || ropeAnchorEntity != -1);
			if (ropePullActive)
			{
				if (ropeAnchorBlock != null) nbt.putLong("ropePullAnchor", ropeAnchorBlock.asLong());
				if (ropeAnchorEntity != -1) nbt.putInt("ropePullAnchorEntity", ropeAnchorEntity);
				nbt.putInt("ropePullStrength", ropePullStrengthClient);
			}
			if (ropePushActive)
			{
				if (ropeAnchorBlock != null) nbt.putLong("ropePushAnchor", ropeAnchorBlock.asLong());
				if (ropeAnchorEntity != -1) nbt.putInt("ropePushAnchorEntity", ropeAnchorEntity);
				nbt.putInt("ropePushStrength", ropePushStrengthClient);
			}
			if (ropeReelDirClient != 0) nbt.putInt("ropeReelDir", ropeReelDirClient);
			Allomancy.packetHandler().sendToServer(new SyncPushPullMessage(nbt));
		}
	}
	public boolean trackValidEntity(ISpiritweb cap, Entity entity)
	{
		//perform the entity move thing.
		SpiritwebCapability data = (SpiritwebCapability) cap;
		List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;

		if (!entities.contains(entity.getId()) && entityContainsMetal(entity))
		{
			entities.add(entity.getId());
			if (entities.size() > 5)
			{
				entities.remove(0);
			}
			return true;
		}

		return false;
	}

	private void updateKineticMeter(ISpiritweb cap)
	{
		final LivingEntity living = cap.getLiving();
		if (!(living instanceof Player player) || !player.isAlive())
		{
			return;
		}

		final UUID id = player.getUUID();
		final KineticMeter meter = KINETIC_METERS.computeIfAbsent(id, k -> new KineticMeter());

		final Vec3 dm = player.getDeltaMovement();
		final double speed = dm.length();
		meter.avgSpeed += (speed - meter.avgSpeed) * 0.15D; // ~1s smoothing

		if (meter.avgSpeed >= METER_SPEED_THRESHOLD)
		{
			double over = Math.min(1.0D, (meter.avgSpeed - METER_SPEED_THRESHOLD) / 0.8D);
			meter.risk = Math.min(1.0D, meter.risk + (METER_RAMP_UP * (0.5D + over)));
		}
		else
		{
			meter.risk = Math.max(0.0D, meter.risk - METER_RAMP_DOWN);
		}

		final double speedDrop = meter.prevSpeed - speed;
		final boolean suddenDrop = speedDrop >= CRASH_SPEED_DROP;

		// Self damage only: full meter + sudden speed drop + block/surface impact.
		if (meter.risk >= 1.0D && suddenDrop && player.horizontalCollision)
		{
			float damage = (float) Math.max(0.0D, (speedDrop - CRASH_SPEED_DROP) * CRASH_DAMAGE_SCALE);
			if (damage > 0.0F)
			{
				player.hurt(player.damageSources().flyIntoWall(), damage);
				player.fallDistance = 0.0F;
			}
			meter.risk *= 0.35D;
		}
		else if (suddenDrop && !player.horizontalCollision)
		{
			meter.risk = Math.max(0.0D, meter.risk - 0.02D);
		}

		meter.prevSpeed = speed;
	}

	private void handleSpecialMovement(SpiritwebCapability data)
	{
		final LivingEntity living = data.getLiving();
		if (!(living instanceof Player player)) return;
		final boolean otherBurning = isOtherMetalBurning(data);

		// Steel-jump: Ctrl+Jump (steel side). Uses push anchors; if both burning uses pull anchors too.
		if (isPush && data.steelJumpRequested)
		{
			Vec3 dir = computeAnchorDirection(data, true, otherBurning);
			if (dir.lengthSqr() > 1.0E-4D && data.getState(this) == 1)
			{
				dir = dir.normalize();
				double strength = Math.min(1.6D, 0.8D + (data.pushPullWeight * 0.05D));
				Vec3 boost = new Vec3(dir.x * strength, Math.max(0.45D, 0.35D + strength * 0.25D), dir.z * strength);
				player.setDeltaMovement(player.getDeltaMovement().add(boost));
				player.hurtMarked = true;
				player.fallDistance = 0;
			}
			data.steelJumpRequested = false;
		}

		// Charged catapult: hold to charge (tension builds, movement blocked), release for rubber-band launch.
		if (!isPush && data.catapultCharge > 0 && !data.catapultReleaseRequested) {
			// charging: anchors selected, but pull is blocked while "rope" shortens/tension builds
			return;
		}
		if (!isPush && data.catapultReleaseRequested)
		{
			int chargeTicks = Math.max(0, data.catapultCharge);
			int steps = Mth.clamp((chargeTicks / 20) + 1, 1, 16);
			double strengthAttr = Math.max(1.0D, getStrength(data, false));
			double tension = steps / 16.0D; // 0..1 from "shortened rope" / built tension
			double maxMult = Math.max(1.0D, strengthAttr / 2.0D);
			double mult = Math.min(maxMult, 0.75D + (tension * 7.25D)); // rubber-band release scales with tension
			Vec3 intended = new Vec3(data.intendedDirX, data.intendedDirY, data.intendedDirZ);
			Vec3 anchorDir = computeAnchorDirection(data, false, otherBurning);
			Vec3 dir = anchorDir;
			if (intended.lengthSqr() > 1.0E-6) {
				Vec3 intendedN = intended.normalize();
				if (anchorDir.lengthSqr() > 1.0E-4D) {
					// actual direction = as close as possible to intended, solved from available anchors
					dir = anchorDir.normalize().scale(0.75D).add(intendedN.scale(0.25D));
				} else {
					dir = intendedN;
				}
			}
			if (dir.lengthSqr() > 1.0E-4D)
			{
				dir = dir.normalize();
				double base = 0.45D + (data.pushPullWeight * 0.03D);
				Vec3 launch = dir.scale(base * mult);
				if (player.onGround() && launch.y < 0.25D) launch = new Vec3(launch.x, 0.25D + (tension * 0.35D), launch.z);
				player.setDeltaMovement(player.getDeltaMovement().add(launch));
				player.hurtMarked = true;
				player.fallDistance = 0;
			}
			data.catapultReleaseRequested = false;
			data.catapultCharge = 0;
			data.ironTetherActive = false;
			data.pushBlocks.clear();
			data.pullBlocks.clear();
			data.pushEntities.clear();
			data.pullEntities.clear();
		}

		applyRope(data);

		data.braceActive = false;
		data.lockActive = false;
	}

	private static final java.util.Map<UUID, Double> ROPE_LENGTH = new java.util.HashMap<>();
	private static final java.util.Map<UUID, Double> TETHER_TIGHTEN = new java.util.HashMap<>();

	private void applyRope(SpiritwebCapability data)
	{
		final LivingEntity living = data.getLiving();
		if (!(living instanceof Player player)) return;
		if (!isPush && data.ironTetherActive && data.getState(this) == 1) {
			ROPE_LENGTH.remove(player.getUUID());
			return; // tether mode owns stability; disable rope-pull to avoid interference
		}

		final BlockPos anchorBlock = isPush ? data.ropePushAnchorBlock : data.ropePullAnchorBlock;
		final int anchorEntityId = isPush ? data.ropePushAnchorEntity : data.ropePullAnchorEntity;
		final int strengthPct = Mth.clamp(isPush ? data.ropePushStrength : data.ropePullStrength, 5, 100);
		if (anchorBlock == null && anchorEntityId == -1) {
			ROPE_LENGTH.remove(player.getUUID());
			return;
		}

		Vec3 anchorPos = null;
		if (anchorEntityId != -1)
		{
			Entity e = living.level().getEntity(anchorEntityId);
			if (e != null) anchorPos = e.position().add(0, e.getBbHeight() * 0.5D, 0);
		}
		if (anchorPos == null && anchorBlock != null)
		{
			anchorPos = anchorBlock.getCenter();
		}
		if (anchorPos == null) { ROPE_LENGTH.remove(player.getUUID()); return; }

		Vec3 center = living.position().add(0, living.getBbHeight() * 0.5D, 0);
		Vec3 diff = isPush ? center.subtract(anchorPos) : anchorPos.subtract(center);
		double dist = diff.length();
		if (dist < 1.0E-4D) return;
		double maxRange = getRange(data);
		if (dist > maxRange + 1.0D) { ROPE_LENGTH.remove(player.getUUID()); return; }
		Vec3 dir = diff.normalize();

		double strengthFactor = Mth.clamp(strengthPct, 5, 100) / 100.0D;
		double burn = getBurnMultiplier(data);
		double allomancy = 1.0D + Math.min(2.0D, getStrength(data, false) * 0.05D);
		UUID id = player.getUUID();
		double ropeLen = ROPE_LENGTH.getOrDefault(id, dist);
		// Reel: Space = in, Sneak = out (client sends ropeReelDir while tether active)
		double reelSpeed = (isPush ? 0.18D : 0.22D) * (0.6D + strengthFactor) * Math.max(0.75D, allomancy * 0.7D);
		if (data.ropeReelDir > 0) ropeLen -= reelSpeed;
		if (data.ropeReelDir < 0) ropeLen += reelSpeed;
		ropeLen = Mth.clamp(ropeLen, 1.5D, Math.max(2.0D, maxRange));
		ROPE_LENGTH.put(id, ropeLen);

		// Pendulum rope constraint (old lock-style): keep tangential swing, cancel radial, small inward correction
		double stretch = dist - ropeLen;
		Vec3 vel = player.getDeltaMovement();
		Vec3 intended = new Vec3(data.intendedDirX, data.intendedDirY, data.intendedDirZ);
		Vec3 airControl = Vec3.ZERO;
		if (intended.lengthSqr() > 1.0E-6) {
			// WASD pump/steer while swinging (rope only)
			airControl = intended.normalize().scale(0.06D * (0.8D + strengthFactor * 0.8D));
		}
		if (stretch > -0.02D) {
			double radialSpeed = vel.dot(dir); // positive = toward anchor
			Vec3 tangential = vel.subtract(dir.scale(radialSpeed));
			// preserve tangential fully; remove radial oscillation
			double correction = Mth.clamp(stretch * 0.06D, 0.0D, 0.20D);
			Vec3 next = tangential.add(dir.scale(correction)).add(airControl);
			// reel controls
			if (data.ropeReelDir > 0) {
				double reelInSpeed = 0.22D * (0.6D + strengthFactor) * Math.max(0.75D, allomancy * 0.7D);
				next = next.add(dir.scale(reelInSpeed));
			} else if (data.ropeReelDir < 0) {
				// letting rope out: keep swing, no inward correction
				next = tangential.add(airControl);
			}
			player.setDeltaMovement(next);
			player.hurtMarked = true;
			player.fallDistance = 0.0F;
		} else {
			// slack / near-rope-length: full momentum (avoid dead-zone at swing bottom)
			Vec3 next = vel.add(airControl);
			if (data.ropeReelDir > 0) {
				double reelInSpeed2 = 0.18D * (0.6D + strengthFactor) * Math.max(0.75D, allomancy * 0.7D);
				next = next.add(dir.scale(reelInSpeed2));
			}
			player.setDeltaMovement(next);
			player.hurtMarked = true;
			player.fallDistance = 0.0F;
		}
	}

	private Vec3 computeAnchorDirection(SpiritwebCapability data, boolean pushSide, boolean includeOther)
	{
		final LivingEntity living = data.getLiving();
		Vec3 center = living.position().add(0, living.getBbHeight() * 0.5D, 0);
		Vec3 accum = Vec3.ZERO;

		accum = accum.add(accumulateAnchorDirection(data, center, pushSide));
		if (includeOther)
		{
			accum = accum.add(accumulateAnchorDirection(data, center, !pushSide));
		}

		// also consider rope anchors (catapult/rope control path)
		BlockPos ropeBlock = pushSide ? data.ropePushAnchorBlock : data.ropePullAnchorBlock;
		int ropeEntity = pushSide ? data.ropePushAnchorEntity : data.ropePullAnchorEntity;
		if (ropeEntity != -1) {
			Entity e = living.level().getEntity(ropeEntity);
			if (e != null) {
				Vec3 b = e.position().add(0, e.getBbHeight() * 0.5D, 0);
				Vec3 diff = pushSide ? center.subtract(b) : b.subtract(center);
				double d = diff.length();
				if (d > 1.0E-4D) accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
			}
		} else if (ropeBlock != null) {
			Vec3 b = ropeBlock.getCenter();
			Vec3 diff = pushSide ? center.subtract(b) : b.subtract(center);
			double d = diff.length();
			if (d > 1.0E-4D) accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
		}
		if (includeOther) {
			BlockPos ropeBlock2 = !pushSide ? data.ropePushAnchorBlock : data.ropePullAnchorBlock;
			int ropeEntity2 = !pushSide ? data.ropePushAnchorEntity : data.ropePullAnchorEntity;
			if (ropeEntity2 != -1) {
				Entity e = living.level().getEntity(ropeEntity2);
				if (e != null) {
					Vec3 b = e.position().add(0, e.getBbHeight() * 0.5D, 0);
					Vec3 diff = (!pushSide) ? center.subtract(b) : b.subtract(center);
					double d = diff.length();
					if (d > 1.0E-4D) accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
				}
			} else if (ropeBlock2 != null) {
				Vec3 b = ropeBlock2.getCenter();
				Vec3 diff = (!pushSide) ? center.subtract(b) : b.subtract(center);
				double d = diff.length();
				if (d > 1.0E-4D) accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
			}
		}

		return accum;
	}

	private Vec3 accumulateAnchorDirection(SpiritwebCapability data, Vec3 center, boolean fromPushList)
	{
		Vec3 accum = Vec3.ZERO;
		List<BlockPos> blocks = fromPushList ? data.pushBlocks : data.pullBlocks;
		for (BlockPos pos : blocks)
		{
			Vec3 b = pos.getCenter();
			Vec3 diff = fromPushList ? center.subtract(b) : b.subtract(center);
			double d = diff.length();
			if (d < 1.0E-4D) continue;
			accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
		}
		List<Integer> entities = fromPushList ? data.pushEntities : data.pullEntities;
		for (int id : entities)
		{
			Entity e = data.getLiving().level().getEntity(id);
			if (e == null) continue;
			Vec3 b = e.position().add(0, e.getBbHeight() * 0.5D, 0);
			Vec3 diff = fromPushList ? center.subtract(b) : b.subtract(center);
			double d = diff.length();
			if (d < 1.0E-4D) continue;
			accum = accum.add(diff.normalize().scale(1.0D / Math.max(1.0D, d * 0.25D)));
		}
		return accum;
	}

	private void applyStateMovementBase(SpiritwebCapability data, Player player)
	{
		if (player.onGround() || player.isInWater() || player.isFallFlying() || player.onClimbable())
		{
			return;
		}

		Vec3 motion = player.getDeltaMovement();
		if (isPush)
		{
			// Steel Flight: 75% gravity while airborne in Steel Flight (no 1.5-block dead zone), no hover toggle.
			boolean steelFlightState = data.getState(this) == 1;
			if (steelFlightState)
			{
				// Counter ~25% of vanilla gravity for 75% effective gravity while airborne.
				double y = motion.y + 0.02D;
				// mild damping for controllable fall, but no artificial hover clamp
				if (y < -0.35D) y = motion.y * 0.85D;
				player.setDeltaMovement(motion.x, y, motion.z);
				player.fallDistance = 0.0F;
			}
		}
		else
		{
			// Iron Climb base (state 1): tether/swing feel, omni-directional, heavier than Steel Flight.
			boolean ironClimbState = data.getState(this) == 1;
			if (ironClimbState) {
				// Reduce falling only; no constant upward force (prevents hover/push-away when anchors are below)
				double y = motion.y;
				if (y < 0) y = motion.y * 0.90D;
				y += 0.008D; // minimal gravity compensation
				player.setDeltaMovement(motion.x * 0.995D, y, motion.z * 0.995D); // preserve sideways momentum (swing)
				player.fallDistance = 0.0F;
			} else {
				// Precision/state 0 keeps existing light tether assist
				player.setDeltaMovement(motion.x * 0.98D, motion.y + 0.015D, motion.z * 0.98D);
				player.fallDistance = 0.0F;
				player.hurtMarked = true;
			}
		}
	}

	private static boolean isWithinGroundDistance(LivingEntity player, double distance)
	{
		Level level = player.level();
		AABB box = player.getBoundingBox();
		return !level.noCollision(player, box.move(0, -distance, 0));
	}

	private void performEffectServer(ISpiritweb cap)
	{
		//perform the entity move thing.
		SpiritwebCapability data = (SpiritwebCapability) cap;
		// Catapult charging/paused hold: anchors selected but pull blocked until launch
		if (!isPush && data.catapultCharge > 0 && !data.catapultReleaseRequested) {
			return;
		}
		//todo change this. We shouldn't be setting data on the manifestation base
		List<BlockPos> blocks = isPush ? data.pushBlocks : data.pullBlocks;
		List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;
		final boolean hasAnchors = !blocks.isEmpty() || !entities.isEmpty();
		final boolean hasRopeAnchor = data.ropePullAnchorBlock != null || data.ropePullAnchorEntity != -1 || data.ropePushAnchorBlock != null || data.ropePushAnchorEntity != -1;

		boolean ironTetherHold = !isPush && data.ironTetherActive && data.getState(this) == 1;
		if (!blocks.isEmpty())
		{
			boolean hasIntent = (Math.abs(data.intendedDirX) + Math.abs(data.intendedDirY) + Math.abs(data.intendedDirZ) > 1.0E-6);
			if (((!isPush && data.getState(this) == 1) || (isPush && data.getState(this) == 1)) && (hasIntent || ironTetherHold)) pushpullBlocksWeighted(data);
			else pushpullBlocks(data);
		}
		if (!entities.isEmpty())
		{
			boolean hasIntent = (Math.abs(data.intendedDirX) + Math.abs(data.intendedDirY) + Math.abs(data.intendedDirZ) > 1.0E-6);
			if (((!isPush && data.getState(this) == 1) || (isPush && data.getState(this) == 1)) && (hasIntent || ironTetherHold)) pushpullEntitiesWeighted(data);
			else pushpullEntities(data);
		}

		// State 1 movement base (kept separate from normal Precision behavior)
		boolean ironRopePullActive = !isPush && (data.ropePullAnchorBlock != null || data.ropePullAnchorEntity != -1);
		if ((hasAnchors || (hasRopeAnchor && !ironRopePullActive)) && cap.getState(this) == 1 && data.getLiving() instanceof Player player)
		{
			applyStateMovementBase(data, player);
			applyCornerForgiveness(player);
		}
	}

	private void applyCornerForgiveness(Player player) {
		if (player.onGround() || player.isShiftKeyDown()) return; // avoid mining/building/ground jitter
		Vec3 v = player.getDeltaMovement();
		double speed = v.length();
		if (speed < 0.30D) return;
		if (!player.horizontalCollision && !player.verticalCollision) return;

		var level = player.level();
		var box = player.getBoundingBox();
		double step = 0.3D;
		Vec3[] nudges = new Vec3[] {
			new Vec3(0, step, 0), new Vec3(0, -step, 0),
			new Vec3(step, 0, 0), new Vec3(-step, 0, 0),
			new Vec3(0, 0, step), new Vec3(0, 0, -step),
			new Vec3(step, step * 0.5D, 0), new Vec3(-step, step * 0.5D, 0),
			new Vec3(0, step * 0.5D, step), new Vec3(0, step * 0.5D, -step),
			new Vec3(step, -step * 0.5D, 0), new Vec3(-step, -step * 0.5D, 0),
			new Vec3(0, -step * 0.5D, step), new Vec3(0, -step * 0.5D, -step)
		};

		// Prefer nudges that preserve current motion direction (3D corner/edge forgiveness)
		Vec3 motionDir = v.normalize();
		Vec3 best = null;
		double bestScore = -999;
		for (Vec3 n : nudges) {
			if (!level.noCollision(player, box.move(n.x, n.y, n.z))) continue;
			double score = n.normalize().dot(motionDir); // preserve motion on any axis (including up/down)
			if (score > bestScore) { bestScore = score; best = n; }
		}
		// only apply if nudge generally aligns with intended motion (prevents weird side drift)
		if (best != null && bestScore > 0.0D) {
			player.setDeltaMovement(v.x + best.x * 0.10D, v.y + best.y * 0.10D, v.z + best.z * 0.10D);
			player.hurtMarked = true;
		}
	}

	private void pushpullEntities(SpiritwebCapability data)
	{
		List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;
		int weight = data.pushPullWeight;
		for (int i = entities.size() - 1; i >= 0; i--)
		{
			int entityID = entities.get(i);
			final LivingEntity dataLiving = data.getLiving();
			Entity targetEntity = dataLiving.level().getEntity(entityID);
			if (targetEntity != null)
			{
				if (targetEntity.blockPosition().closerThan(dataLiving.blockPosition(), getRange(data)))
				{
					//move small things
					if (targetEntity instanceof ItemEntity itemEntity)
					{
						// pick up item if pulling
						if (dataLiving instanceof Player player && !isPush)
						{
							itemEntity.playerTouch(player);
						}
						else
						{
							moveEntityTowards(itemEntity, dataLiving.blockPosition(), weight, getPushStrengthMultiplierFor(data) * getBurnMultiplier(data));
						}
					}
					//affect both entities
					else if (targetEntity instanceof LivingEntity livingEntity)
					{
						moveEntityTowards(livingEntity, dataLiving.blockPosition(), weight, getPushStrengthMultiplierFor(data) * getBurnMultiplier(data));
						moveEntityTowards(dataLiving, livingEntity.blockPosition(), weight, getPushStrengthMultiplierFor(data) * getBurnMultiplier(data));
						dataLiving.hurtMarked = true;
					}
					//affect entity who is doing the push/pull
					else
					{
						if (isPush)
						{
							moveEntityTowards(dataLiving, targetEntity.blockPosition(), weight, getPushStrengthMultiplierFor(data) * getBurnMultiplier(data));
						}
						//if not push, then check if we should pull coin projectiles back to player
						else if (dataLiving instanceof Player player && targetEntity instanceof CoinProjectile coinProjectile)
						{
							CoinPouchItem.onPickupItem(coinProjectile, player);
						}
					}
				}
			}
			else
			{
				//remove entities the level couldn't find
				entities.remove(i);
			}
		}
	}

	private void moveEntityTowards(Entity entity, BlockPos toMoveTo, int weight)
	{
		moveEntityTowards(entity, toMoveTo, weight, 1.0D);
	}

	private void moveEntityTowards(Entity entity, BlockPos toMoveTo, int weight, double forceMultiplier)
	{
		Vec3 blockCenter = toMoveTo.getCenter();

		Vec3 direction = VectorHelper.getDirection(
				blockCenter,
				entity.blockPosition().getCenter(),//use entity block position, so we can do things like hover directly over a block more easily
				(isPush ? -1f : 2f));

		//todo, clean up all the unnecessary calculations once we find what feels good at run time
		Vec3 normalize = direction.normalize();

		double shortenFactor = (isPush ? 0.2 : 0.4) * forceMultiplier;
		Vec3 add = entity.getDeltaMovement().add(normalize.multiply(shortenFactor, shortenFactor, shortenFactor));

		// cannot have flat multiplier; can get ridiculous
		double adjustedWeight = 1d + Math.min(AllomancyConfigs.SERVER.MAX_PUSH_PULL_WEIGHT.get(), (weight - 1) * AllomancyConfigs.SERVER.PUSH_PULL_WEIGHT.get());

		//get flung off rides
		entity.stopRiding();
		//don't let the motion go crazy large
		entity.setDeltaMovement(VectorHelper.ClampMagnitude(add, 1).multiply(adjustedWeight, adjustedWeight, adjustedWeight));
		//hurt marked true means it will tell clients that they are moving.
		entity.hurtMarked = true;

		//let people get damaged but not too much?
		//todo check what a good max fall distance would be
		//todo add to config
		if (entity instanceof Player player)
		{
			//doesn't really work, because entity may not be pushing anymore and so this wont get hit.
			player.fallDistance = Math.min(player.fallDistance, 1);
		}
	}

	@OnlyIn(Dist.CLIENT)
	private Vec3 computeClientIntendedDirection(Player player)
	{
		final Minecraft mc = Minecraft.getInstance();
		if (!(player instanceof net.minecraft.client.player.LocalPlayer)) return Vec3.ZERO;
		// Relative to player's looking angle (camera yaw), not body yaw.
		Vec3 look = player.getLookAngle();
		Vec3 flatForward = new Vec3(look.x, 0.0, look.z);
		if (flatForward.lengthSqr() < 1.0E-6) {
			flatForward = Vec3.directionFromRotation(0.0F, player.getYRot());
		}
		flatForward = flatForward.normalize();
		Vec3 flatRight = new Vec3(-flatForward.z, 0.0, flatForward.x);

		boolean up = mc.options.keyUp.isDown();
		boolean down = mc.options.keyDown.isDown();
		boolean left = mc.options.keyLeft.isDown();
		boolean right = mc.options.keyRight.isDown();
		boolean jump = mc.options.keyJump.isDown();
		boolean shift = mc.options.keyShift.isDown();

		Vec3 dir = Vec3.ZERO;
		if (up && !down) dir = dir.add(flatForward);
		if (down && !up) dir = dir.add(flatForward.scale(-1.0));
		if (left && !right) dir = dir.add(flatRight.scale(-1.0));
		if (right && !left) dir = dir.add(flatRight);
		if (jump && !shift) dir = dir.add(new Vec3(0.0, 1.0, 0.0));
		if (shift && !jump) dir = dir.add(new Vec3(0.0, -1.0, 0.0));
		return dir.lengthSqr() > 1.0E-6 ? dir.normalize() : Vec3.ZERO;
	}

	private static class ScoredAnchor {
		final BlockPos blockPos;
		final Integer entityId;
		final double score;
		final Vec3 moveDir;
		ScoredAnchor(BlockPos blockPos, Integer entityId, double score, Vec3 moveDir) {
			this.blockPos = blockPos; this.entityId = entityId; this.score = score; this.moveDir = moveDir;
		}
	}

	private double[] solveAnchorWeights(List<Vec3> forces, Vec3 intended)
	{
		int n = forces.size();
		double[] w = new double[n];
		if (n == 0) return w;
		Vec3 intendedN = intended.lengthSqr() > 1.0E-6 ? intended.normalize() : Vec3.ZERO;
		if (intendedN.lengthSqr() < 1.0E-6) {
			double eq = 1.0D / n;
			for (int i = 0; i < n; i++) w[i] = eq;
			return w;
		}
		// initial weights by alignment
		double sum = 0;
		for (int i = 0; i < n; i++) {
			double d = forces.get(i).normalize().dot(intendedN);
			w[i] = Math.max(0.0D, d);
			// allow side anchors to participate for stabilization (small seed)
			if (d > -0.25D && d <= 0.15D) w[i] += 0.06D;
			sum += w[i];
		}
		if (sum < 1.0E-6) {
			// no anchors help intended direction; don't push blindly
			return w; // all zeros
		}
		for (int i = 0; i < n; i++) w[i] /= sum;
		// residual correction passes (extra for stability)
		for (int iter = 0; iter < 6; iter++) {
			Vec3 approx = Vec3.ZERO;
			for (int i = 0; i < n; i++) approx = approx.add(forces.get(i).normalize().scale(w[i]));
			if (approx.lengthSqr() < 1.0E-8) break;
			Vec3 approxN = approx.normalize();
			Vec3 residual = intendedN.subtract(approxN.scale(intendedN.dot(approxN)));
			if (residual.lengthSqr() < 1.0E-6) break;
			double adjSum = 0;
			for (int i = 0; i < n; i++) {
				double adj = forces.get(i).normalize().dot(residual);
				w[i] = Math.max(0.0D, w[i] + adj * 0.5D);
				adjSum += w[i];
			}
			if (adjSum < 1.0E-6) break;
			for (int i = 0; i < n; i++) w[i] /= adjSum;
		}
		return w;
	}

	private void pushpullBlocksWeighted(SpiritwebCapability data)
	{
		List<BlockPos> blocks = isPush ? data.pushBlocks : data.pullBlocks;
		int weight = data.pushPullWeight;
		final LivingEntity living = data.getLiving();
		Vec3 intended = new Vec3(data.intendedDirX, data.intendedDirY, data.intendedDirZ);
		boolean ironTetherHold = !isPush && data.ironTetherActive && data.getState(this) == 1;
		boolean hasIntent = intended.lengthSqr() > 1.0E-6;
		if (!hasIntent && !ironTetherHold) { intended = living.getLookAngle(); hasIntent = intended.lengthSqr() > 1.0E-6; }
		if (!hasIntent && !ironTetherHold) return;
		if (!hasIntent) intended = new Vec3(0, 1, 0); // tether-hold no-input placeholder (not used for weighting)
		intended = intended.normalize();
		Vec3 center = living.position().add(0, living.getBbHeight() * 0.5D, 0);
		double maxRange = getRange(data);

		List<Vec3> forces = new ArrayList<>();
		List<Double> distanceFactors = new ArrayList<>();
		boolean ironStabilize = !isPush && data.getState(this) == 1;
		for (BlockPos pos : blocks) {
			if (!pos.closerThan(living.blockPosition(), maxRange)) continue;
			Vec3 diff = isPush ? center.subtract(pos.getCenter()) : pos.getCenter().subtract(center);
			double dist = diff.length();
			if (dist < 1.0E-6) continue;
			Vec3 dir = diff.normalize();
			double dot = dir.dot(intended);
			if (ironTetherHold && Math.abs(data.intendedDirX) + Math.abs(data.intendedDirY) + Math.abs(data.intendedDirZ) < 1.0E-6) {
				// hold mode: use nearby anchors regardless of intent
			} else {
				if (!ironStabilize && dot <= -0.05D) continue; // allow slightly misaligned anchors so group can still support
				if (ironStabilize && dot <= -0.60D) continue; // include side anchors for stabilization
			}
			forces.add(dir);
			double elastic = Mth.clamp(0.30D + (dist / Math.max(1.0D, maxRange)) * 0.90D, 0.30D, 1.2D);
			distanceFactors.add(elastic);
		}
		applyWeightedFlightImpulse(data, living, intended, forces, distanceFactors, weight);
	}
	private void applyWeightedFlightImpulse(SpiritwebCapability data, LivingEntity living, Vec3 intended, List<Vec3> forces, int weight) {
		applyWeightedFlightImpulse(data, living, intended, forces, null, weight);
	}

	private void applyWeightedFlightImpulse(SpiritwebCapability data, LivingEntity living, Vec3 intended, List<Vec3> forces, List<Double> distanceFactors, int weight)
	{
		if (forces.isEmpty()) return;
		boolean ironStabilize = !isPush && data.getState(this) == 1;
		double[] ws = solveAnchorWeights(forces, intended);

		// RMB push-system feel (dynamic strength adjustment), steered by anchor/weight solver.
		// User-tuned baseline: equivalent to RMB push strength at 23%.
		double pushStrengthPct = (double) getServerPrecisionPushStrengthPct(living.getUUID());
		if (isPush) {
			// in Steel Flight use flight slider; in Precision use precision slider
			pushStrengthPct = (double) (data.getState(this) == 1 ? getServerFlightPushStrengthPct(living.getUUID()) : getServerPrecisionPushStrengthPct(living.getUUID()));
		}
		double forceMultiplier = Mth.clamp(pushStrengthPct, 5, 100) / 100.0D * getBurnMultiplier(data);
		// Tune via flight/precision push strength sliders (user target baseline: 23%).

		// One smooth push (not per-anchor impulses): anchors gate/shape force, preserving "1 push" feel.
		Vec3 current = living.getDeltaMovement();
		Vec3 intendedN = intended.normalize();
		Vec3 combinedAnchorDir = Vec3.ZERO;
		double totalW = 0.0D;
		double alignSum = 0.0D;
		int supportCount = 0;
		for (int i = 0; i < forces.size(); i++) {
			double w = ws[i];
			if (w <= 1.0E-4) continue;
			Vec3 n = forces.get(i).normalize();
			combinedAnchorDir = combinedAnchorDir.add(n.scale(w));
			alignSum += w * Math.max(0.0D, n.dot(intendedN));
			totalW += w;
			supportCount++;
		}
		if (totalW <= 1.0E-6 || combinedAnchorDir.lengthSqr() < 1.0E-6 || supportCount == 0) return;

		// Group support: many anchors working together increase support; one weak anchor is weaker.
		double support = Mth.clamp(alignSum * Math.min(1.0D, 0.75D + supportCount * 0.05D), 0.0D, 1.0D);
		if (support < 0.08D) return; // no real anchor support -> no free flight
		Vec3 anchorDir = combinedAnchorDir.normalize();
		if (ironStabilize) {
			boolean noIntentHold = data.ironTetherActive && Math.abs(data.intendedDirX) + Math.abs(data.intendedDirY) + Math.abs(data.intendedDirZ) < 1.0E-6;
			if (noIntentHold) {
				// hold: keep balanced anchor direction (solver already reduced tug)
			} else {
				// keep only intended-aligned anchor component to avoid side-count tug
				double along = anchorDir.dot(intendedN);
				anchorDir = intendedN.scale(Math.max(0.0D, along));
				if (anchorDir.lengthSqr() < 1.0E-6) anchorDir = intendedN;
				anchorDir = anchorDir.normalize();
			}
		}
		double distFactor = 1.0D;
		if (ironStabilize && distanceFactors != null && !distanceFactors.isEmpty()) {
			double dsum = 0.0D; double dw = 0.0D;
			for (int i = 0; i < forces.size(); i++) { double w = ws[i]; if (w <= 1.0E-4) continue; double df = i < distanceFactors.size() ? distanceFactors.get(i) : 1.0D; dsum += w * df; dw += w; }
			if (dw > 1.0E-6) distFactor = Mth.clamp(dsum / dw, 0.30D, 1.2D);
		}
		if (ironStabilize && living instanceof Player p) {
			Vec3 prev = SMOOTHED_ANCHOR_DIR.get(p.getUUID());
			if (prev != null && prev.lengthSqr() > 1.0E-6) {
				Vec3 blended = prev.scale(0.65D).add(anchorDir.scale(0.35D));
				if (blended.lengthSqr() > 1.0E-6) blended = blended.normalize();
				// limit sudden direction swings during anchor handoff
				double dot = Mth.clamp(prev.dot(blended), -1.0D, 1.0D);
				if (dot < 0.85D) {
					// nudge toward blended but keep transition smooth
					blended = prev.scale(0.75D).add(anchorDir.scale(0.25D)).normalize();
				}
				anchorDir = blended;
			}
			SMOOTHED_ANCHOR_DIR.put(p.getUUID(), anchorDir);
		}

		// Blend intended direction (smooth control) with real anchor direction (anchors still matter).
		boolean ironClimbSwing = !isPush && data.getState(this) == 1;
		double anchorInfluence = ironClimbSwing ? (0.25D + 0.35D * support) : 0.0D; // Iron: ramp tether influence with support
		Vec3 intendedForMove = intendedN;
		// Slight upward bias for lateral movement to keep flight line straighter (still anchor-gated by support).
		if (!ironClimbSwing && Math.abs(intendedN.y) < 0.15D && (Math.abs(intendedN.x) + Math.abs(intendedN.z)) > 0.1D) {
			intendedForMove = new Vec3(intendedN.x, intendedN.y + 0.10D, intendedN.z).normalize();
		}
		Vec3 finalDir = intendedForMove.scale(1.0D - anchorInfluence).add(anchorDir.scale(anchorInfluence));
		if (finalDir.lengthSqr() < 1.0E-6) finalDir = anchorDir;
		finalDir = finalDir.normalize();

		double adjustedWeight = 1d + Math.min(AllomancyConfigs.SERVER.MAX_PUSH_PULL_WEIGHT.get(), (weight - 1) * AllomancyConfigs.SERVER.PUSH_PULL_WEIGHT.get());
		double base = (isPush ? 1.35D : 1.70D) * forceMultiplier * support;
		if (ironStabilize) base = 2.6D * forceMultiplier * support; // strong pull, speed capped separately
		Vec3 next;
		if (ironClimbSwing) {
			// Stable spider-climb: additive pull in intended direction, multi-anchor support for stability.
			Vec3 v = current;
			boolean tetherMode = data.ironTetherActive;
			boolean hasIntent = Math.abs(data.intendedDirX) + Math.abs(data.intendedDirY) + Math.abs(data.intendedDirZ) > 1.0E-6;
			java.util.UUID tid = (living instanceof Player tp) ? tp.getUUID() : null;
			double tighten = tid != null ? TETHER_TIGHTEN.getOrDefault(tid, 0.0D) : 0.0D;
			if (tetherMode) tighten = Math.min(1.0D, tighten + 0.06D); else tighten = Math.max(0.0D, tighten - 0.12D);
			if (tid != null) TETHER_TIGHTEN.put(tid, tighten);

			// Stabilize lateral drift relative to intended direction (or hold center when no intent)
			Vec3 holdDir = hasIntent ? intendedN : anchorDir;
			Vec3 lateral = v.subtract(holdDir.scale(v.dot(holdDir)));
			double lateralDamp = Mth.clamp((tetherMode ? 0.18D : 0.05D) + support * 0.05D, 0.03D, 0.28D);
			Vec3 correction = Vec3.ZERO;
			if (lateral.lengthSqr() > (tetherMode ? 0.0002D : 0.0009D)) {
				correction = lateral.scale(-lateralDamp);
			}

			double entryRamp = Mth.clamp((support - 0.08D) / 0.20D, 0.60D, 1.0D);
			Vec3 pull = Vec3.ZERO;
			if (hasIntent) {
				pull = finalDir.scale(base * (tetherMode ? 0.10D : 0.50D) * entryRamp);
			} else if (tetherMode) {
				// No input: hold in place against gravity/drift using anchor support (no side tug)
				pull = anchorDir.scale(base * 0.06D * entryRamp * support);
			}

			if (tetherMode) {
				// Tighten gradually: strong damping, near-zero drift
				double damp = 0.70D - (0.18D * tighten);
				v = v.scale(damp);
				correction = correction.add(v.scale(-0.18D * tighten));
				// counter gravity while holding (stronger when no input to prevent downward drift)
				if (!living.onGround() && !living.isInWater() && !living.isFallFlying() && !living.onClimbable()) {
					double antiGravity = hasIntent ? (0.02D * tighten) : (0.06D * tighten);
					v = v.add(0, antiGravity, 0);
					if (!hasIntent && v.y < 0) v = new Vec3(v.x, v.y * 0.35D, v.z);
				}
			}

			Vec3 delta = pull.add(correction);
			double maxStepXZ = tetherMode ? (0.03D + 0.03D * (1.0D - tighten)) : 0.16D;
			double maxStepY  = tetherMode ? (0.04D + 0.04D * (1.0D - tighten)) : 0.20D;
			double dx = Mth.clamp(delta.x, -maxStepXZ, maxStepXZ);
			double dz = Mth.clamp(delta.z, -maxStepXZ, maxStepXZ);
			double dy = Mth.clamp(delta.y, -maxStepY,  maxStepY);
			next = v.add(new Vec3(dx, dy, dz));
			float cap = tetherMode ? (float)(0.08D + (0.18D * (1.0D - tighten))) : 1.2F;
			next = VectorHelper.ClampMagnitude(next, cap).multiply(adjustedWeight, adjustedWeight, adjustedWeight);
		} else {
			Vec3 desired = VectorHelper.ClampMagnitude(current.add(finalDir.scale(base)), 2.5F).multiply(adjustedWeight, adjustedWeight, adjustedWeight);
			// Smooth without dampening: cap per-tick velocity delta (acceleration limit), keep full target force/momentum.
			Vec3 delta = desired.subtract(current);
			double dLen = delta.length();
			double curSpeed = current.length();
			double align = (curSpeed > 1.0E-4 && dLen > 1.0E-6) ? current.normalize().dot(delta.normalize()) : 1.0D;
			// Tuned separately but intended to feel equal in all 3 dimensions (vertical fights gravity).
			double maxStepXZ = align < -0.1D ? 0.26D : 0.07D;
			double maxStepY  = align < -0.1D ? 0.36D : 0.12D;
			double dx = Mth.clamp(delta.x, -maxStepXZ, maxStepXZ);
			double dz = Mth.clamp(delta.z, -maxStepXZ, maxStepXZ);
			double dy = Mth.clamp(delta.y, -maxStepY,  maxStepY);
			next = current.add(new Vec3(dx, dy, dz));
		}

		// No artificial hover/clamp. Real anchor vectors provide support; 75% gravity handled in gravity pass.
		living.stopRiding();
		living.setDeltaMovement(next);
		living.hurtMarked = true;
		if (living instanceof Player player) player.fallDistance = 0.0F;
	}

	private void pushpullEntitiesWeighted(SpiritwebCapability data)
	{
		List<Integer> entities = isPush ? data.pushEntities : data.pullEntities;
		int weight = data.pushPullWeight;
		final LivingEntity living = data.getLiving();
		Vec3 intended = new Vec3(data.intendedDirX, data.intendedDirY, data.intendedDirZ);
		boolean ironTetherHold = !isPush && data.ironTetherActive && data.getState(this) == 1;
		boolean hasIntent = intended.lengthSqr() > 1.0E-6;
		if (!hasIntent && !ironTetherHold) { intended = living.getLookAngle(); hasIntent = intended.lengthSqr() > 1.0E-6; }
		if (!hasIntent && !ironTetherHold) return;
		if (!hasIntent) intended = new Vec3(0, 1, 0); // tether-hold no-input placeholder (not used for weighting)
		intended = intended.normalize();
		Vec3 center = living.position().add(0, living.getBbHeight() * 0.5D, 0);
		double maxRange = getRange(data);

		List<Entity> valid = new ArrayList<>();
		List<Vec3> forces = new ArrayList<>();
		List<Double> distanceFactors = new ArrayList<>();
		boolean ironStabilize = !isPush && data.getState(this) == 1;
		for (int i = entities.size() - 1; i >= 0; i--) {
			Entity targetEntity = living.level().getEntity(entities.get(i));
			if (targetEntity == null) { entities.remove(i); continue; }
			if (!targetEntity.blockPosition().closerThan(living.blockPosition(), maxRange)) continue;
			Vec3 diff = isPush ? center.subtract(targetEntity.position().add(0, targetEntity.getBbHeight() * 0.5D, 0)) : targetEntity.position().add(0, targetEntity.getBbHeight() * 0.5D, 0).subtract(center);
			double dist = diff.length();
			if (dist < 1.0E-6) continue;
			Vec3 dir = diff.normalize();
			double dot = dir.dot(intended);
			if (!ironStabilize && dot <= -0.05D) continue;
			if (ironStabilize && dot <= -0.60D) continue;
			valid.add(targetEntity);
			forces.add(dir);
			double elastic = Mth.clamp(0.30D + (dist / Math.max(1.0D, maxRange)) * 0.90D, 0.30D, 1.2D);
			distanceFactors.add(elastic);
		}
		applyWeightedFlightImpulse(data, living, intended, forces, distanceFactors, weight);

		for (Entity targetEntity : valid) {
			if (targetEntity instanceof ItemEntity itemEntity && living instanceof Player player) {
				itemEntity.playerTouch(player);
			} else if (targetEntity instanceof LivingEntity le) {
				moveEntityTowards(le, living.blockPosition(), weight);
			}
		}
	}
	private void pushpullBlocks(SpiritwebCapability data)
	{
		List<BlockPos> blocks = isPush ? data.pushBlocks : data.pullBlocks;
		int weight = data.pushPullWeight;
		int blockListCount = blocks.size();

		if (blockListCount == 0)
		{
			return;
		}

		LivingEntity living = data.getLiving();

		for (int i = blockListCount - 1; i >= 0; i--)
		{
			BlockPos blockPos = blocks.get(i);
			if (!isPush && blockPos.distManhattan(living.blockPosition()) < 2)
			{
				//stop shoving the user into the block
				continue;
			}
			//if the entity is in range of being able to push or pull from
			double maxDistance = getRange(data);
			if (blockPos.closerThan(living.blockPosition(), maxDistance))
			{
				moveEntityTowards(living, blockPos, weight, getPushStrengthMultiplierFor(data) * getBurnMultiplier(data));
			}
			else
			{
				//we don't want to remove blocks that are out of distance
				//in case we are still holding the button down and get back into range
				//blocks.remove(i);
			}
		}
		living.hurtMarked = true;
	}

	public static boolean entityContainsMetal(Entity entity)
	{
		if (containsMetal(entity))
		{
			return true;
		}

		if (entity instanceof LivingEntity livingEntity)
		{
			if (containsMetal(livingEntity.getMainHandItem()) || containsMetal(livingEntity.getOffhandItem()))
			{
				return true;
			}

			for (ItemStack itemStack : livingEntity.getArmorSlots())
			{
				if (containsMetal(itemStack.getItem()))
				{
					return true;
				}
			}

			/* //probably overkill, todo decide if we want this.
			if (livingEntity instanceof Player)
			{
				Player player = ((Player) livingEntity);
				for (ItemStack itemStack : player.getInventory().items)
				{
					if (containsMetal(itemStack.getItem().getRegistryName().getPath()))
					{
						return true;
					}
				}
			}*/
			return false;
		}
		else if (entity instanceof ItemEntity itemEntity)
		{
			ItemStack stack = (itemEntity).getItem();
			Item item = stack.getItem();

			if (item instanceof BlockItem blockItem && containsMetal(blockItem.getBlock()))
			{
				return true;
			}

			final boolean validMetalItem = containsMetal(item);
			return validMetalItem;
		}
		else if (entity instanceof CoinProjectile coinProjectile)
		{
			return true;
		}

		return false;
	}

	public static boolean containsMetal(ItemStack itemStack)
	{
		return containsMetal(itemStack.getItem());
	}

	public static boolean containsMetal(Item item)
	{
		if (item.builtInRegistryHolder().is(CosmereTags.Items.CONTAINS_METAL))
		{
			return true;
		}
		if (s_whiteList == null)
		{
			return false;
		}
		return s_whiteList.contains(RegistryHelper.get(item).getPath());
	}


	public static boolean containsMetal(Block block)
	{
		if (block.builtInRegistryHolder().is(CosmereTags.Blocks.CONTAINS_METAL))
		{
			return true;
		}
		if (s_whiteList == null)
		{
			return false;
		}
		return s_whiteList.contains(RegistryHelper.get(block).getPath());
	}

	public static boolean containsMetal(Entity entity)
	{
		if (entity.getType().is(CosmereTags.EntityTypes.CONTAINS_METAL))
		{
			return true;
		}
		if (s_whiteList == null)
		{
			return false;
		}
		return s_whiteList.contains(RegistryHelper.get(entity).getPath());
	}

	public static void invalidateWhitelist()
	{
		s_whiteList = null;
	}

	//client side is the only time this gets initialized.
	private static void createWhitelist(Entity entity)
	{
		if (s_whiteList != null)
		{
			return;
		}

		//generate blacklist
		//reset each time, because it's not working properly for some reason
		{
			// would have used Items here, but it's ridiculously hard to get item IDs for blocks for no reason
			s_blackList = new HashSet<>();
			s_blackList.add(RegistryHelper.get(Blocks.AIR).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.WATER).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.LAVA).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.GRASS_BLOCK).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.FARMLAND).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.GLASS).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.GLASS_PANE).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.BLACK_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.BROWN_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.BLUE_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.RED_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.CYAN_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.GRAY_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.GREEN_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.LIGHT_BLUE_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.LIGHT_GRAY_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.LIME_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.MAGENTA_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.ORANGE_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.PINK_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.PURPLE_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.WHITE_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.YELLOW_BED).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.TORCH).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.SHULKER_BOX).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.ICE).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.BLUE_ICE).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.FROSTED_ICE).getPath());
			s_blackList.add(RegistryHelper.get(Blocks.PACKED_ICE).getPath());
			s_blackList.add(RegistryHelper.get(Items.DIAMOND).getPath());
			s_blackList.add(RegistryHelper.get(Items.EMERALD).getPath());
			s_blackList.add(RegistryHelper.get(Items.AIR).getPath());
			s_blackList.add("philosophers_stone");//problem child
		}
		for (var itemInList : s_blackList)
		{
			CosmereAPI.logger.info("[MetalWhitelist] %s has been blacklisted from containing metal".formatted(itemInList));
		}

		s_whiteList = new HashSet<>();

		final TagKey<Item> containsMetal = CosmereTags.Items.CONTAINS_METAL;
		final RecipeManager recipeManager = entity.level().getRecipeManager();
		final Collection<Recipe<?>> recipes = recipeManager.getRecipes();

		for (var recipe : recipes)
		{
			final ItemStack resultItem = recipe.getResultItem(entity.level().registryAccess());

			// check if is blacklisted, and if is, skip
			//if it says result item is never null, ignore it,
			//we have one confirmed bug report that it _can_ be null
			// https://github.com/leafreynolds/cosmere/issues/58
			if (resultItem == null || resultItem.isEmpty() || s_blackList.contains(RegistryHelper.get(resultItem.getItem()).getPath()))
			{
				continue;
			}

			if (resultItem.is(containsMetal))
			{
				continue;
			}

			CheckRecipeForMetal(containsMetal, recipe, resultItem);
		}
	}


	public static void CheckRecipeForMetal(TagKey<Item> containsMetal, Recipe<?> recipe, ItemStack resultItemStack)
	{
		for (Ingredient ingredient : recipe.getIngredients())
		{
			for (ItemStack ingredientStack : ingredient.getItems())
			{
				final Item ingredientItem = ingredientStack.getItem();
				final ResourceLocation ingredientItemRL = RegistryHelper.get(ingredientItem);
				if (s_blackList.contains(ingredientItemRL.getPath()))
				{
					continue;
				}

				if (ingredientStack.is(containsMetal))
				{
					//found one
					final Item resultItem = resultItemStack.getItem();
					final ResourceLocation resultItemRL = RegistryHelper.get(resultItem);
					// final Holder.Reference<Item> itemReference = resultItem.builtInRegistryHolder();
					// List<TagKey<Item>> allTags = itemReference.tags().collect(Collectors.toList());
					// allTags.add(CosmereTags.Items.CONTAINS_METAL);
					// itemReference.bindTags(allTags);

					CosmereAPI.logger.info("[MetalWhitelist] %s has been identified as containing metal, thanks to %s in recipe"
							.formatted(resultItemRL, ingredientItemRL));

					s_whiteList.add(resultItemRL.getPath());
					return;
				}
			}
		}
	}

	@Override
	public int getRange(ISpiritweb data)
	{
		if (!isActive(data))
		{
			return 0;
		}

		//get allomantic strength
		double allomanticStrength = getStrength(data, false);

		//no range if compounding.
		final double potentialRange = Math.max(getMode(data), 0) * allomanticStrength;
		return Mth.floor(potentialRange * AllomancyConfigs.SERVER.IRON_STEEL_RANGE.get());
	}
}


