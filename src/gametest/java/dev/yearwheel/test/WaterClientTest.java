package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.WaterCanopy;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;

/** Puddles after a rain, a pond that dries in the desert, a roof over the water of a field, and a drought with fire. */
public final class WaterClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("water")) {
			return;
		}

		Yearwheel.config().wind.from = 270;
		Yearwheel.config().weather.droughtChance = 0;
		Yearwheel.config().weather.dryLandRain = 1;
		Yearwheel.config().sand.dunes = false;

		try {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				this.water(context, world.getServer());
			}

			Yearwheel.config().weather.droughtChance = 1;

			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				this.drought(context, world.getServer());
			}
		} finally {
			Yearwheel.config().wind.from = -1;
			Yearwheel.config().weather.droughtChance = 0.2;
			Yearwheel.config().weather.dryLandRain = 0.45;
			Yearwheel.config().sand.dunes = true;
		}

		System.out.println("[yearwheel-test] water passed");
	}

	private static void prepare(ClientGameTestContext context, TestServerContext server) {
		for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
			server.runCommand("gamerule " + rule + " false");
		}

		server.runCommand("gamemode creative @a");
		server.runCommand("time set 8000");
		server.runCommand("weather clear");
		context.waitTicks(100);
	}

	private void water(ClientGameTestContext context, TestServerContext server) {
		prepare(context, server);
		server.runCommand("season set autumn 3");
		server.runCommand("tp @a 0 %d -7 0 35".formatted(GROUND + 5));

		for (String hollow : new String[]{"-5 %d -1 -3 %d -1", "0 %d 0 1 %d 1", "4 %d 1 5 %d 3"}) {
			server.runCommand("fill " + hollow.formatted(GROUND - 1, GROUND - 1) + " minecraft:air");
		}

		context.waitTicks(60);
		Screens.shot(context, "water-hollows-dry");
		server.runCommand("weather rain");
		context.waitTicks(150);
		visits(server, 60);
		context.waitTicks(40);
		Screens.shot(context, "water-puddles");
		int puddles = count(server);
		server.runCommand("weather clear");

		// The same place as a desert: a pond, and fields with water under a roof.
		server.runCommand("season set summer 7");
		for (String part : new String[]{"-32 %d -32 -1 %d -1", "0 %d -32 31 %d -1", "-32 %d 0 -1 %d 31", "0 %d 0 31 %d 31"}) {
			server.runCommand("fillbiome " + part.formatted(GROUND - 4, GROUND + 20) + " minecraft:desert");
		}

		server.runCommand("fill -32 %d -32 31 %d 31 minecraft:sand".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill -32 %d -32 31 %d 31 minecraft:sandstone".formatted(GROUND - 2, GROUND - 2));
		// The date has jumped: the chunks first catch up, and would dry the new water with the summer they have missed.
		context.waitTicks(150);
		server.runCommand("fill -6 %d -1 -2 %d 4 minecraft:water".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 1 %d -1 7 %d 5 minecraft:cut_sandstone".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 2 %d 0 6 %d 4 minecraft:farmland[moisture=7]".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 2 %d 0 6 %d 4 minecraft:wheat[age=6]".formatted(GROUND, GROUND));
		server.runCommand("fill 2 %d 2 6 %d 2 minecraft:air".formatted(GROUND, GROUND));
		server.runCommand("fill 2 %d 2 6 %d 2 minecraft:water".formatted(GROUND - 1, GROUND - 1));
		boolean roof = server.computeOnServer(minecraft -> WaterCanopy.roof(minecraft.overworld(), new BlockPos(4, GROUND - 1, 2)));
		int before = count(server);
		context.waitTicks(200);
		Screens.shot(context, "water-desert-full");
		visits(server, 2);
		context.waitTicks(60);
		int half = count(server);
		Screens.shot(context, "water-desert-drying");
		visits(server, 80);
		context.waitTicks(60);
		int left = count(server);
		Screens.shot(context, "water-desert-dry");
		System.out.printf("[yearwheel-test] water: %d in puddles; desert %d, then %d, in the end %d; roof %s%n", puddles, before, half, left, roof);
		Screens.check(puddles == 13, "puddles of " + puddles);
		Screens.check(roof && half < before && left == 5, "only the water under the roof should stay: " + left);
	}

	private void drought(ClientGameTestContext context, TestServerContext server) {
		prepare(context, server);
		server.runCommand("season set spring 11");
		server.runCommand("tp @a -9 %d 0 -90 20".formatted(GROUND + 5));
		server.runOnServer(minecraft -> {
			for (BlockPos pos : BlockPos.betweenClosed(-20, GROUND, -20, 30, GROUND, 20)) {
				if (minecraft.overworld().getRandom().nextInt(3) > 0) {
					minecraft.overworld().setBlockAndUpdate(pos, Blocks.SHORT_GRASS.defaultBlockState());
				}
			}
		});
		context.waitTicks(150);
		Screens.shot(context, "drought-before");
		server.runCommand("season set summer 7");
		context.waitTicks(300);
		Screens.shot(context, "drought-grass");
		server.runCommand("gamerule fire_spread_radius_around_player 128");
		server.runOnServer(minecraft -> {
			for (int z = -1; z <= 1; z++) {
				minecraft.overworld().setBlockAndUpdate(new BlockPos(-3, GROUND, z), Blocks.FIRE.defaultBlockState());
			}
		});
		context.waitTicks(250);
		Screens.shot(context, "drought-fire");
		context.waitTicks(500);
		int[] burnt = server.computeOnServer(minecraft -> {
			int east = 0;
			int west = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-20, GROUND, -20, 30, GROUND, 20)) {
				boolean fire = minecraft.overworld().getBlockState(pos).is(Blocks.FIRE);
				east += fire && pos.getX() > -3 ? 1 : 0;
				west += fire && pos.getX() < -3 ? 1 : 0;
			}

			return new int[]{east, west};
		});
		Screens.shot(context, "drought-fire-later");
		System.out.printf("[yearwheel-test] drought: half a minute later %d fires down the wind, %d against it%n", burnt[0], burnt[1]);
	}

	private static void visits(TestServerContext server, int count) {
		server.runOnServer(minecraft -> {
			for (int i = 0; i < count; i++) {
				for (BlockPos pos : BlockPos.betweenClosed(-10, GROUND, -6, 10, GROUND, 8)) {
					NatureService.precipitate(minecraft.overworld(), pos.immutable());
				}
			}
		});
	}

	private static int count(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			int found = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-10, GROUND - 1, -6, 10, GROUND - 1, 8)) {
				found += minecraft.overworld().getBlockState(pos).is(Blocks.WATER) && minecraft.overworld().getFluidState(pos).isSource() ? 1 : 0;
			}

			return found;
		});
	}
}
