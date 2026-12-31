package dev.yearwheel.nature;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Autumn apples: oak leaves drop them several times as often. */
public final class NatureEvents {
	/** The chance of vanilla without fortune. */
	private static final double VANILLA_APPLE = 0.005;

	private NatureEvents() {
	}

	public static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			BlockState state = context.getOptional(LootContextParams.BLOCK_STATE);

			if (state == null || !(state.is(Blocks.OAK_LEAVES) || state.is(Blocks.DARK_OAK_LEAVES))) {
				return;
			}

			ServerLevel level = context.getLevel();

			// Shears and silk touch give the block itself: no apple there.
			if (drops.stream().anyMatch(stack -> stack.is(state.getBlock().asItem()) || stack.is(Items.APPLE)) || !NatureService.active(level)
				|| CalendarMath.season(SidedSeason.ticks(level), SidedSeason.config(level).calendar) != Season.AUTUMN) {
				return;
			}

			if (context.getRandom().nextDouble() < VANILLA_APPLE * (SidedSeason.config(level).plants.appleBoost - 1)) {
				drops.add(new ItemStack(Items.APPLE));
			}
		});
	}
}
