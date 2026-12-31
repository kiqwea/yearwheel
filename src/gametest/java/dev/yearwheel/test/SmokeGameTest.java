package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.heat.HeatLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;

/** Smoke of section 5.6 and the warm chimney. Rooms are 7x7x4 inside, from y=2 to y=5, with the roof at y=6. */
public final class SmokeGameTest {
	private static final int MINUTE = 240;

	@GameTest(skyAccess = true, padding = 16)
	public void roomWithoutAChimneyFillsFromTheCeiling(GameTestHelper helper) {
		HeatGameTest.room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);
		helper.setBlock(new BlockPos(2, 2, 2), Blocks.CAMPFIRE);
		HeatLevel heat = HeatGameTest.heat(helper, -7);
		heat.advance(MINUTE / 2);
		double ceiling = layer(helper, heat, 5);
		double floor = layer(helper, heat, 2);
		HeatGameTest.log("closed room after half a minute: ceiling %.2f, floor %.2f", ceiling, floor);
		HeatGameTest.check(helper, ceiling > floor + 0.2, "smoke does not gather under the ceiling: " + ceiling + " / " + floor);

		heat.advance(3 * MINUTE);
		double head = layer(helper, heat, 3);
		HeatGameTest.log("closed room after 3.5 minutes: floor %.2f, head height %.2f, %.2f, ceiling %.2f", layer(helper, heat, 2), head, layer(helper, heat, 4), layer(helper, heat, 5));
		HeatGameTest.check(helper, head >= 0.5, "the room is not full: " + head);

