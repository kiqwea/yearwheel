package dev.yearwheel.test;

import dev.yearwheel.client.heat.Smoke;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;

/** The same house with a campfire and one chimney after another, as a player sees it from inside. */
public final class ChimneyClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int MINUTE = 240;
	/** The house is 7x7x4 inside, its corner at 0, 0, with the fire in the middle. */
	private static final int MIDDLE = 4;
	private static final int ROOF = GROUND + 4;

	private final List<String> dirty = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("chimney")) {
			return;
		}

		TestWorldSave save;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			save = world.getWorldSave();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule send_command_feedback false");
			server.runCommand("weather clear");
			server.runCommand("season set winter 6");
			server.runCommand("time set 5000");
			server.runCommand("gamemode creative @a");
			context.waitTicks(100);

			house(server);
			pipe(server, ROOF - 1, ROOF + 4);
			picture(context, server, "gap", "one block of air, then the pipe", true);
			house(server);
			pipe(server, ROOF, ROOF + 4);
			picture(context, server, "ceiling", "pipe from the ceiling", true);
			house(server);
			pipe(server, GROUND + 1, ROOF + 4);
			picture(context, server, "touching", "pipe right on the fire", true);
			house(server);
			set(server, 3, ROOF, 3, 6, ROOF + 4, 6, "stone_bricks");
			set(server, 4, ROOF, 4, 5, ROOF + 4, 5, "air");
			picture(context, server, "wide", "pipe of 2x2", true);
			house(server);
			pipe(server, ROOF, ROOF + 24);
			picture(context, server, "tall", "pipe of 25 blocks", true);
			house(server);
			// Higher than the field is computed around a player.
			pipe(server, ROOF, ROOF + 60);
			picture(context, server, "very-tall", "pipe of 61 blocks", true);
			house(server);
			pipe(server, ROOF, ROOF + 3);
			set(server, MIDDLE, ROOF + 5, MIDDLE, MIDDLE, ROOF + 5, MIDDLE, "stone_brick_slab");
			picture(context, server, "cap", "lid over open sides", true);
			house(server);
			pipe(server, ROOF, ROOF + 4);
			set(server, MIDDLE, ROOF + 1, MIDDLE, MIDDLE, ROOF + 1, MIDDLE, "oak_trapdoor[open=true]");
			picture(context, server, "hatch", "open hatch in the pipe", true);
			house(server);
			pipe(server, ROOF, ROOF + 4);
			set(server, 3, GROUND, MIDDLE, 3, GROUND, MIDDLE, "campfire");
			picture(context, server, "two-fires", "two fires, one pipe", false);
			house(server);
			pipe(server, ROOF, ROOF + 4);
			set(server, MIDDLE, ROOF + 5, MIDDLE, MIDDLE, ROOF + 5, MIDDLE, "stone_bricks");
			double shut = picture(context, server, "shut", "pipe shut at the top", false);
			house(server);
			double none = picture(context, server, "none", "no pipe", false);
			Screens.check(shut > 0.4 && none > 0.4, "no smoke without a way out: shut " + shut + ", without a pipe " + none);

			// Through a second floor, in a blizzard.
			house(server);
			set(server, 0, ROOF + 1, 0, 8, ROOF + 5, 8, "oak_planks");
			set(server, 1, ROOF + 1, 1, 7, ROOF + 4, 7, "air");
			pipe(server, ROOF, ROOF + 8);
			server.runCommand("weather thunder");
			context.waitTicks(140);
			picture(context, server, "storm", "two floors in a blizzard", true);
			double upstairs = smoke(server, ROOF + 1, ROOF + 4);
			Screens.check(upstairs == 0, "smoke upstairs: " + upstairs);
			server.runCommand("tp @a 22 %d 22 135 -8".formatted(GROUND));
			context.waitTicks(60);
			Screens.shot(context, "chimney-outside");
			server.runCommand("weather clear");
			context.waitTicks(140);
			house(server);
			pipe(server, ROOF - 1, ROOF + 4);
			view(server);
			advance(server, 6 * MINUTE);
			context.waitTicks(20);
		}

		// Out of the world and in again: the field starts anew, with the fire burning.
		try (TestSingleplayerContext world = save.open()) {
			context.waitTicks(100);
			advance(world.getServer(), 6 * MINUTE);
			context.waitTicks(60);
			double after = smoke(world.getServer(), GROUND, ROOF - 1);
			System.out.printf(Locale.ROOT, "[yearwheel-test] chimney reopened: %.2f%n", after);
			report(after, "reopened");
		}

		Screens.check(this.dirty.isEmpty(), "smoke in the room: " + this.dirty);
		System.out.println("[yearwheel-test] chimney passed");
	}

	private static void house(TestServerContext server) {
		set(server, -2, GROUND, -2, 10, ROOF + 62, 10, "air");
		set(server, 0, GROUND - 1, 0, 8, ROOF, 8, "stone_bricks");
		set(server, 1, GROUND, 1, 7, ROOF - 1, 7, "air");
		set(server, 0, GROUND + 1, 3, 0, GROUND + 2, 5, "glass");
		set(server, 3, GROUND + 1, 0, 5, GROUND + 2, 0, "glass");
		set(server, 1, GROUND, 1, 1, GROUND, 1, "lantern");
		set(server, 7, GROUND, 1, 7, GROUND, 1, "lantern");
		set(server, 1, GROUND, 7, 1, GROUND, 7, "lantern");
		set(server, MIDDLE, GROUND, MIDDLE, MIDDLE, GROUND, MIDDLE, "campfire");
	}

	/** One block wide, over the fire. */
	private static void pipe(TestServerContext server, int from, int to) {
		set(server, MIDDLE - 1, from, MIDDLE - 1, MIDDLE + 1, to, MIDDLE + 1, "bricks");
		set(server, MIDDLE, from, MIDDLE, MIDDLE, to, MIDDLE, "air");
	}

	private static void set(TestServerContext server, int x, int y, int z, int toX, int toY, int toZ, String block) {
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x, y, z, toX, toY, toZ, block));
	}

	private static void view(TestServerContext server) {
		server.runCommand("tp @a 7.3 %d 7.3 135 -4".formatted(GROUND));
	}

	private double picture(ClientGameTestContext context, TestServerContext server, String name, String what, boolean clean) {
		view(server);
		context.waitTicks(40);
		// What was left of the house before.
		advance(server, 6 * MINUTE);
		context.waitTicks(60);
		double[] layers = new double[4];

		for (int y = 0; y < 4; y++) {
			layers[y] = smoke(server, GROUND + y, GROUND + y);
		}

		int puffs = context.computeOnClient(minecraft -> Smoke.points());
		System.out.printf(Locale.ROOT, "[yearwheel-test] chimney %s: %s: head %.2f, ceiling %.2f, puffs %d%n", name, what, layers[1], layers[3], puffs);
		Screens.shot(context, "chimney-" + name);

		if (clean) {
			report(Math.max(layers[1], layers[3]), name);
		}

		return layers[1];
	}

	/** Collected, so that one failure does not hide the others. */
	private void report(double smoke, String name) {
		if (smoke > 0.1) {
			this.dirty.add(String.format(Locale.ROOT, "%s %.2f", name, smoke));
		}
	}

	/** Average of the room without the column of the fire and the blocks of the pipe. */
	private static double smoke(TestServerContext server, int from, int to) {
		return server.computeOnServer(minecraft -> {
			HeatLevel field = HeatField.of(minecraft.overworld());
			double sum = 0;
			int count = 0;

			for (BlockPos pos : BlockPos.betweenClosed(1, from, 1, 7, to, 7)) {
				if ((pos.getX() < MIDDLE - 1 || pos.getX() > MIDDLE + 1 || pos.getZ() < MIDDLE - 1 || pos.getZ() > MIDDLE + 1) && minecraft.overworld().getBlockState(pos).isAir()) {
					sum += field.smoke(pos);
					count++;
				}
			}

			return sum / count;
		});
	}

	private static void advance(TestServerContext server, int steps) {
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(steps));
	}
}
