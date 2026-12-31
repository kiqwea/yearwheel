package dev.yearwheel.calendar;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;
import dev.yearwheel.network.CalendarPayload;
import dev.yearwheel.weather.FallHistory;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.clock.ClockState;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.ServerClockManager;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;

/** Server side of the calendar: moves it with the day clock, sets the length of the day and tells the clients. */
public final class SeasonService {
	private static final int SYNC_INTERVAL = 20;
	private static final int NEW_WORLD_TICKS = 200;

	private SeasonService() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SeasonService::tick);
		// The speed of the clock is saved with the world. Put it back, so a world without the mod runs normally.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> setRate(server, data(server), 1.0F));
	}

	public static long ticks(MinecraftServer server) {
		return data(server).calendarTicks;
	}

	/** Calendar ticks when a storm was last raging, negative if there was none yet. In freezing air it was a blizzard. */
	public static long lastStorm(MinecraftServer server) {
		return data(server).lastStorm;
	}

	public static void setLastStorm(MinecraftServer server, long ticks) {
		CalendarData data = data(server);
		data.lastStorm = ticks;
		data.setDirty();
		sync(server, data);
	}

	/** When rain and snow have been falling lately. */
	public static FallHistory falls(MinecraftServer server) {
		return data(server).falls;
	}

	/** A small number made from the seed. Clients get to know it, and the seed cannot be told from it. */
	public static int windSalt(MinecraftServer server) {
		long seed = server.overworld().getSeed();
		return (int) (FoliageModel.hash((int) seed, 74, (int) (seed >>> 32)) * 65536);
	}

	public static boolean paused(MinecraftServer server) {
		return data(server).paused;
	}

	public static void setPaused(MinecraftServer server, boolean paused) {
		CalendarData data = data(server);
		data.paused = paused;
		data.setDirty();
	}

	/** Moves the calendar to the given moment. Negative values count back from the start of a year. */
	public static void setTicks(MinecraftServer server, long ticks) {
		CalendarData data = data(server);
		long before = data.calendarTicks;
		data.calendarTicks = ticks < 0 ? Math.floorMod(ticks, CalendarMath.yearTicks(Yearwheel.config().calendar)) : ticks;

		// The days in between count as lived through, with the weather they would have had.
		if (data.calendarTicks >= before) {
			data.falls.imagine(before, data.calendarTicks, Yearwheel.config(), server.overworld().getRandom());
		} else {
			data.falls = FallHistory.imagined(data.calendarTicks, Yearwheel.config(), server.overworld().getRandom());
		}

		data.setDirty();
		applyDayLength(server, data);
		sync(server, data);
	}

	public static void sendTo(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerPlayNetworking.send(player, payload(server, data(server)));
	}

	private static void tick(MinecraftServer server) {
		CalendarData data = data(server);
		long clock = clockManager(server).getInstance(clock(server)).totalTicks();
		long advance = CalendarMath.advance(data.lastClockTicks, clock);

		if (advance != 0) {
			// Whoever sleeps through a snowfall finds its snow in the morning: the game ends it only when the night is over.
			boolean skipped = advance > SYNC_INTERVAL;

			if (skipped ? data.raining : server.overworld().isRaining()) {
				data.falls.record(data.calendarTicks, data.calendarTicks + advance, skipped ? data.storming : server.overworld().isThundering());
			}

			data.calendarTicks += advance;
		}

		data.raining = server.overworld().isRaining();
		data.storming = server.overworld().isThundering();

		if (data.lastClockTicks != clock) {
			data.lastClockTicks = clock;
			data.setDirty();
		}

		if (server.overworld().isThundering() && server.overworld().isRaining() && data.lastStorm != data.calendarTicks) {
			data.lastStorm = data.calendarTicks;
			data.setDirty();
		}

		applyDayLength(server, data);

		// Sleeping moves the clock a long way at once: tell the clients right away.
		if (advance > SYNC_INTERVAL || server.getTickCount() % SYNC_INTERVAL == 0) {
			sync(server, data);
		}
	}

	private static CalendarData data(MinecraftServer server) {
		CalendarData data = server.getDataStorage().computeIfAbsent(CalendarData.TYPE);

		if (data.calendarTicks < 0) {
			YearwheelConfig.Calendar calendar = Yearwheel.config().calendar;
			long clock = clockManager(server).getInstance(clock(server)).totalTicks();
			// A world that has only just been made may begin anywhere; one the mod is added to gets the set date.
			boolean fresh = server.overworld().getGameTime() < NEW_WORLD_TICKS;
			long start = fresh && calendar.randomStart
				? ThreadLocalRandom.current().nextLong(CalendarMath.yearTicks(calendar) / CalendarMath.DAY_TICKS) * CalendarMath.DAY_TICKS
				: CalendarMath.ticksOf(Season.values()[calendar.startSeason], calendar.startDay, calendar);
			// The time of day is taken from the clock, so calendar days turn over at sunrise.
			data.calendarTicks = start + Math.floorMod(clock, (long) CalendarMath.DAY_TICKS);
			data.lastClockTicks = clock;
			data.setDirty();
		}

		if (data.falls == null) {
			data.falls = FallHistory.imagined(data.calendarTicks, Yearwheel.config(), server.overworld().getRandom());
			data.setDirty();
		}

		return data;
	}

	private static void applyDayLength(MinecraftServer server, CalendarData data) {
		YearwheelConfig config = Yearwheel.config();
		float target = config.dayLength.enabled
			? CalendarMath.clockRate(data.calendarTicks, clockManager(server).getInstance(clock(server)).totalTicks(), config)
			: 1.0F;
		setRate(server, data, target);
	}

	private static void setRate(MinecraftServer server, CalendarData data, float target) {
		float current = clockManager(server).getInstance(clock(server)).rate();

		// Somebody used /time rate: leave the clock alone until it is back to normal speed.
		if (current != data.appliedRate && current != 1.0F) {
			return;
		}

		if (current != target) {
			clockManager(server).setRate(clock(server), target);
		}

		if (data.appliedRate != target) {
			data.appliedRate = target;
			data.setDirty();
		}
	}

	/** The clocks as they are saved: without the speed the mod has set, which is put back on the first tick. */
	public static PackedClockStates withNormalSpeed(MinecraftServer server, PackedClockStates states) {
		ClockState state = states.clocks().get(clock(server));

		if (state == null || state.rate() == 1.0F) {
			return states;
		}

		CalendarData data = server.getDataStorage().get(CalendarData.TYPE);

		// Somebody used /time rate: that speed is part of the world.
		if (data == null || state.rate() != data.appliedRate) {
			return states;
		}

		Map<Holder<WorldClock>, ClockState> clocks = new HashMap<>(states.clocks());
		clocks.put(clock(server), new ClockState(state.totalTicks(), state.partialTick(), 1.0F, state.paused()));
		return new PackedClockStates(clocks);
	}

	private static CalendarPayload payload(MinecraftServer server, CalendarData data) {
		return new CalendarPayload(data.calendarTicks, data.lastStorm, windSalt(server));
	}

	private static void sync(MinecraftServer server, CalendarData data) {
		CalendarPayload payload = payload(server, data);

		for (ServerPlayer player : PlayerLookup.all(server)) {
			if (ServerPlayNetworking.canSend(player, CalendarPayload.TYPE)) {
				ServerPlayNetworking.send(player, payload);
			}
		}
	}

	private static ServerClockManager clockManager(MinecraftServer server) {
		return server.clockManager();
	}

	private static Holder<WorldClock> clock(MinecraftServer server) {
		return server.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
	}
}
