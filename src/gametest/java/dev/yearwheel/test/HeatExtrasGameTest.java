package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.heat.HeatLevel;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/** What the heat does beyond section 5 of the specification: green copper, pools, hot springs, draughts, frost, burns. */
public final class HeatExtrasGameTest {
	/** A portal warms the room it stands in and melts the snow in front of it, but not the whole yard. */
	@GameTest(skyAccess = true, padding = 16)
	public void aPortalLetsHeatThrough(GameTestHelper helper) {
		HeatGameTest.room(helper, 5, 4, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
		portal(helper, 1, 1);
		HeatLevel heat = HeatGameTest.heat(helper, -7);
		long start = System.nanoTime();
		heat.advance(1200);
		double ms = (System.nanoTime() - start) / 1e6 / 1200;
		double room = heat.temperature(helper.absolutePos(new BlockPos(4, 3, 4)));
		HeatGameTest.log("portal in a room 5x5 at -7: %.1f degrees after 5 minutes, %.3f ms a step", room, ms);
		HeatGameTest.check(helper, room > 10 && room < 30, "a portal makes it " + room);

		for (BlockPos pos : BlockPos.betweenClosed(-8, 2, -8, 15, 9, 15)) {
			helper.setBlock(pos, Blocks.AIR);
		}

		portal(helper, 2, 3);
		HeatLevel open = HeatGameTest.heat(helper, -7);
		open.advance(1200);
		StringBuilder degrees = new StringBuilder();
		int melts = 0;

		for (int way = 1; way <= 8; way++) {
			double air = open.temperature(helper.absolutePos(new BlockPos(3, 2, 3 + way)));
			degrees.append(String.format(java.util.Locale.ROOT, " %.1f", air));
			melts = air > 0 ? way : melts;
		}

		HeatGameTest.log("in front of a portal in the open at -7, block by block:%s", degrees);
		HeatGameTest.check(helper, melts >= 1 && melts <= 4, "snow melts for " + melts + " blocks");
		helper.succeed();
	}

	/** A frame along x with the opening of 2x3 inside. */
	private static void portal(GameTestHelper helper, int x, int z) {
		for (int across = 0; across < 4; across++) {
			for (int up = 1; up < 6; up++) {
				boolean frame = across == 0 || across == 3 || up == 1 || up == 5;

				if (frame) {
					helper.setBlock(new BlockPos(x + across, up, z), Blocks.OBSIDIAN);
				}
			}
		}

		for (int across = 1; across < 3; across++) {
			for (int up = 2; up < 5; up++) {
				helper.setBlock(new BlockPos(x + across, up, z), Blocks.NETHER_PORTAL);
			}
		}
	}

	/** Lava of the Nether warms the air it can reach, for the number at a place and for the numbers of a whole box alike. */
	@GameTest
	public void lavaOfTheNetherStopsAtWalls(GameTestHelper helper) {
		var level = helper.getLevel();
		var climate = dev.yearwheel.Yearwheel.config().climate;

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 7, 7)) {
			boolean inside = pos.getX() > 0 && pos.getX() < 7 && pos.getZ() > 0 && pos.getZ() < 7 && pos.getY() > 1 && pos.getY() < 7;
			helper.setBlock(pos, inside ? Blocks.AIR : Blocks.NETHERRACK);
		}

		helper.setBlock(new BlockPos(1, 1, 1), Blocks.LAVA);
		BlockPos near = helper.absolutePos(new BlockPos(1, 2, 1));
		BlockPos far = helper.absolutePos(new BlockPos(4, 2, 1));
		double close = dev.yearwheel.climate.NetherClimate.lava(level, near, climate);
		double away = dev.yearwheel.climate.NetherClimate.lava(level, far, climate);
		BlockPos corner = helper.absolutePos(new BlockPos(4, 4, 4)).offset(-6, -6, -6);
		double[] box = dev.yearwheel.climate.NetherClimate.lava(level, corner, 13, 13, climate);

