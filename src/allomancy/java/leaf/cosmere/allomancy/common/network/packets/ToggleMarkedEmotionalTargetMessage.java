package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.allomancy.common.registries.AllomancyManifestations;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.network.NetworkEvent;

public class ToggleMarkedEmotionalTargetMessage implements ICosmerePacket {
	private final int metalId;
	private final int targetEntityId;
	private final boolean batch; // for blanket/crowd

	public ToggleMarkedEmotionalTargetMessage(Metals.MetalType metalType, int targetEntityId, boolean batch) {
		this.metalId = metalType.getID();
		this.targetEntityId = targetEntityId;
		this.batch = batch;
	}

	public static ToggleMarkedEmotionalTargetMessage decode(FriendlyByteBuf buf) {
		return new ToggleMarkedEmotionalTargetMessage(Metals.MetalType.valueOf(buf.readVarInt()).get(), buf.readVarInt(), buf.readBoolean());
	}

	@Override
	public void encode(FriendlyByteBuf buf) {
		buf.writeVarInt(metalId);
		buf.writeVarInt(targetEntityId);
		buf.writeBoolean(batch);
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		MinecraftServer server = player.getServer();
		if (server == null) return;
		server.submitAsync(() -> SpiritwebCapability.get(player).ifPresent(cap -> {
			Metals.MetalType metalType = Metals.MetalType.valueOf(metalId).get();
			boolean riot = metalType == Metals.MetalType.ZINC;
			if (!riot && metalType != Metals.MetalType.BRASS) return;
			var manifestation = AllomancyManifestations.ALLOMANCY_POWERS.get(metalType).get();
			if (manifestation == null || !manifestation.isActive(cap)) return;
			if (batch) {
				// toggle all in current scope
				int state = cap.getState(manifestation);
				int range = ((leaf.cosmere.allomancy.common.manifestation.AllomancyManifestation) manifestation).getRange(cap);
				for (LivingEntity t : leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancy.getTargets(player, state, range)) {
					EmotionalAllomancyManager.toggleMarkedTarget(riot, cap, t);
				}
				EmotionalAllomancyManager.syncToPlayer(riot, player);
				return;
			}
			if (player.level().getEntity(targetEntityId) instanceof LivingEntity target) {
				EmotionalAllomancyManager.toggleMarkedTarget(riot, cap, target);
			}
		}));
	}
}
