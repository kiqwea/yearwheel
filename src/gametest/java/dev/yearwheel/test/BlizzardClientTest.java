package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.nature.LooseSnow;
import dev.yearwheel.nature.SeasonSnow;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/** The land after a blizzard: drifts to look at, and loose snow a player wades through, the same on both sides. */
public final class BlizzardClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int SIZE = 40;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("blizzard")) {
			return;
		}

		// From the north, at the side of the cabin one sees.
		Yearwheel.config().wind.from = 0;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode creative @a");
			server.runCommand("time set 5000");
			server.runCommand("season set winter 6");
			server.runCommand("tp @a 0 %d 0 0 0".formatted(GROUND + 9));
			context.waitTicks(200);
			server.runCommand("fill -30 %d -10 30 %d 40 minecraft:air replace minecraft:snow".formatted(GROUND, GROUND + 1));
			// A cabin with a door.
			server.runCommand("fill 5 %d 24 17 %d 30 minecraft:oak_planks hollow".formatted(GROUND - 1, GROUND + 4));
			server.runCommand("setblock 11 %d 24 minecraft:oak_door[facing=south,half=lower]".formatted(GROUND));
			server.runCommand("setblock 11 %d 24 minecraft:oak_door[facing=south,half=upper]".formatted(GROUND + 1));
			// Things for the wind to lean on: a rock, a fence, a trunk and a step in the ground.
			server.runCommand("fill -4 %d 22 -3 %d 23 minecraft:stone".formatted(GROUND, GROUND + 1));
			server.runCommand("fill -14 %d 30 -2 %d 30 minecraft:spruce_fence".formatted(GROUND, GROUND));
			server.runCommand("fill 1 %d 20 1 %d 20 minecraft:spruce_log".formatted(GROUND, GROUND + 4));
			server.runCommand("fill -30 %d 34 3 %d 44 minecraft:grass_block".formatted(GROUND, GROUND));
			server.runCommand("weather thunder");
			context.waitTicks(150);
			// The snow of a long blizzard at once.
			int deepest = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();
				int most = 0;

				for (BlockPos column : BlockPos.betweenClosed(-SIZE, 0, -SIZE, SIZE, 0, SIZE)) {
					BlockPos pos = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, column);

					for (int i = 0; i < 80; i++) {
						SeasonSnow.fall(level, pos, true, level.getRandom(), Yearwheel.config());
					}

					most = Math.max(most, SeasonSnow.depth(level, pos));
				}

				return most;
			});
			server.runCommand("weather clear");
			context.waitTicks(200);
			server.runCommand("tp @a 4 %d 17 -40 25".formatted(GROUND + 4));
			context.waitTicks(40);
			Screens.shot(context, "blizzard-cabin");
			server.runCommand("tp @a -6 %d 12 -20 22".formatted(GROUND + 7));
			context.waitTicks(40);
			Screens.shot(context, "blizzard-things");
			server.runCommand("tp @a 17 %d 37 140 25".formatted(GROUND + 4));
			context.waitTicks(40);
			Screens.shot(context, "blizzard-lee");
			server.runCommand("tp @a 0 %d -18 20 18".formatted(GROUND + 5));
			context.waitTicks(40);
			Screens.shot(context, "blizzard-drifts");
			Screens.check(deepest > 8 && deepest <= 16, "the deepest drift has " + deepest + " layers");

			// Even snow for a fair race.
			Yearwheel.config().snow.treadChance = 0;
			server.runOnServer(minecraft -> {
				for (BlockPos pos : BlockPos.betweenClosed(-6, GROUND, -12, 6, GROUND, 30)) {
					SeasonSnow.set(minecraft.overworld(), pos.immutable(), pos.getZ() > 24 ? 0 : 7);
				}
			});
			server.runCommand("gamemode survival @a");
			server.runCommand("effect give @a minecraft:resistance 600 4 true");
			double bare = run(context, server, "bare");
			server.runCommand("item replace entity @a armor.feet with minecraft:leather_boots");
			double boots = run(context, server, "boots");
			server.runCommand("item replace entity @a armor.feet with minecraft:air");
			server.runCommand("season add 2");
			context.waitTicks(100);
			server.runOnServer(minecraft -> {
				for (BlockPos pos : BlockPos.betweenClosed(-6, GROUND, -12, 6, GROUND, 24)) {
					SeasonSnow.set(minecraft.overworld(), pos.immutable(), 7);
				}
			});
			double settled = run(context, server, "settled");
			System.out.printf(java.util.Locale.ROOT, "[yearwheel-test] blocks in 3 seconds: loose snow %.1f, in leather boots %.1f, settled snow %.1f; deepest drift %d%n",
				bare, boots, settled, deepest);
			Screens.check(bare < settled * 0.8 && bare > settled * 0.5, "loose snow does not slow right: " + bare + " of " + settled);
			Screens.check(boots > settled * 0.9, "leather boots do not help: " + boots + " of " + settled);
			server.runCommand("gamemode creative @a");
		}

		Yearwheel.config().snow.treadChance = new dev.yearwheel.config.YearwheelConfig().snow.treadChance;

		Yearwheel.config().wind.from = -1;
		System.out.println("[yearwheel-test] blizzard passed");
	}

	/** @return how far a player gets who walks straight on */
	private static double run(ClientGameTestContext context, TestServerContext server, String name) {
		server.runOnServer(minecraft -> dev.yearwheel.body.BodyService.set(minecraft.getPlayerList().getPlayers().getFirst(), dev.yearwheel.body.BodyState.RESTED));
		server.runCommand("tp @a 0.5 %d -8 0 10".formatted(GROUND + 1));
		context.waitTicks(30);
		Vec3 from = context.computeOnClient(minecraft -> minecraft.player.position());
		boolean loose = context.computeOnClient(minecraft -> LooseSnow.at(minecraft.level, BlockPos.containing(from.x, GROUND, from.z)));
		context.getInput().holdKeyFor(InputConstants.KEY_W, 60);
		context.waitTicks(5);
		Vec3 to = context.computeOnClient(minecraft -> minecraft.player.position());
		Vec3 onServer = server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().position());
		Screens.shot(context, "blizzard-" + name);
		System.out.printf(java.util.Locale.ROOT, "[yearwheel-test] %s: loose %s, stands %.3f above the ground, server and client differ by %.3f%n",
			name, loose, to.y - GROUND, to.distanceTo(onServer));
		Screens.check(to.distanceTo(onServer) < 0.1, name + ": the server has the player elsewhere: " + onServer + " and " + to);
		double height = name.equals("bare") ? 0.25 : name.equals("boots") ? 0.625 : 0.75;
		Screens.check(Math.abs(to.y - GROUND - height) < 0.01, name + ": stands at " + (to.y - GROUND));
		return to.z - from.z;
	}
}