		for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 6, 6, 6)) {
			BlockPos at = helper.absolutePos(pos).subtract(corner);
			double one = dev.yearwheel.climate.NetherClimate.lava(level, helper.absolutePos(pos), climate);
			HeatGameTest.check(helper, box[at.getX() + at.getZ() * 13 + at.getY() * 169] == one, "the numbers of a box and of a place differ at " + pos);
		}

		for (int y = 2; y < 7; y++) {
			for (int z = 1; z < 7; z++) {
				helper.setBlock(new BlockPos(3, y, z), Blocks.NETHERRACK);
			}
		}

		double walled = dev.yearwheel.climate.NetherClimate.lava(level, far, climate);
		HeatGameTest.log("lava in the Nether adds %.0f right above, %.0f three blocks further, %.0f behind a wall", close, away, walled);
		HeatGameTest.check(helper, close == 30 && away == 7 && walled == 0, "heat of lava is wrong");
		helper.succeed();
	}

	private static final int MINUTE = 240;
	private static final BlockState FURNACE = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true);

	@GameTest(skyAccess = true, padding = 24)
	public void copperCarriesLessAsItTurnsGreen(GameTestHelper helper) {
		Block[] stages = {Blocks.COPPER_BLOCK.waxed().unaffected(), Blocks.COPPER_BLOCK.waxed().exposed(), Blocks.COPPER_BLOCK.waxed().weathered(),
			Blocks.COPPER_BLOCK.waxed().oxidized(), Blocks.STONE};
		double[] middle = new double[stages.length];

		for (int stage = 0; stage < stages.length; stage++) {
			path(helper, stages[stage], stages[stage]);
			HeatLevel heat = heat(helper, -7);
			heat.advance(6 * MINUTE);
			middle[stage] = at(helper, heat, 9, 3, 3);
			log("copper stage %d: 8 blocks from lava %.1f, 16 blocks %.1f", stage, middle[stage], at(helper, heat, 17, 3, 3));
			check(helper, stage == 0 || middle[stage] < middle[stage - 1] - 1, "stage " + stage + " carries as well as the one before");
		}

		// A path does not turn green evenly: a patch of another stage must not cut it.
		path(helper, stages[0], stages[1]);
		HeatLevel heat = heat(helper, -7);
		heat.advance(6 * MINUTE);
		double mixed = at(helper, heat, 9, 3, 3);
		log("two stages in turn: %.1f", mixed);
		check(helper, mixed > middle[1] - 1 && mixed < middle[0] + 1, "a mixed path is not between its two stages: " + mixed);
		helper.succeed();
	}

	private static void path(GameTestHelper helper, Block even, Block odd) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 20, 3, 6)) {
			helper.setBlock(pos, Blocks.DIRT);
		}

		helper.setBlock(new BlockPos(1, 3, 3), Blocks.LAVA);

		for (int x = 2; x < 18; x++) {
			helper.setBlock(new BlockPos(x, 3, 3), x % 2 == 0 ? even : odd);
		}
	}

	@GameTest(skyAccess = true, padding = 12)
	public void aPoolKeepsTheHeat(GameTestHelper helper) {
		double[][] warm = new double[2][];

		for (int pool = 0; pool < 2; pool++) {
			room(helper);

			for (BlockPos pos : BlockPos.betweenClosed(3, 1, 2, 6, 1, 6)) {
				helper.setBlock(pos, pool == 1 ? Blocks.WATER : Blocks.DIRT);
			}

			BlockPos furnace = new BlockPos(1, 2, 4);
			helper.setBlock(furnace, FURNACE);
			HeatLevel heat = heat(helper, -7);
			heat.advance(MINUTE);
			double early = air(helper, heat);
			double water = at(helper, heat, 4, 1, 4);
			heat.advance(14 * MINUTE);
			double late = air(helper, heat);
			double waterLate = at(helper, heat, 4, 1, 4);
			helper.setBlock(furnace, Blocks.FURNACE);
			// This field is not the one of the world, so it does not hear of changed blocks.
			heat.lookAgain();
			heat.advance(5 * MINUTE);
			double out = air(helper, heat);
			log("pool %d: air after 1 min %.1f, 15 min %.1f, 5 min without fire %.1f; floor or water %.1f, %.1f, %.1f",
				pool, early, late, out, water, waterLate, at(helper, heat, 4, 1, 4));
			warm[pool] = new double[]{early, late, out, water, waterLate};
		}

		check(helper, warm[1][3] < warm[1][4] - 8, "the pool does not take its time to warm up");
		check(helper, warm[1][2] > warm[0][2] + 3, "the pool does not keep the room warm");
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 16)
	public void magmaMakesAHotSpringButDoesNotHeatALake(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 13, 3, 13)) {
			helper.setBlock(pos, Blocks.STONE);
		}

		for (BlockPos pos : BlockPos.betweenClosed(5, 2, 5, 7, 3, 7)) {
			helper.setBlock(pos, Blocks.WATER);
		}

		helper.setBlock(new BlockPos(6, 1, 6), Blocks.MAGMA_BLOCK);
		// Magma turns the water above it to bubbles a second later in the game.
		helper.setBlock(new BlockPos(6, 2, 6), Blocks.BUBBLE_COLUMN);
		helper.setBlock(new BlockPos(6, 3, 6), Blocks.BUBBLE_COLUMN);
		HeatLevel heat = heat(helper, -7);
		heat.advance(5 * MINUTE);
		double middle = at(helper, heat, 6, 3, 6);
		double edge = at(helper, heat, 5, 3, 5);
		Set<BlockPos> steam = new HashSet<>();
		heat.steaming(helper.absolutePos(new BlockPos(6, 3, 6)), 8, steam::add);
		log("hot spring at -7: middle %.1f, edge %.1f, air %.1f, steaming %d", middle, edge, at(helper, heat, 6, 4, 6), steam.size());
		check(helper, middle >= 35 && middle <= 42, "the spring has " + middle);
		check(helper, edge >= 25 && edge <= 42, "the edge of the spring has " + edge);
		check(helper, steam.size() == 9, "steam over " + steam.size() + " of 9 blocks");

		for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 12, 3, 12)) {
			if (!helper.getBlockState(pos).is(Blocks.BUBBLE_COLUMN)) {
				helper.setBlock(pos, Blocks.WATER);
			}
		}

		HeatLevel lake = heat(helper, -7);
		lake.advance(5 * MINUTE);
		log("lake with magma: above it %.1f, 1 block away %.1f, 5 blocks away %.1f", at(helper, lake, 6, 3, 6), at(helper, lake, 7, 3, 6), at(helper, lake, 11, 3, 6));
		check(helper, at(helper, lake, 7, 3, 6) > 10, "cold next to the spring in a lake");
		check(helper, at(helper, lake, 11, 3, 6) < 0, "magma heats a whole lake");
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 12)
	public void doorsAndHatchesLetTheHeatOut(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(1, 2, 4), FURNACE);
		BlockPos door = new BlockPos(8, 2, 4);
		BlockPos hatch = new BlockPos(6, 6, 6);
		BlockState lower = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
		double[] air = new double[4];

		for (int open = 0; open < 4; open++) {
			boolean doorOpen = (open & 1) != 0;
			boolean hatchOpen = (open & 2) != 0;
			helper.setBlock(door, lower.setValue(BlockStateProperties.OPEN, doorOpen));
			helper.setBlock(door.above(), lower.setValue(BlockStateProperties.OPEN, doorOpen).setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER));
			helper.setBlock(hatch, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.OPEN, hatchOpen));
			HeatLevel heat = heat(helper, -7);
			heat.advance(3 * MINUTE);
			air[open] = air(helper, heat);
			log("door %s, hatch %s: air %.1f, by the door %.1f", doorOpen ? "open" : "shut", hatchOpen ? "open" : "shut", air[open], at(helper, heat, 7, 2, 4));
		}

		check(helper, air[1] < air[0] - 3, "an open door keeps the heat");
		check(helper, air[2] < air[0] - 3, "an open hatch keeps the heat");
		check(helper, air[3] < Math.min(air[1], air[2]), "a draught takes no more than one opening");
		check(helper, air[2] > -5, "one hatch makes the room as cold as the outside: " + air[2]);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 12)
	public void singleWindowsFreezeOver(GameTestHelper helper) {
		room(helper);
		helper.setBlock(new BlockPos(1, 2, 4), FURNACE);
		BlockPos single = new BlockPos(8, 3, 2);
		BlockPos close = new BlockPos(8, 3, 4);
		BlockPos gap = new BlockPos(8, 3, 6);
		helper.setBlock(single, Blocks.GLASS);
		helper.setBlock(close, Blocks.GLASS);
		helper.setBlock(close.east(), Blocks.GLASS);
		helper.setBlock(gap, Blocks.GLASS);
		helper.setBlock(gap.east(2), Blocks.GLASS);
		HeatLevel heat = heat(helper, -7);
		heat.advance(3 * MINUTE);
		Set<BlockPos> frost = frost(helper, heat);
		check(helper, frost.equals(Set.of(helper.absolutePos(single))), "frost at " + frost);
		HeatLevel mild = heat(helper, 5);
		mild.advance(3 * MINUTE);
		check(helper, frost(helper, mild).isEmpty(), "frost at +5");

		// A house of glass: a second layer around it keeps it warmer.
		double[] air = new double[2];

		for (int layers = 1; layers <= 2; layers++) {
			for (BlockPos pos : BlockPos.betweenClosed(-1, 2, -1, 9, 7, 9)) {
				boolean inner = pos.getX() >= 0 && pos.getZ() >= 0 && pos.getX() <= 8 && pos.getZ() <= 8 && pos.getY() <= 6;
				boolean inside = pos.getX() >= 1 && pos.getZ() >= 1 && pos.getX() <= 7 && pos.getZ() <= 7 && pos.getY() <= 5;

				if (!inside) {
					helper.setBlock(pos, inner || layers == 2 ? Blocks.GLASS : Blocks.AIR);
				}
			}

			HeatLevel glass = heat(helper, -7);
			glass.advance(5 * MINUTE);
			air[layers - 1] = air(helper, glass);
		}

		log("a house of glass: single %.1f, double %.1f", air[0], air[1]);
		check(helper, air[1] > air[0] + 1, "double glass is hardly warmer");
		helper.succeed();
	}

	private static Set<BlockPos> frost(GameTestHelper helper, HeatLevel heat) {
		Set<BlockPos> frost = new HashSet<>();
		heat.frosted(helper.absolutePos(new BlockPos(4, 3, 4)), 16, (pos, axis, cold) -> frost.add(pos));
		return frost;
	}

	@GameTest(skyAccess = true, padding = 12)
	public void glowingBlocksBurn(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 8, 2, 8)) {
			helper.setBlock(pos, Blocks.STONE);
		}

		helper.setBlock(new BlockPos(2, 2, 2), Blocks.LAVA);
		helper.setBlock(new BlockPos(2, 2, 3), Blocks.STONE_SLAB);
		HeatLevel heat = heat(helper, 20);
		heat.advance(4 * MINUTE);
		check(helper, heat.burns(helper.absolutePos(new BlockPos(3, 2, 2))), "stone at lava does not burn");
		check(helper, heat.burns(helper.absolutePos(new BlockPos(2, 2, 3))), "a slab at lava does not burn");
		check(helper, !heat.burns(helper.absolutePos(new BlockPos(8, 2, 8))), "cold stone burns");
		check(helper, !heat.burns(helper.absolutePos(new BlockPos(2, 2, 2))), "lava counts as a hot floor");
		helper.succeed();
	}

	private static HeatLevel heat(GameTestHelper helper, double background) {
		HeatLevel heat = new HeatLevel(helper.getLevel(), Yearwheel.config().heat, pos -> background);
		heat.hold(helper.absolutePos(new BlockPos(4, 3, 4)));
		return heat;
	}

	/** Seven by seven, four high, stone walls and a roof of planks; the inside starts at 1, 2, 1. */
	private static void room(GameTestHelper helper) {
		// Also clears the barriers around a test, which insulate like glass.
		for (BlockPos pos : BlockPos.betweenClosed(-1, -1, -1, 10, 7, 9)) {
			boolean outside = pos.getX() < 0 || pos.getZ() < 0 || pos.getX() > 8 || pos.getZ() > 8 || pos.getY() > 6;
			boolean wall = pos.getX() == 0 || pos.getZ() == 0 || pos.getX() == 8 || pos.getZ() == 8;
			helper.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : outside ? Blocks.AIR : pos.getY() == 6 ? Blocks.OAK_PLANKS : wall ? Blocks.STONE_BRICKS : Blocks.AIR);
		}
	}

	private static double air(GameTestHelper helper, HeatLevel heat) {
		double sum = 0;
		int count = 0;

		for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 7, 5, 7)) {
			if (helper.getBlockState(pos).isAir()) {
				sum += heat.temperature(helper.absolutePos(pos));
				count++;
			}
		}

		return sum / count;
	}

	private static double at(GameTestHelper helper, HeatLevel heat, int x, int y, int z) {
		return heat.temperature(helper.absolutePos(new BlockPos(x, y, z)));
	}

	private static void log(String format, Object... values) {
		System.out.println("[yearwheel-test] " + String.format(Locale.ROOT, format, values));
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}
