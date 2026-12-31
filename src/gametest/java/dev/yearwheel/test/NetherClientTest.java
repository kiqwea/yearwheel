package dev.yearwheel.test;

import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.client.body.BodyHud;
import dev.yearwheel.climate.NetherClimate;
import dev.yearwheel.Yearwheel;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** What it is like in the lands of the Nether, and a portal in the snow. */
public final class NetherClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("nether")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("yearwheel");
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("gamemode creative @a");
			Map<String, Float> airs = new LinkedHashMap<>();

			for (String land : new String[]{"soul_sand_valley", "warped_forest", "crimson_forest", "nether_wastes", "basalt_deltas"}) {
				BlockPos at = server.computeOnServer(minecraft -> {
					var level = minecraft.getLevel(Level.NETHER);
					var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(land));
					var found = level.findClosestBiome3d(biome -> biome.is(key), new BlockPos(0, 70, 0), 3000, 32, 64);
					return found == null ? null : found.getFirst();
				});
				Screens.check(at != null, "no " + land);
				server.runCommand("execute in minecraft:the_nether run tp @a %d 120 %d".formatted(at.getX(), at.getZ()));
				server.runCommand("gamemode spectator @a");
				server.runCommand("effect give @a minecraft:night_vision infinite 0 true");
				context.waitTicks(80);
				// Firm ground in this land with much room around and no lava near.
				BlockPos spot = server.computeOnServer(minecraft -> {
					var level = minecraft.getLevel(Level.NETHER);
					var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(land));
					BlockPos best = null;
					int most = 0;

					for (BlockPos pos : BlockPos.betweenClosed(at.offset(-40, 34 - at.getY(), -40), at.offset(40, 100 - at.getY(), 40))) {
						if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below()) || !level.getBiome(pos).is(key)) {
							continue;
						}

						int room = 0;

						for (int way = 1; way < 20 && level.getBlockState(pos.offset(0, 2, way)).isAir(); way++) {
							room++;
						}

						for (int up = 1; up < 12 && level.getBlockState(pos.above(up)).isAir(); up++) {
							room++;
						}

						// Well inside: at a border the lands blend.
						double own = Yearwheel.config().climate.netherBiomes.get("minecraft:" + land);

						if (room > most && NetherClimate.background(level, pos, Yearwheel.config().climate) == own && NetherClimate.lava(level, pos, Yearwheel.config().climate) == 0) {
							most = room;
							best = pos.immutable();
						}
					}

					return best;
				});
				Screens.check(spot != null, "nowhere to stand in the " + land);
				server.runCommand("gamemode creative @a");
				server.runCommand("execute in minecraft:the_nether run tp @a %d %d %d 0 10".formatted(spot.getX(), spot.getY(), spot.getZ()));
				context.waitTicks(80);
				airs.put(land, context.computeOnClient(minecraft -> BodyHud.body() == null ? Float.NaN : BodyHud.body().air()));
				Screens.shot(context, "nether-" + land);
			}

			System.out.println("[yearwheel-test] nether, degrees on the thermometer: " + airs);
			Screens.check(airs.get("soul_sand_valley") < airs.get("warped_forest") && airs.get("warped_forest") < airs.get("basalt_deltas"), "the lands are all alike");

			// The deltas hurt, slowly, never below three hearts, and not with fire resistance.
			server.runCommand("gamemode survival @a");
			server.runCommand("gamerule natural_health_regeneration false");
			context.waitTicks(20);
			double[] result = server.computeOnServer(minecraft -> {
				ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
				Yearwheel.config().body.graceMinutes = 0;
				double[] health = new double[4];
				BodyService.set(player, new BodyState(0, 0, 0));
				int seconds = 0;

				for (; seconds < 600 && player.getHealth() >= player.getMaxHealth(); seconds++) {
					BodyService.step(player, 20);
				}

				health[0] = seconds;

				for (int i = 0; i < 1200; i++) {
					BodyService.step(player, 20);
				}

				health[1] = player.getHealth();
				player.setHealth(20);
				player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 100000));

				for (int i = 0; i < 600; i++) {
					BodyService.step(player, 20);
				}

				health[2] = player.getHealth();
				long start = System.nanoTime();

				for (int i = 0; i < 2000; i++) {
					NetherClimate.lava(player.level(), player.blockPosition(), Yearwheel.config().climate);
				}

				health[3] = (System.nanoTime() - start) / 2000 / 1000.0;
				Yearwheel.config().body.graceMinutes = 10;
				return health;
			});
			System.out.printf(Locale.ROOT, "[yearwheel-test] basalt deltas: first harm after %.0f s, %.0f health after 20 minutes, %.0f with fire resistance; looking for lava %.1f microseconds%n",
				result[0], result[1], result[2], result[3]);
			Screens.check(result[0] > 40 && result[1] >= 6 && result[1] < 20, "heat of the Nether hurts wrong");
			Screens.check(result[2] >= 19, "fire resistance does not help: " + result[2]);

			server.runCommand("gamemode creative @a");
			server.runCommand("effect clear @a");
			server.runCommand("season set winter 6");
			server.runCommand("time set 5000");
			server.runCommand("weather clear");
			server.runCommand("execute in minecraft:overworld run tp @a 0 200 0");
			context.waitTicks(100);
			server.runCommand("execute in minecraft:overworld run fill -12 199 -12 12 199 12 minecraft:grass_block");
			server.runCommand("execute in minecraft:overworld run fill -12 200 -12 12 200 12 minecraft:snow[layers=3]");
			server.runCommand("execute in minecraft:overworld run fill -2 199 3 1 203 3 minecraft:obsidian");
			server.runCommand("execute in minecraft:overworld run fill -1 200 3 0 202 3 minecraft:nether_portal[axis=x]");
			server.runCommand("execute in minecraft:overworld run tp @a 4 202 -5 30 20");
			server.runCommand("tick sprint 3000");
			context.waitTicks(400);
			Screens.shot(context, "nether-portal-snow");
		}

		System.out.println("[yearwheel-test] nether passed");
	}
}
