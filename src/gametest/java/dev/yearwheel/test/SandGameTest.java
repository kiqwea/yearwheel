package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.DuneModel;
import dev.yearwheel.nature.SandDrifts;
import dev.yearwheel.nature.StormDrifts;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Dunes that keep away from houses and leave the land as it was, and sand in front of walls. */
public final class SandGameTest {
	private static final int LOW = -8;
	private static final int HIGH = 15;

	private static void desert(GameTestHelper helper) {
		helper.setBiome(Biomes.DESERT);

		for (BlockPos pos : BlockPos.betweenClosed(LOW, -4, LOW, HIGH, 8, HIGH)) {
			helper.setBlock(pos, pos.getY() < 1 ? Blocks.SANDSTONE : pos.getY() == 1 ? Blocks.SAND : Blocks.AIR);
		}
	}

	private static Map<BlockPos, BlockState> snapshot(GameTestHelper helper) {
		Map<BlockPos, BlockState> blocks = new HashMap<>();

		for (BlockPos pos : BlockPos.betweenClosed(LOW, -4, LOW, HIGH, 8, HIGH)) {
			blocks.put(pos.immutable(), helper.getBlockState(pos));
		}

		return blocks;
	}

	private static void eachChunk(GameTestHelper helper, java.util.function.Consumer<LevelChunk> action) {
		BlockPos from = helper.absolutePos(new BlockPos(LOW, 2, LOW));
		BlockPos to = helper.absolutePos(new BlockPos(HIGH, 2, HIGH));

		for (int x = Math.min(from.getX(), to.getX()) >> 4; x <= Math.max(from.getX(), to.getX()) >> 4; x++) {
			for (int z = Math.min(from.getZ(), to.getZ()) >> 4; z <= Math.max(from.getZ(), to.getZ()) >> 4; z++) {
				action.accept(helper.getLevel().getChunk(x, z));
			}
		}
	}

