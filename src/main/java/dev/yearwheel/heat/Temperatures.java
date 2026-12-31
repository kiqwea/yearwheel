package dev.yearwheel.heat;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.climate.NetherClimate;
import dev.yearwheel.climate.WorldClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** The temperature of a block as the rules of the world see it: background plus heat. */
public final class Temperatures {
	private Temperatures() {
	}

	public static double at(Level level, BlockPos pos) {
		return background(level, pos) + HeatField.offset(level, pos) + netherLava(level, pos);
	}

	/** Lava of the Nether, where the heat model does not run. A client gets it together with the numbers it asks for. */
	public static double netherLava(Level level, BlockPos pos) {
		return level instanceof ServerLevel && level.dimension() == Level.NETHER ? NetherClimate.lava(level, pos, SidedSeason.config(level).climate) : 0;
	}

	/** Without the heat of sources, but with what walls keep out and in. */
	public static double background(Level level, BlockPos pos) {
		return WorldClimate.ambient(level, pos, SidedSeason.ticks(level), SidedSeason.config(level)).total()
			+ (level instanceof ServerLevel server ? ClosedAir.warmth(server, pos) : 0);
	}

	/** What a layer of snow feels: it also melts on a warm roof or a hot copper path in freezing air. */
	public static double underSnow(Level level, BlockPos pos) {
		return background(level, pos) + Math.max(HeatField.offset(level, pos), HeatField.offset(level, pos.below()));
	}

	/** At the ground under the open sky: no correction for depth. */
	public static double surface(Level level, BlockPos pos) {
		return WorldClimate.openAir(level, pos, SidedSeason.ticks(level), SidedSeason.config(level)) + HeatField.offset(level, pos);
	}

	/** What decides whether water freezes: warm water keeps itself open in cold air. */
	public static double atSurfaceOf(Level level, BlockPos water) {
		return WorldClimate.openAir(level, water.above(), SidedSeason.ticks(level), SidedSeason.config(level))
			+ Math.max(HeatField.offset(level, water), HeatField.offset(level, water.above()));
	}

	public static double dailyMean(Level level, BlockPos pos, long calendarTicks) {
		return WorldClimate.dailyMean(level, pos, calendarTicks, SidedSeason.config(level)) + HeatField.offset(level, pos);
	}
}
