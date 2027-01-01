package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.client.EmotionalOverlayHandler;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class SyncEmotionalStateMessage implements ICosmerePacket {
	private final boolean riot;
	private final List<Integer> toggledEntityIds;
	private final List<String> selectedEffectIds;

	public SyncEmotionalStateMessage(boolean riot, List<Integer> toggledEntityIds, List<String> selectedEffectIds) {
		this.riot = riot;
		this.toggledEntityIds = toggledEntityIds;
		this.selectedEffectIds = selectedEffectIds;
	}

	public static SyncEmotionalStateMessage decode(FriendlyByteBuf buf) {
		boolean riot = buf.readBoolean();
		int n = buf.readVarInt();
		List<Integer> ids = new ArrayList<>(n);
		for (int i = 0; i < n; i++) ids.add(buf.readVarInt());
		int m = buf.readVarInt();
		List<String> eff = new ArrayList<>(m);
		for (int i = 0; i < m; i++) eff.add(buf.readUtf(256));
		return new SyncEmotionalStateMessage(riot, ids, eff);
	}

	@Override
	public void encode(FriendlyByteBuf buf) {
		buf.writeBoolean(riot);
		buf.writeVarInt(toggledEntityIds.size());
		for (int id : toggledEntityIds) buf.writeVarInt(id);
		buf.writeVarInt(selectedEffectIds.size());
		for (String s : selectedEffectIds) buf.writeUtf(s);
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		// client side
		context.enqueueWork(() -> {
			Set<Integer> toggled = new HashSet<>(toggledEntityIds);
			Set<String> effects = new HashSet<>(selectedEffectIds);
			EmotionalOverlayHandler.setSyncedState(riot, toggled, effects);
		});
	}
}
