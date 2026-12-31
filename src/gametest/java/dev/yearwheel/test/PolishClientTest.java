package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.client.body.BodyHud;
import dev.yearwheel.client.body.BreathPuffs;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.nature.SeasonSnow;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;

/** Small things of the last stage: breath in the cold, paths in the snow, glow on stairs and slabs, notes on armor. */
public final class PolishClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("polish")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			context.getInput().resizeWindow(1280, 720);

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode creative @a");
			server.runCommand("time set 3000");
			server.runCommand("season set winter 6");
			server.runCommand("weather clear");
			debugScreen(context);
			breath(context, server);
			path(context, server);
			glow(context, server);
			armor(context, server);
		}

		System.out.println("[yearwheel-test] polish passed");
	}

	/** The text of F3 is in the corner of the thermometer. */
	private static void debugScreen(ClientGameTestContext context) {
		context.waitFor(minecraft -> BodyHud.shown());
		context.runOnClient(minecraft -> minecraft.debugEntries.setOverlayVisible(true));
		context.waitTicks(5);
		Screens.shot(context, "polish-debug");
		boolean covered = context.computeOnClient(minecraft -> BodyHud.shown());
		context.runOnClient(minecraft -> minecraft.debugEntries.setOverlayVisible(false));
		context.waitTicks(5);
		Screens.check(!covered && context.computeOnClient(minecraft -> BodyHud.shown()), "the thermometer covers the debug screen");
	}

	private static void breath(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("tp @a 0.5 %d 0.5 0 5".formatted(GROUND));
		context.waitTicks(200);
		// Dark behind them, or pale breath does not show against the sky.
		server.runCommand("fill -6 %d 7 7 %d 7 minecraft:spruce_planks".formatted(GROUND, GROUND + 4));
		server.runCommand("summon minecraft:villager -1.2 %d 4 {NoAI:1b,Rotation:[230f,0f]}".formatted(GROUND));
		server.runCommand("summon minecraft:cow 2.4 %d 4.5 {NoAI:1b,Rotation:[90f,0f]}".formatted(GROUND));
		int before = context.computeOnClient(minecraft -> BreathPuffs.puffs());

		for (int i = 0; i < 9; i++) {
			context.waitTicks(7);
			Screens.shot(context, "polish-breath-" + i);
		}

		int winter = context.computeOnClient(minecraft -> BreathPuffs.puffs()) - before;
		server.runCommand("season set summer 6");
		context.waitTicks(80);
		before = context.computeOnClient(minecraft -> BreathPuffs.puffs());
		context.waitTicks(100);
		int summer = context.computeOnClient(minecraft -> BreathPuffs.puffs()) - before;
		System.out.printf("[yearwheel-test] puffs of breath: winter %d, summer %d%n", winter, summer);
		Screens.check(winter > 10 && summer == 0, "breath: winter " + winter + ", summer " + summer);
		server.runCommand("kill @e[type=!minecraft:player]");
		server.runCommand("season set winter 6");
		context.waitTicks(100);
	}

	private static void path(ClientGameTestContext context, TestServerContext server) {
		server.runOnServer(minecraft -> {
			for (BlockPos pos : BlockPos.betweenClosed(-8, GROUND, 20, 8, GROUND, 50)) {
				SeasonSnow.set(minecraft.overworld(), pos.immutable(), 5);
			}
		});
		server.runCommand("gamemode survival @a");
		server.runCommand("effect give @a minecraft:resistance infinite 4 true");

		for (int i = 0; i < 14; i++) {
			server.runCommand("tp @a 0.5 %s %s %d 20".formatted(GROUND + 0.5, i % 2 == 0 ? "26.5" : "40.5", i % 2 == 0 ? 0 : 180));
			context.waitTicks(3);
			context.getInput().holdKeyFor(InputConstants.KEY_W, 62);
		}

		double[] depth = server.computeOnServer(minecraft -> {
			double[] sums = new double[2];

			for (int z = 29; z < 38; z++) {
				sums[0] += SeasonSnow.depth(minecraft.overworld(), new BlockPos(0, GROUND, z)) / 9.0;
				sums[1] += SeasonSnow.depth(minecraft.overworld(), new BlockPos(4, GROUND, z)) / 9.0;
			}

			return sums;
		});
		server.runCommand("gamemode creative @a");
		server.runCommand("tp @a 4 %d 22 20 30".formatted(GROUND + 5));
		context.waitTicks(30);
		Screens.shot(context, "polish-path");
		System.out.printf(Locale.ROOT, "[yearwheel-test] snow after 14 walks: path %.1f, beside it %.1f layers%n", depth[0], depth[1]);
		Screens.check(depth[0] > 0.9 && depth[0] < 2.5 && depth[1] > 4.9, "path " + depth[0] + ", beside " + depth[1]);
	}

	private static void glow(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("time set midnight");
		server.runCommand("tp @a 63.5 %d 56 0 25".formatted(GROUND + 3));
		context.waitTicks(100);
		server.runCommand("fill 60 %d 60 68 %d 62 minecraft:stone_bricks".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 60 %d 61 68 %d 61 minecraft:lava".formatted(GROUND, GROUND));
		server.runCommand("fill 60 %d 62 68 %d 62 minecraft:stone_bricks".formatted(GROUND, GROUND + 1));
		server.runCommand("setblock 59 %d 61 minecraft:stone_bricks".formatted(GROUND));
		server.runCommand("setblock 69 %d 61 minecraft:stone_bricks".formatted(GROUND));
		String[] blocks = {"stone_brick_stairs[facing=south]", "stone_brick_stairs[facing=north]", "stone_brick_slab", "stone_brick_slab[type=top]", "stone_bricks",
			"stone_brick_wall", "stone_brick_stairs[facing=south,half=top]", "stone_brick_stairs[facing=east]", "stone_bricks"};

		for (int i = 0; i < blocks.length; i++) {
			server.runCommand("setblock %d %d 60 minecraft:%s".formatted(60 + i, GROUND, blocks[i]));
		}

		context.waitTicks(40);
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(1000));
		context.waitTicks(40);
		Screens.shot(context, "polish-glow");
		long shaped = context.computeOnClient(minecraft -> GlowRenderer.hot().stream()
			.filter(pos -> !minecraft.level.getBlockState(pos).isCollisionShapeFullBlock(minecraft.level, pos)).count());
		System.out.println("[yearwheel-test] glowing stairs, slabs and walls: " + shaped);
		Screens.check(shaped >= 6, "only " + shaped + " stairs, slabs and walls glow");
	}

	private static void armor(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("time set 3000");
		server.runCommand("gamemode survival @a");

		for (String language : new String[]{"en_us", "ru_ru"}) {
			context.runOnClient(minecraft -> {
				minecraft.options.languageCode = language;
				minecraft.getLanguageManager().setSelected(language);
				minecraft.reloadResourcePacks();
			});
			context.waitTicks(100);
			server.runCommand("clear @a");
			server.runCommand("item replace entity @a armor.chest with minecraft:iron_chestplate");
			server.runOnServer(minecraft -> {
				var player = minecraft.getPlayerList().getPlayers().getFirst();
				dev.yearwheel.body.BodyService.set(player, new dev.yearwheel.body.BodyState(-60, 0, 0));
			});
			context.waitTicks(20);
			Screens.shot(context, "polish-cold-" + language);
			context.setScreen(() -> new InventoryScreen(net.minecraft.client.Minecraft.getInstance().player));
			context.waitTicks(5);
			// The slot of the chestplate, second from the top on the left of the inventory.
			double[] at = context.computeOnClient(minecraft -> new double[]{
				(minecraft.getWindow().getGuiScaledWidth() / 2.0 - 88 + 16) * minecraft.getWindow().getGuiScale(),
				(minecraft.getWindow().getGuiScaledHeight() / 2.0 - 83 + 34) * minecraft.getWindow().getGuiScale()});
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(5);
			Screens.shot(context, "polish-armor-" + language);
			context.setScreen(() -> null);
		}
	}
}
