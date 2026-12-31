package dev.yearwheel.test;

import dev.yearwheel.nature.RoofSnow;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/** A plank roof giving way as seen from inside: cracks and dust first, then holes and snow on the floor. */
public final class RoofClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int ROOF = GROUND + 3;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("roof")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode creative @a");
			server.runCommand("weather clear");
			server.runCommand("time set 5000");
			server.runCommand("season set winter 6");
			server.runCommand("tp @a 0 %d -12 0 20".formatted(GROUND + 6));
			context.waitTicks(200);
			server.runCommand("fill -5 %d -5 5 %d 5 minecraft:oak_planks hollow".formatted(GROUND - 1, ROOF));
			server.runCommand("fill -5 %d -5 5 %d 5 minecraft:snow[layers=8]".formatted(ROOF + 1, ROOF + 1));
			server.runCommand("setblock -4 %d -4 minecraft:lantern".formatted(GROUND));
			server.runCommand("setblock 4 %d -4 minecraft:lantern".formatted(GROUND));
			server.runCommand("setblock -4 %d 4 minecraft:lantern".formatted(GROUND));
			server.runCommand("setblock 4 %d 4 minecraft:lantern".formatted(GROUND));
			server.runCommand("tp @a 0.5 %d -3.5 0 -35".formatted(GROUND));
			context.waitTicks(40);
			int warned = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();
				int count = 0;

				for (BlockPos pos : BlockPos.betweenClosed(-5, ROOF + 1, -5, 5, ROOF + 1, 5)) {
					if (RoofSnow.warn(level, pos, level.getRandom())) {
						count++;
					}
				}

				return count;
			});
			Screens.check(warned == 9, "blocks in danger: " + warned);
			context.waitTicks(1100);
			Screens.shot(context, "roof-cracks");
			context.waitTicks(800);
			Screens.shot(context, "roof-fallen");
			int holes = server.computeOnServer(minecraft -> (int) BlockPos.betweenClosedStream(-5, ROOF, -5, 5, ROOF, 5)
				.filter(pos -> minecraft.overworld().getBlockState(pos).isAir()).count());
			System.out.println("[yearwheel-test] roof: " + holes + " holes after 95 seconds");
			Screens.check(holes == 9, "holes: " + holes);
		}

		System.out.println("[yearwheel-test] roof passed");
	}
}
