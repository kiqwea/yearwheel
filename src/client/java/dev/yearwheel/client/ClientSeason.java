package dev.yearwheel.client;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.network.CalendarPayload;
import dev.yearwheel.network.ConfigPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * What the client knows about the server's calendar. Use it together with {@code WorldClimate} to get the same
 * temperatures the server computes.
 */
public final class ClientSeason {
	private static volatile long calendarTicks = -1;
	private static volatile long lastStorm = -1;
	private static volatile int windSalt;
	private static volatile YearwheelConfig config = new YearwheelConfig();

	private ClientSeason() {
	}

	/** Negative while not on a server that runs the mod. */
	public static long calendarTicks() {
		return calendarTicks;
	}

	public static long lastStorm() {
		return lastStorm;
	}

	public static int windSalt() {
		return windSalt;
	}

	public static YearwheelConfig config() {
		return config;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(CalendarPayload.TYPE, (payload, context) -> {
			calendarTicks = payload.calendarTicks();
			lastStorm = payload.lastStorm();
			windSalt = payload.windSalt();
		});
		ClientPlayNetworking.registerGlobalReceiver(ConfigPayload.TYPE, (payload, context) -> {
			try {
				config = ConfigIO.parse(payload.json());
				SeasonalLook.configChanged();
			} catch (RuntimeException e) {
				Yearwheel.LOGGER.error("The server sent a config this version cannot read", e);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			calendarTicks = -1;
			lastStorm = -1;
			config = new YearwheelConfig();
		});
	}
}
