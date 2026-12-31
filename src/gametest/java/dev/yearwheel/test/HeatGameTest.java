package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.CatchUp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * The scenes of section 11 of the specification. Each has a heat field of its own with the background it asks for, so
 * minutes pass at once and the desert of the test world does not matter.
 */
public final class HeatGameTest {
	/** Snow falls all the time. */
	private static final FallHistory SNOWY = FallHistory.of(new FallHistory.Fall(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, false));
	private static final int MINUTE = 240;
	private static final BlockState FURNACE = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true);

	@GameTest(skyAccess = true, padding = 12)
	public void houseWarmsUpFromTheCeiling(GameTestHelper helper) {
		room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS);
		HeatLevel empty = heat(helper, -7);
		empty.advance(3 * MINUTE);
		check(helper, empty.offset(helper.absolutePos(new BlockPos(4, 6, 4))) == 0, "an empty house got warm");

		helper.setBlock(new BlockPos(1, 2, 4), FURNACE);
		HeatLevel heat = heat(helper, -7);
		heat.advance(3 * MINUTE);
		double floor = layer(helper, heat, 2);
		double ceiling = layer(helper, heat, 5);
		double roof = Double.MAX_VALUE;

		for (int x = 1; x <= 7; x++) {
			for (int z = 1; z <= 7; z++) {
				roof = Math.min(roof, heat.temperature(helper.absolutePos(new BlockPos(x, 6, z))));
			}
		}

		log("house: floor %.1f, ceiling %.1f, coldest roof block %.1f", floor, ceiling, roof);
		check(helper, floor >= 5 && floor <= 15, "floor " + floor);
		check(helper, ceiling >= 18 && ceiling <= 28, "ceiling " + ceiling);
		check(helper, roof > 0, "snow would stay on the roof: " + roof);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 24)
	public void copperCarriesHeatFartherThanStone(GameTestHelper helper) {
		double copper = path(helper, Blocks.COPPER_BLOCK.waxed().unaffected());
		double stone = path(helper, Blocks.STONE);
		log("path of 16 blocks: copper %.1f, stone %.1f", copper, stone);
		check(helper, copper > 3, "copper " + copper);
		check(helper, stone < 0, "stone " + stone);
		helper.succeed();
	}

	private static double path(GameTestHelper helper, Block block) {
		for (int x = 0; x <= 20; x++) {
			for (int z = 0; z <= 6; z++) {
				for (int y = 0; y <= 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
				}
			}
		}

		helper.setBlock(new BlockPos(1, 3, 3), Blocks.LAVA);

		for (int x = 2; x < 18; x++) {
			helper.setBlock(new BlockPos(x, 3, 3), block);
		}

		HeatLevel heat = heat(helper, -7);
		heat.advance(6 * MINUTE);
		double first = heat.temperature(helper.absolutePos(new BlockPos(2, 3, 3)));
		check(helper, first > 400, "the block next to lava does not glow: " + first);
		return heat.temperature(helper.absolutePos(new BlockPos(17, 3, 3)));
	}

	@GameTest(skyAccess = true, padding = 12)
	public void torchesDoNotHeatAHouse(GameTestHelper helper) {
		room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.OAK_PLANKS);

		for (int i = 0; i < 49; i++) {
			helper.setBlock(new BlockPos(1 + i % 7, 2, 1 + i / 7), Blocks.TORCH);
		}

		for (double background : new double[]{-10, 10, 28}) {
			HeatLevel heat = heat(helper, background);
			heat.advance(3 * MINUTE);
			double most = -100;

			for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 7, 5, 7)) {
				most = Math.max(most, heat.temperature(helper.absolutePos(pos)));
			}

			log("49 torches at %.0f: warmest air %.1f", background, most);
			check(helper, most <= Math.max(15, background) + 0.01, "torches heat to " + most);
			check(helper, background > 0 || Math.abs(most + 2) < 0.5, "next to a torch at -10 it is " + most);
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 16)
	public void campfireKeepsAFieldAlive(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 9, 1, 9)) {
			helper.setBlock(pos, Blocks.DIRT);
		}

		BlockPos fire = new BlockPos(0, 2, 0);
		helper.setBlock(fire, Blocks.CAMPFIRE);
		helper.setBlock(new BlockPos(1, 2, 0), Blocks.STONE);
		HeatLevel heat = heat(helper, -10);
		heat.advance(2 * MINUTE);
		log("campfire at -10: 1 block %.1f, 2 blocks %.1f, 3 blocks %.1f, 8 blocks %.1f, behind a stone %.1f",
			at(helper, heat, 0, 2, 1), at(helper, heat, 0, 2, 2), at(helper, heat, 0, 2, 3), at(helper, heat, 0, 2, 8), at(helper, heat, 2, 2, 0));
		check(helper, at(helper, heat, 0, 2, 2) > 5, "too cold to grow at 2 blocks");
		check(helper, at(helper, heat, 0, 2, 3) > 0, "too cold to live at 3 blocks");
		check(helper, at(helper, heat, 0, 2, 8) < -6, "too warm at 8 blocks");
		check(helper, at(helper, heat, 2, 2, 0) < 0, "a wall does not shade the fire");

		helper.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		HeatLevel out = heat(helper, -10);
		out.advance(MINUTE);
		check(helper, at(helper, out, 0, 2, 1) == -10, "a dead campfire gives heat");
		helper.succeed();
	}

	/** Goes through the real rules: random ticks, block changes, marks and the catch-up of a chunk. */
	@GameTest(skyAccess = true)
	public void greenhouseOutlivesTheAbsenceOfItsOwner(GameTestHelper helper) {
		helper.setBiome(Biomes.SNOWY_PLAINS);
		ServerLevel level = helper.getLevel();
		HeatLevel heat = HeatField.of(level);
		BlockPos inside = new BlockPos(4, 2, 4);
		BlockPos fire = new BlockPos(2, 2, 2);
		BlockPos outside = new BlockPos(7, 2, 7);
		room(helper, 5, 3, Blocks.GLASS, Blocks.GLASS);
		helper.setBlock(fire, Blocks.CAMPFIRE);

		for (BlockPos crop : new BlockPos[]{inside, outside}) {
			helper.setBlock(crop.below(), Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7));
		}

		heat.hold(helper.absolutePos(inside));
		heat.advance(1);
		helper.setBlock(inside, Blocks.WHEAT);
		helper.setBlock(outside, Blocks.WHEAT);
		// Planted before the heat has settled: neither may die yet.
		ticks(helper, outside, 200);
		check(helper, helper.getBlockState(outside).is(Blocks.WHEAT), "a plant died before the heat has settled");

		heat.advance(6 * MINUTE);
		log("greenhouse: %.1f inside, %.1f outside", Temperatures.at(level, helper.absolutePos(inside)), Temperatures.at(level, helper.absolutePos(outside)));
		ticks(helper, inside, 200);
		ticks(helper, outside, 200);
		check(helper, helper.getBlockState(outside).is(Blocks.SHORT_DRY_GRASS), "wheat outside is " + helper.getBlockState(outside));
		check(helper, helper.getBlockState(inside).is(Blocks.WHEAT), "wheat in the greenhouse died");

		// The player leaves and the heat is gone, a winter goes by without the chunk.
		heat.release();
		heat.advance(0);
		check(helper, HeatField.offset(level, helper.absolutePos(inside)) == 0, "heat is still there");
		ticks(helper, inside, 200);
		long winter = CalendarMath.ticksOf(Season.WINTER, 8, Yearwheel.config().calendar);
		CatchUp.run(level, level.getChunkAt(helper.absolutePos(inside)), winter, winter - 10L * CalendarMath.DAY_TICKS, SNOWY, Yearwheel.config());
		check(helper, helper.getBlockState(inside).is(Blocks.WHEAT), "wheat in the greenhouse died without its owner");

		// Back again with the fire put out: now the frost gets in.
		helper.setBlock(fire, Blocks.AIR);
		heat.hold(helper.absolutePos(inside));
		heat.advance(MINUTE);
		ticks(helper, inside, 100);
		check(helper, helper.getBlockState(inside).is(Blocks.WHEAT), "the mark was dropped before the heat has settled");
		heat.advance(5 * MINUTE);
		ticks(helper, inside, 300);
		heat.release();
		heat.advance(0);
		check(helper, helper.getBlockState(inside).is(Blocks.SHORT_DRY_GRASS), "wheat lives in a cold greenhouse");
		helper.succeed();
	}

	/** Copper from lava keeps itself bare in freezing air, also through days nobody has seen. */
	@GameTest(skyAccess = true, padding = 8)
	public void snowStaysOffAWarmFloorInTheCatchUp(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		HeatLevel heat = HeatField.of(level);
		BlockPos middle = new BlockPos(4, 2, 4);

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 12, 4, 8)) {
			boolean copper = pos.getY() == 1 && pos.getX() > 0 && pos.getZ() == 4;
			helper.setBlock(pos, pos.getY() > 1 ? Blocks.AIR : copper ? Blocks.COPPER_BLOCK.waxed().unaffected() : Blocks.DIRT);
		}

		helper.setBlock(new BlockPos(0, 1, 4), Blocks.LAVA);
		// Snow does not settle in bright light, which would hide what the heat does.
		helper.setBlock(new BlockPos(0, 2, 4), Blocks.STONE);
		heat.hold(helper.absolutePos(middle));
		heat.advance(6 * MINUTE);
		long winter = CalendarMath.ticksOf(Season.WINTER, 8, Yearwheel.config().calendar);
		Set<LevelChunk> chunks = new HashSet<>();
		BlockPos.betweenClosed(0, 1, 0, 12, 1, 8).forEach(pos -> chunks.add(level.getChunkAt(helper.absolutePos(pos))));
		chunks.forEach(chunk -> CatchUp.run(level, chunk, winter, winter - 6L * CalendarMath.DAY_TICKS, SNOWY, Yearwheel.config()));
		List<BlockPos> warm = new ArrayList<>();

		for (BlockPos above : BlockPos.betweenClosed(1, 2, 0, 12, 2, 8)) {
			double air = CatchUp.mean(level, helper.absolutePos(above), winter, Yearwheel.config());
			double floor = air - HeatField.offset(level, helper.absolutePos(above)) + HeatField.offset(level, helper.absolutePos(above.below()));

			if (air < -1 && floor > 3) {
				warm.add(above.immutable());
				check(helper, !helper.getBlockState(above).is(Blocks.SNOW), "snow on a floor of " + floor + " in air of " + air);
			}
		}

		check(helper, !warm.isEmpty(), "no floor is warm under freezing air");
		// The same days without the heat: now it lies there.
		heat.release();
		heat.advance(0);
		chunks.forEach(chunk -> CatchUp.run(level, chunk, winter, winter - 6L * CalendarMath.DAY_TICKS, SNOWY, Yearwheel.config()));
		long covered = warm.stream().filter(pos -> helper.getBlockState(pos).is(Blocks.SNOW)).count();
		log("catch-up: %d warm blocks bare, snow on %d of them without the heat", warm.size(), covered);
		check(helper, covered > warm.size() / 2, "snow on only " + covered + " of " + warm.size() + " cold blocks");
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 16)
	public void blockChangesReachTheField(GameTestHelper helper) {
		HeatLevel heat = HeatField.of(helper.getLevel());
		BlockPos corner = helper.absolutePos(new BlockPos(4, 4, 4));
		room(helper, 7, 4, Blocks.STONE, Blocks.STONE);
		heat.hold(corner);
		heat.advance(1);
		helper.setBlock(new BlockPos(1, 2, 4), Blocks.LAVA);
		heat.advance(2 * MINUTE);
		double warm = heat.offset(corner);
		helper.setBlock(new BlockPos(1, 2, 4), Blocks.AIR);

		for (BlockPos pos : BlockPos.betweenClosed(1, 6, 1, 7, 6, 7)) {
			helper.setBlock(pos, Blocks.AIR);
		}

		heat.advance(MINUTE);
		double cold = heat.offset(corner);
		heat.release();
		heat.advance(0);
		log("room with lava %.1f above the background, a minute after losing lava and roof %.1f", warm, cold);
		check(helper, warm > 10, "lava does not warm the room: " + warm);
		check(helper, cold < 1, "the room stays warm without a roof: " + cold);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 12)
	public void sandAtLavaTurnsToGlass(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 6, 2, 6)) {
			helper.setBlock(pos, Blocks.SANDSTONE);
		}

		helper.setBlock(new BlockPos(3, 2, 3), Blocks.LAVA);
		helper.setBlock(new BlockPos(2, 2, 3), Blocks.SAND);
		helper.setBlock(new BlockPos(1, 2, 3), Blocks.SAND);
		YearwheelConfig config = ConfigIO.parse(ConfigIO.toJson(Yearwheel.config()));
		config.heat.sandToGlassSeconds = 1;
		HeatLevel heat = new HeatLevel(helper.getLevel(), config.heat, pos -> 20);
		heat.hold(helper.absolutePos(new BlockPos(3, 2, 3)));

		for (int i = 0; i < 200; i++) {
			heat.tick();
		}

		helper.assertBlockPresent(Blocks.GLASS, new BlockPos(2, 2, 3));
		helper.assertBlockPresent(Blocks.SAND, new BlockPos(1, 2, 3));
		helper.succeed();
	}

	/** A lake of lava and a base with ten furnaces, ticked like a server does it. */
	@GameTest(skyAccess = true, padding = 40)
	public void loadStaysInTheBudget(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 31, 3, 31)) {
			boolean rim = pos.getX() == 0 || pos.getZ() == 0 || pos.getX() == 31 || pos.getZ() == 31 || pos.getY() == 1;
			helper.getLevel().setBlock(helper.absolutePos(pos), (rim ? Blocks.STONE : Blocks.LAVA).defaultBlockState(), Block.UPDATE_CLIENTS);
		}

		for (int i = 0; i < 10; i++) {
			helper.setBlock(new BlockPos(3 * i, 4, 0), FURNACE);
		}

		HeatLevel heat = heat(helper, 30);
		double total = 0;
		double worst = 0;
		int ticks = 3000;

		for (int i = 0; i < ticks; i++) {
			long start = System.nanoTime();
			heat.tick();
			double ms = (System.nanoTime() - start) / 1e6;
			total += ms;
			worst = Math.max(worst, ms);
		}

		HeatLevel.Load load = heat.load();
		log("load: %d sections, %d warm, average %.2f ms, worst %.2f ms, thinning %d", load.sections(), load.warm(), total / ticks, worst, load.thinning());
		check(helper, load.warm() > 10, "nothing to measure");
		check(helper, total / ticks < 2, "average tick " + total / ticks);
		helper.succeed();
	}

	static HeatLevel heat(GameTestHelper helper, double background) {
		HeatLevel heat = new HeatLevel(helper.getLevel(), Yearwheel.config().heat, pos -> background);
		heat.hold(helper.absolutePos(new BlockPos(4, 3, 4)));
		return heat;
	}

	/** A closed room on the floor at height 1; the inside starts at 1, 2, 1. */
	static void room(GameTestHelper helper, int side, int height, Block walls, Block roof) {
		// The barriers around a test insulate like glass.
		for (BlockPos pos : BlockPos.betweenClosed(-1, -1, -1, side + 2, height + 3, side + 2)) {
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : Blocks.AIR);
		}

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, side + 1, height + 2, side + 1)) {
			boolean wall = pos.getX() == 0 || pos.getZ() == 0 || pos.getX() == side + 1 || pos.getZ() == side + 1;
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : pos.getY() == height + 2 ? roof : wall ? walls : Blocks.AIR);
		}
	}

	private static double layer(GameTestHelper helper, HeatLevel heat, int y) {
		double sum = 0;
		int count = 0;

		for (int x = 1; x <= 7; x++) {
			for (int z = 1; z <= 7; z++) {
				if (helper.getBlockState(new BlockPos(x, y, z)).isAir()) {
					sum += at(helper, heat, x, y, z);
					count++;
				}
			}
		}

		return sum / count;
	}

	private static double at(GameTestHelper helper, HeatLevel heat, int x, int y, int z) {
		return heat.temperature(helper.absolutePos(new BlockPos(x, y, z)));
	}

	private static void ticks(GameTestHelper helper, BlockPos crop, int count) {
		for (int i = 0; i < count && helper.getBlockState(crop).getBlock() instanceof CropBlock; i++) {
			helper.randomTick(crop);
		}
	}

	static void log(String format, Object... values) {
		System.out.println("[yearwheel-test] " + String.format(Locale.ROOT, format, values));
	}

	static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}
