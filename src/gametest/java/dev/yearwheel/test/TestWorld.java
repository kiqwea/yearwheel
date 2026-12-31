package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

/** The world of the server tests begins in midwinter and not on a random day: tests of frost would fail in summer. */
public final class TestWorld implements ModInitializer {
	@Override
	public void onInitialize() {
		StrangeBlocks.register();

		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			Yearwheel.config().calendar.randomStart = false;
			Yearwheel.config().calendar.startSeason = 3;
			Yearwheel.config().calendar.startDay = 6;
			boolean pictures = FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;

			// The server tests stand in a desert: only the one for dunes wants them.
			if (!pictures) {
				Yearwheel.config().sand.dunes = false;
			}

			// The seed is another one every time, and with it the years of drought.
			if (!pictures || !System.getProperty("yearwheel.test.scene", "").equals("water")) {
				Yearwheel.config().weather.droughtChance = 0;
			}
		});
	}
}
