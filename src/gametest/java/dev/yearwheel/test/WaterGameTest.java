package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.nature.CatchUp;
import dev.yearwheel.nature.DroughtFire;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.WaterCanopy;
import dev.yearwheel.nature.Waters;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Water that dries in the heat, puddles, the roofs of villages and fire in a drought. */
public final class WaterGameTest {
	/** Snow falls all the time. */
	private static final FallHistory SNOWY = FallHistory.of(new FallHistory.Fall(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, false));
	private static final int LOW = -8;
	private static final int HIGH = 15;

	private static void ground(GameTestHelper helper, ResourceKey<Biome> biome, Block block) {
		helper.setBiome(biome);

		for (BlockPos pos : BlockPos.betweenClosed(LOW, -4, LOW, HIGH, 8, HIGH)) {
			helper.setBlock(pos, pos.getY() < 2 ? block : Blocks.AIR);
		}
	}

	/** Runs at noon of a day in clear or rainy weather and puts everything back. */
	private static void at(GameTestHelper helper, Season season, int day, float rain, Runnable test) {
		ServerLevel level = helper.getLevel();
		long ticks = SeasonService.ticks(level.getServer());
		Holder<net.minecraft.world.clock.WorldClock> clock = level.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
		long time = level.getServer().clockManager().getInstance(clock).totalTicks();
		float rainBefore = level.getRainLevel(1);
		float thunder = level.getThunderLevel(1);

		try {
			level.getServer().clockManager().setTotalTicks(clock, 8000);
			SeasonService.setTicks(level.getServer(), CalendarMath.ticksOf(season, day, Yearwheel.config().calendar) + 8000);
			level.setRainLevel(rain);
			level.setThunderLevel(0);
			level.updateSkyBrightness();
			test.run();
		} finally {
			level.getServer().clockManager().setTotalTicks(clock, time);
			SeasonService.setTicks(level.getServer(), ticks);
			level.setRainLevel(rainBefore);
			level.setThunderLevel(thunder);
			level.updateSkyBrightness();
		}
	}

	/** So many visits of every column of the test. */
	private static void visits(GameTestHelper helper, int count) {
		for (int i = 0; i < count; i++) {
			for (int x = 0; x < 8; x++) {
				for (int z = 0; z < 8; z++) {
					NatureService.precipitate(helper.getLevel(), helper.absolutePos(new BlockPos(x, 2, z)));
				}
			}
		}
	}

