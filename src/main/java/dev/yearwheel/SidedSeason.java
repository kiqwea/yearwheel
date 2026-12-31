package dev.yearwheel;

import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Date and config for code that runs on both sides: a client uses what its server sent. */
public final class SidedSeason {
	private static volatile LongSupplier clientTicks = () -> -1;
	private static volatile LongSupplier clientStorm = () -> -1;
	private static volatile IntSupplier clientWind = () -> 0;
	private static volatile Supplier<YearwheelConfig> clientConfig = Yearwheel::config;

	private SidedSeason() {
	}

	public static void setClient(LongSupplier ticks, LongSupplier storm, IntSupplier wind, Supplier<YearwheelConfig> config) {
		clientStorm = storm;
		clientWind = wind;
		clientTicks = ticks;
		clientConfig = config;
	}

	/** Negative on a client whose server does not run the mod. */
	public static long ticks(Level level) {
		return level instanceof ServerLevel server ? SeasonService.ticks(server.getServer()) : clientTicks.getAsLong();
	}

	/** Calendar ticks since the last storm, negative if there was none or the date has been set back since. */
	public static long sinceStorm(Level level) {
		long storm = level instanceof ServerLevel server ? SeasonService.lastStorm(server.getServer()) : clientStorm.getAsLong();
		return storm < 0 ? -1 : ticks(level) - storm;
	}

	/** What tells the wind of this world from that of others. */
	public static int windSalt(Level level) {
		return level instanceof ServerLevel server ? SeasonService.windSalt(server.getServer()) : clientWind.getAsInt();
	}

	public static YearwheelConfig config(Level level) {
		return level instanceof ServerLevel ? Yearwheel.config() : clientConfig.get();
	}
}
