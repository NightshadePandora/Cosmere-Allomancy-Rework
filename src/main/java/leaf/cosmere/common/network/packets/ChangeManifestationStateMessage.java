/*
 * File updated ~ 24 - 4 - 2021 ~ Leaf
 */

package leaf.cosmere.common.network.packets;

import leaf.cosmere.api.manifestation.Manifestation;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import leaf.cosmere.common.registry.ManifestationRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public class ChangeManifestationStateMessage implements ICosmerePacket
{
	Manifestation manifestation;
	int modifier; // -999 = cycle, otherwise set absolute

	public ChangeManifestationStateMessage(Manifestation manifestation, int dir)
	{
		this.manifestation = manifestation;
		this.modifier = dir;
	}

	@Override
	public void handle(NetworkEvent.Context context)
	{
		ServerPlayer sender = context.getSender();
		if (sender == null) return;
		MinecraftServer server = sender.getServer();
		server.submitAsync(() -> SpiritwebCapability.get(sender).ifPresent((data) ->
		{
			if (manifestation == null) return;
			if (modifier == -999) {
				if (data instanceof SpiritwebCapability sw) sw.nextState(manifestation);
			} else {
				int max = Math.max(0, manifestation.getMaxState() - 1);
				int target = Math.max(0, Math.min(max, modifier));
				data.setState(manifestation, target);
			}
			data.syncToClients(null);
		}));
		context.setPacketHandled(true);
	}

	@Override
	public void encode(FriendlyByteBuf buf)
	{
		String namespace = manifestation.getRegistryName().toString();
		buf.writeUtf(namespace);
		buf.writeInt(modifier);
	}

	public static ChangeManifestationStateMessage decode(FriendlyByteBuf buf)
	{
		String location = buf.readUtf();
		int dir = buf.readInt();
		return new ChangeManifestationStateMessage(ManifestationRegistry.fromID(location), dir);
	}
}