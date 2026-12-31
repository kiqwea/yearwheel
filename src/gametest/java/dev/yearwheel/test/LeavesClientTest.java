package dev.yearwheel.test;

import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.season.SeasonalAtmosphere;
import dev.yearwheel.client.season.SeasonalLook;
import java.awt.image.BufferedImage;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.GraphicsPreset;

/** Bare branches with the video setting "see-through leaves" on and off: the gaps between them stay open either way. */
public final class LeavesClientTest implements FabricClientGameTest {
	/** High above the flat ground, so that only the sky is behind the leaves. */
	private static final int Y = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("leaves")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule random_tick_speed 0");
			server.runCommand("weather clear");
			server.runCommand("time set 5000");
			server.runCommand("gamemode spectator @a");
			context.runOnClient(minecraft -> {
				if (!minecraft.gui.hud.isHidden()) {
					minecraft.gui.hud.toggle();
				}
			});
			// Left: branches with only the sky behind them. Right: the same in front of a wall of spruce leaves.
			fill(server, -9, 20, -2, 20, "birch_leaves");
			fill(server, 2, 20, 9, 20, "oak_leaves");
			fill(server, 2, 21, 9, 21, "spruce_leaves");
			server.runCommand("tp @a 0.5 %d 10.5 0 0".formatted(Y + 2));
			context.waitTicks(60);

			cutout(context, true);
			season(context, server, "summer 7");
			BufferedImage summerFine = Screens.shot(context, "leaves-summer-see-through");
			season(context, server, "winter 7");
			BufferedImage fine = Screens.shot(context, "leaves-winter-see-through");
			cutout(context, false);
			BufferedImage fast = Screens.shot(context, "leaves-winter-solid");
			season(context, server, "summer 7");
			BufferedImage summerFast = Screens.shot(context, "leaves-summer-solid");
			// The whole "Fast" preset at once: other mipmaps and filters as well.
			season(context, server, "winter 7");
			context.runOnClient(minecraft -> GraphicsPreset.FAST.apply(minecraft));
			context.waitTicks(200);
			BufferedImage preset = Screens.shot(context, "leaves-winter-fast-preset");

			double open = sky(fine, true);
			double closed = sky(fast, true);
			double wall = sky(fast, false);
			double wallPreset = sky(preset, false);
			double presetOpen = sky(preset, true);
			double summer = sky(summerFine, true);
			double solid = sky(summerFast, true);
			System.out.printf(Locale.ROOT, "[yearwheel-test] leaves: sky through branches see-through=%.3f solid=%.3f, through the wall=%.4f, summer see-through=%.3f solid=%.3f, fast preset=%.3f, wall %.4f%n",
				open, closed, wall, summer, solid, presetOpen, wallPreset);
			Screens.check(open > 0.3, "no sky between the branches: " + open);
			Screens.check(Math.abs(open - closed) < 0.02, "the gaps between branches depend on the setting: " + open + ", " + closed);
			Screens.check(Math.abs(open - presetOpen) < 0.05, "the gaps between branches depend on the preset: " + open + ", " + presetOpen);
			Screens.check(wallPreset < 0.001, "leaves behind bare branches have holes with the fast preset: " + wallPreset);
			Screens.check(wall < 0.001, "leaves behind bare branches have holes: " + wall);
			Screens.check(solid < 0.001, "summer leaves are not solid with the setting off: " + solid);
		}

		System.out.println("[yearwheel-test] leaves passed");
	}

	private static void fill(TestServerContext server, int x, int z, int toX, int toZ, String leaves) {
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s[persistent=false,distance=1]".formatted(x, Y, z, toX, Y + 6, toZ, leaves));
	}

	private static void cutout(ClientGameTestContext context, boolean on) {
		context.runOnClient(minecraft -> minecraft.options.cutoutLeaves().set(on));
		context.waitTicks(80);
	}

	private static void season(ClientGameTestContext context, TestServerContext server, String date) {
		server.runCommand("season set " + date);
		long ticks = server.computeOnServer(dev.yearwheel.calendar.SeasonService::ticks);
		context.waitFor(minecraft -> ClientSeason.calendarTicks() == ticks);
		context.waitTicks(3);
		context.runOnClient(minecraft -> SeasonalAtmosphere.settle());
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() == 0, 2000);
		context.waitTicks(60);
	}

	/** Share of sky in the middle of one of the two squares of leaves. South is ahead, so east is on the left. */
	private static double sky(BufferedImage image, boolean branches) {
		int from = branches ? 760 : 320;
		int count = 0;

		for (int y = 260; y < 460; y++) {
			for (int x = from; x < from + 200; x++) {
				int rgb = image.getRGB(x, y);

				if ((rgb & 255) > (rgb >> 8 & 255) + 15 && (rgb & 255) > 150) {
					count++;
				}
			}
		}

		return count / 40000.0;
	}
}
