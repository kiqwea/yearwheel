package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.heat.ClosedAir;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.heat.HeatProbe;
import dev.yearwheel.mobs.AnimalService;
import dev.yearwheel.mobs.Animals;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** What big farms cost. The limits are far above what a slow computer needs, they catch work that grows with the square of a farm. */
public final class LoadGameTest {
	@GameTest(skyAccess = true, padding = 16)
	public void aBigBarnIsCheap(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		HeatGameTest.room(helper, 11, 4, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
		List<Entity> cows = new ArrayList<>();
		ServerPlayer player = BodyGameTest.join(helper);
		BlockPos stand = helper.absolutePos(new BlockPos(5, 2, 5));
		player.snapTo(stand.getX(), stand.getY(), stand.getZ());

		for (int i = 0; i < 100; i++) {
			cows.add(helper.spawn(EntityTypes.COW, new BlockPos(1 + i % 10, 2, 1 + i / 10)));
		}

		try {
			double tick = Double.MAX_VALUE;
			double numbers = Double.MAX_VALUE;

			for (int round = 0; round < 10; round++) {
				long start = System.nanoTime();

				// A second of the farm. Some block changes every tick, a door or a piston.
				for (int i = 0; i < 20; i++) {
					helper.setBlock(new BlockPos(5, 5, 5), i % 2 == 0 ? Blocks.STONE : Blocks.AIR);

					for (int cow = i; cow < cows.size(); cow += 20) {
						Animal animal = (Animal) cows.get(cow);
						AnimalService.step(level, animal, Animals.temperature(animal), 20);
					}
				}

				tick = Math.min(tick, (System.nanoTime() - start) / 20e6);
				start = System.nanoTime();

				// What a player with a thermometer gets twice a second.
				ClosedAir.warmth(level, stand.offset(-7, -6, -7), 15, 13);

				numbers = Math.min(numbers, (System.nanoTime() - start) / 1e6);
			}

			HeatGameTest.log("a barn of 100 cows: %.2f ms a tick, the numbers of a thermometer %.2f ms", tick, numbers);
			HeatGameTest.check(helper, tick < 3, "a barn takes " + tick + " ms a tick");
			HeatGameTest.check(helper, numbers < 10, "a thermometer in a barn takes " + numbers + " ms");
		} finally {
			cows.forEach(Entity::discard);
			BodyGameTest.leave(helper, player);
			HeatGameTest.room(helper, 11, 4, Blocks.AIR, Blocks.AIR);
		}

		helper.succeed();
	}

	/** A hall too big to be closed for the wind: every block of it looks for its walls. In dry weather and in rain. */
	@GameTest(skyAccess = true, padding = 24)
	public void numbersInABigHallAreCheap(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		HeatGameTest.room(helper, 21, 13, Blocks.STONE, Blocks.STONE);
		ServerPlayer player = BodyGameTest.join(helper);
		BlockPos stand = helper.absolutePos(new BlockPos(11, 8, 11));
		player.snapTo(stand.getX(), stand.getY(), stand.getZ());
		// The desert the tests stand in has rain on every day of winter then.
		double rains = Yearwheel.config().weather.dryLandRain;
		Yearwheel.config().weather.dryLandRain = 1;
		float rain = level.getRainLevel(1);
		double[] took = {Double.MAX_VALUE, Double.MAX_VALUE};

		try {
			for (int round = 0; round < 12; round++) {
				level.setRainLevel(round / 2 % 2);
				// A changed block, or the answers of the round before would still be known.
				helper.setBlock(new BlockPos(1, 2, 1), round % 2 == 0 ? Blocks.STONE : Blocks.AIR);
				long start = System.nanoTime();

				ClosedAir.warmth(level, stand.offset(-7, -6, -7), 15, 13);

				took[round / 2 % 2] = Math.min(took[round / 2 % 2], (System.nanoTime() - start) / 1e6);
			}
		} finally {
			level.setRainLevel(rain);
			Yearwheel.config().weather.dryLandRain = rains;
			BodyGameTest.leave(helper, player);
			HeatGameTest.room(helper, 21, 13, Blocks.AIR, Blocks.AIR);
		}

		HeatGameTest.log("numbers of a thermometer in a hall: %.2f ms, in rain %.2f ms", took[0], took[1]);
		HeatGameTest.check(helper, took[0] < 10 && took[1] < 15, "a thermometer in a hall takes " + took[0] + " and " + took[1] + " ms");
		helper.succeed();
	}

	/** The quick way for a whole box gives every block the same warmth as asking for it alone. */
	@GameTest(skyAccess = true, padding = 16)
	public void aBoxIsAsWarmAsItsBlocks(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ServerPlayer player = BodyGameTest.join(helper);
		BlockPos stand = helper.absolutePos(new BlockPos(3, 2, 3));
		player.snapTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5);
		double rains = Yearwheel.config().weather.dryLandRain;
		Yearwheel.config().weather.dryLandRain = 1;
		float rain = level.getRainLevel(1);

		try {
			// Animals are looked for once a second, so this one is there from the beginning.
			Entity cow = helper.spawn(EntityTypes.COW, new BlockPos(2, 2, 2));

			// A closed hut, one with a hole, a bigger house and one with a hole; in dry weather and in rain.
			for (int round = 0; round < 8; round++) {
				HeatGameTest.room(helper, round < 4 ? 3 : 9, round < 4 ? 2 : 4, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
				level.setRainLevel(round % 2);

				if (round / 2 % 2 == 1) {
					helper.setBlock(new BlockPos(0, 2, 2), Blocks.AIR);
				}

				double[] box = ClosedAir.warmth(level, stand.offset(-7, -6, -7), 15, 13);
				double warmest = 0;

				for (int i = 0; i < box.length; i++) {
					BlockPos pos = stand.offset(i % 15 - 7, i / 225 - 6, i / 15 % 15 - 7);
					double alone = ClosedAir.warmth(level, pos);
					warmest = Math.max(warmest, alone);
					HeatGameTest.check(helper, Math.abs(alone - box[i]) < 1e-9, "round " + round + " at " + pos.subtract(stand) + ": " + alone + " alone, " + box[i] + " in a box");
				}

				HeatGameTest.log("a box and its blocks agree, round %d, warmest %.2f", round, warmest);
			}

			cow.discard();
		} finally {
			Yearwheel.config().weather.dryLandRain = rains;
			level.setRainLevel(rain);
			BodyGameTest.leave(helper, player);
			HeatGameTest.room(helper, 9, 4, Blocks.AIR, Blocks.AIR);
		}

		helper.succeed();
	}

	/** At the edge of the loaded land a room ends at the edge of its chunk. When the next chunk comes, heat has to go on into it. */
	@GameTest(maxTicks = 600)
	public void heatGoesOnIntoAChunkThatComesLater(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos far = new ChunkPos((helper.absolutePos(BlockPos.ZERO).getX() >> 4) + 200, helper.absolutePos(BlockPos.ZERO).getZ() >> 4);
		int[] edge = {1};
		HeatLevel heat = new HeatLevel(level, Yearwheel.config().heat, pos -> 0);
		level.setChunkForced(far.x(), far.z(), true);
		helper.runAfterDelay(100, () -> {
			while (level.getChunkSource().getChunkNow(far.x() + edge[0], far.z()) != null) {
				edge[0]++;
			}

			HeatGameTest.check(helper, level.getChunkSource().getChunkNow(far.x(), far.z()) != null, "the land did not load");
			// In the last chunk that is loaded.
			BlockPos fire = new BlockPos(far.x() + edge[0] - 1 << 4 | 14, 100, far.z() << 4 | 8);
			level.setBlock(fire, Blocks.CAMPFIRE.defaultBlockState(), 2);
			heat.hold(fire);
			heat.advance(8);
			level.setChunkForced(far.x() + edge[0], far.z(), true);
		});
		helper.runAfterDelay(250, () -> {
			HeatGameTest.check(helper, level.getChunkSource().getChunkNow(far.x() + edge[0], far.z()) != null, "the next chunk did not load");
			int before = HeatProbe.outdatedBorders(heat)[1];
			heat.advance(2);
			int[] after = HeatProbe.outdatedBorders(heat);
			HeatGameTest.log("sections that take the next chunk for earth: %d when it came, %d of %d a moment later", before, after[1], after[0]);
			level.setChunkForced(far.x(), far.z(), false);
			level.setChunkForced(far.x() + edge[0], far.z(), false);
			HeatGameTest.check(helper, before > 0 && after[1] == 0, after[1] + " sections still end at the edge of their chunk");
			helper.succeed();
		});
	}
}