	@GameTest(skyAccess = true, padding = 8)
	public void dunesComeAndGo(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		int salt = SeasonService.windSalt(level.getServer());
		BlockPos middle = helper.absolutePos(new BlockPos(3, 2, 3));
		long ticks = 0;

		// A day with a high dune right here.
		while (DuneModel.layers(middle.getX(), middle.getZ(), ticks, salt, config) < 20 && ticks < 40_000_000) {
			ticks += 6000;
		}

		long day = ticks;
		desert(helper);
		Map<BlockPos, BlockState> before = snapshot(helper);
		boolean dunes = config.sand.dunes;
		config.sand.dunes = true;

		try {
			long start = System.nanoTime();
			eachChunk(helper, chunk -> SandDrifts.dunes(level, chunk, day, 100, config));
			double ms = (System.nanoTime() - start) / 1e6;
			int high = SandDrifts.depth(level, middle);
			HeatGameTest.log("dune of %d layers in the open, built in %.1f ms", high, ms);
			HeatGameTest.check(helper, high >= 12, "no dune: " + high);

			// A path through the dune: after a night of sleep it is passable, with the sand switched off nothing is left.
			SandDrifts.set(level, middle, 0, dev.yearwheel.ModBlocks.BLOWN_SAND);
			eachChunk(helper, chunk -> SandDrifts.dunes(level, chunk, day, 4, config));
			HeatGameTest.check(helper, SandDrifts.depth(level, middle) == 4, "one night buries a path under " + SandDrifts.depth(level, middle) + " layers");
			config.sand.enabled = false;
			eachChunk(helper, chunk -> SandDrifts.dunes(level, chunk, day, 0, config));
			config.sand.enabled = true;
			HeatGameTest.check(helper, snapshot(helper).equals(before), "blown sand stays when it is switched off");
			eachChunk(helper, chunk -> SandDrifts.dunes(level, chunk, day, 100, config));

			// Nothing was replaced, and all of it goes away again.
			eachChunk(helper, chunk -> SandDrifts.clear(level, chunk));
			HeatGameTest.check(helper, snapshot(helper).equals(before), "the land is not what it was before the dune");

			// A torch, a chest and a cabin: nothing of it gets buried.
			helper.setBlock(new BlockPos(3, 2, 3), Blocks.TORCH);

			for (int x = 8; x <= 11; x++) {
				for (int y = 2; y < 5; y++) {
					helper.setBlock(new BlockPos(x, y, 9), Blocks.SANDSTONE);
				}
			}

			eachChunk(helper, chunk -> SandDrifts.dunes(level, chunk, day, 100, config));

			for (int way = 1; way <= 4; way++) {
				int torch = SandDrifts.depth(level, helper.absolutePos(new BlockPos(3 - way, 2, 3)));
				int wall = SandDrifts.depth(level, helper.absolutePos(new BlockPos(9, 2, 9 - way)));
				HeatGameTest.check(helper, torch == 0 && wall == 0, "a dune " + way + " blocks from a torch or a wall: " + torch + ", " + wall);
			}

			eachChunk(helper, chunk -> SandDrifts.clear(level, chunk));
		} finally {
			config.sand.dunes = dunes;
			config.sand.enabled = true;
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void windHeapsSandAgainstWalls(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		desert(helper);

		for (int x = 0; x <= 6; x++) {
			for (int y = 2; y < 5; y++) {
				helper.setBlock(new BlockPos(x, y, 3), Blocks.SANDSTONE);
			}
		}

		BlockPos before = helper.absolutePos(new BlockPos(3, 2, 2));
		BlockPos behind = helper.absolutePos(new BlockPos(3, 2, 4));
		Wind north = Wind.from(0, 1);
		HeatGameTest.log("sand in front of a wall: %d %d %d layers, in the worst storm %d, behind it %d", SandDrifts.heap(level, before, north, 0, config),
			SandDrifts.heap(level, before.north(), north, 0, config), SandDrifts.heap(level, before.north(2), north, 0, config),
			SandDrifts.heap(level, before, north, 1, config), SandDrifts.heap(level, behind, north, 0, config));
		double from = config.wind.from;
		config.wind.from = 0;
		double rains = config.weather.dryLandRain;
		config.weather.dryLandRain = 0;
		config.weather.severeStorms = false;

		try {
			HomeGameTest.inABlizzard(helper, () -> {
				eachChunk(helper, chunk -> storm(level, chunk, config));
				HeatGameTest.check(helper, Winds.sandstorm(level, before) == 1, "a storm in the desert raises no sand");
				HeatGameTest.check(helper, SandDrifts.depth(level, before) == config.sand.heapLayers && SandDrifts.depth(level, behind) == 0,
					"heaps of " + SandDrifts.depth(level, before) + " and " + SandDrifts.depth(level, behind));
				config.wind.from = 180;
				eachChunk(helper, chunk -> storm(level, chunk, config));
				HeatGameTest.check(helper, SandDrifts.depth(level, behind) == config.sand.heapLayers, "the wind has turned and the sand has not: " + SandDrifts.depth(level, behind));
			});

			// In fair weather it goes again, little by little. The world may just have a storm of its own.
			float thunder = level.getThunderLevel(1);
			float rain = level.getRainLevel(1);
			level.setThunderLevel(0);
			level.setRainLevel(0);
			eachChunk(helper, chunk -> StormDrifts.visit(level, chunk, 30, config));
			level.setRainLevel(rain);
			level.setThunderLevel(thunder);
			int later = SandDrifts.depth(level, behind);
			HeatGameTest.check(helper, later == config.sand.heapLayers - 3, "half an hour after the storm " + later + " layers");
		} finally {
			config.wind.from = from;
			config.weather.dryLandRain = rains;
			config.weather.severeStorms = true;
		}

		eachChunk(helper, chunk -> SandDrifts.clear(level, chunk));
		helper.succeed();
	}

	/** Some ten minutes of storm. */
	private static void storm(ServerLevel level, LevelChunk chunk, YearwheelConfig config) {
		for (int i = 0; i < 70; i++) {
			StormDrifts.visit(level, chunk, 169 / 1200.0, config);
		}
	}

	/** A step in the ground, a post, a rock, a fence and a door: wherever the wind is stopped there is sand. */
	@GameTest(skyAccess = true, padding = 8)
	public void aSandstormChangesTheLand(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		desert(helper);

		for (int x = LOW; x <= HIGH; x++) {
			for (int z = 8; z <= HIGH; z++) {
				helper.setBlock(new BlockPos(x, 2, z), Blocks.SAND);
			}
		}

		helper.setBlock(new BlockPos(-4, 2, 0), Blocks.CACTUS);
		helper.setBlock(new BlockPos(-4, 3, 0), Blocks.CACTUS);
		helper.setBlock(new BlockPos(1, 2, 0), Blocks.SANDSTONE);

		for (int x = 5; x <= 11; x++) {
			helper.setBlock(new BlockPos(x, 2, 0), Blocks.OAK_FENCE);
			helper.setBlock(new BlockPos(x, 2, 4), Blocks.SANDSTONE);
			helper.setBlock(new BlockPos(x, 3, 4), Blocks.SANDSTONE);
		}

		helper.setBlock(new BlockPos(8, 2, 4), Blocks.OAK_DOOR);
		double from = config.wind.from;
		double rains = config.weather.dryLandRain;
		config.wind.from = 0;
		config.weather.dryLandRain = 0;
		config.weather.severeStorms = false;

		try {
			HomeGameTest.inABlizzard(helper, () -> {
				long start = System.nanoTime();
				int[] visits = new int[1];
				eachChunk(helper, chunk -> {
					storm(level, chunk, config);
					visits[0] += 70;
				});
				double visit = (System.nanoTime() - start) / 1e6 / visits[0];
				int step = depth(helper, 2, 2, 7);
				int cactus = depth(helper, -4, 2, -1);
				int rock = depth(helper, 1, 2, -1);
				int fence = depth(helper, 8, 2, -1);
				int door = depth(helper, 8, 2, 3);
				int streaks = 0;
				int columns = 0;

				for (int x = LOW; x <= HIGH; x++) {
					for (int z = 9; z <= HIGH; z++) {
						streaks += depth(helper, x, 3, z) > 0 ? 1 : 0;
						columns++;
					}
				}

				HeatGameTest.log("a sandstorm leaves %d layers at a step, %d at a cactus, %d at a rock, %d at a fence, %d at a door, streaks on %d of %d columns, %.3f ms a visit",
					step, cactus, rock, fence, door, streaks, columns, visit);
				HeatGameTest.check(helper, step == 8 && cactus >= 4 && rock == 4 && fence == 8 && door == 0, "no sand where the wind is stopped");
				HeatGameTest.check(helper, helper.getBlockState(new BlockPos(-4, 2, 0)).is(Blocks.CACTUS), "the sand has broken a cactus");
				HeatGameTest.check(helper, SandDrifts.heap(level, helper.absolutePos(new BlockPos(8, 2, -1)), Wind.from(0, 1), 1, config) > 12, "the worst storm does not bury a fence");
				start = System.nanoTime();
				eachChunk(helper, chunk -> storm(level, chunk, config));
				HeatGameTest.log("when everything lies: %.3f ms a visit", (System.nanoTime() - start) / 1e6 / visits[0]);
			});
		} finally {
			config.wind.from = from;
			config.weather.dryLandRain = rains;
			config.weather.severeStorms = true;
		}

		eachChunk(helper, chunk -> SandDrifts.clear(level, chunk));
		helper.succeed();
	}

	private static int depth(GameTestHelper helper, int x, int y, int z) {
		return SandDrifts.depth(helper.getLevel(), helper.absolutePos(new BlockPos(x, y, z)));
	}
}
