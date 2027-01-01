package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.AllomancyBrass;
import leaf.cosmere.allomancy.common.manifestation.AllomancyZinc;
import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.api.spiritweb.ISpiritweb;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

public class EntityAllomancyActivateMessage implements ICosmerePacket
{
	public CompoundTag data;

	public EntityAllomancyActivateMessage(Metals.MetalType metalType, boolean isSingleTarget, int singleTargetEntityID)
	{
		data = new CompoundTag();
		data.putInt("metalID", metalType.getID());
		data.putBoolean("isSingleTarget", isSingleTarget);
		data.putInt("singleTargetEntityID", singleTargetEntityID);
	}

	public static EntityAllomancyActivateMessage decode(FriendlyByteBuf buf)
	{
		CompoundTag data = buf.readNbt();
		Metals.MetalType metalType = Metals.MetalType.valueOf(data.getInt("metalID")).get();
		boolean isSingleTarget = data.getBoolean("isSingleTarget");
		int singleTargetEntityID = data.getInt("singleTargetEntityID");
		return new EntityAllomancyActivateMessage(metalType, isSingleTarget, singleTargetEntityID);
	}

	@Override
	public void handle(NetworkEvent.Context context)
	{
		ServerPlayer player = context.getSender();
		if (player == null) return;
		MinecraftServer server = player.getServer();
		if (server == null) return;
		server.submitAsync(() -> SpiritwebCapability.get(player).ifPresent((cap) -> {
			if (data.isEmpty()) return;
			Metals.MetalType metalType = Metals.MetalType.valueOf(data.getInt("metalID")).get();
			int singleTargetEntityID = data.getInt("singleTargetEntityID");
			boolean riot = metalType == Metals.MetalType.ZINC;
			boolean brass = metalType == Metals.MetalType.BRASS;
			if (!riot && !brass) return;

			ISpiritweb dataCap = cap;
			var manifestation = (riot ? AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.ZINC) : AllomancyManifestations.ALLOMANCY_POWERS.get(Metals.MetalType.BRASS)).get();
			if (manifestation == null || !manifestation.isActive(dataCap)) return;

			double strength = ((leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation) manifestation).getStrength(dataCap, false);
			if (strength < 14) return;

			if (player.level().getEntity(singleTargetEntityID) instanceof LivingEntity target) {
				EmotionalAllomancyManager.toggleTarget(riot, dataCap, target);
			}
		}));
	}

	@Override
	public void encode(FriendlyByteBuf buf)
	{
		buf.writeNbt(data);
	}
}
