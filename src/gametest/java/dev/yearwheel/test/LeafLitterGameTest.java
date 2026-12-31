package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.foliage.LeafLitterService;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/** Fallen leaves come and go with the date and respect what a player did. */
public final class LeafLitterGameTest {
	private static final int SIZE = 8;

	@GameTest(skyAccess = true)
	public void litterComesAndGoes(GameTestHelper helper) {
		temperate(helper);
		grove(helper, false);
		update(helper, Season.SUMMER, 7);
		check(helper, litter(helper).isEmpty(), "litter in summer");
		update(helper, Season.WINTER, 4);
		List<BlockPos> fallen = litter(helper);
		check(helper, fallen.size() > 15, "only " + fallen.size() + " litter after the leaf fall");

		// A player sweeps one place and puts litter of their own on bare ground.
		BlockPos swept = fallen.getFirst();
		helper.setBlock(swept, Blocks.AIR);
		BlockPos own = free(helper);
		helper.setBlock(own, Blocks.LEAF_LITTER);
		update(helper, Season.WINTER, 5);
		check(helper, helper.getBlockState(swept).isAir(), "swept litter came back in the same season");

		update(helper, Season.SPRING, 5);
		List<BlockPos> spring = litter(helper);
		check(helper, spring.equals(List.of(own)), "in spring only the player's litter should stay, got " + spring);
		update(helper, Season.WINTER, 4);
		check(helper, helper.getBlockState(swept).is(Blocks.LEAF_LITTER), "no litter on the swept place a year later");
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void leavesOfAPlayerDoNotFall(GameTestHelper helper) {
		temperate(helper);
		grove(helper, true);
		update(helper, Season.WINTER, 4);
		check(helper, litter(helper).isEmpty(), "litter under leaves placed by a player");
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void hotBiomesHaveNoLeafFall(GameTestHelper helper) {
		// The test world itself is a desert.
		grove(helper, false);
		update(helper, Season.WINTER, 4);
		check(helper, litter(helper).isEmpty(), "litter in a desert");
		helper.succeed();
	}

	private static void temperate(GameTestHelper helper) {
		var plains = helper.getLevel().registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
		FillBiomeCommand.fill(helper.getLevel(), helper.absolutePos(BlockPos.ZERO), helper.absolutePos(new BlockPos(SIZE - 1, SIZE - 1, SIZE - 1)), plains);
	}

	private static void grove(GameTestHelper helper, boolean persistent) {
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
				helper.setBlock(new BlockPos(x, 2, z), Blocks.AIR);
				helper.setBlock(new BlockPos(x, 5, z), Blocks.OAK_LEAVES.defaultBlockState()
					.setValue(LeavesBlock.PERSISTENT, persistent).setValue(LeavesBlock.DISTANCE, 1));
			}
		}
	}

	private static void update(GameTestHelper helper, Season season, int day) {
		long ticks = CalendarMath.ticksOf(season, day, Yearwheel.config().calendar);
		BlockPos from = helper.absolutePos(BlockPos.ZERO);
		BlockPos to = helper.absolutePos(new BlockPos(SIZE - 1, 0, SIZE - 1));

		for (int x = Math.min(from.getX(), to.getX()) >> 4; x <= Math.max(from.getX(), to.getX()) >> 4; x++) {
			for (int z = Math.min(from.getZ(), to.getZ()) >> 4; z <= Math.max(from.getZ(), to.getZ()) >> 4; z++) {
				LeafLitterService.update(helper.getLevel(), helper.getLevel().getChunk(x, z), ticks, Yearwheel.config());
			}
		}
	}

	private static List<BlockPos> litter(GameTestHelper helper) {
		return find(helper, Blocks.LEAF_LITTER);
	}

	private static BlockPos free(GameTestHelper helper) {
		return find(helper, Blocks.AIR).getLast();
	}

	private static List<BlockPos> find(GameTestHelper helper, Block block) {
		List<BlockPos> found = new ArrayList<>();

		for (BlockPos pos : BlockPos.betweenClosed(0, 2, 0, SIZE - 1, 2, SIZE - 1)) {
			if (helper.getBlockState(pos).is(block)) {
				found.add(pos.immutable());
			}
		}

		return found;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}
