package dev.yearwheel.test;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import java.util.Arrays;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/** A whole game in winter: under a clear sky the snow never gets deeper, whatever the player does, in a snowfall it does. */
public final class SnowfallClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int SIDE = 96;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("snowfall")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamemode spectator @a");
			server.runCommand("weather clear");
			server.runCommand("tp @a 0 %d 0".formatted(GROUND + 12));
			server.runCommand("season set winter 6");
			context.waitTicks(400);
			int[] before = depths(server);
			Screens.check(Arrays.stream(before).sum() > 0, "no snow of the days before");
			// Bare ground shows best where snow comes from nowhere.
			server.runCommand("fill -48 %d -48 47 %d -1 minecraft:air".formatted(GROUND, GROUND + 1));
			context.waitTicks(20);

			int[] start = depths(server);
			context.waitTicks(1200);
			none(server, start, "a minute of clear sky");
			server.runCommand("time add 11000");
			context.waitTicks(200);
			none(server, start, "a clear night slept through");

			for (int day = 0; day < 2; day++) {
				server.runCommand("time add 24000");
				context.waitTicks(200);
			}

			none(server, start, "two clear days skipped");
			server.runCommand("tp @a 3000 %d 0".formatted(GROUND + 12));
			context.waitTicks(100);
			server.runCommand("time add 24000");
			context.waitTicks(100);
			server.runCommand("time add 24000");
			context.waitTicks(100);
			server.runCommand("tp @a 0 %d 0".formatted(GROUND + 12));
			context.waitTicks(400);
			none(server, start, "two clear days far away");

			int[] clear = depths(server);
			server.runCommand("weather rain");
			context.waitTicks(2400);
			int falling = sum(depths(server)) - sum(clear);
			server.runCommand("time add 11000");
			context.waitTicks(200);
			int night = sum(depths(server)) - sum(clear) - falling;
			System.out.println("[yearwheel-test] snowfall: layers on " + SIDE * SIDE + " blocks: at first " + sum(before) + ", under a clear sky " + sum(start) + " to " + sum(clear)
				+ ", two minutes of snowfall +" + falling + ", a snowy night +" + night + ", date " + server.computeOnServer(SeasonService::ticks) / CalendarMath.DAY_TICKS);
			Screens.check(falling > 0, "a snowfall brings no snow");
			Screens.check(night > SIDE * SIDE / 2, "a night of snowfall brings hardly any snow: " + night);
			Screens.shot(context, "snowfall");
		}

		System.out.println("[yearwheel-test] snowfall passed");
	}

	private static void none(TestServerContext server, int[] start, String when) {
		int[] now = depths(server);
		int deeper = 0;

		for (int i = 0; i < now.length; i++) {
			deeper += now[i] > start[i] ? 1 : 0;
		}

		Screens.check(deeper == 0, when + " made the snow deeper on " + deeper + " of " + now.length + " blocks");
	}

	private static int sum(int[] depths) {
		return Arrays.stream(depths).sum();
	}

	private static int[] depths(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			int[] depths = new int[SIDE * SIDE];

			for (BlockPos pos : BlockPos.betweenClosed(-SIDE / 2, GROUND, -SIDE / 2, SIDE / 2 - 1, GROUND + 1, SIDE / 2 - 1)) {
				BlockState state = minecraft.overworld().getBlockState(pos);
				depths[(pos.getX() + SIDE / 2) * SIDE + pos.getZ() + SIDE / 2] += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
			}

			return depths;
		});
	}
}
