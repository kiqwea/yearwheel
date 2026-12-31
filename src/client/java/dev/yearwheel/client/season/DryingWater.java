package dev.yearwheel.client.season;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.nature.SeasonIce;
import dev.yearwheel.nature.Waters;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;

/** Vapor over water that is drying up. */
final class DryingWater {
	private static final int CHECKS = 6;
	private static final int RADIUS = 14;

	private DryingWater() {
	}

	static void tick(ClientLevel level, BlockPos center, RandomSource random) {
		if (!SidedSeason.config(level).water.enabled || level.isRaining()) {
			return;
		}

		for (int i = 0; i < CHECKS; i++) {
			int x = center.getX() + random.nextInt(RADIUS * 2 + 1) - RADIUS;
			int z = center.getZ() + random.nextInt(RADIUS * 2 + 1) - RADIUS;
			BlockPos water = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);

			if (!SeasonIce.isStillWater(level.getBlockState(water))) {
				continue;
			}

			double loss = Waters.loss(level, water, false);

			if (random.nextDouble() < loss * 4 && !Waters.endless(level, Waters.body(level, water))) {
				level.addParticle(ParticleTypes.CLOUD, x + random.nextDouble(), water.getY() + 1.05, z + random.nextDouble(),
					(random.nextDouble() - 0.5) * 0.02, 0.03 + random.nextDouble() * 0.02, (random.nextDouble() - 0.5) * 0.02);
			}
		}
	}
}
