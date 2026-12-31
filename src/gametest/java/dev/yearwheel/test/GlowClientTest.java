package dev.yearwheel.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.network.GlowPayload;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;

/**
 * The glow of hot blocks on screen, with the blocks given by the test. Run it for every backend, with and without Sodium:
 * {@code gradlew runClientGameTest -Pbackend=vulkan|opengl [-Pcompat=sodium]}.
 */
public final class GlowClientTest implements FabricClientGameTest {
	private static final String BACKEND = Screens.BACKEND;
	private static final String COMPAT = Screens.COMPAT;
	private static final int GROUND = -60;
	private static final int REBUILD_TICKS = 60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("glow")) {
			return;
		}

		String actual = context.computeOnClient(minecraft -> RenderSystem.getDevice().getDeviceInfo().backendName());
		System.out.println("[yearwheel-test] backend=" + actual + " compat=" + COMPAT);
		Screens.check(actual.toLowerCase(Locale.ROOT).contains(BACKEND), "expected backend " + BACKEND + " but the game runs on " + actual);
		Screens.check(FabricLoader.getInstance().isModLoaded("sodium") == COMPAT.contains("sodium"), "Sodium presence does not match " + COMPAT);

		// Fireflies of a summer night fly in front of the blocks and spoil the count.
		var atmosphere = dev.yearwheel.Yearwheel.config().visuals.atmosphere;
		double fireflies = atmosphere.fireflies;
		atmosphere.fireflies = 0;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.waitTicks(REBUILD_TICKS);
			context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			glow(context, server);
		} finally {
			atmosphere.fireflies = fireflies;
		}

		if (!Boolean.getBoolean("yearwheel.test.skipServer")) {
			dedicatedServer(context);
		}
	}

	private static void glow(ClientGameTestContext context, TestServerContext server) {
		// A new world starts on a random day, and mist hides the glow far away.
		server.runCommand("season set summer 7");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("weather clear");
		server.runCommand("time set midnight");
		server.runCommand("fill 100 %d 20 106 %d 20 minecraft:stone".formatted(GROUND, GROUND + 4));
		List<BlockPos> hot = List.of(new BlockPos(102, GROUND + 1, 20), new BlockPos(103, GROUND + 1, 20), new BlockPos(103, GROUND + 2, 20), new BlockPos(105, GROUND + 4, 20));

		for (int distance : new int[]{5, 25, 60}) {
			server.runCommand("tp @a 103.5 %d %d 0 4".formatted(GROUND + 2, 20 - distance));
			context.waitTicks(REBUILD_TICKS);
			int before = count(Screens.shot(context, "glow-" + distance + "-off"), GlowClientTest::isHot);
			send(context, server, hot);
			int first = count(Screens.shot(context, "glow-" + distance + "-on"), GlowClientTest::isHot);
			int min = first;
			int max = first;

			for (int frame = 0; frame < 5; frame++) {
				context.waitTick();
				int hotPixels = count(Screens.shot(context, "glow-" + distance + "-frame" + frame), GlowClientTest::isHot);
				min = Math.min(min, hotPixels);
				max = Math.max(max, hotPixels);
			}

			System.out.printf("[yearwheel-test] glow at %d: off=%d on=%d min=%d max=%d%n", distance, before, first, min, max);
			Screens.check(first > before + 20, "glow is not visible at " + distance);
			Screens.check(max - min <= Math.max(4, first / 50), "glow flickers at " + distance);
			send(context, server, List.of());
		}

		// Move along the wall at a flat angle: a layer that fights with the block face loses random patches between steps.
		// Close enough for the layer to be tens of pixels wide, otherwise pixel rounding alone gives jumps of 20%.
		send(context, server, hot);

		for (boolean improved : new boolean[]{false, true}) {
			context.runOnClient(minecraft -> minecraft.options.improvedTransparency().set(improved));
			context.waitTicks(REBUILD_TICKS);
			int previous = -1;

			for (int step = 0; step < 8; step++) {
				server.runCommand("tp @a %s %d 17 -75 0".formatted(String.format(Locale.ROOT, "%.2f", 95 - step * 0.25), GROUND + 1));
				context.waitTicks(4);
				int hotPixels = count(Screens.shot(context, "glow-flat-" + (improved ? "oit" : "normal") + "-" + step), GlowClientTest::isHot);
				System.out.printf("[yearwheel-test] flat angle, improved transparency %s, step %d: %d%n", improved, step, hotPixels);
				Screens.check(hotPixels > 100, "glow is not visible at a flat angle");
				Screens.check(previous < 0 || Math.abs(hotPixels - previous) < previous * 0.15, "glow breaks up at a flat angle");
				previous = hotPixels;
			}
		}

		context.runOnClient(minecraft -> minecraft.options.improvedTransparency().set(false));
	}

	private static void send(ClientGameTestContext context, TestServerContext server, List<BlockPos> hot) {
		long[] positions = hot.stream().mapToLong(BlockPos::asLong).toArray();
		byte[] strengths = new byte[positions.length];
		java.util.Arrays.fill(strengths, (byte) GlowPayload.FULL);
		server.runOnServer(minecraft -> minecraft.getPlayerList().getPlayers()
			.forEach(player -> ServerPlayNetworking.send(player, new GlowPayload(positions, strengths))));
		context.waitFor(minecraft -> GlowRenderer.count() == positions.length);
		context.waitTicks(3);
	}

	private static void dedicatedServer(ClientGameTestContext context) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(); var connection = server.connect()) {
			context.waitTicks(REBUILD_TICKS);
			Screens.check(server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayerCount()) == 1, "client did not join the dedicated server");
			Screens.check(context.computeOnClient(minecraft -> ClientSeason.calendarTicks()) >= 0, "the dedicated server did not sync the calendar");
			Screens.shot(context, "dedicated-server");
		}
	}

	private static boolean isHot(int rgb) {
		int r = rgb >> 16 & 255;
		int g = rgb >> 8 & 255;
		int b = rgb & 255;
		return r > 120 && r > g * 3 / 2 && r > b * 2;
	}

	private static int count(BufferedImage image, IntPredicate predicate) {
		return (int) java.util.Arrays.stream(image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth())).filter(predicate).count();
	}
}
