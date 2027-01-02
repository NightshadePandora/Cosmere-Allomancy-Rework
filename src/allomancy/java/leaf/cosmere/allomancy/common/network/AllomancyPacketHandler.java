/*
 * File updated ~ 8 - 10 - 2022 ~ Leaf
 */

package leaf.cosmere.allomancy.common.network;

import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.network.packets.EmotionalEffectSelectMessage;
import leaf.cosmere.allomancy.common.network.packets.SyncEmotionalStateMessage;
import leaf.cosmere.allomancy.common.network.packets.ToggleMarkedTargetsFlareMessage;
import leaf.cosmere.allomancy.common.network.packets.SetEmotionalAltHeldMessage;
import leaf.cosmere.allomancy.common.network.packets.ToggleMarkedEmotionalTargetMessage;
import leaf.cosmere.allomancy.common.network.packets.SetEmotionalAbilityActiveMessage;
import leaf.cosmere.allomancy.common.network.packets.EntityAllomancyActivateMessage;
import leaf.cosmere.allomancy.common.network.packets.PlayerShootProjectileMessage;
import leaf.cosmere.allomancy.common.network.packets.SetPushStrengthMessage;
import leaf.cosmere.allomancy.common.network.packets.SteelSlingshotMessage;
import leaf.cosmere.common.Cosmere;
import leaf.cosmere.common.network.BasePacketHandler;
import leaf.cosmere.common.network.packets.SyncPushPullMessage;
import net.minecraftforge.network.simple.SimpleChannel;

public class AllomancyPacketHandler extends BasePacketHandler
{
	private final SimpleChannel NETWORK_CHANNEL = createChannel(Cosmere.rl(Allomancy.MODID), Allomancy.instance.versionNumber);

	@Override
	protected SimpleChannel getChannel()
	{
		return NETWORK_CHANNEL;
	}

	@Override
	public void initialize()
	{
		registerClientToServer(PlayerShootProjectileMessage.class, PlayerShootProjectileMessage::decode);
		registerClientToServer(SyncPushPullMessage.class, SyncPushPullMessage::decode);
		registerClientToServer(SteelSlingshotMessage.class, SteelSlingshotMessage::decode);
		registerClientToServer(EntityAllomancyActivateMessage.class, EntityAllomancyActivateMessage::decode);
		registerClientToServer(SetPushStrengthMessage.class, SetPushStrengthMessage::decode);
		registerClientToServer(EmotionalEffectSelectMessage.class, EmotionalEffectSelectMessage::decode);
		registerServerToClient(SyncEmotionalStateMessage.class, SyncEmotionalStateMessage::decode);
		registerClientToServer(ToggleMarkedTargetsFlareMessage.class, ToggleMarkedTargetsFlareMessage::decode);
		registerClientToServer(SetEmotionalAltHeldMessage.class, SetEmotionalAltHeldMessage::decode);
		registerClientToServer(ToggleMarkedEmotionalTargetMessage.class, ToggleMarkedEmotionalTargetMessage::decode);
		registerClientToServer(SetEmotionalAbilityActiveMessage.class, SetEmotionalAbilityActiveMessage::decode);
	}


}
