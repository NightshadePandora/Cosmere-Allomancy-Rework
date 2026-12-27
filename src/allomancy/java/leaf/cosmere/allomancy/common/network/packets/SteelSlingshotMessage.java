package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.AllomancyIronSteel;
import leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.CosmereTags;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class SteelSlingshotMessage implements ICosmerePacket
{
	private final double dx;
	private final double dy;
	private final double dz;
	private final boolean isPush;
	private final double burst;

	public SteelSlingshotMessage(double dx, double dy, double dz, boolean isPush, double burst)
	{
		this.dx = dx;
		this.dy = dy;
		this.dz = dz;
		this.isPush = isPush;
		this.burst = burst;
	}

	public static SteelSlingshotMessage decode(FriendlyByteBuf buf)
	{
		return new SteelSlingshotMessage(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readDouble());
	}

	@Override
	public void encode(FriendlyByteBuf buf)
	{
		buf.writeDouble(this.dx);
		buf.writeDouble(this.dy);
		buf.writeDouble(this.dz);
		buf.writeBoolean(this.isPush);
		buf.writeDouble(this.burst);
	}

	private record Cand(Vec3 anchor, Vec3 forceDir, double dist, double align) {}

	@Override
	public void handle(NetworkEvent.Context context)
	{
		ServerPlayer sender = context.getSender();
		if (sender == null) return;
		MinecraftServer server = sender.getServer();
		server.submitAsync(() -> SpiritwebCapability.get(sender).ifPresent(cap -> {
			AllomancyManifestation manifest = (AllomancyManifestation) (this.isPush
					? AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.STEEL).get()
					: AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.IRON).get());
			if (manifest == null || !manifest.isActive((ISpiritweb) cap)) return;
			if (manifest instanceof AllomancyIronSteel ironSteel && ((ISpiritweb) cap).getState(ironSteel) == 0) return;

			Vec3 intended = new Vec3(this.dx, this.dy, this.dz);
			if (intended.lengthSqr() < 1.0E-6) return;
			intended = intended.normalize();

			double range = ((AllomancyIronSteel) manifest).getRange((ISpiritweb) cap) * 0.75;
			Vec3 origin = sender.position().add(0.0, sender.getBbHeight() * 0.5, 0.0);
			ArrayList<Cand> all = new ArrayList<>();
			BlockPos center = sender.blockPosition();
			int r = (int) Math.ceil(range);
			for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r)))
			{
				BlockState blockState = sender.level().getBlockState(pos);
				if (blockState.isAir()) continue;
				boolean metal = blockState.is(CosmereTags.Blocks.CONTAINS_METAL)
						|| blockState.getBlock().toString().toLowerCase().contains("iron")
						|| blockState.getBlock().toString().toLowerCase().contains("steel");
				if (!metal) continue;
				Vec3 anchor = Vec3.atCenterOf(pos);
				double d = anchor.distanceTo(origin);
				if (d > range || d < 0.001) continue;
				Vec3 toAnchor = anchor.subtract(sender.position());
				double horiz = Math.sqrt(toAnchor.x * toAnchor.x + toAnchor.z * toAnchor.z);
				// skip only anchors effectively inside player; allow underfoot anchors for slingshot
				if (horiz < 0.05 && Math.abs(toAnchor.y) < 0.3) continue;
				Vec3 moveDir = this.isPush ? origin.subtract(anchor) : anchor.subtract(origin);
				if (moveDir.lengthSqr() < 1.0E-6) continue;
				moveDir = moveDir.normalize();
				double dot = moveDir.dot(intended);
				all.add(new Cand(anchor, moveDir, d, dot));
			}
			for (Entity e : sender.level().getEntities(sender, sender.getBoundingBox().inflate(range), ent -> !ent.isSpectator() && AllomancyIronSteel.entityContainsMetal(ent)))
			{
				Vec3 anchor = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
				double d = anchor.distanceTo(origin);
				if (d > range || d < 0.001) continue;
				Vec3 toAnchor = anchor.subtract(sender.position());
				double horiz = Math.sqrt(toAnchor.x * toAnchor.x + toAnchor.z * toAnchor.z);
				// skip only anchors effectively inside player; allow underfoot anchors for slingshot
				if (horiz < 0.05 && Math.abs(toAnchor.y) < 0.3) continue;
				Vec3 moveDir = this.isPush ? origin.subtract(anchor) : anchor.subtract(origin);
				if (moveDir.lengthSqr() < 1.0E-6) continue;
				moveDir = moveDir.normalize();
				double dot = moveDir.dot(intended);
				all.add(new Cand(anchor, moveDir, d, dot));
			}
			if (all.isEmpty()) return;
			all.sort(Comparator.comparingDouble((Cand c) -> c.align).reversed());
			ArrayList<Cand> selected = new ArrayList<>();
			for (Cand cand : all)
			{
				if (cand.align > 0.15 && selected.size() < 6) selected.add(cand);
			}
			if (selected.isEmpty() && !all.isEmpty() && all.get(0).align > 0.15) selected.add(all.get(0));
			if (selected.isEmpty()) return;

			ArrayList<Vec3> forces = new ArrayList<>();
			for (Cand cand : selected)
			{
				double distanceFactor = Math.max(0.35, 1.8 - cand.dist / Math.max(1.0, range));
				double horiz = Math.sqrt((cand.anchor.x - origin.x) * (cand.anchor.x - origin.x) + (cand.anchor.z - origin.z) * (cand.anchor.z - origin.z));
				// don't nerf underfoot anchors too hard; slingshot commonly launches from nearby floor metal
				double close = horiz < 1.25 ? 0.6 : (horiz < 2.0 ? 0.8 : 1.0);
				forces.add(cand.forceDir.scale(distanceFactor * close));
			}
			double[] w = solve(forces, intended);
			Vec3 solved = Vec3.ZERO;
			for (int i = 0; i < forces.size(); ++i) solved = solved.add(forces.get(i).scale(w[i]));
			// Prefer intended direction; anchors are used to validate/weight feasibility, not to shove sideways.
			Vec3 launchDir = intended;
			if (solved.lengthSqr() > 1.0E-6) {
				double along = solved.normalize().dot(intended);
				if (along < 0) {
					// no supportive anchors; don't fire a bogus slingshot
					return;
				}
			}
			launchDir = launchDir.normalize();
			double burst = this.burst;
			Vec3 v = sender.getDeltaMovement();
			double y = v.y + launchDir.y * burst * 0.9;
			if (launchDir.y > 0.2) y = Math.max(y, 0.35);
			sender.setDeltaMovement(v.x + launchDir.x * burst, y, v.z + launchDir.z * burst);
			sender.hurtMarked = true;
			sender.fallDistance = 0.0f;
		}));
		context.setPacketHandled(true);
	}

	private static double[] solve(List<Vec3> forces, Vec3 intended)
	{
		int n = forces.size();
		double[] w = new double[n];
		if (n == 0) return w;
		if (intended.lengthSqr() < 1.0E-6) {
			Vec3 avg = Vec3.ZERO;
			for (Vec3 f : forces) avg = avg.add(f);
			if (avg.lengthSqr() < 1.0E-6) { for (int i = 0; i < n; ++i) w[i] = 1.0; return w; }
			intended = avg.normalize();
		} else {
			intended = intended.normalize();
		}
		double sum = 0.0;
		for (int i = 0; i < n; ++i) {
			Vec3 a = forces.get(i);
			if (a.lengthSqr() < 1.0E-8) { w[i] = 0.0; continue; }
			double wi = Math.max(0.0, a.normalize().dot(intended));
			w[i] = wi; sum += wi;
		}
		if (sum > 1.0E-6) {
			Vec3 approx = Vec3.ZERO;
			for (int i = 0; i < n; ++i) approx = approx.add(forces.get(i).scale(w[i] / sum));
			Vec3 residual = intended.subtract(approx.scale(intended.dot(approx)));
			if (residual.lengthSqr() > 1.0E-6) {
				Vec3 resN = residual.normalize();
				for (int i = 0; i < n; ++i) {
					Vec3 a = forces.get(i);
					if (a.lengthSqr() < 1.0E-8) continue;
					double comp = a.normalize().dot(resN);
					if (comp > 0.25 && w[i] < 0.15) { w[i] += comp * 0.35; sum += comp * 0.35; }
				}
			}
		}
		if (sum < 1.0E-6) { for (int i = 0; i < n; ++i) w[i] = 1.0 / n; return w; }
		for (int i = 0; i < n; ++i) w[i] /= sum;
		double boost = Math.min(1.25, 0.9 + 0.08 * n);
		for (int i = 0; i < n; ++i) w[i] *= boost;
		return w;
	}
}