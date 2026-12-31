package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.client.ClientSeason;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.WorldClocks;

/** The calendar in a running game: start date, commands, sleep, restart, day length and sync to the client. */
public final class CalendarClientTest implements FabricClientGameTest {
	private static final long DAY = CalendarMath.DAY_TICKS;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("calendar")) {
			return;
		}

		TestWorldSave save;
		long saved;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time true");
			context.waitTicks(40);
			// A new world may start on any day; the rest of the test counts from a known one.
			System.out.println("[yearwheel-test] calendar: this new world started on " + date(server));
			server.runCommand("season set spring 4");
			context.waitTicks(40);

			long start = ticks(server);
			check(date(server).equals("SPRING 4"), "the date was not set: " + date(server));
			check(context.computeOnClient(minecraft -> ClientSeason.calendarTicks()) >= start - 40, "the client did not get the calendar");

			// Jumps of the clock: forward by less than a day counts, back or further does not.
			server.runCommand("time set 1000");
			context.waitTicks(5);
			long before = ticks(server);
			server.runCommand("time add 12000");
			context.waitTicks(5);
			near(ticks(server) - before, 12000, "time add 12000");
			before = ticks(server);
			server.runCommand("time set 100");
			context.waitTicks(5);
			near(ticks(server) - before, 0, "time set backwards");
			before = ticks(server);
			server.runCommand("time add 100000");
			context.waitTicks(5);
			near(ticks(server) - before, 0, "time add of more than a day");

			// Sleeping is a jump to the next morning.
			server.runCommand("time set midnight");
			context.waitTicks(5);
			before = ticks(server);
			server.runOnServer(minecraft -> minecraft.clockManager().moveToTimeMarker(
				minecraft.registryAccess().getOrThrow(WorldClocks.OVERWORLD), net.minecraft.world.clock.ClockTimeMarkers.WAKE_UP_FROM_SLEEP));
			context.waitTicks(5);
			near(ticks(server) - before, 6000, "sleeping");

			// Stopped day cycle stops the season.
			server.runCommand("gamerule advance_time false");
			context.waitTicks(5);
			before = ticks(server);
			context.waitTicks(40);
			near(ticks(server) - before, 0, "frozen time");
			server.runCommand("gamerule advance_time true");

			// Commands move the calendar and the client follows.
			server.runCommand("season set summer 7");
			context.waitTicks(5);
			check(date(server).equals("SUMMER 7"), "after set: " + date(server));
			check(context.computeOnClient(minecraft -> CalendarMath.season(ClientSeason.calendarTicks(), ClientSeason.config().calendar)) == Season.SUMMER, "the client is not in summer");

			// Midsummer: 13 minutes of day, 7 of night, so the light half of the clock runs slower than the dark one.
			server.runCommand("time set 1000");
			context.waitTicks(5);
			near(rate(server), 10 / 13.0, "day rate in midsummer");
			server.runCommand("time set 13000");
			context.waitTicks(5);
			near(rate(server), 10 / 7.0, "night rate in midsummer");
			server.runCommand("time set 1000");
			context.waitTicks(5);
			long clock = clock(server);
			context.waitTicks(130);
			near(clock(server) - clock, 100, "clock ticks in 130 game ticks of a summer day");

			// An admin's own speed is left alone until it is back to normal.
			server.runCommand("time rate 3");
			context.waitTicks(10);
			near(rate(server), 3, "speed chosen by an admin");
			server.runCommand("time rate 1");
			context.waitTicks(10);
			near(rate(server), 10 / 13.0, "speed after the admin went back to normal");

			server.runCommand("season add 10");
			context.waitTicks(5);
			check(date(server).equals("AUTUMN 5"), "after add: " + date(server));
			server.runCommand("season temp");
			saved = ticks(server);
			save = world.getWorldSave();
		}

		// Restart: the date is where it was.
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			context.waitTicks(10);
			long after = ticks(server);
			check(after - saved >= 0 && after - saved < 600, "after a restart the calendar moved from " + saved + " to " + after);
			check(date(server).equals("AUTUMN 5"), "after a restart: " + date(server));
			near(context.computeOnClient(minecraft -> (double) ClientSeason.calendarTicks()) - after, 0, "client after rejoin", 40);
		}

		System.out.println("[yearwheel-test] calendar passed");
	}

	private static long ticks(TestServerContext server) {
		return server.computeOnServer(SeasonService::ticks);
	}

	private static String date(TestServerContext server) {
		long ticks = ticks(server);
		return CalendarMath.season(ticks, Yearwheel.config().calendar) + " " + CalendarMath.day(ticks, Yearwheel.config().calendar);
	}

	private static long clock(TestServerContext server) {
		return server.computeOnServer(minecraft -> instance(minecraft).totalTicks());
	}

	private static double rate(TestServerContext server) {
		return server.computeOnServer(minecraft -> (double) instance(minecraft).rate());
	}

	private static net.minecraft.world.clock.ServerClockManager.ServerClockInstance instance(MinecraftServer server) {
		return server.clockManager().getInstance(server.registryAccess().getOrThrow(WorldClocks.OVERWORLD));
	}

	/** Commands and the test run a few ticks apart, so counts of ticks get a little slack. */
	private static void near(long actual, long expected, String what) {
		near((double) actual, expected, what, 20);
	}

	private static void near(double actual, double expected, String what) {
		near(actual, expected, what, 0.001);
	}

	private static void near(double actual, double expected, String what, double slack) {
		check(Math.abs(actual - expected) <= slack, what + ": expected " + expected + ", got " + actual);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
