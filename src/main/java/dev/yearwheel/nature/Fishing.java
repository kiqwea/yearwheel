package dev.yearwheel.nature;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Fish bite faster in spring; through a hole in the ice they are slow, but there may be treasure. */
public final class Fishing {
	private Fishing() {
	}

	public static double biteSpeed(ServerLevel level, BlockPos pos) {
		if (!NatureService.active(level)) {
			return 1;
		}

		YearwheelConfig config = SidedSeason.config(level);

		if (iceHole(level, pos)) {
			return config.plants.iceHoleBiteSpeed;
		}

		return CalendarMath.season(SidedSeason.ticks(level), config.calendar) == Season.SPRING ? config.plants.springBiteSpeed : 1;
	}

	/** Water with ice right around it. */
	public static boolean iceHole(ServerLevel level, BlockPos pos) {
		int ice = 0;

		for (BlockPos side : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 0, 2))) {
			if (SeasonIce.isIce(level.getBlockState(side)) && ++ice >= 4) {
				return true;
			}
		}

		return false;
	}
}
