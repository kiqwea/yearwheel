package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.nature.CatchUp;
import dev.yearwheel.nature.ChunkRecords;
import dev.yearwheel.nature.Growth;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.SeasonIce;
import dev.yearwheel.nature.SeasonSnow;
import dev.yearwheel.nature.WildPlants;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * Snow, ice and plants of stage 3. The test world is a desert at a random place, so temperatures are given by the test,
 * or the biome of the test is changed.
 */
public final class NatureGameTest {
	/** Snow falls all the time. */
	private static final FallHistory SNOWY = FallHistory.of(new FallHistory.Fall(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, false));
	private static final int SIZE = 8;

	@GameTest(skyAccess = true)
	public void snowMeltsWithoutWater(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		BlockPos snow = new BlockPos(3, 2, 3);
		helper.setBlock(snow, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5));

		// Through the game's own random tick: the desert is warm all year.
		for (int i = 0; i < 300; i++) {
			helper.randomTick(snow);
		}

		check(helper, !helper.getBlockState(snow.below()).isAir(), "floor is gone");
		check(helper, helper.getBlockState(snow).isAir(), "snow did not melt: " + helper.getBlockState(snow));
		check(helper, count(helper, Blocks.WATER) == 0, "melting left water");
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void snowPilesHigherOnARoof(GameTestHelper helper) {
		floor(helper, Blocks.STONE);
		YearwheelConfig config = Yearwheel.config();
		BlockPos ground = new BlockPos(2, 2, 2);
		BlockPos roof = new BlockPos(5, 6, 5);
		// The test floor floats, which would make it a roof: give the ground column something under it.
		for (int y = -3; y <= 0; y++) {
			helper.setBlock(new BlockPos(2, y, 2), Blocks.STONE);
		}

		helper.setBlock(roof.below(), Blocks.OAK_PLANKS);
		SeasonSnow.add(helper.getLevel(), helper.absolutePos(ground), 20, config);
		SeasonSnow.add(helper.getLevel(), helper.absolutePos(roof), 20, config);
		check(helper, layers(helper, ground) == config.snow.maxGroundLayers, "ground holds " + layers(helper, ground));
		check(helper, layers(helper, roof) == config.snow.maxRoofLayers, "roof holds " + layers(helper, roof));
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void deepSnowKeepsTheGrass(GameTestHelper helper) {
		helper.setBiome(Biomes.SNOWY_PLAINS);
		floor(helper, Blocks.GRASS_BLOCK);
		BlockPos grass = new BlockPos(3, 1, 3);
		helper.setBlock(grass.above(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5));

		for (int i = 0; i < 100; i++) {
			helper.randomTick(grass);
		}

		helper.assertBlockPresent(Blocks.GRASS_BLOCK, grass);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void fieldsAndBuildingsSurviveTheRecords(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		BlockPos soil = new BlockPos(2, 1, 2);
		BlockPos flower = new BlockPos(5, 2, 5);
		helper.setBlock(soil, Blocks.FARMLAND);
		BlockPos field = helper.absolutePos(soil.above());
		ChunkRecords.putPlant(helper.getLevel().getChunkAt(field),
			new ChunkRecords.Plant(ChunkRecords.pack(field), Blocks.WHEAT.defaultBlockState(), ChunkRecords.Kind.FIELD));

		for (int i = 0; i < 100; i++) {
			helper.randomTick(soil);
		}

		helper.assertBlockPresent(Blocks.FARMLAND, soil);

		// A flower fades in midwinter, then a player builds on the spot and takes the block away again.
		helper.setBlock(flower, Blocks.POPPY);
		wild(helper, ticks(Season.WINTER, 6), -12);
		helper.setBlock(flower, Blocks.OAK_PLANKS);
		helper.setBlock(flower, Blocks.AIR);
		wild(helper, ticks(Season.SUMMER, 1), 20);
		helper.assertBlockPresent(Blocks.AIR, flower);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void iceOfTheSeasonsThaws(GameTestHelper helper) {
		pool(helper);
		YearwheelConfig config = Yearwheel.config();
		BlockPos seasonal = new BlockPos(1, 2, 1);
		BlockPos at = helper.absolutePos(seasonal);
		check(helper, SeasonIce.canFreeze(helper.getLevel(), at, config), "water at the shore cannot freeze");
		SeasonIce.freeze(helper.getLevel(), helper.getLevel().getChunkAt(at), at, ticks(Season.WINTER, 6), 3, config);

		RandomSource random = RandomSource.create(1);

		for (int i = 0; i < 50; i++) {
			SeasonIce.tick(helper.getLevel(), at, 8, ticks(Season.SPRING, 2), random, config);
		}

		helper.assertBlockPresent(Blocks.WATER, seasonal);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void magmaKeepsAHoleOpen(GameTestHelper helper) {
		pool(helper);
		helper.setBlock(new BlockPos(1, 1, 1), Blocks.MAGMA_BLOCK);
		YearwheelConfig config = Yearwheel.config();
		check(helper, !SeasonIce.canFreeze(helper.getLevel(), helper.absolutePos(new BlockPos(1, 2, 2)), config), "froze next to magma");
		check(helper, SeasonIce.canFreeze(helper.getLevel(), helper.absolutePos(new BlockPos(6, 2, 6)), config), "far from magma should freeze");
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void thinIceBreaksIntoWater(GameTestHelper helper) {
		pool(helper);
		YearwheelConfig config = ConfigIO.parse(ConfigIO.toJson(Yearwheel.config()));
		config.ice.thinFromShore = 1;
		BlockPos middle = new BlockPos(3, 2, 3);
		BlockPos at = helper.absolutePos(middle);
		SeasonIce.freeze(helper.getLevel(), helper.getLevel().getChunkAt(at), at, ticks(Season.WINTER, 1), 0, config);
		helper.assertBlockPresent(Blocks.BRITTLE_ICE, middle);
		// What a walking player ends with: the block gives way, which vanilla would turn to air.
		check(helper, SeasonIce.breakThin(helper.getLevel(), at, helper.getBlockState(middle)), "ice is not seasonal");
		helper.assertBlockPresent(Blocks.WATER, middle);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void frostTakesCropsAndTheGameFreezesWater(GameTestHelper helper) {
		helper.setBiome(Biomes.SNOWY_PLAINS);
		floor(helper, Blocks.FARMLAND);
		BlockPos crop = new BlockPos(2, 2, 2);
		BlockPos ripe = new BlockPos(4, 2, 2);
		helper.setBlock(crop, Blocks.WHEAT);
		helper.setBlock(ripe, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
		check(helper, helper.getBlockState(ripe).isRandomlyTicking(), "ripe wheat gets no random ticks");
		check(helper, !Growth.boneMealWorks(helper.getLevel(), helper.absolutePos(crop), helper.getBlockState(crop)), "bone meal works in frost");

		for (int i = 0; i < 200; i++) {
			helper.randomTick(crop);
			helper.randomTick(ripe);
		}

		helper.assertBlockPresent(Blocks.SHORT_DRY_GRASS, crop);
		helper.assertBlockPresent(Blocks.SHORT_DRY_GRASS, ripe);

		BlockPos water = new BlockPos(6, 1, 6);
		helper.setBlock(water, Blocks.WATER);
		// Light keeps water open: a fire of another test must not shine in here.
		int light = helper.getLevel().getBrightness(net.minecraft.world.level.LightLayer.BLOCK, helper.absolutePos(water));
		check(helper, light < 10, "block light of " + light);
		helper.tickPrecipitation(water);
		helper.assertBlockPresent(Blocks.ICE, water);
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void grassAndFlowersComeBack(GameTestHelper helper) {
		floor(helper, Blocks.GRASS_BLOCK);
		int grass = 0;

		for (int x = 0; x < SIZE; x++) {
			helper.setBlock(new BlockPos(x, 2, 0), Blocks.SHORT_GRASS);
			helper.setBlock(new BlockPos(x, 2, 2), Blocks.POPPY);
			helper.setBlock(new BlockPos(x, 2, 4), Blocks.TALL_GRASS);
			helper.setBlock(new BlockPos(x, 3, 4), Blocks.TALL_GRASS.defaultBlockState()
				.setValue(net.minecraft.world.level.block.DoublePlantBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
			grass++;
		}

		wild(helper, ticks(Season.WINTER, 6), -12);
		check(helper, count(helper, Blocks.SHORT_GRASS) == 0 && count(helper, Blocks.TALL_GRASS) == 0, "grass survived midwinter");
		check(helper, count(helper, Blocks.POPPY) == 0, "poppies survived midwinter");
		int dry = count(helper, Blocks.SHORT_DRY_GRASS) + count(helper, Blocks.TALL_DRY_GRASS);
		check(helper, dry > 0 && dry < grass * 2, "expected part of the dry grass to vanish, " + dry + " left");

		// A player pulls one tuft out: it is gone for good.
		BlockPos pulled = find(helper, Blocks.SHORT_DRY_GRASS, Blocks.TALL_DRY_GRASS);
		boolean wasTall = helper.getBlockState(pulled).is(Blocks.TALL_DRY_GRASS);
		helper.setBlock(pulled, Blocks.AIR);
		wild(helper, ticks(Season.SUMMER, 1), 20);
		check(helper, count(helper, Blocks.POPPY) == SIZE, "poppies back: " + count(helper, Blocks.POPPY));
		int shortGrass = count(helper, Blocks.SHORT_GRASS);
		int tallGrass = count(helper, Blocks.TALL_GRASS) / 2;
		check(helper, shortGrass == SIZE - (wasTall ? 0 : 1) && tallGrass == SIZE - (wasTall ? 1 : 0),
			"grass back: " + shortGrass + " short, " + tallGrass + " tall");
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void snowUnderATreeMeltsInTheCatchUp(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		BlockPos ground = new BlockPos(3, 2, 3);
		helper.setBlock(ground.below(), Blocks.GRASS_BLOCK);
		helper.setBlock(ground, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
		helper.setBlock(ground.above(3), Blocks.OAK_LEAVES);
		LevelChunk chunk = helper.getLevel().getChunkAt(helper.absolutePos(ground));
		CatchUp.run(helper.getLevel(), chunk, ticks(Season.SUMMER, 6), ticks(Season.SPRING, 6), SNOWY, Yearwheel.config());
		check(helper, layers(helper, ground) == 0, "snow under a tree in summer: " + layers(helper, ground));
		helper.succeed();
	}

	@GameTest(skyAccess = true)
	public void aChunkCatchesUpWithAWinterAndRestores(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		floor(helper, Blocks.STONE);
		BlockPos soil = new BlockPos(1, 1, 6);
		BlockPos crop = soil.above();
		helper.setBlock(soil, Blocks.FARMLAND);
		helper.setBlock(crop, Blocks.WHEAT);
		BlockPos water = new BlockPos(4, 1, 4);
		helper.setBlock(water, Blocks.WATER);
		BlockPos open = new BlockPos(6, 2, 1);
		BlockPos at = helper.absolutePos(water);
		LevelChunk chunk = helper.getLevel().getChunkAt(at);
		YearwheelConfig config = Yearwheel.config();
		long winter = ticks(Season.WINTER, 8);
		CatchUp.run(helper.getLevel(), chunk, winter, ticks(Season.AUTUMN, 6), SNOWY, config);
		helper.assertBlockPresent(Blocks.ICE, water);
		check(helper, ChunkRecords.ice(chunk, ChunkRecords.pack(at)) != null, "the ice is not recorded");

		if (helper.getLevel().getChunkAt(helper.absolutePos(crop)) == chunk) {
			helper.assertBlockPresent(Blocks.SHORT_DRY_GRASS, crop);
		}

		if (helper.getLevel().getChunkAt(helper.absolutePos(open)) == chunk) {
			check(helper, helper.getBlockState(open).is(Blocks.SNOW), "no snow after a winter away: " + helper.getBlockState(open));
		}

		CatchUp.run(helper.getLevel(), chunk, ticks(Season.SUMMER, 6) + CalendarMath.yearTicks(config.calendar), winter, SNOWY, config);
		helper.assertBlockPresent(Blocks.WATER, water);
		check(helper, count(helper, Blocks.SNOW) == 0 || helper.getLevel().getChunkAt(helper.absolutePos(open)) != chunk, "snow stayed into summer");

		CatchUp.run(helper.getLevel(), chunk, winter, -1, SNOWY, config);
		check(helper, NatureService.restore(helper.getLevel(), chunk) > 0, "nothing to restore");
		helper.assertBlockPresent(Blocks.WATER, water);
		helper.succeed();
	}

	/** Snow comes from snowfalls alone: frost under a clear sky brings none, however long a chunk was away. */
	@GameTest(skyAccess = true)
	public void aChunkCatchesUpWithSnowfallsOnly(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		floor(helper, Blocks.STONE);
		LevelChunk chunk = helper.getLevel().getChunkAt(helper.absolutePos(new BlockPos(4, 1, 4)));
		YearwheelConfig config = Yearwheel.config();
		long winter = ticks(Season.WINTER, 9);
		long before = winter - 5L * CalendarMath.DAY_TICKS;

		CatchUp.run(helper.getLevel(), chunk, winter, before, FallHistory.of(), config);
		check(helper, most(helper, chunk) == 0, "snow after five clear days of frost: " + most(helper, chunk));

		// Rain long ago and a snowfall that has not come yet do not count either.
		CatchUp.run(helper.getLevel(), chunk, winter, before, FallHistory.of(new FallHistory.Fall(before - 9000, before, false),
			new FallHistory.Fall(winter, winter + 9000, false)), config);
		check(helper, most(helper, chunk) == 0, "snow from other days: " + most(helper, chunk));

		// The chunk was there for this one, only no player was close.
		FallHistory halfADay = FallHistory.of(new FallHistory.Fall(winter - 18000, winter - 6000, false));
		chunk.setAttached(ChunkRecords.SNOWED, winter - 6000);
		CatchUp.run(helper.getLevel(), chunk, winter, before, halfADay, config);
		check(helper, most(helper, chunk) == 0, "the snow of one fall twice: " + most(helper, chunk));
		chunk.removeAttached(ChunkRecords.SNOWED);

		CatchUp.run(helper.getLevel(), chunk, winter, before, halfADay, config);
		int layers = (int) Math.round(12000 / 20 / config.snow.secondsPerLayer);
		check(helper, Math.abs(most(helper, chunk) - layers) <= 1, "half a day of snowfall left " + most(helper, chunk) + " layers, expected about " + layers);
		helper.succeed();
	}

	/** Deepest snow on the floor of the test, in the chunk that has caught up. */
	private static int most(GameTestHelper helper, LevelChunk chunk) {
		int most = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, 2, 0, SIZE - 1, 2, SIZE - 1)) {
			most = helper.getLevel().getChunkAt(helper.absolutePos(pos)) == chunk ? Math.max(most, layers(helper, pos)) : most;
		}

		return most;
	}

	private static void wild(GameTestHelper helper, long ticks, double mean) {
		BlockPos from = helper.absolutePos(BlockPos.ZERO);
		BlockPos to = helper.absolutePos(new BlockPos(SIZE - 1, 0, SIZE - 1));

		for (int x = Math.min(from.getX(), to.getX()) >> 4; x <= Math.max(from.getX(), to.getX()) >> 4; x++) {
			for (int z = Math.min(from.getZ(), to.getZ()) >> 4; z <= Math.max(from.getZ(), to.getZ()) >> 4; z++) {
				// Only the plants of this test: neighbours are not ours to freeze.
				WildPlants.update(helper.getLevel(), helper.getLevel().getChunk(x, z), ticks, pos -> mean, Yearwheel.config());
			}
		}
	}

	private static long ticks(Season season, int day) {
		return CalendarMath.ticksOf(season, day, Yearwheel.config().calendar);
	}

	private static void floor(GameTestHelper helper, Block block) {
		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				helper.setBlock(new BlockPos(x, 1, z), block);
			}
		}
	}

	/** Water two blocks above the structure floor, walled in by stone. */
	private static void pool(GameTestHelper helper) {
		floor(helper, Blocks.STONE);

		for (int x = 0; x < SIZE; x++) {
			for (int z = 0; z < SIZE; z++) {
				boolean wall = x == 0 || z == 0 || x == SIZE - 1 || z == SIZE - 1;
				helper.setBlock(new BlockPos(x, 2, z), wall ? Blocks.STONE : Blocks.WATER);
			}
		}
	}

	private static int count(GameTestHelper helper, Block block) {
		int count = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, SIZE - 1, 7, SIZE - 1)) {
			count += helper.getBlockState(pos).is(block) ? 1 : 0;
		}

		return count;
	}

	private static BlockPos find(GameTestHelper helper, Block... blocks) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 2, 0, SIZE - 1, 2, SIZE - 1)) {
			if (List.of(blocks).contains(helper.getBlockState(pos).getBlock())) {
				return pos.immutable();
			}
		}

		throw new IllegalStateException("nothing found");
	}

	private static int layers(GameTestHelper helper, BlockPos pos) {
		return helper.getBlockState(pos).is(Blocks.SNOW) ? helper.getBlockState(pos).getValue(SnowLayerBlock.LAYERS) : 0;
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}