	private static int water(GameTestHelper helper) {
		int count = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 7, 3, 7)) {
			BlockState state = helper.getBlockState(pos);
			count += state.is(Blocks.WATER) && state.getFluidState().isSource() ? 1 : 0;
		}

		return count;
	}

	private static void pond(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(2, 1, 2, 4, 1, 4)) {
			helper.setBlock(pos, Blocks.WATER);
		}
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aPondDriesInTheDesertAndComesBack(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		ground(helper, Biomes.DESERT, Blocks.SANDSTONE);
		pond(helper);
		double rains = config.weather.dryLandRain;
		config.weather.dryLandRain = 1;

		try {
			at(helper, Season.WINTER, 6, 0, () -> visits(helper, 100));
			HeatGameTest.check(helper, water(helper) == 9, "water dries in winter: " + water(helper));
			at(helper, Season.SUMMER, 7, 0, () -> {
				BlockPos middle = helper.absolutePos(new BlockPos(3, 1, 3));
				HeatGameTest.log("desert at noon: surface of the water %.1f, %.3f of a block a minute", Waters.surface(level, middle), Waters.loss(level, middle, false));
				int soon = 0;

				// Every block dries by chance: now and then a visit takes the whole pond, but not five times in a row.
				for (int i = 0; i < 5; i++) {
					pond(helper);
					visits(helper, 1);
					soon = Math.max(soon, water(helper));
				}

				visits(helper, 200);
				HeatGameTest.log("a pond of 9: after a single visit up to %d are left, in the end %d", soon, water(helper));
				HeatGameTest.check(helper, soon > 0, "a pond dries at once");
				HeatGameTest.check(helper, water(helper) == 0, "a pond does not dry: " + water(helper));
			});
			// Summer rain never gets here, that of winter does.
			at(helper, Season.WINTER, 6, 1, () -> visits(helper, 100));
			HeatGameTest.check(helper, water(helper) == 9, "rain gave back " + water(helper) + " of 9");

			// In the shade it stays.
			for (BlockPos pos : BlockPos.betweenClosed(0, 5, 0, 7, 5, 7)) {
				helper.setBlock(pos, Blocks.SANDSTONE_SLAB);
			}

			at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 100));
			HeatGameTest.check(helper, water(helper) == 9, "water dries under a roof: " + water(helper));
		} finally {
			config.weather.dryLandRain = rains;
		}

		helper.succeed();
	}

	/** Nobody was there: a lake of two layers sinks in summer, has its old level by the end of winter, and never more. */
	@GameTest(skyAccess = true, padding = 8)
	public void aLakeNobodySawFollowsTheYear(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		double rains = config.weather.dryLandRain;
		ground(helper, Biomes.DESERT, Blocks.SANDSTONE);

		for (BlockPos pos : BlockPos.betweenClosed(1, 0, 1, 6, 1, 6)) {
			helper.setBlock(pos, Blocks.WATER);
		}

		try {
			config.weather.dryLandRain = 1;
			missed(helper, Season.SPRING, 12, Season.SUMMER, 10);
			int summer = water(helper);
			missed(helper, Season.AUTUMN, 1, Season.WINTER, 11);
			int winter = water(helper);
			HeatGameTest.log("a lake of 72 blocks in a chunk nobody visited: %d in late summer, %d after the rains of winter", summer, winter);
			HeatGameTest.check(helper, summer < 50, "the lake does not sink: " + summer);
			HeatGameTest.check(helper, winter == 72, "the rains gave back " + winter);
		} finally {
			config.weather.dryLandRain = rains;
		}

		helper.succeed();
	}

	private static void missed(GameTestHelper helper, Season from, int fromDay, Season to, int toDay) {
		YearwheelConfig.Calendar calendar = Yearwheel.config().calendar;
		long start = CalendarMath.ticksOf(from, fromDay, calendar);
		long end = CalendarMath.ticksOf(to, toDay, calendar);
		BlockPos low = helper.absolutePos(new BlockPos(0, 1, 0));
		BlockPos high = helper.absolutePos(new BlockPos(7, 1, 7));
		at(helper, to, toDay, 0, () -> {
			for (int x = Math.min(low.getX(), high.getX()) >> 4; x <= Math.max(low.getX(), high.getX()) >> 4; x++) {
				for (int z = Math.min(low.getZ(), high.getZ()) >> 4; z <= Math.max(low.getZ(), high.getZ()) >> 4; z++) {
					CatchUp.run(helper.getLevel(), helper.getLevel().getChunk(x, z), end, start, SNOWY, Yearwheel.config());
				}
			}
		});
	}

	@GameTest(skyAccess = true, padding = 8)
	public void rainFillsHollowsThatHoldWater(GameTestHelper helper) {
		ground(helper, Biomes.PLAINS, Blocks.DIRT);
		int[] filled = new int[3];
		Block[] bottoms = {Blocks.DIRT, Blocks.CLAY, Blocks.SAND};

		for (int i = 0; i < bottoms.length; i++) {
			for (int x = 2; x <= 4; x++) {
				helper.setBlock(new BlockPos(x, 0, 3), bottoms[i]);
				helper.setBlock(new BlockPos(x, 1, 3), Blocks.AIR);
			}

			at(helper, Season.AUTUMN, 3, 1, () -> visits(helper, 40));
			filled[i] = water(helper);
			at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 60));
			HeatGameTest.check(helper, water(helper) == 0, "a puddle stays all summer: " + water(helper));
		}

		HeatGameTest.log("hollow of 3 blocks after a rain: earth %d, clay %d, sand %d", filled[0], filled[1], filled[2]);
		HeatGameTest.check(helper, filled[0] == 3 && filled[1] == 3 && filled[2] == 0, "puddles are wrong");

		// Water in a field of the plains lasts the summer, a slope never holds any.
		ground(helper, Biomes.PLAINS, Blocks.DIRT);
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.WATER);
		at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 60));
		HeatGameTest.check(helper, water(helper) == 1, "a field on the plains lost its water");
		helper.setBlock(new BlockPos(3, 1, 3), Blocks.DIRT);

		for (BlockPos pos : BlockPos.betweenClosed(4, 1, LOW, HIGH, 1, HIGH)) {
			helper.setBlock(pos, Blocks.AIR);
		}

		at(helper, Season.AUTUMN, 3, 1, () -> visits(helper, 40));
		HeatGameTest.check(helper, water(helper) == 0, "rain stays on open ground: " + water(helper));
		helper.succeed();
	}

	/** A night of sleep is no day in the sun, and nobody finds a pond in the house they have built on its dry bed. */
	@GameTest(skyAccess = true, padding = 8)
	public void dryBedsBelongToWhoBuildsThere(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		double rains = config.weather.dryLandRain;
		ground(helper, Biomes.DESERT, Blocks.SANDSTONE);
		pond(helper);
		long evening = CalendarMath.ticksOf(Season.SUMMER, 7, config.calendar) + 12500;
		at(helper, Season.SUMMER, 7, 0, () -> chunks(helper, chunk -> CatchUp.run(level, chunk, evening + 11000, evening, SNOWY, config)));
		HeatGameTest.check(helper, water(helper) == 9, "a pond dries while somebody sleeps: " + water(helper));
		HeatGameTest.check(helper, Waters.noons(evening, evening + 11000) == 0 && Waters.noons(evening, evening + 24000) == 1, "nights count as days");
		at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 200));
		HeatGameTest.check(helper, water(helper) == 0, "the pond did not dry");

		// Half of the bed gets a roof.
		for (BlockPos pos : BlockPos.betweenClosed(1, 4, 1, 5, 4, 3)) {
			helper.setBlock(pos, Blocks.OAK_PLANKS);
		}

		config.weather.dryLandRain = 1;

		try {
			at(helper, Season.WINTER, 6, 1, () -> visits(helper, 100));
			HeatGameTest.check(helper, water(helper) == 3, "rain fills a house or not the open bed: " + water(helper));
			chunks(helper, chunk -> Waters.restore(level, chunk));
			HeatGameTest.check(helper, water(helper) == 3, "restoring floods a house: " + water(helper));
		} finally {
			config.weather.dryLandRain = rains;
		}

		// Switched off, water comes back without any rain.
		ground(helper, Biomes.DESERT, Blocks.SANDSTONE);
		pond(helper);
		at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 200));
		config.water.enabled = false;

		try {
			chunks(helper, chunk -> Waters.restore(level, chunk));
			at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 50));
			HeatGameTest.check(helper, water(helper) == 9, "without drying " + water(helper) + " of 9 are there");
		} finally {
			config.water.enabled = true;
		}

		helper.succeed();
	}

	/** What is left of a pond flows over the dry part of its bed. That is no reason for the rain or a restore to leave it dry. */
	@GameTest(skyAccess = true, padding = 8)
	public void aBedWithFlowingWaterFillsUpAgain(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		double rains = config.weather.dryLandRain;
		config.weather.dryLandRain = 1;

		try {
			for (boolean rain : new boolean[]{true, false}) {
				ground(helper, Biomes.DESERT, Blocks.SANDSTONE);
				pond(helper);
				at(helper, Season.SUMMER, 7, 0, () -> visits(helper, 200));
				HeatGameTest.check(helper, water(helper) == 0, "the pond did not dry: " + water(helper));

				for (BlockPos pos : BlockPos.betweenClosed(2, 1, 2, 4, 1, 4)) {
					helper.setBlock(pos, Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1));
				}

				if (rain) {
					at(helper, Season.WINTER, 6, 1, () -> visits(helper, 100));
				} else {
					chunks(helper, chunk -> Waters.restore(level, chunk));
				}

				HeatGameTest.check(helper, water(helper) == 9, (rain ? "rain" : "restoring") + " gave back " + water(helper) + " of 9");
			}
		} finally {
			config.weather.dryLandRain = rains;
		}

		helper.succeed();
	}

	private static void chunks(GameTestHelper helper, java.util.function.Consumer<net.minecraft.world.level.chunk.LevelChunk> action) {
		BlockPos one = helper.absolutePos(new BlockPos(0, 1, 0));
		BlockPos other = helper.absolutePos(new BlockPos(7, 1, 7));

		for (int x = Math.min(one.getX(), other.getX()) >> 4; x <= Math.max(one.getX(), other.getX()) >> 4; x++) {
			for (int z = Math.min(one.getZ(), other.getZ()) >> 4; z <= Math.max(one.getZ(), other.getZ()) >> 4; z++) {
				action.accept(helper.getLevel().getChunk(x, z));
			}
		}
	}

	/** Lava heats the stone next to it until it glows, and water behind that stone boils away; behind a cold one it stays. */
	@GameTest(skyAccess = true, padding = 8)
	public void waterBoilsAwayByGlowingStone(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ground(helper, Biomes.PLAINS, Blocks.STONE);
		BlockPos stone = new BlockPos(4, 1, 4);

		for (BlockPos lava : new BlockPos[]{stone.west(), stone.north(), stone.south(), stone.below()}) {
			helper.setBlock(lava, Blocks.LAVA);
		}

		BlockPos hot = stone.east();
		BlockPos cold = new BlockPos(1, 1, 7);
		helper.setBlock(hot, Blocks.WATER);
		helper.setBlock(cold, Blocks.WATER);
		HeatLevel heat = HeatGameTest.heat(helper, 10);
		heat.advance(1200);
		double degrees = heat.temperature(helper.absolutePos(stone));
		int seconds = 0;

		for (; seconds < 600 && helper.getBlockState(hot).is(Blocks.WATER); seconds++) {
			Waters.boil(level, heat, helper.absolutePos(stone), Yearwheel.config());
		}

		HeatGameTest.log("stone between lava and water: %.0f degrees, the water was gone after %d seconds", degrees, seconds);
		HeatGameTest.check(helper, seconds > 0 && seconds < 300, "water does not boil by a stone of " + degrees);
		HeatGameTest.check(helper, helper.getBlockState(cold).is(Blocks.WATER), "water boils without any heat");
		ground(helper, Biomes.PLAINS, Blocks.DIRT);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void villagesRoofTheirWater(GameTestHelper helper) {
		ground(helper, Biomes.DESERT, Blocks.SANDSTONE);

		for (int x = 1; x <= 6; x++) {
			helper.setBlock(new BlockPos(x, 1, 3), Blocks.WATER);
		}

		boolean built = WaterCanopy.roof(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3)));
		HeatGameTest.check(helper, built, "no roof");

		for (int x = 0; x <= 7; x++) {
			HeatGameTest.check(helper, helper.getBlockState(new BlockPos(x, 4, 3)).is(Blocks.SANDSTONE_SLAB), "a hole in the roof at " + x);
		}

		HeatGameTest.check(helper, helper.getBlockState(new BlockPos(0, 2, 3)).is(Blocks.SANDSTONE_WALL) && helper.getBlockState(new BlockPos(7, 3, 3)).is(Blocks.SANDSTONE_WALL), "no posts");
		// Taken down, it is not built again.
		helper.setBlock(new BlockPos(3, 4, 3), Blocks.AIR);
		HeatGameTest.check(helper, !WaterCanopy.roof(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 3))), "the roof is built again");

		// Water with fields all around has nothing to put posts on.
		ground(helper, Biomes.SAVANNA, Blocks.DIRT);

		for (BlockPos pos : BlockPos.betweenClosed(2, 1, 5, 4, 1, 7)) {
			helper.setBlock(pos, pos.getX() == 3 && pos.getZ() == 6 ? Blocks.WATER : Blocks.FARMLAND);
		}

		HeatGameTest.check(helper, WaterCanopy.roof(helper.getLevel(), helper.absolutePos(new BlockPos(3, 1, 6)))
			&& helper.getBlockState(new BlockPos(3, 2, 6)).is(Blocks.ACACIA_SLAB), "no lid on water between fields");
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void windDrivesFireInADrought(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		double from = config.wind.from;
		double chance = config.weather.droughtChance;
		int[] fires = new int[3];
		// Fire only spreads near players.
		ServerPlayer player = BodyGameTest.join(helper);
		BlockPos stand = helper.absolutePos(new BlockPos(1, 5, 1));
		player.snapTo(stand.getX(), stand.getY(), stand.getZ());
		config.wind.from = 270;

		try {
			for (int round = 0; round < 3; round++) {
				ground(helper, Biomes.PLAINS, Blocks.GRASS_BLOCK);
				BlockPos fire = helper.absolutePos(new BlockPos(3, 2, 3));

				for (BlockPos pos : BlockPos.betweenClosed(0, 2, 0, 7, 2, 7)) {
					helper.setBlock(pos, Blocks.SHORT_GRASS);
				}

				helper.setBlock(new BlockPos(3, 2, 3), Blocks.FIRE);
				// A dry summer, a usual one, and a dry one with the switch off.
				config.weather.droughtChance = round == 1 ? 0 : 1;
				config.weather.droughtFire = round == 2 ? 0 : 1;
				at(helper, Season.SUMMER, 7, 0, () -> {
					for (int i = 0; i < 200; i++) {
						DroughtFire.drive(level, fire, level.getRandom());
					}
				});
				int upwind = 0;

				for (BlockPos pos : BlockPos.betweenClosed(0, 2, 0, 7, 2, 7)) {
					if (helper.getBlockState(pos).is(Blocks.FIRE) && pos.getX() != 3) {
						fires[round]++;
						upwind += pos.getX() < 3 ? 1 : 0;
					}
				}

				HeatGameTest.check(helper, upwind == 0, "fire runs against the wind");
			}
		} finally {
			config.wind.from = from;
			config.weather.droughtChance = chance;
			config.weather.droughtFire = 1;
			ground(helper, Biomes.PLAINS, Blocks.DIRT);
		}

		BodyGameTest.leave(helper, player);
		HeatGameTest.log("fires the wind has lit: in a drought %d, in a usual summer %d, switched off %d", fires[0], fires[1], fires[2]);
		HeatGameTest.check(helper, fires[0] >= 3 && fires[1] == 0 && fires[2] == 0, "fire does not follow the drought");
		helper.succeed();
	}
}
