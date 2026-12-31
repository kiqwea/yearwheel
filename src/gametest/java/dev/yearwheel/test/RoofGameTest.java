package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.nature.ChunkRecords;
import dev.yearwheel.nature.RoofSnow;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Flat roofs under eight layers of snow, in the midwinter the test world starts in. */
public final class RoofGameTest {
	private static final int ROOF = 4;
	/** Past the longest warning. */
	private static final int LATER = 95 * 20;

	/** A room of 9 by 9 inside: its middle 3 by 3 blocks are more than 3 from any wall. */
	private static void house(GameTestHelper helper, Block roof) {
		// Other tests let days pass, and at noon of the last days of winter it thaws.
		SeasonService.setTicks(helper.getLevel().getServer(), CalendarMath.ticksOf(Season.WINTER, 6, Yearwheel.config().calendar));

		// A chunk that has just loaded catches up with the season some ticks later. That changes the snow for a moment and
		// calls the warning off, so tell the mod that these chunks are up to date.
		for (int x = -8; x <= 24; x += 8) {
			for (int z = -8; z <= 24; z += 8) {
				helper.getLevel().getChunkAt(helper.absolutePos(new BlockPos(x, 0, z))).setAttached(ChunkRecords.LAST_SEEN, SeasonService.ticks(helper.getLevel().getServer()));
			}
		}

		for (BlockPos pos : BlockPos.betweenClosed(0, 0, 0, 10, ROOF + 1, 10)) {
			boolean wall = pos.getX() == 0 || pos.getX() == 10 || pos.getZ() == 0 || pos.getZ() == 10;
			BlockState state = pos.getY() == 0 ? Blocks.STONE.defaultBlockState()
				: pos.getY() == ROOF ? roof.defaultBlockState()
				: pos.getY() == ROOF + 1 ? snow(8)
				: wall ? Blocks.OAK_PLANKS.defaultBlockState() : Blocks.AIR.defaultBlockState();
			helper.setBlock(pos, state);
		}
	}

	private static BlockState snow(int layers) {
		return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
	}

	/** Other tests move the calendar, and the chunk then catches up: the snow of these roofs has to stay. */
	private static void keepSnow(GameTestHelper helper, AtomicInteger layers) {
		helper.onEachTick(() -> {
			for (BlockPos pos : BlockPos.betweenClosed(0, ROOF + 1, 0, 10, ROOF + 1, 10)) {
				BlockState wanted = snow(layers.get());

				if (!helper.getBlockState(pos.below()).isAir() && !helper.getBlockState(pos).equals(wanted)) {
					helper.setBlock(pos, wanted);
				}
			}
		});
	}

	/** @return how many blocks of the roof have begun to give way */
	private static int warnAll(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		int warned = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, ROOF + 1, 0, 10, ROOF + 1, 10)) {
			if (RoofSnow.warn(level, helper.absolutePos(pos), level.getRandom())) {
				warned++;
			}
		}

		return warned;
	}

	private static int holes(GameTestHelper helper) {
		int holes = 0;

		for (BlockPos pos : BlockPos.betweenClosed(0, ROOF, 0, 10, ROOF, 10)) {
			if (helper.getBlockState(pos).isAir()) {
				holes++;
			}
		}

		return holes;
	}

	@GameTest(skyAccess = true, padding = 8, maxTicks = 4000)
	public void aFlatPlankRoofCavesInAfterAWarning(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		house(helper, Blocks.OAK_PLANKS);
		int warned = warnAll(helper);
		HeatGameTest.check(helper, warned == 9, "blocks in danger: " + warned);
		keepSnow(helper, new AtomicInteger(8));
		AtomicInteger first = new AtomicInteger(-1);
		AtomicInteger last = new AtomicInteger(-1);
		AtomicInteger tick = new AtomicInteger();
		helper.onEachTick(() -> {
			int holes = holes(helper);
			int now = tick.incrementAndGet();

			if (holes > 0) {
				first.compareAndSet(-1, now);
			}

			if (holes == 9) {
				last.compareAndSet(-1, now);
			}
		});
		helper.runAfterDelay(55 * 20, () -> HeatGameTest.check(helper, holes(helper) == 0, "fell without a warning"));
		helper.runAfterDelay(LATER, () -> {
			HeatGameTest.log("a roof of 9 weak blocks fell from tick %d to %d", first.get(), last.get());
			HeatGameTest.check(helper, holes(helper) == 9, "holes after the warning: " + holes(helper));
			HeatGameTest.check(helper, last.get() - first.get() <= 200, "the roof hangs for " + (last.get() - first.get()) + " ticks");
			helper.assertItemEntityPresent(Items.OAK_PLANKS);
			long piles = BlockPos.betweenClosedStream(4, 1, 4, 6, 1, 6).filter(pos -> helper.getBlockState(pos).is(Blocks.SNOW)).count();
			HeatGameTest.check(helper, piles == 9, "heaps of snow in the room: " + piles);
			helper.succeed();
		});
	}

	@GameTest(skyAccess = true, padding = 8, maxTicks = 3000)
	public void takingTheSnowOffCallsItOff(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		house(helper, Blocks.OAK_PLANKS);
		HeatGameTest.check(helper, warnAll(helper) == 9, "not in danger");
		AtomicInteger layers = new AtomicInteger(8);
		keepSnow(helper, layers);
		helper.runAfterDelay(40 * 20, () -> layers.set(7));
		helper.runAfterDelay(LATER, () -> {
			HeatGameTest.check(helper, holes(helper) == 0, "fell although the snow was taken off");
			helper.succeed();
		});
	}

	@GameTest(skyAccess = true, padding = 8)
	public void beamsStoneAndWarmthHoldARoof(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		house(helper, Blocks.OAK_PLANKS);

		for (int z = 1; z < 10; z++) {
			helper.setBlock(new BlockPos(5, ROOF, z), Blocks.OAK_LOG);
		}

		HeatGameTest.check(helper, warnAll(helper) == 0, "a roof with a log beam in it is in danger");

		// The same beam laid under the planks.
		house(helper, Blocks.OAK_PLANKS);

		for (int z = 1; z < 10; z++) {
			helper.setBlock(new BlockPos(5, ROOF - 1, z), Blocks.OAK_LOG);
		}

		HeatGameTest.check(helper, warnAll(helper) == 0, "a roof on a log beam is in danger");
		house(helper, Blocks.STONE);
		HeatGameTest.check(helper, warnAll(helper) == 0, "a stone roof is in danger");
		house(helper, Blocks.WOOL.white());
		HeatGameTest.check(helper, warnAll(helper) == 9, "a wool roof holds");
		house(helper, Blocks.GLASS);
		HeatGameTest.check(helper, warnAll(helper) == 9, "a glass roof holds");

		long ticks = SeasonService.ticks(level.getServer());

		try {
			SeasonService.setTicks(level.getServer(), CalendarMath.ticksOf(Season.SUMMER, 6, Yearwheel.config().calendar));
			HeatGameTest.check(helper, warnAll(helper) == 0, "snow that melts breaks a roof");
		} finally {
			SeasonService.setTicks(level.getServer(), ticks);
		}

		// Nothing is left to fall in the other tests' time.
		for (BlockPos pos : BlockPos.betweenClosed(0, ROOF + 1, 0, 10, ROOF + 1, 10)) {
			helper.setBlock(pos, Blocks.AIR);
		}

		helper.succeed();
	}
}
