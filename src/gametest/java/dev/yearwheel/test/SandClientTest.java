package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.client.season.SeasonalWeather;
import dev.yearwheel.nature.SandDrifts;
import dev.yearwheel.nature.StormDrifts;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;

/** A desert with dunes, a cabin with sand in front of it, and a sandstorm. */
public final class SandClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("sand")) {
			return;
		}

		Yearwheel.config().wind.from = 0;
		Yearwheel.config().sand.dunes = true;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode creative @a");
			server.runCommand("time set 5000");
			server.runCommand("season set summer 3");
			server.runCommand("tp @a 0 %d 0 0 20".formatted(GROUND + 12));
			context.waitTicks(100);

			for (int x = -80; x < 80; x += 32) {
				for (int z = -80; z < 80; z += 32) {
					server.runCommand("fillbiome %d %d %d %d %d %d minecraft:desert".formatted(x, GROUND - 4, z, x + 31, GROUND + 20, z + 31));
					server.runCommand("fill %d %d %d %d %d %d minecraft:sand".formatted(x, GROUND - 1, z, x + 31, GROUND - 1, z + 31));
				}
			}

			server.runCommand("fill 5 %d 24 17 %d 30 minecraft:cut_sandstone hollow".formatted(GROUND - 1, GROUND + 4));
			server.runCommand("setblock 11 %d 24 minecraft:oak_door[facing=south,half=lower]".formatted(GROUND));
			server.runCommand("setblock 11 %d 24 minecraft:oak_door[facing=south,half=upper]".formatted(GROUND + 1));
			int deepest = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();
				int most = 0;

				for (int x = -4; x <= 4; x++) {
					for (int z = -4; z <= 4; z++) {
						SandDrifts.dunes(level, level.getChunk(x, z), SeasonService.ticks(minecraft), 100, Yearwheel.config());
					}
				}

				for (BlockPos pos : BlockPos.betweenClosed(-64, GROUND, -64, 64, GROUND, 64)) {
					most = Math.max(most, SandDrifts.depth(level, pos));
				}

				return most;
			});
			context.waitTicks(60);
			BlockPos crest = server.computeOnServer(minecraft -> {
				BlockPos best = BlockPos.ZERO;
				int most = 0;

				for (BlockPos pos : BlockPos.betweenClosed(-50, GROUND, -50, 50, GROUND, 50)) {
					int depth = SandDrifts.depth(minecraft.overworld(), pos);

					if (depth > most) {
						most = depth;
						best = pos.immutable();
					}
				}

				return best;
			});
			server.runCommand("tp @a %d %d %d 150 14".formatted(crest.getX() + 14, GROUND + 9, crest.getZ() + 26));
			context.waitTicks(60);
			Screens.shot(context, "sand-dunes");
			// Things for the wind to lean on: a rock, a fence, posts and a step in the ground.
			server.runCommand("fill -4 %d 22 -3 %d 23 minecraft:sandstone".formatted(GROUND, GROUND + 1));
			server.runCommand("fill -12 %d 30 0 %d 30 minecraft:oak_fence".formatted(GROUND, GROUND));
			server.runCommand("setblock 1 %d 20 minecraft:cactus".formatted(GROUND));
			server.runCommand("fill -30 %d 36 30 %d 60 minecraft:sand".formatted(GROUND, GROUND));
			server.runCommand("tp @a -6 %d 12 -30 22".formatted(GROUND + 7));
			context.waitTicks(100);
			Screens.shot(context, "sand-before");
			// The same storm with and without the sand it moves, to see what that costs.
			var sand = Yearwheel.config().sand;
			double speed = sand.heapSpeed;
			sand.heapSpeed = 0;
			Yearwheel.config().weather.severeStorms = false;
			server.runCommand("weather thunder");
			context.waitTicks(300);
			String without = SeasonsClientTest.tickTimes(server);
			sand.heapSpeed = speed;

			for (int minute = 1; minute <= 3; minute++) {
				context.waitTicks(1200);
				System.out.println("[yearwheel-test] sand: minute " + minute + ", server tick ms " + SeasonsClientTest.tickTimes(server) + ", without heaps " + without);
				Screens.shot(context, "sand-minute-" + minute);
			}

			server.runCommand("tp @a 4 %d 16 -35 20".formatted(GROUND + 4));
			context.waitTicks(200);
			Screens.shot(context, "sand-storm");
			double storm = context.computeOnClient(minecraft -> SeasonalWeather.sandstorm());
			server.runCommand("weather clear");
			context.waitTicks(300);
			Screens.shot(context, "sand-cabin");
			server.runCommand("tp @a -6 %d 12 -30 22".formatted(GROUND + 7));
			context.waitTicks(40);
			Screens.shot(context, "sand-after");
			// The worst storm there is, ten minutes of it at once: it buries the fence.
			var weather = Yearwheel.config().weather;
			weather.severeStorms = true;
			weather.severeFrom = -1;
			weather.severeFull = 0;
			server.runCommand("weather thunder");
			context.waitTicks(150);
			int fence = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();

				for (int i = 0; i < 70; i++) {
					for (int x = -4; x <= 4; x++) {
						for (int z = -4; z <= 4; z++) {
							StormDrifts.visit(level, level.getChunk(x, z), 169 / 1200.0, Yearwheel.config());
						}
					}
				}

				return SandDrifts.depth(level, new BlockPos(-6, GROUND, 29));
			});
			server.runCommand("weather clear");
			context.waitTicks(300);
			Screens.shot(context, "sand-worst");
			server.runCommand("tp @a 4 %d 16 -35 20".formatted(GROUND + 4));
			context.waitTicks(40);
			Screens.shot(context, "sand-worst-cabin");
			System.out.println("[yearwheel-test] sand: the worst storm leaves " + fence + " layers at the fence");
			Screens.check(fence > 12, "the fence sticks out: " + fence);
			System.out.printf(java.util.Locale.ROOT, "[yearwheel-test] sand: highest dune %d layers, sandstorm %.2f%n", deepest, storm);
			Screens.check(deepest >= 12, "no dunes: " + deepest);
			Screens.check(storm > 0.8, "no sandstorm: " + storm);
		} finally {
			Yearwheel.config().wind.from = -1;
			Yearwheel.config().weather.severeStorms = true;
			Yearwheel.config().weather.severeFrom = new dev.yearwheel.config.YearwheelConfig().weather.severeFrom;
			Yearwheel.config().weather.severeFull = new dev.yearwheel.config.YearwheelConfig().weather.severeFull;
		}

		System.out.println("[yearwheel-test] sand passed");
	}
}
