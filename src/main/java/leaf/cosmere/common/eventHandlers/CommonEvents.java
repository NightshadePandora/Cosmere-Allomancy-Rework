/*
 * File updated ~ 9 - 10 - 2024 ~ Leaf
 */

package leaf.cosmere.common.eventHandlers;


import leaf.cosmere.common.Cosmere;
import leaf.cosmere.common.commands.CosmereCommand;
import leaf.cosmere.common.registration.impl.ItemRegistryObject;
import leaf.cosmere.common.registry.BlocksRegistry;
import leaf.cosmere.common.registry.ItemsRegistry;
import leaf.cosmere.common.registry.VillagerProfessionRegistry;
import leaf.cosmere.api.Metals;
import leaf.cosmere.common.blocks.MetalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.BasicItemListing;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.village.VillagerTradesEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;

@Mod.EventBusSubscriber(modid = Cosmere.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class CommonEvents
{
	private static final Map<ResourceKey<Level>, Map<Long, Float>> PEWTER_EXPLOSION_DAMAGE = new HashMap<>();

	@SubscribeEvent
	public static void onExplosionDetonate(ExplosionEvent.Detonate event)
	{
		if (event.getLevel().isClientSide()) return;
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		float power = 4.0F; // default TNT-like
		try {
			java.lang.reflect.Field f = event.getExplosion().getClass().getDeclaredField("radius");
			f.setAccessible(true);
			power = f.getFloat(event.getExplosion());
		} catch (Throwable ignored) {
			try {
				java.lang.reflect.Field f = event.getExplosion().getClass().getDeclaredField("f_46017_");
				f.setAccessible(true);
				power = f.getFloat(event.getExplosion());
			} catch (Throwable ignored2) {}
		}
		Map<Long, Float> map = PEWTER_EXPLOSION_DAMAGE.computeIfAbsent(level.dimension(), k -> new HashMap<>());
		Iterator<BlockPos> it = event.getAffectedBlocks().iterator();
		while (it.hasNext()) {
			BlockPos pos = it.next();
			BlockState state = level.getBlockState(pos);
			if (!(state.getBlock() instanceof MetalBlock metalBlock)) continue;
			if (metalBlock.getMetalType() != Metals.MetalType.PEWTER) continue;

			// Scale: point-blank TNT (4.0) should take 3 hits => threshold 12.0
			float add = Math.max(1.0F, power);
			long key = pos.asLong();
			float newVal = map.getOrDefault(key, 0.0F) + add;
			if (newVal >= 12.0F) {
				map.remove(key);
				// allow break (keep in affected blocks)
				level.destroyBlockProgress(pewterBreakId(pos), pos, -1);
			} else {
				map.put(key, newVal);
				it.remove(); // prevent break
				int stage = Math.min(9, (int) ((newVal / 12.0F) * 10.0F));
				level.destroyBlockProgress(pewterBreakId(pos), pos, stage);
			}
		}
	}

	@SubscribeEvent
	public static void onBlockBreak(BlockEvent.BreakEvent event)
	{
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		BlockPos pos = event.getPos();
		Map<Long, Float> map = PEWTER_EXPLOSION_DAMAGE.get(level.dimension());
		if (map != null) map.remove(pos.asLong());
		BlockState state = event.getState();
		if (state.getBlock() instanceof MetalBlock metalBlock && metalBlock.getMetalType() == Metals.MetalType.PEWTER) {
			level.destroyBlockProgress(pewterBreakId(pos), pos, -1);
		}
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event)
	{
		if (event.phase != TickEvent.Phase.END) return;
		if (event.getServer().getTickCount() % 40 != 0) return; // refresh every 2s
		for (var entry : PEWTER_EXPLOSION_DAMAGE.entrySet()) {
			ServerLevel level = event.getServer().getLevel(entry.getKey());
			if (level == null) continue;
			var it = entry.getValue().entrySet().iterator();
			while (it.hasNext()) {
				var e = it.next();
				BlockPos pos = BlockPos.of(e.getKey());
				BlockState state = level.getBlockState(pos);
				if (!(state.getBlock() instanceof MetalBlock metalBlock) || metalBlock.getMetalType() != Metals.MetalType.PEWTER) {
					level.destroyBlockProgress(pewterBreakId(pos), pos, -1);
					it.remove();
					continue;
				}
				int stage = Math.min(9, (int) ((e.getValue() / 12.0F) * 10.0F));
				level.destroyBlockProgress(pewterBreakId(pos), pos, stage);
			}
		}
	}

	private static int pewterBreakId(BlockPos pos) {
		return -123450 - (Math.abs(pos.hashCode()) % 10000);
	}
	@SubscribeEvent
	public static void registerCommands(RegisterCommandsEvent event)
	{
		CosmereCommand.register(event.getDispatcher());
	}


	@SubscribeEvent
	public static void registerTrades(VillagerTradesEvent event)
	{
		if (event.getType() == VillagerProfessionRegistry.METAL_TRADER.get())
		{
			for (int i = 1; i <= 5; i++)
			{
				final List<VillagerTrades.ItemListing> tradesForLevel = event.getTrades().get(i);
				switch (i)
				{
					case 1:
					{
						addNuggetTrades(tradesForLevel, Rarity.COMMON);
					}
					break;
					case 2:
					{
						addRawOreTrades(tradesForLevel, Rarity.COMMON);
					}
					break;
					case 3:
					case 4:
					{
						addBlendTrades(tradesForLevel, Rarity.COMMON);
					}
					break;
					case 5:
					{
						//addNuggetTrades(tradesForLevel, Rarity.EPIC);
						addOreTrades(tradesForLevel, Rarity.COMMON);
					}
					break;
				}
			}
		}
	}

	private static void addNuggetTrades(List<VillagerTrades.ItemListing> tradesForLevel, Rarity rarity)
	{
		for (ItemRegistryObject<Item> item : ItemsRegistry.METAL_NUGGETS.values())
		{
			if (item.get().getRarity(ItemStack.EMPTY) == rarity)
			{
				ItemStack itemStackForSale = new ItemStack(item.get(), 1);
				tradesForLevel.add(makeTrade(itemStackForSale));
			}
		}
	}

	private static void addBlendTrades(List<VillagerTrades.ItemListing> tradesForLevel, Rarity rarity)
	{
		for (ItemRegistryObject<Item> item : ItemsRegistry.METAL_RAW_BLEND.values())
		{
			if (item.get().getRarity(ItemStack.EMPTY) == rarity)
			{
				ItemStack itemStackForSale = new ItemStack(item.get(), 1);
				tradesForLevel.add(makeTrade(itemStackForSale));
			}
		}
	}

	private static void addRawOreTrades(List<VillagerTrades.ItemListing> tradesForLevel, Rarity rarity)
	{
		for (ItemRegistryObject<Item> item : ItemsRegistry.METAL_RAW_ORE.values())
		{
			if (item.get().getRarity(ItemStack.EMPTY) == rarity)
			{
				ItemStack itemStackForSale = new ItemStack(item.get(), 1);
				tradesForLevel.add(makeTrade(itemStackForSale));
			}
		}
	}

	private static void addOreTrades(List<VillagerTrades.ItemListing> tradesForLevel, Rarity rarity)
	{
		for (var oreType : BlocksRegistry.METAL_ORE.values())
		{
			if (oreType.stone().getBlock().asItem().getRarity(ItemStack.EMPTY) == rarity)
			{
				ItemStack itemStackForSale = new ItemStack(oreType.stone().getBlock().asItem(), 1);
				tradesForLevel.add(makeTrade(itemStackForSale));
			}
		}
	}


	private static VillagerTrades.ItemListing makeTrade(ItemStack itemStack)
	{

		itemStack.setCount(getCount(itemStack));

		return new BasicItemListing(
				getCost(itemStack),
				itemStack,
				getMaxTradesPerDay(itemStack),
				getXpPerTrade(itemStack));

	}

	private static int getCost(ItemStack item)
	{
		int cost = 0;
		switch (item.getItem().getRarity(item))
		{
			case COMMON:
				cost = 1;
				break;
			case UNCOMMON:
				cost = 16;
				break;
			case RARE:
				cost = 32;
				break;
			case EPIC:
				cost = 64;
				break;
		}

		return cost;
	}

	private static int getCount(ItemStack item)
	{
		int count = 0;
		switch (item.getItem().getRarity(item))
		{
			case COMMON:
				count = 16;
				break;
			case UNCOMMON:
				count = 8;
				break;
			case RARE:
				count = 4;
				break;
			case EPIC:
				count = 1;
				break;
		}

		return count;
	}

	private static int getMaxTradesPerDay(ItemStack item)
	{
		int count = 0;
		switch (item.getItem().getRarity(item))
		{
			case COMMON:
				count = 8;
				break;
			case UNCOMMON:
				count = 5;
				break;
			case RARE:
				count = 3;
				break;
			case EPIC:
				count = 1;
				break;
		}

		return count;
	}

	private static int getXpPerTrade(ItemStack item)
	{
		int count = 0;
		switch (item.getItem().getRarity(item))
		{
			case COMMON:
				count = 2;
				break;
			case UNCOMMON:
				count = 4;
				break;
			case RARE:
				count = 6;
				break;
			case EPIC:
				count = 8;
				break;
		}

		return count;
	}


	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onResourceReload(AddReloadListenerEvent event)
	{
		//event.addListener(new RecipeReloadListener(event.getServerResources()));
	}
}