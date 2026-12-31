package dev.yearwheel.test;

import dev.yearwheel.heat.HeatLevel;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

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
