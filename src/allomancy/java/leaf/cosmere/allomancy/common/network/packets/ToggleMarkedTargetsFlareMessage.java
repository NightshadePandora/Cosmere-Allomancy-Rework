package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class ToggleMarkedTargetsFlareMessage implements ICosmerePacket {

	public ToggleMarkedTargetsFlareMessage() {}

	public static ToggleMarkedTargetsFlareMessage decode(FriendlyByteBuf buf) {
		return new ToggleMarkedTargetsFlareMessage();
	}

	@Override
	public void encode(FriendlyByteBuf buf) {}

	@Override
	public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		MinecraftServer server = player.getServer();
		if (server == null) return;
		server.submitAsync(() -> SpiritwebCapability.get(player).ifPresent(cap -> {
			EmotionalAllomancyManager.toggleIncludeMarkedTargets(player.getUUID());
			EmotionalAllomancyManager.syncToPlayer(true, player);
			EmotionalAllomancyManager.syncToPlayer(false, player);
		}));
	}
}
