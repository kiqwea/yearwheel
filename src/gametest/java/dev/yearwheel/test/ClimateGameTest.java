package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;

/** Climate read from a real world. Does not touch the shared calendar or clock: tests run side by side. */
public final class ClimateGameTest {
	private static final BlockPos FLOOR = new BlockPos(1, 1, 1);

	@GameTest
	public void roofOfAHouseIsNotACave(GameTestHelper helper) {
		fillColumn(helper, Blocks.OAK_PLANKS);
		check(helper, depth(helper) == 0, "planks above must not count, got " + depth(helper));
		helper.succeed();
	}

	@GameTest
	public void rockAboveMakesItACave(GameTestHelper helper) {
		fillColumn(helper, Blocks.STONE);
		int depth = depth(helper);
		check(helper, depth == 5, "expected 5 natural blocks, got " + depth);
		helper.succeed();
	}

	@GameTest
	public void winterIsColderThanSummer(GameTestHelper helper) {
		BlockPos pos = helper.absolutePos(FLOOR);
		double winter = at(helper, pos, Season.WINTER);
		double summer = at(helper, pos, Season.SUMMER);
		check(helper, summer - winter > 15, "summer " + summer + ", winter " + winter);
		helper.succeed();
	}

	private static double at(GameTestHelper helper, BlockPos pos, Season season) {
		long ticks = CalendarMath.ticksOf(season, 7, Yearwheel.config().calendar);
		ClimateModel.Temperature temperature = WorldClimate.ambient(helper.getLevel(), pos, ticks, Yearwheel.config());
		return temperature.total();
	}

	private static void fillColumn(GameTestHelper helper, net.minecraft.world.level.block.Block block) {
		for (int y = 2; y <= 6; y++) {
			helper.setBlock(new BlockPos(1, y, 1), block);
		}
	}

	private static int depth(GameTestHelper helper) {
		return WorldClimate.depth(helper.getLevel(), helper.absolutePos(FLOOR), 10);
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}
