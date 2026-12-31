package dev.yearwheel.test;

import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/** Frost at the edges of the screen: a little cold and very cold, by day and by night, and in powder snow. */
public final class FrostClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("frost")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "natural_health_regeneration", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			// The size of a common screen, so the interface has its real scale.
			context.getInput().resizeWindow(1920, 1080);
			server.runCommand("weather clear");
			server.runCommand("season set winter 6");
			server.runCommand("tp @a 0 -60 0 0 0");
			server.runCommand("place feature minecraft:spruce -7 -60 14");
			server.runCommand("place feature minecraft:spruce 9 -60 18");
			server.runCommand("gamemode survival @a");

			for (String time : new String[]{"day", "night"}) {
				server.runCommand("time set " + (time.equals("day") ? 3000 : 18000));
				context.waitTicks(100);
				set(context, server, 0);
				BufferedImage clean = shot(context, time + "-none");

				for (int warmth : new int[]{-45, -65, -90}) {
					set(context, server, warmth);
					double share = Screens.difference(clean, shot(context, time + warmth));
					System.out.println("[yearwheel-test] frost " + time + " " + warmth + ": " + share);
					Screens.check(share > 0.02, "no frost on the screen: " + share);
				}
			}

			// Powder snow, with a warm body: the same frost instead of the snowflakes of the game.
			server.runCommand("setblock 0 -60 0 minecraft:powder_snow");
			server.runCommand("setblock 0 -59 0 minecraft:powder_snow");

			for (int i = 0; i < 20; i++) {
				server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), BodyState.RESTED));
				context.waitTicks(10);
			}

			Screens.check(context.computeOnClient(minecraft -> minecraft.player.isFullyFrozen()), "not frozen in powder snow");
			shot(context, "powder-snow");
		}

		System.out.println("[yearwheel-test] frost passed");
	}

	private static void set(ClientGameTestContext context, TestServerContext server, int warmth) {
		for (int i = 0; i < 8; i++) {
			server.runOnServer(minecraft -> BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), new BodyState(warmth, 0, 0)));
			context.waitTicks(10);
		}
	}

	private static BufferedImage shot(ClientGameTestContext context, String name) {
		try {
			return ImageIO.read(context.takeScreenshot(TestScreenshotOptions.of("frost-" + name).disableCounterPrefix().withSize(1920, 1080)).toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
