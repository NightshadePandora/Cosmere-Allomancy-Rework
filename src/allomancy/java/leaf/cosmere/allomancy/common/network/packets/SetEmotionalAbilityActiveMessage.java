package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class SetEmotionalAbilityActiveMessage implements ICosmerePacket {
	private final int metalId;
	private final boolean active;
	public SetEmotionalAbilityActiveMessage(Metals.MetalType metalType, boolean active) {
		this.metalId = metalType.getID();
		this.active = active;
	}
	public static SetEmotionalAbilityActiveMessage decode(FriendlyByteBuf buf) {
		return new SetEmotionalAbilityActiveMessage(Metals.MetalType.valueOf(buf.readVarInt()).get(), buf.readBoolean());
	}
	@Override public void encode(FriendlyByteBuf buf) { buf.writeVarInt(metalId); buf.writeBoolean(active); }
	@Override public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		MinecraftServer server = player.getServer();
		if (server == null) return;
		server.submitAsync(() -> {
			Metals.MetalType metalType = Metals.MetalType.valueOf(metalId).get();
			boolean riot = metalType == Metals.MetalType.ZINC;
			if (!riot && metalType != Metals.MetalType.BRASS) return;
			EmotionalAllomancyManager.setAbilityActive(player.getUUID(), riot, active);
		});
	}
}
