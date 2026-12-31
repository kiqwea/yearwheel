package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.SeasonSnow;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** What the wind does with snow at walls, and where one can hide from it. */
public final class WindGameTest {
	private static final int LOW = -8;
	private static final int HIGH = 15;

	/** Even ground without the barriers around a test, which are walls to the wind. */
	private static void field(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);

		for (BlockPos pos : BlockPos.betweenClosed(LOW, -4, LOW, HIGH, 8, HIGH)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.STONE : Blocks.AIR);
		}
	}

	/** A wall of three blocks along one axis through the middle, seven long. */
	private static void wall(GameTestHelper helper, boolean alongX, Block block) {
		for (int side = 0; side <= 6; side++) {
			for (int y = 2; y < 5; y++) {
				helper.setBlock(alongX ? new BlockPos(side, y, 3) : new BlockPos(3, y, side), block);
			}
		}
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aBlizzardHeapsSnowAgainstWalls(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		usualStorm(helper, () -> {
			for (int from = 0; from < 360; from += 90) {
				field(helper);
				boolean alongX = from % 180 == 0;
				wall(helper, alongX, Blocks.STONE_BRICKS);
				Wind wind = Wind.from(from, 1);
				int[] before = new int[4];
				int[] behind = new int[4];

				for (int way = 1; way <= 4; way++) {
					before[way - 1] = pile(helper, wind, -way);
					behind[way - 1] = pile(helper, wind, way);
				}

				HeatGameTest.log("wind from %d: in front of the wall %d %d %d %d layers, behind it %d %d %d %d", from,
					before[0], before[1], before[2], before[3], behind[0], behind[1], behind[2], behind[3]);
				HeatGameTest.check(helper, before[0] == 14 && before[1] < before[0] && before[2] < before[1] && before[2] >= 6, "no slope in front of the wall");
				HeatGameTest.check(helper, behind[0] <= 3 && behind[3] < 6 && behind[3] >= behind[0], "too much snow behind the wall: " + behind[0]);
			}

			// A post is no wall, a door stays free, a wind along the wall leaves it alone.
			field(helper);
			Wind north = Wind.from(0, 1);
			wall(helper, true, Blocks.STONE_BRICKS);
			int along = SeasonSnow.storm(level, helper.absolutePos(new BlockPos(3, 2, 2)), Wind.from(90, 1), config).most();
			helper.setBlock(new BlockPos(3, 2, 3), Blocks.OAK_DOOR);
			int door = pile(helper, north, -1);
			field(helper);

			for (int y = 2; y < 6; y++) {
				helper.setBlock(new BlockPos(3, y, 3), Blocks.OAK_LOG);
			}

			int post = pile(helper, north, -1);
			HeatGameTest.log("wind along a wall %d layers, by a door %d, at a tree trunk %d", along, door, post);
			HeatGameTest.check(helper, along <= 12 && door == config.snow.maxGroundLayers && post <= 7, "snow where none belongs");
		});
		helper.succeed();
	}

	private static void usualStorm(GameTestHelper helper, Runnable test) {
		Yearwheel.config().weather.severeStorms = false;

		try {
			HomeGameTest.inABlizzard(helper, test);
		} finally {
			Yearwheel.config().weather.severeStorms = true;
		}
	}

	/** Layers a blizzard can bring to a place that many blocks down the wind from the middle. */
	private static int pile(GameTestHelper helper, Wind wind, int way) {
		BlockPos pos = new BlockPos(3 + (int) Math.round(wind.x()) * way, 2, 3 + (int) Math.round(wind.z()) * way);
		return SeasonSnow.storm(helper.getLevel(), helper.absolutePos(pos), wind, Yearwheel.config()).most();
	}

	/** The snow really falls that way, and with the wind of the world. */
	@GameTest(skyAccess = true, padding = 8)
	public void fallingSnowFollowsTheWind(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		double from = config.wind.from;
		field(helper);
		wall(helper, true, Blocks.STONE_BRICKS);
		config.wind.from = 0;

		try {
			usualStorm(helper, () -> {
				BlockPos before = helper.absolutePos(new BlockPos(3, 2, 2));
				BlockPos behind = helper.absolutePos(new BlockPos(3, 2, 4));

				for (int i = 0; i < 400; i++) {
					SeasonSnow.fall(level, before, true, level.getRandom(), config);
					SeasonSnow.fall(level, behind, true, level.getRandom(), config);
				}

				int high = SeasonSnow.depth(level, before);
				int low = SeasonSnow.depth(level, behind);
				HeatGameTest.check(helper, high == 14 && low <= 3, "after a blizzard " + high + " layers in front of the wall and " + low + " behind it");
			});
		} finally {
			config.wind.from = from;
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void wallsAndForestsKeepTheWindOff(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		Wind north = Wind.from(0, 1);
		BlockPos middle = helper.absolutePos(new BlockPos(3, 3, 6));
		field(helper);
		double open = Winds.reaches(level, middle, north, true);
		wall(helper, true, Blocks.STONE_BRICKS);
		double behind = Winds.reaches(level, middle, north, true);
		double before = Winds.reaches(level, helper.absolutePos(new BlockPos(3, 3, 0)), north, true);
		field(helper);
		wall(helper, true, Blocks.OAK_FENCE);
		double fence = Winds.reaches(level, middle, north, true);
		field(helper);

		for (BlockPos pos : BlockPos.betweenClosed(LOW, 6, LOW, HIGH, 7, HIGH)) {
			helper.setBlock(pos, Blocks.OAK_LEAVES);
		}

		double forest = Winds.reaches(level, middle, north, true);
		field(helper);
		HeatGameTest.log("wind that arrives: open %.2f, behind a wall %.2f, before it %.2f, behind a fence %.2f, in a forest %.2f", open, behind, before, fence, forest);
		HeatGameTest.check(helper, open == 1 && before == 1 && fence == 1, "something keeps the wind off open ground");
		HeatGameTest.check(helper, behind < 0.45 && forest < 0.35, "no shelter behind a wall or in a forest");

		ServerPlayer player = BodyGameTest.join(helper);
		player.snapTo(middle.getX() + 0.5, middle.getY() - 1, middle.getZ() + 0.5);
		double from = config.wind.from;
		config.wind.from = 0;
		config.weather.severeStorms = false;

		try {
			HomeGameTest.inABlizzard(helper, () -> {
				double bare = BodyService.felt(player, -18, 0, 0);
				config.wind.enabled = false;
				double still = BodyService.felt(player, -18, 0, 0);
				config.wind.enabled = true;
				wall(helper, true, Blocks.STONE_BRICKS);
				double hidden = BodyService.felt(player, -18, 0, 0);
				HeatGameTest.log("felt at -18 in a blizzard: open %.1f, behind a wall %.1f, without wind in the config %.1f", bare, hidden, still);
				HeatGameTest.check(helper, Math.abs(bare - still) < 0.01, "a blizzard got harsher: " + bare + " and " + still);
				HeatGameTest.check(helper, hidden > bare + 2 && hidden < bare + 5.01, "a wall gives " + (hidden - bare));
			});
		} finally {
			config.wind.enabled = true;
			config.weather.severeStorms = true;
			config.wind.from = from;
		}

		long start = System.nanoTime();

		for (int i = 0; i < 20000; i++) {
			Winds.reaches(level, middle, north, true);
		}

		HeatGameTest.log("one look around for shelter from the wind: %.1f microseconds", (System.nanoTime() - start) / 20000 / 1000.0);
		BodyGameTest.leave(helper, player);
		helper.succeed();
	}
}
