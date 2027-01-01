package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.api.Metals;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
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
		// Legacy packet (old zinc/brass thread model). No-op in new emotional allomancy system.
	}

	@Override
	public void encode(FriendlyByteBuf buf)
	{
		buf.writeNbt(data);
	}
}
