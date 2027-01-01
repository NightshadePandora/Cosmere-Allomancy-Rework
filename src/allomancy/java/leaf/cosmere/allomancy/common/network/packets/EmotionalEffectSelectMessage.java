package leaf.cosmere.allomancy.common.network.packets;

import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import leaf.cosmere.common.cap.entity.SpiritwebCapability;
import leaf.cosmere.common.network.ICosmerePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.registries.ForgeRegistries;

public class EmotionalEffectSelectMessage implements ICosmerePacket {
    private final boolean riot;
    private final String effectId;

    public EmotionalEffectSelectMessage(boolean riot, String effectId) {
        this.riot = riot;
        this.effectId = effectId;
    }

    public static EmotionalEffectSelectMessage decode(FriendlyByteBuf buf) {
        return new EmotionalEffectSelectMessage(buf.readBoolean(), buf.readUtf(256));
    }

    @Override
    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(riot);
        buf.writeUtf(effectId);
    }

    @Override
    public void handle(NetworkEvent.Context context) {
        ServerPlayer player = context.getSender();
        if (player == null) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;
        server.submitAsync(() -> SpiritwebCapability.get(player).ifPresent(cap -> {
            ResourceLocation id = ResourceLocation.tryParse(effectId);
            if (id == null) return;
            MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
            if (effect == null) return;
            EmotionalAllomancyManager.toggleSelectedEffect(riot, player.getUUID(), effect);
        }));
    }
}
