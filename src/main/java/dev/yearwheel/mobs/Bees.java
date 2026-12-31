package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.heat.Temperatures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Bees stay at home below {@value #FLY_FROM} degrees. */
public final class Bees {
	private static final double FLY_FROM = 8;

	private Bees() {
	}

	public static boolean tooCold(Level level, BlockPos pos) {
		return Yearwheel.config().mobs.enabled && level instanceof ServerLevel && level.dimension() == Level.OVERWORLD
			&& Temperatures.at(level, pos) < FLY_FROM;
	}
}
