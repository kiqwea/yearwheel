package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.client.heat.TemperatureOverlay;
import dev.yearwheel.client.heat.WarmGround;
import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import java.awt.image.BufferedImage;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** What a player sees of the heat: numbers, thermometer, glowing stone, and grass that stays green by a fire. */
public final class HeatClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int MINUTE = 240;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (Screens.scene("load")) {
			load(context);
		}

		if (!Screens.scene("heat")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("weather clear");
			server.runCommand("time set 5000");
			server.runCommand("season set winter 7");
			server.runCommand("gamemode creative @a");
			context.waitTicks(60);
			house(context, server);
			campfire(context, server);
			lava(context, server);
		}

		System.out.println("[yearwheel-test] heat passed");
	}

	private static void house(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("fill 0 %d 0 8 %d 8 minecraft:stone_bricks hollow".formatted(GROUND - 1, GROUND + 4));
		server.runCommand("fill 0 %d 0 8 %d 8 minecraft:oak_planks".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 0 %d 0 8 %d 8 minecraft:oak_planks".formatted(GROUND + 4, GROUND + 4));
		server.runCommand("fill 3 %d 8 5 %d 8 minecraft:glass_pane".formatted(GROUND + 1, GROUND + 2));
		server.runCommand("setblock 1 %d 4 minecraft:furnace[facing=east,lit=true]".formatted(GROUND));
		server.runCommand("setblock 7 %d 7 minecraft:lantern".formatted(GROUND));
		server.runCommand("tp @a 7 %d 1.5 40 0".formatted(GROUND));
		context.waitTicks(40);
		int before = context.computeOnClient(minecraft -> TemperatureOverlay.count());
		advance(server, 3 * MINUTE);
		context.getInput().pressKey(InputConstants.KEY_H);
		context.waitFor(minecraft -> TemperatureOverlay.count() > 0);
		context.waitTicks(80);
		int air = context.computeOnClient(minecraft -> TemperatureOverlay.count());
		Screens.shot(context, "heat-air");
		context.getInput().pressKey(InputConstants.KEY_H);
		context.waitFor(minecraft -> TemperatureOverlay.count() == 0);

		server.runCommand("item replace entity @a weapon.mainhand with yearwheel:thermometer");
		context.waitFor(minecraft -> TemperatureOverlay.count() > 0);
		context.waitTicks(20);
		Screens.shot(context, "heat-thermometer");
		server.runCommand("item replace entity @a weapon.mainhand with minecraft:air");
		context.waitFor(minecraft -> TemperatureOverlay.count() == 0);
		System.out.println("[yearwheel-test] numbers in the air of a room: " + air);
		Screens.check(before == 0, "numbers without a request");
		Screens.check(air > 50, "only " + air + " numbers in a room");
	}

	private static void campfire(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("setblock 40 %d 40 minecraft:campfire".formatted(GROUND));
		server.runCommand("tp @a 40.5 %d 33 0 40".formatted(GROUND + 5));
		context.waitTicks(60);
		server.runCommand("fill 28 %d 28 52 %d 52 minecraft:air replace minecraft:snow".formatted(GROUND, GROUND + 1));
		context.waitTicks(20);
		Screens.shot(context, "heat-campfire-before");
		advance(server, 2 * MINUTE);
		context.waitFor(minecraft -> WarmGround.at(new BlockPos(41, GROUND, 41)) > 5, 600);
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() == 0);
		context.waitTicks(40);
		Screens.shot(context, "heat-campfire");
		Screens.check(context.computeOnClient(minecraft -> WarmGround.at(new BlockPos(48, GROUND, 40))) == 0, "the ground is warm far from the fire");
	}

	private static void lava(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("fill 80 %d 80 100 %d 96 minecraft:stone".formatted(GROUND - 3, GROUND - 1));
		server.runCommand("fill 84 %d 88 87 %d 91 minecraft:lava".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 88 %d 89 100 %d 90 minecraft:waxed_copper_block".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 82 %d 88 83 %d 91 minecraft:sand".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("time set 13500");
		server.runCommand("tp @a 88 %d 84 0 40".formatted(GROUND + 4));
		context.waitTicks(60);
		// Snow lies evenly at first, also on the copper.
		server.runCommand("fill 80 %d 80 104 %d 100 minecraft:air".formatted(GROUND, GROUND + 1));
		server.runCommand("fill 88 %d 80 104 %d 100 minecraft:snow".formatted(GROUND, GROUND));
		context.waitTicks(20);
		BufferedImage cold = Screens.shot(context, "heat-lava-before");
		advance(server, 6 * MINUTE);
		// A minute of melting. The rate does not depend on the tick speed, but chance evens out with more ticks.
		server.runCommand("gamerule random_tick_speed 300");
		context.waitTicks(1200);
		server.runCommand("gamerule random_tick_speed 3");
		context.waitFor(minecraft -> GlowRenderer.count() > 0);
		context.waitTicks(20);
		BufferedImage hot = Screens.shot(context, "heat-lava");
		int glowing = context.computeOnClient(minecraft -> GlowRenderer.count());
		server.runCommand("item replace entity @a weapon.mainhand with yearwheel:thermometer");
		server.runCommand("tp @a 90 %d 86 20 50".formatted(GROUND));
		context.waitTicks(60);
		Screens.shot(context, "heat-lava-thermometer");
		int onCopper = snow(server, 89, 90);
		int beside = snow(server, 112, 113);
		System.out.println("[yearwheel-test] snow on the copper path " + onCopper + ", far from it " + beside);
		Screens.check(onCopper <= 3, "snow lies on hot copper: " + onCopper);
		Screens.check(beside == 26, "snow far from the copper melted: " + beside);
		System.out.println("[yearwheel-test] glowing blocks " + glowing + ", heat: " + describe(server));
		Screens.check(glowing > 8, "hardly anything glows: " + glowing);
		Screens.check(Screens.difference(cold, hot) > 0.002, "the glow is not visible");
	}

	private static int snow(TestServerContext server, int fromZ, int toZ) {
		return server.computeOnServer(minecraft -> {
			int count = 0;

			for (BlockPos pos : BlockPos.betweenClosed(88, GROUND, fromZ, 100, GROUND, toZ)) {
				count += minecraft.overworld().getBlockState(pos).is(Blocks.SNOW) ? 1 : 0;
			}

			return count;
		});
	}

	/** Caves full of lava in a real world: far more sources than any base has. */
	private static void load(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("yearwheel");
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamemode spectator @a");
			context.waitTicks(100);

			for (int height : new int[]{-50, 70}) {
				server.runCommand("tp @a 200 %d 200".formatted(height));
				context.waitTicks(200);

				for (int part = 0; part < 4; part++) {
					context.waitTicks(300);
					System.out.println("[yearwheel-test] real world at height " + height + ": " + describe(server));
				}
			}

			double average = server.computeOnServer(minecraft -> HeatField.of(minecraft.overworld()).load().averageMs());
			Screens.check(average < 2, "heat takes " + average + " ms per tick");
		}
	}

	private static String describe(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			HeatLevel.Load now = HeatField.of(minecraft.overworld()).load();
			return String.format(Locale.ROOT, "%d sections, %d warm, average %.2f ms, worst %.2f ms, thinning %d",
				now.sections(), now.warm(), now.averageMs(), now.worstMs(), now.thinning());
		});
	}

	private static void advance(TestServerContext server, int steps) {
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(steps));
	}
}
