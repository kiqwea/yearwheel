package dev.yearwheel.test;

import dev.yearwheel.client.heat.Smoke;
import dev.yearwheel.heat.HeatField;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** A room full of smoke as a player meets it: puffs, a grey veil, and damage to the one who stays. */
public final class SmokeClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int MINUTE = 240;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("smoke")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule natural_health_regeneration false");
			server.runCommand("weather clear");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("season set summer 7");
			server.runCommand("time set 5000");
			server.runCommand("gamemode creative @a");
			context.waitTicks(60);

			server.runCommand("fill 0 %d 0 8 %d 8 minecraft:stone_bricks hollow".formatted(GROUND - 1, GROUND + 4));
			server.runCommand("setblock 2 %d 2 minecraft:campfire".formatted(GROUND));
			server.runCommand("setblock 1 %d 7 minecraft:lantern".formatted(GROUND));
			server.runCommand("setblock 7 %d 7 minecraft:lantern".formatted(GROUND));
			server.runCommand("tp @a 7 %d 6.5 140 5".formatted(GROUND));
			context.waitTicks(40);
			advance(server, MINUTE / 2);
			context.waitTicks(40);
			context.takeScreenshot("smoke-ceiling");
			int puffs = context.computeOnClient(minecraft -> Smoke.points());
			Screens.check(puffs > 10, "no smoke to see: " + puffs);
			Screens.check(context.computeOnClient(minecraft -> Smoke.veil()) == 0, "the veil is on with a clear head");

			advance(server, 4 * MINUTE);
			server.runCommand("gamemode survival @a");
			context.waitTicks(100);
			// At the size of the window: the HUD, and so the veil, is laid out for it.
			context.takeScreenshot("smoke-full");
			float veil = context.computeOnClient(minecraft -> Smoke.veil());
			float early = health(server);
			context.waitTicks(220);
			float late = health(server);
			System.out.println("[yearwheel-test] smoke: veil " + veil + ", health " + early + " after 5 seconds, " + late + " after 16");
			Screens.check(veil > 0.3F, "no veil in the smoke: " + veil);
			Screens.check(early == 20, "damage too soon: " + early);
			Screens.check(late <= 18 && late >= 14, "health after 16 seconds in smoke: " + late);
			server.runCommand("gamemode creative @a");
		}

		System.out.println("[yearwheel-test] smoke passed");
	}

	private static float health(TestServerContext server) {
		return server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().getHealth());
	}

	private static void advance(TestServerContext server, int steps) {
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(steps));
	}
}
