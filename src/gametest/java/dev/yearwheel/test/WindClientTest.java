package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.Yearwheel;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.phys.Vec3;

/** Smoke that leans, the line about the wind, and a boat and elytra with the wind and against it. */
public final class WindClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("wind")) {
			return;
		}

		double[] boats = new double[2];
		double[] gliders = new double[2];

		try {
			for (int round = 0; round < 2; round++) {
				// Everybody goes south: first the wind comes from the north, then from the south.
				Yearwheel.config().wind.from = round * 180;

				try (TestSingleplayerContext world = context.worldBuilder().create()) {
					TestServerContext server = world.getServer();

					for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
						server.runCommand("gamerule " + rule + " false");
					}

					server.runCommand("gamemode creative @a");
					server.runCommand("time set 5000");
					server.runCommand("season set summer 3");
					server.runCommand("weather thunder");
					server.runCommand("tp @a 0 %d 0 90 0".formatted(GROUND));

					if (round == 0) {
						server.runCommand("setblock -7 %d 0 minecraft:campfire[signal_fire=true]".formatted(GROUND));
						context.waitTicks(300);
						context.getInput().pressKey(InputConstants.KEY_J);
						context.waitTicks(10);
						Screens.shot(context, "wind-smoke");

						// The arrow by the thermometer points south: ahead, ahead to the right, ahead to the left, back.
						for (int yaw : new int[]{0, -45, 45, 180}) {
							server.runCommand("tp @a 0 %d 0 %d 0".formatted(GROUND, yaw));
							context.waitTicks(10);
							Screens.shot(context, "wind-sign" + yaw);
						}

						server.runCommand("setblock 0 %d 0 minecraft:stone".formatted(GROUND + 3));
						context.waitTicks(10);
						Screens.shot(context, "wind-sign-roof");
						server.runCommand("setblock 0 %d 0 minecraft:air".formatted(GROUND + 3));
					}

					server.runCommand("fill -4 %d -4 4 %d 90 minecraft:water".formatted(GROUND - 1, GROUND - 1));
					server.runCommand("summon minecraft:oak_boat 0 %d 0".formatted(GROUND));
					context.waitTicks(150);
					server.runCommand("ride @p mount @e[type=minecraft:oak_boat,limit=1]");
					context.waitTicks(20);
					context.getInput().holdKeyFor(InputConstants.KEY_W, 60);
					Vec3 from = position(context);
					context.getInput().holdKeyFor(InputConstants.KEY_W, 60);
					boats[round] = position(context).subtract(from).horizontalDistance() / 3;
					server.runCommand("ride @p dismount");
					server.runCommand("gamemode survival @a");
					server.runCommand("effect give @a minecraft:resistance 600 4 true");
					server.runCommand("item replace entity @a armor.chest with minecraft:elytra");
					server.runCommand("tp @a 0 200 0 0 0");
					context.waitTicks(15);
					context.getInput().holdKeyFor(InputConstants.KEY_SPACE, 2);
					context.waitTicks(120);
					boolean flying = context.computeOnClient(minecraft -> minecraft.player.isFallFlying());
					from = position(context);
					context.waitTicks(60);
					gliders[round] = position(context).subtract(from).horizontalDistance() / 3;
					Screens.check(flying, "the player does not glide");
				}
			}
		} finally {
			Yearwheel.config().wind.from = -1;
		}

		System.out.printf("[yearwheel-test] blocks per second in a storm: boat %.1f with the wind, %.1f against it; elytra %.1f and %.1f%n",
			boats[0], boats[1], gliders[0], gliders[1]);
		Screens.check(boats[0] > boats[1] * 1.3 && gliders[0] > gliders[1] * 1.15, "the wind does not help");
		System.out.println("[yearwheel-test] wind passed");
	}

	private static Vec3 position(ClientGameTestContext context) {
		return context.computeOnClient(minecraft -> minecraft.player.position());
	}
}
