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
	private final List<Integer> markedEntityIds;
	private final boolean includeMarkedFlare;

	public SyncEmotionalStateMessage(boolean riot, List<Integer> toggledEntityIds, List<String> selectedEffectIds, List<Integer> markedEntityIds, boolean includeMarkedFlare) {
		this.riot = riot;
		this.toggledEntityIds = toggledEntityIds;
		this.selectedEffectIds = selectedEffectIds;
		this.markedEntityIds = markedEntityIds;
		this.includeMarkedFlare = includeMarkedFlare;
	}

	public static SyncEmotionalStateMessage decode(FriendlyByteBuf buf) {
		boolean riot = buf.readBoolean();
		int n = buf.readVarInt();
		List<Integer> ids = new ArrayList<>(n);
		for (int i = 0; i < n; i++) ids.add(buf.readVarInt());
		int m = buf.readVarInt();
		List<String> eff = new ArrayList<>(m);
		for (int i = 0; i < m; i++) eff.add(buf.readUtf(256));
		int k = buf.readVarInt();
		List<Integer> marked = new ArrayList<>(k);
		for (int i = 0; i < k; i++) marked.add(buf.readVarInt());
		boolean includeMarked = buf.readBoolean();
		return new SyncEmotionalStateMessage(riot, ids, eff, marked, includeMarked);
	}

	@Override
	public void encode(FriendlyByteBuf buf) {
		buf.writeBoolean(riot);
		buf.writeVarInt(toggledEntityIds.size());
		for (int id : toggledEntityIds) buf.writeVarInt(id);
		buf.writeVarInt(selectedEffectIds.size());
		for (String s : selectedEffectIds) buf.writeUtf(s);
		buf.writeVarInt(markedEntityIds.size());
		for (int id : markedEntityIds) buf.writeVarInt(id);
		buf.writeBoolean(includeMarkedFlare);
	}

	@Override
	public void handle(NetworkEvent.Context context) {
		// client side
		context.enqueueWork(() -> {
			Set<Integer> toggled = new HashSet<>(toggledEntityIds);
			Set<String> effects = new HashSet<>(selectedEffectIds);
			Set<Integer> marked = new HashSet<>(markedEntityIds);
			EmotionalOverlayHandler.setSyncedState(riot, toggled, effects, marked, includeMarkedFlare);
		});
	}
}
