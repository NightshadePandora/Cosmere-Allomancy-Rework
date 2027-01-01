package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class SetEmotionalAltHeldMessage implements ICosmerePacket {
	private final boolean held;
	public SetEmotionalAltHeldMessage(boolean held) { this.held = held; }
	public static SetEmotionalAltHeldMessage decode(FriendlyByteBuf buf) { return new SetEmotionalAltHeldMessage(buf.readBoolean()); }
	@Override public void encode(FriendlyByteBuf buf) { buf.writeBoolean(held); }
	@Override public void handle(NetworkEvent.Context context) {
		ServerPlayer player = context.getSender();
		if (player == null) return;
		MinecraftServer server = player.getServer();
		if (server == null) return;
		server.submitAsync(() -> EmotionalAllomancyManager.setAltHeld(player.getUUID(), held));
	}
}
