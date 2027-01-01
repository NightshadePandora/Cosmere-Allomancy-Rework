/*
 * File updated ~ 15 - 11 - 2023 ~ Leaf
 */

package leaf.cosmere.allomancy.common.eventHandlers;


import leaf.cosmere.allomancy.client.metalScanning.IronSteelLinesThread;
import leaf.cosmere.allomancy.common.Allomancy;
import leaf.cosmere.allomancy.common.commands.AllomancyCommands;
import leaf.cosmere.allomancy.common.manifestation.AllomancyEntityThread;
import leaf.cosmere.allomancy.common.registries.AllomancyItems;
import leaf.cosmere.common.registry.VillagerProfessionRegistry;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.BasicItemListing;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.Mod;
import leaf.cosmere.allomancy.common.registries.AllomancyEffects;
import leaf.cosmere.common.registry.BlocksRegistry;
import leaf.cosmere.api.Metals;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import leaf.cosmere.allomancy.common.manifestation.EmotionalAllomancyManager;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

@Mod.EventBusSubscriber(modid = Allomancy.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class AllomancyCommonEvents
{
	@SubscribeEvent
	public static void registerCommands(RegisterCommandsEvent event)
	{
		AllomancyCommands.register(event.getDispatcher());
	}

	@SubscribeEvent
	public static void registerTrades(VillagerTradesEvent event)
	{
		if (event.getType() == VillagerProfessionRegistry.METAL_TRADER.get())
		{
			final List<VillagerTrades.ItemListing> tradesForLevel = event.getTrades().get(3);
			ItemStack itemStackForSale = new ItemStack(AllomancyItems.METAL_VIAL.get());
			tradesForLevel.add(new BasicItemListing(
					3,
					itemStackForSale,
					8,
					2));
		}
	}

	@SubscribeEvent
	public static void onServerStartingEvent(ServerStartedEvent event)
	{
		AllomancyEntityThread.serverShutdown = false;
	}

	@SubscribeEvent
	public static void onServerStoppingEvent(ServerStoppingEvent event)
	{
		// tell threads it's time to stop
		AllomancyEntityThread.serverShutdown = true;
		IronSteelLinesThread.stopThread(false);
	}
	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (event.getEntity() instanceof ServerPlayer sp) {
			EmotionalAllomancyManager.syncToPlayer(true, sp);
			EmotionalAllomancyManager.syncToPlayer(false, sp);
		}
	}

	@SubscribeEvent
	public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer sp) {
			EmotionalAllomancyManager.syncToPlayer(true, sp);
			EmotionalAllomancyManager.syncToPlayer(false, sp);
		}
	}

	@SubscribeEvent
	public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer sp) {
			EmotionalAllomancyManager.syncToPlayer(true, sp);
			EmotionalAllomancyManager.syncToPlayer(false, sp);
		}
	}

	// TEST ONLY - remove later. Standing on zinc/brass block applies riot/soothe to the player.
	@SubscribeEvent
	public static void onPlayerTick(TickEvent.PlayerTickEvent event)
	{
		if (event.phase != TickEvent.Phase.END) return;
		Player player = event.player;
		if (player.level().isClientSide()) return;
		if (player.tickCount % 10 != 0) return; // light throttle

		var below = player.level().getBlockState(player.blockPosition().below());
		var zincBlock = BlocksRegistry.METAL_BLOCKS.get(Metals.MetalType.ZINC);
		var brassBlock = BlocksRegistry.METAL_BLOCKS.get(Metals.MetalType.BRASS);
		boolean onZinc = zincBlock != null && below.is(zincBlock.getBlock());
		boolean onBrass = brassBlock != null && below.is(brassBlock.getBlock());
		if (!onZinc && !onBrass) return;

		if (onZinc) {
			player.addEffect(new MobEffectInstance(AllomancyEffects.FRENZY.get(), 60, 0, false, false, true));
		}
		if (onBrass) {
			player.addEffect(new MobEffectInstance(AllomancyEffects.NUMB.get(), 60, 0, false, false, true));
		}
	}
}