package dev.yearwheel.test;

import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.season.SeasonalAtmosphere;
import dev.yearwheel.client.season.SeasonalLook;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** Pictures for the eye, only on request: a real winter forest as a player sees it with the lowest graphics. */
public final class BranchesClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!System.getProperty("yearwheel.test.scene", "").equals("branches")) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("yearwheel");
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("weather clear");
			server.runCommand("time set 5000");
			server.runCommand("gamemode spectator @a");
			context.runOnClient(minecraft -> {
				if (!minecraft.gui.hud.isHidden()) {
					minecraft.gui.hud.toggle();
				}

				GraphicsPreset.FAST.apply(minecraft);
				minecraft.options.cutoutLeaves().set(false);
			});
			BlockPos forest = server.computeOnServer(minecraft -> SeasonsClientTest.findForest(minecraft.overworld()));
			server.runCommand("tp @a %d 120 %d".formatted(forest.getX(), forest.getZ()));
			context.waitTicks(300);

			for (Block trunk : List.of(Blocks.OAK_LOG, Blocks.BIRCH_LOG)) {
				int number = 0;

				for (View view : server.computeOnServer(minecraft -> views(minecraft.overworld(), forest, trunk))) {
					server.runCommand("tp @a %d.5 %d %d.5 %d -8".formatted(view.at.getX(), view.at.getY(), view.at.getZ(), view.yaw));
					winter(context, server);
					String name = "branches-" + (trunk == Blocks.OAK_LOG ? "oak-" : "birch-") + ++number;
					Screens.shot(context, name + "-low");
					cutout(context, true);
					Screens.shot(context, name + "-high");
					cutout(context, false);
				}
			}
		}

		System.out.println("[yearwheel-test] branches passed");
	}

	private record View(BlockPos at, int yaw) {
	}

	/** Open spots with a tree of the kind 7 blocks ahead and nothing in between. */
	private static List<View> views(ServerLevel level, BlockPos middle, Block trunk) {
		List<View> views = new ArrayList<>();

		for (BlockPos column : BlockPos.betweenClosed(middle.offset(-60, 0, -60), middle.offset(60, 0, 60))) {
			int x = column.getX();
			int z = column.getZ();
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);

			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) != y) {
				continue;
			}

			// South, west, north, east.
			for (int side = 0; side < 4; side++) {
				int dx = side == 1 ? -1 : side == 3 ? 1 : 0;
				int dz = side == 0 ? 1 : side == 2 ? -1 : 0;
				boolean free = true;

				for (int ahead = 1; ahead < 7; ahead++) {
					free &= level.getBlockState(new BlockPos(x + dx * ahead, y + 1, z + dz * ahead)).isAir();
				}

				if (free && level.getBlockState(new BlockPos(x + dx * 7, y + 1, z + dz * 7)).is(trunk)
					&& views.stream().noneMatch(view -> view.at.closerThan(new BlockPos(x, y, z), 20))) {
					views.add(new View(new BlockPos(x, y, z), side * 90));
				}
			}

			if (views.size() >= 5) {
				break;
			}
		}

		return views;
	}

	private static void cutout(ClientGameTestContext context, boolean on) {
		context.runOnClient(minecraft -> minecraft.options.cutoutLeaves().set(on));
		context.waitTicks(100);
	}

	private static void winter(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("season set winter 7");
		long ticks = server.computeOnServer(SeasonService::ticks);
		context.waitFor(minecraft -> ClientSeason.calendarTicks() == ticks);
		context.waitTicks(3);
		context.runOnClient(minecraft -> SeasonalAtmosphere.settle());
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() == 0, 2000);
		context.waitTicks(160);
	}
}
