package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.client.glow.GlowRenderer;
import dev.yearwheel.client.heat.HeatSurfaces;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.heat.HeatField;
import java.awt.image.BufferedImage;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Frost, steam and burns as a player meets them, and what a world looks like after a night of sleep. */
public final class HeatExtrasClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	private static final int MINUTE = 240;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (Screens.scene("extras")) {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				TestServerContext server = world.getServer();
				prepare(context, server);
				server.runCommand("gamerule advance_time false");
				server.runCommand("time set 5000");
				server.runCommand("season set winter 7");
				context.waitTicks(100);
				windows(context, server);
				spring(context, server);
				burns(context, server);
			}

			System.out.println("[yearwheel-test] heat extras passed");
		}

		if (Screens.scene("skip")) {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				TestServerContext server = world.getServer();
				prepare(context, server);
				skippedDays(context, server);
				sleep(context, server);
			}

			System.out.println("[yearwheel-test] skipped time passed");
		}
	}

	private static void prepare(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("gamerule advance_weather false");
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("gamerule natural_health_regeneration false");
		server.runCommand("weather clear");
		server.runCommand("gamemode creative @a");
		context.waitTicks(40);
	}

	private static void windows(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("fill 0 %d 0 8 %d 8 minecraft:stone_bricks hollow".formatted(GROUND - 1, GROUND + 4));
		server.runCommand("fill 1 %d 8 3 %d 8 minecraft:glass_pane".formatted(GROUND + 1, GROUND + 2));
		server.runCommand("fill 5 %d 8 7 %d 8 minecraft:glass".formatted(GROUND + 1, GROUND + 2));
		// The last column of the glass has a second window behind it.
		server.runCommand("fill 7 %d 10 7 %d 10 minecraft:glass".formatted(GROUND + 1, GROUND + 2));
		server.runCommand("setblock 1 %d 4 minecraft:furnace[facing=east,lit=true]".formatted(GROUND));
		server.runCommand("setblock 7 %d 1 minecraft:lantern".formatted(GROUND));
		server.runCommand("tp @a 4.5 %d 3 0 -5".formatted(GROUND));
		context.waitTicks(60);
		BufferedImage clear = Screens.shot(context, "extras-window-clear");
		advance(server, 3 * MINUTE);
		context.waitFor(minecraft -> HeatSurfaces.frosted() > 0, 200);
		context.waitTicks(30);
		BufferedImage frozen = Screens.shot(context, "extras-window-frost");
		int frosted = context.computeOnClient(minecraft -> HeatSurfaces.frosted());
		server.runCommand("tp @a 4.5 %d 12 180 -5".formatted(GROUND));
		context.waitTicks(40);
		Screens.shot(context, "extras-window-outside");
		double difference = Screens.difference(clear, frozen);
		System.out.println("[yearwheel-test] frosted windows " + frosted + ", changed picture " + difference);
		Screens.check(frosted == 10, "expected frost on 10 blocks of glass, got " + frosted);
		Screens.check(difference > 0.01, "the frost is not visible: " + difference);
	}

	private static void spring(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("fill 38 %d 38 44 %d 44 minecraft:stone".formatted(GROUND - 3, GROUND - 1));
		server.runCommand("fill 40 %d 40 42 %d 42 minecraft:water".formatted(GROUND - 2, GROUND - 1));
		server.runCommand("setblock 41 %d 41 minecraft:magma_block".formatted(GROUND - 3));
		server.runCommand("tp @a 41.5 %d 36.5 0 45".formatted(GROUND + 3));
		context.waitTicks(60);
		advance(server, 4 * MINUTE);
		context.waitFor(minecraft -> HeatSurfaces.steaming() > 0, 200);
		context.waitTicks(60);
		Screens.shot(context, "extras-spring");
		int steaming = context.computeOnClient(minecraft -> HeatSurfaces.steaming());
		// The game itself has made the bubbles above the magma.
		boolean bubbles = server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(new BlockPos(41, GROUND - 1, 41)).is(Blocks.BUBBLE_COLUMN));
		System.out.println("[yearwheel-test] steaming water " + steaming + " of 9, bubbles " + bubbles);
		Screens.check(steaming == 9 && bubbles, "the spring steams over " + steaming + " blocks, bubbles " + bubbles);
	}

	private static void burns(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("fill 78 %d 78 90 %d 90 minecraft:stone".formatted(GROUND - 3, GROUND - 1));
		server.runCommand("fill 82 %d 82 82 %d 88 minecraft:lava".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("fill 84 %d 82 84 %d 88 minecraft:lava".formatted(GROUND - 1, GROUND - 1));
		server.runCommand("tp @a 88.5 %d 85.5 90 40".formatted(GROUND));
		context.waitTicks(60);
		advance(server, 4 * MINUTE);
		context.waitFor(minecraft -> GlowRenderer.count() > 0, 200);
		server.runCommand("gamemode survival @a");
		float cold = health(context, server, 60);
		server.runCommand("tp @a 83.5 %d 85.5 90 40".formatted(GROUND));
		float hot = health(context, server, 60);
		context.getInput().holdKey(InputConstants.KEY_LSHIFT);
		context.waitTicks(20);
		float before = health(context, server, 0);
		float sneaking = health(context, server, 45);
		context.getInput().releaseKey(InputConstants.KEY_LSHIFT);
		server.runCommand("gamemode creative @a");
		server.runCommand("tp @a 88.5 %d 85.5 90 30".formatted(GROUND));
		int dry = context.computeOnClient(minecraft -> HeatSurfaces.hisses());
		server.runCommand("weather rain");
		context.waitTicks(140);
		Screens.shot(context, "extras-hiss");
		int hisses = context.computeOnClient(minecraft -> HeatSurfaces.hisses());
		server.runCommand("weather clear");
		System.out.println("[yearwheel-test] health on cold stone " + cold + ", on glowing stone " + hot + ", sneaking " + before + " to " + sneaking + ", hisses " + dry + " to " + hisses);
		Screens.check(cold == 20, "cold stone hurts: " + cold);
		Screens.check(hot <= 16 && hot >= 12, "glowing stone hurts too little or too much: " + hot);
		Screens.check(sneaking >= before, "sneaking does not help");
		Screens.check(dry == 0 && hisses > 0, "hisses without rain " + dry + ", in the rain " + hisses);
	}

	private static float health(ClientGameTestContext context, TestServerContext server, int ticks) {
		context.waitTicks(ticks);
		return server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().getHealth());
	}

	/** One day at a time, as fast as commands come: each step alone used to be too short to be noticed. */
	private static void skippedDays(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("gamerule advance_time false");
		// No random ticks: whatever changes, the catching up has done it.
		server.runCommand("gamerule random_tick_speed 0");
		server.runCommand("time set 5000");
		pond(server);
		context.waitTicks(40);
		server.runCommand("season set winter 8");
		context.waitTicks(400);
		int[] winter = count(server);
		StringBuilder steps = new StringBuilder();

		for (int day = 0; day < 14; day++) {
			server.runCommand("season add 1");
			context.waitTicks(40);
			steps.append(' ').append(count(server)[0]);
		}

		context.waitTicks(200);
		int[] spring = count(server);
		System.out.println("[yearwheel-test] layers of snow and blocks of ice: winter " + winter[0] + ", " + winter[1] + "; day by day" + steps
			+ "; spring " + spring[0] + ", " + spring[1]);
		Screens.check(winter[0] > 256 && winter[1] == 25, "no winter to begin with");
		Screens.check(spring[0] == 0 && spring[1] == 0, "winter is left in spring");
	}

	private static void sleep(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("season set spring 5");
		context.waitTicks(200);
		server.runCommand("setblock 0 %d 20 minecraft:red_bed[facing=south,part=foot]".formatted(GROUND));
		server.runCommand("setblock 0 %d 21 minecraft:red_bed[facing=south,part=head]".formatted(GROUND));
		server.runCommand("gamemode survival @a");
		server.runCommand("tp @a 1.5 %d 20.5".formatted(GROUND));
		server.runCommand("time set 13500");
		server.runCommand("gamerule advance_time true");
		context.waitTicks(100);
		server.runOnServer(minecraft -> {
			for (BlockPos pos : BlockPos.betweenClosed(0, GROUND, 0, 15, GROUND, 15)) {
				BlockState below = minecraft.overworld().getBlockState(pos.below());

				if (below.isCollisionShapeFullBlock(minecraft.overworld(), pos.below())) {
					minecraft.overworld().setBlock(pos, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 4), Block.UPDATE_ALL);
				}
			}
		});
		context.waitTicks(20);
		int before = count(server)[0];
		long date = server.computeOnServer(SeasonService::ticks);
		double mean = server.computeOnServer(minecraft -> WorldClimate.dailyMean(minecraft.overworld(), new BlockPos(8, GROUND, 8), SeasonService.ticks(minecraft), Yearwheel.config()));
		server.runOnServer(minecraft -> {
			ServerPlayer player = minecraft.getPlayerList().getPlayers().getFirst();
			BlockPos bed = new BlockPos(0, GROUND, 20);
			player.gameMode.useItemOn(player, player.level(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(bed), Direction.UP, bed, false));
		});
		context.waitTicks(20);
		Screens.check(server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().isSleeping()), "the player does not sleep");
		int asleep = count(server)[0];
		context.waitTicks(400);
		long slept = server.computeOnServer(SeasonService::ticks) - date;
		int after = count(server)[0];
		System.out.println("[yearwheel-test] sleep: calendar moved by " + slept + ", mean " + mean + ", layers of snow " + before + ", falling asleep " + asleep + ", next morning " + after);
		Screens.check(slept > 8000 && slept < 14000, "the night was not skipped: " + slept);
		Screens.check(asleep == before, "snow melts without random ticks and without sleep");
		// Half a day of melting: neither nothing nor a different season.
		double expected = Math.max(0, before - before / 4.0 * mean * Yearwheel.config().snow.catchUpMeltPerDegree * slept / 24000);
		Screens.check(after < before && Math.abs(after - expected) < 256 * 0.4, "expected about " + expected + " layers, got " + after);
	}

	private static void pond(TestServerContext server) {
		server.runCommand("fill 4 %d 4 10 %d 10 minecraft:stone".formatted(GROUND - 3, GROUND - 1));
		server.runCommand("fill 5 %d 5 9 %d 9 minecraft:water".formatted(GROUND - 2, GROUND - 1));
	}

	/** Layers of snow and blocks of ice in one chunk. */
	private static int[] count(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			int layers = 0;
			int ice = 0;

			for (BlockPos pos : BlockPos.betweenClosed(0, GROUND - 1, 0, 15, GROUND, 15)) {
				BlockState state = minecraft.overworld().getBlockState(pos);
				layers += state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
				ice += state.is(Blocks.ICE) || state.is(Blocks.BRITTLE_ICE) ? 1 : 0;
			}

			return new int[]{layers, ice};
		});
	}

	private static void advance(TestServerContext server, int steps) {
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(steps));
	}
}