		// The fire goes out and a door is left open.
		helper.setBlock(new BlockPos(2, 2, 2), Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false));
		helper.setBlock(new BlockPos(4, 2, 0), Blocks.AIR);
		helper.setBlock(new BlockPos(4, 3, 0), Blocks.AIR);
		heat.lookAgain();
		heat.advance(8 * MINUTE);
		HeatGameTest.log("aired for 8 minutes: ceiling %.2f", layer(helper, heat, 5));
		HeatGameTest.check(helper, layer(helper, heat, 3) < 0.15, "smoke never leaves: " + layer(helper, heat, 3));
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 16)
	public void chimneyKeepsARoomClear(GameTestHelper helper) {
		HeatGameTest.room(helper, 7, 4, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);
		helper.setBlock(new BlockPos(2, 2, 2), Blocks.CAMPFIRE);
		// The hole is at the other end of the roof: smoke has to find its way there.
		chimney(helper, 6, 6, 6, 9);
		HeatLevel heat = HeatGameTest.heat(helper, -7);
		heat.advance(6 * MINUTE);
		double head = layer(helper, heat, 3);
		HeatGameTest.log("chimney across the room: head height %.2f, ceiling %.2f", head, layer(helper, heat, 5));
		HeatGameTest.check(helper, head < 0.3, "the room fills although it has a chimney: " + head);
		helper.succeed();
	}

	/** What the smoke of campfires does in a room of 5x5 with a chimney of one block, away from the column the fire is in. */
	private record Draught(double head, double ceiling, double mean, double warmth) {
	}

	/**
	 * @param height of the room
	 * @param from   where the pipe begins; the fire is at 2
	 */
	private static Draught draught(GameTestHelper helper, String what, int height, int from, int top, boolean storm, Runnable change) {
		HeatGameTest.room(helper, 5, height, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);
		// The taller pipe of the case before.
		for (BlockPos pos : BlockPos.betweenClosed(2, height + 3, 2, 4, 26, 4)) {
			helper.setBlock(pos, Blocks.AIR);
		}

		helper.setBlock(new BlockPos(3, 2, 3), Blocks.CAMPFIRE);
		chimney(helper, 3, 3, from, top);
		change.run();
		HeatLevel heat = HeatGameTest.heat(helper, -7);

		if (storm) {
			HomeGameTest.inABlizzard(helper, () -> heat.advance(6 * MINUTE));
		} else {
			heat.advance(6 * MINUTE);
		}

		double head = 0;
		double ceiling = 0;
		double warmth = 0;
		double mean = 0;
		int count = 0;

		for (BlockPos pos : BlockPos.betweenClosed(1, 2, 1, 5, height + 1, 5)) {
			BlockPos at = helper.absolutePos(pos);

			boolean plume = pos.getX() == 3 && pos.getZ() == 3 || helper.getBlockState(new BlockPos(pos.getX(), height + 2, pos.getZ())).isAir();

			for (int y = 2; y < pos.getY(); y++) {
				plume |= helper.getBlockState(new BlockPos(pos.getX(), y, pos.getZ())).is(Blocks.CAMPFIRE);
			}

			if (plume || !helper.getBlockState(pos).isAir()) {
				continue;
			}

			mean += heat.smoke(at);

			head = pos.getY() == 3 ? Math.max(head, heat.smoke(at)) : head;
			ceiling = pos.getY() == height + 1 ? Math.max(ceiling, heat.smoke(at)) : ceiling;
			warmth += heat.temperature(at);
			count++;
		}

		HeatGameTest.log("draught, %s%s: head %.2f, ceiling %.2f, mean %.2f, room %.1f degrees", what, storm ? " in a storm" : "", head, ceiling, mean / count, warmth / count);
		return new Draught(head, ceiling, mean / count, warmth / count);
	}

	private static void clear(GameTestHelper helper, Draught draught, String what) {
		HeatGameTest.check(helper, draught.head < 0.1 && draught.ceiling < 0.15, what + ": smoke in the room, head " + draught.head + ", ceiling " + draught.ceiling);
	}

	@GameTest(skyAccess = true, padding = 24)
	public void aFireUnderAPipeOfOneBlockBurnsClean(GameTestHelper helper) {
		Runnable nothing = () -> { };
		Draught[] all = new Draught[12];

		for (int i = 0; i < 2; i++) {
			boolean storm = i == 1;
			all[i * 6] = draught(helper, "one block of air over the fire, 3 high", 3, 4, 9, storm, nothing);
			all[i * 6 + 1] = draught(helper, "one block of air over the fire, 4 high", 4, 4, 9, storm, nothing);
			all[i * 6 + 2] = draught(helper, "pipe from the ceiling, 3 high", 3, 5, 9, storm, nothing);
			all[i * 6 + 3] = draught(helper, "pipe from the ceiling, 4 high", 4, 6, 9, storm, nothing);
			all[i * 6 + 4] = draught(helper, "a hole in the roof", 3, 5, 5, storm, nothing);
			all[i * 6 + 5] = draught(helper, "a pipe of 20 blocks", 3, 5, 24, storm, nothing);
		}

		for (Draught draught : all) {
			clear(helper, draught, "a fire right under a pipe");
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 24)
	public void capsAndHatchesOfAChimney(GameTestHelper helper) {
		BlockState hatch = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP);
		Draught opened = draught(helper, "open hatch", 3, 5, 9, false, () -> helper.setBlock(new BlockPos(3, 7, 3), hatch.setValue(BlockStateProperties.OPEN, true)));
		Draught fence = draught(helper, "fence in the pipe", 3, 5, 9, false, () -> helper.setBlock(new BlockPos(3, 7, 3), Blocks.OAK_FENCE));
		Draught holes = draught(helper, "cap over holes on all sides", 3, 5, 8, false, () -> helper.setBlock(new BlockPos(3, 10, 3), Blocks.STONE_BRICK_SLAB));
		Draught hole = draught(helper, "cap over a hole on one side", 3, 5, 9, false, () -> {
			helper.setBlock(new BlockPos(3, 10, 3), Blocks.STONE_BRICKS);
			helper.setBlock(new BlockPos(4, 9, 3), Blocks.AIR);
		});
		Draught shut = draught(helper, "shut hatch", 3, 5, 9, false, () -> helper.setBlock(new BlockPos(3, 7, 3), hatch));
		Draught capped = draught(helper, "capped", 3, 5, 9, false, () -> helper.setBlock(new BlockPos(3, 10, 3), Blocks.STONE_BRICKS));
		clear(helper, opened, "open hatch");
		clear(helper, fence, "fence");
		clear(helper, holes, "holes under a cap");
		clear(helper, hole, "one hole under a cap");
		HeatGameTest.check(helper, shut.head > 0.5, "a shut pipe draws: " + shut.head);
		HeatGameTest.check(helper, capped.head > 0.5, "a capped pipe draws: " + capped.head);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 24)
	public void moreFiresAndOtherPipes(GameTestHelper helper) {
		Runnable second = () -> helper.setBlock(new BlockPos(2, 2, 3), Blocks.CAMPFIRE);
		Draught two = draught(helper, "two fires", 3, 5, 9, false, second);
		draught(helper, "three fires", 3, 5, 9, false, () -> {
			second.run();
			helper.setBlock(new BlockPos(4, 2, 3), Blocks.CAMPFIRE);
		});
		Draught corner = draught(helper, "fire in the corner", 3, 5, 9, false, () -> {
			helper.setBlock(new BlockPos(3, 2, 3), Blocks.AIR);
			helper.setBlock(new BlockPos(1, 2, 1), Blocks.CAMPFIRE);
		});
		HeatGameTest.check(helper, two.mean < 0.35, "two fires under one pipe: " + two.mean);
		HeatGameTest.check(helper, corner.mean < 0.35, "a fire away from the pipe: " + corner.mean);

		for (boolean storm : new boolean[]{false, true}) {
			clear(helper, draught(helper, "pipe right on the fire", 3, 3, 9, storm, () -> { }), "pipe right on the fire");
			clear(helper, draught(helper, "pipe of 2x2", 3, 5, 9, storm, () -> {
				for (BlockPos pos : BlockPos.betweenClosed(2, 5, 2, 5, 9, 5)) {
					boolean inside = pos.getX() > 2 && pos.getX() < 5 && pos.getZ() > 2 && pos.getZ() < 5;
					helper.setBlock(pos, inside ? Blocks.AIR : Blocks.STONE_BRICKS);
				}
			}), "pipe of 2x2");
		}

		// Up, one block aside and up again.
		clear(helper, draught(helper, "pipe with a bend", 3, 5, 7, false, () -> {
			for (BlockPos pos : BlockPos.betweenClosed(2, 7, 2, 5, 11, 4)) {
				boolean inside = pos.getZ() == 3 && (pos.getX() == 4 && pos.getY() >= 8 || pos.getX() == 3 && pos.getY() <= 8);
				helper.setBlock(pos, inside ? Blocks.AIR : Blocks.STONE_BRICKS);
			}
		}), "pipe with a bend");
		clear(helper, draught(helper, "door open", 3, 5, 9, true, () -> {
			helper.setBlock(new BlockPos(3, 2, 0), Blocks.AIR);
			helper.setBlock(new BlockPos(3, 3, 0), Blocks.AIR);
		}), "door open in a storm");
		helper.succeed();
	}

	/** The field is computed in cubes of 16 blocks: the same chimney with its edges and its mouth on every side of their borders. */
	@GameTest(skyAccess = true, padding = 40)
	public void aChimneyOnTheBorderOfSections(GameTestHelper helper) {
		BlockPos origin = helper.absolutePos(BlockPos.ZERO);

		for (int shift = 0; shift < 4; shift++) {
			// The column of the pipe comes to lie at 15, 0, 1 and 14, its mouth at the height of 15, 0, 1 and 14.
			int at = new int[]{15, 0, 1, 14}[shift];
			BlockPos mouth = new BlockPos(origin.getX() + Math.floorMod(at - origin.getX(), 16), origin.getY() + 4 + Math.floorMod(at - origin.getY() - 4, 16),
				origin.getZ() + Math.floorMod(at - origin.getZ(), 16));
			ServerLevel level = helper.getLevel();

			for (BlockPos pos : BlockPos.betweenClosed(-3, -5, -3, 3, 6, 3)) {
				int x = Math.abs(pos.getX());
				int z = Math.abs(pos.getZ());
				int y = pos.getY();
				boolean pipe = x + z == 0 && y >= 0;
				boolean wall = y < 0 ? x == 3 || z == 3 || y == -4 || y == -5 : y == 0 || x + z == 1;
				BlockState state = x + z == 0 && y == -3 ? Blocks.CAMPFIRE.defaultBlockState()
					: wall && !pipe ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState();
				level.setBlockAndUpdate(mouth.offset(pos), state);
			}

			HeatLevel heat = new HeatLevel(level, Yearwheel.config().heat, pos -> -7);
			heat.hold(mouth);
			heat.advance(6 * MINUTE);
			double most = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-2, -3, -2, 2, -1, 2)) {
				most = pos.getX() == 0 && pos.getZ() == 0 ? most : Math.max(most, heat.smoke(mouth.offset(pos)));
			}

			HeatGameTest.log("draught, pipe at %d of a section: most smoke %.2f, in the pipe %.2f", at, most, heat.smoke(mouth.above(3)));
			HeatGameTest.check(helper, most < 0.15, "smoke in the room with the pipe at " + at + ": " + most);

			// A lid far up is noticed below, and taking it away as well.
			level.setBlockAndUpdate(mouth.above(7), Blocks.STONE_BRICKS.defaultBlockState());
			heat.lookAgain();
			heat.advance(6 * MINUTE);
			HeatGameTest.check(helper, heat.smoke(mouth.offset(2, -2, 2)) > 0.5, "a lid changes nothing: " + heat.smoke(mouth.offset(2, -2, 2)));
			level.setBlockAndUpdate(mouth.above(7), Blocks.AIR.defaultBlockState());
			heat.lookAgain();
			heat.advance(6 * MINUTE);
			HeatGameTest.check(helper, heat.smoke(mouth.offset(2, -2, 2)) < 0.15, "the room stays full after the lid is gone: " + heat.smoke(mouth.offset(2, -2, 2)));

			for (BlockPos pos : BlockPos.betweenClosed(-3, -5, -3, 3, 7, 3)) {
				level.setBlockAndUpdate(mouth.offset(pos), Blocks.AIR.defaultBlockState());
			}
		}

		helper.succeed();
	}

	/** A shut room must hold what the fire has made and no more, wherever the borders of the sections run through it. */
	@GameTest(skyAccess = true, padding = 40)
	public void smokeDoesNotComeFromNothing(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos origin = helper.absolutePos(new BlockPos(4, 6, 4));

		for (int shift = 0; shift < 16; shift++) {
			BlockPos middle = origin.offset(shift, shift, shift);

			for (BlockPos pos : BlockPos.betweenClosed(-3, -2, -3, 3, 2, 3)) {
				boolean wall = Math.abs(pos.getX()) == 3 || Math.abs(pos.getZ()) == 3 || Math.abs(pos.getY()) == 2;
				level.setBlockAndUpdate(middle.offset(pos), wall ? Blocks.STONE_BRICKS.defaultBlockState() : Blocks.AIR.defaultBlockState());
			}

			level.setBlockAndUpdate(middle.below(), Blocks.CAMPFIRE.defaultBlockState());
			HeatLevel heat = new HeatLevel(level, Yearwheel.config().heat, pos -> -7);
			heat.hold(middle);
			int steps = 120;
			heat.advance(1);
			long start = System.nanoTime();
			heat.advance(steps - 1);
			double ms = (System.nanoTime() - start) / 1e6 / (steps - 1);
			double sum = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-2, -1, -2, 2, 1, 2)) {
				sum += heat.smoke(middle.offset(pos));
			}

			double made = steps * Yearwheel.config().heat.smoke.campfire;
			HeatGameTest.log("draught, shut room at height %d of a section: %.1f of %.1f, %.3f ms a step", Math.floorMod(middle.getY(), 16), sum, made, ms);
			HeatGameTest.check(helper, sum < made * 1.02 && sum > made * 0.7, "at height " + Math.floorMod(middle.getY(), 16) + " a room holds " + sum + " of " + made);

			for (BlockPos pos : BlockPos.betweenClosed(-3, -2, -3, 3, 2, 3)) {
				level.setBlockAndUpdate(middle.offset(pos), Blocks.AIR.defaultBlockState());
			}
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 16)
	public void chimneyWarmsTheRoomAbove(GameTestHelper helper) {
		HeatGameTest.room(helper, 5, 3, Blocks.STONE_BRICKS, Blocks.STONE_BRICKS);
		// A second floor on the first, with the pipe going through it.
		for (BlockPos pos : BlockPos.betweenClosed(0, 6, 0, 6, 9, 6)) {
			boolean wall = pos.getX() == 0 || pos.getX() == 6 || pos.getZ() == 0 || pos.getZ() == 6 || pos.getY() == 9;
			helper.setBlock(pos, wall ? Blocks.STONE_BRICKS : Blocks.AIR);
		}

		helper.setBlock(new BlockPos(3, 2, 3), Blocks.CAMPFIRE);
		chimney(helper, 3, 3, 5, 10);
		BlockPos upstairs = helper.absolutePos(new BlockPos(1, 7, 1));
		HeatLevel heat = HeatGameTest.heat(helper, -7);
		heat.advance(5 * MINUTE);
		double with = heat.temperature(upstairs);
		HeatGameTest.log("chimney right above the fire: ceiling %.2f, head height %.2f", layer(helper, heat, 4), layer(helper, heat, 3));
		HeatGameTest.check(helper, layer(helper, heat, 3) < 0.3, "the chimney above the fire lets the room fill: " + layer(helper, heat, 3));
		double smoke = heat.smoke(upstairs);

		for (int y = 6; y < 9; y++) {
			for (BlockPos side : new BlockPos[]{new BlockPos(2, y, 3), new BlockPos(4, y, 3), new BlockPos(3, y, 2), new BlockPos(3, y, 4)}) {
				helper.setBlock(side, Blocks.WOOL.white());
			}
		}

		HeatLevel wrapped = HeatGameTest.heat(helper, -7);
		wrapped.advance(5 * MINUTE);
		double without = wrapped.temperature(upstairs);
		HeatGameTest.log("upstairs by the pipe %.1f, pipe wrapped in wool %.1f, smoke upstairs %.2f", with, without, smoke);
		HeatGameTest.check(helper, with > without + 5 && with > 3, "the pipe does not warm: " + with + " / " + without);
		HeatGameTest.check(helper, smoke == 0, "smoke came through the pipe: " + smoke);
		helper.succeed();
	}

	/** A pipe of one block from a roof up to a height. */
	static void chimney(GameTestHelper helper, int x, int z, int roof, int top) {
		for (int y = roof; y <= top; y++) {
			helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);

			for (BlockPos side : new BlockPos[]{new BlockPos(x - 1, y, z), new BlockPos(x + 1, y, z), new BlockPos(x, y, z - 1), new BlockPos(x, y, z + 1)}) {
				helper.setBlock(side, Blocks.STONE_BRICKS);
			}
		}
	}

	private static double layer(GameTestHelper helper, HeatLevel heat, int y) {
		double sum = 0;

		for (int x = 1; x <= 5; x++) {
			for (int z = 1; z <= 5; z++) {
				sum += heat.smoke(helper.absolutePos(new BlockPos(x, y, z)));
			}
		}

		return sum / 25;
	}
}
