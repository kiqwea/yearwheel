package dev.yearwheel.test;

import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.season.SeasonalAtmosphere;
import dev.yearwheel.client.season.SeasonalLook;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/** The look of the seasons: a row of planted trees with checks, then a real forest for the eye. */
public final class SeasonsClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;
	/** Where the camera stands above the forest and looks. */
	private static final int HEIGHT = 8;
	private static final int YAW = 180;
	private static final List<Long> FRAMES = new java.util.ArrayList<>();
	private static boolean recording;
	private static final int REBUILD_TICKS = 60;
	/** A full turn of the leaf litter service around a player. */
	private static final int LITTER_TICKS = 400;

	@Override
	public void runTest(ClientGameTestContext context) {
		LevelExtractionEvents.END_EXTRACTION.register(extraction -> {
			if (recording) {
				FRAMES.add(System.nanoTime());
			}
		});

		String scene = System.getProperty("yearwheel.test.scene", "");

		// Pictures of one biome for the eye, only on request: -Pscene=biome-savanna
		if (scene.startsWith("biome-")) {
			try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed("yearwheel");
				settings.setAllowCommands(true);
			}).create()) {
				prepare(context, world.getServer());
				biome(context, world.getServer(), scene.substring("biome-".length()));
			}

			return;
		}

		if (Screens.scene("row")) {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				prepare(context, world.getServer());
				row(context, world.getServer());
			}
		}

		if (Screens.scene("forest") || Screens.scene("smooth") || Screens.scene("snow")) {
			try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed("yearwheel");
				settings.setAllowCommands(true);
			}).create()) {
				prepare(context, world.getServer());
				if (Screens.scene("snow")) {
					snow(context, world.getServer());
				}

				if (Screens.scene("forest") || Screens.scene("smooth")) {
					forest(context, world.getServer());
				}
			}
		}

		if (Screens.scene("pace")) {
			try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
				settings.setSeed("yearwheel");
				settings.setAllowCommands(true);
			}).create()) {
				prepare(context, world.getServer());
				pace(context, world.getServer());
			}
		}

		System.out.println("[yearwheel-test] seasons passed");
	}

	static void prepare(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("gamerule advance_time false");
		server.runCommand("gamerule advance_weather false");
		server.runCommand("weather clear");
		server.runCommand("time set 5000");
		server.runCommand("gamemode spectator @a");
		context.runOnClient(minecraft -> {
			if (!minecraft.gui.hud.isHidden()) {
				minecraft.gui.hud.toggle();
			}
		});
		context.waitTicks(REBUILD_TICKS);
	}

	private static void row(ClientGameTestContext context, TestServerContext server) {
		List<String> species = List.of("oak", "dark_oak", "birch", "pale_oak", "cherry", "spruce", "jungle");

		for (int i = 0; i < species.size(); i++) {
			int x = i * 7;
			String leaves = "minecraft:" + species.get(i) + "_leaves";
			server.runCommand("fill %d %d 20 %d %d 24 %s[persistent=false,distance=1]".formatted(x, GROUND + 3, x + 4, GROUND + 6, leaves));
			server.runCommand("fill %d %d 22 %d %d 22 minecraft:%s_log".formatted(x + 2, GROUND, x + 2, GROUND + 5, species.get(i)));
			// Placed "by a player": must look the same all year.
			server.runCommand("fill %d %d 16 %d %d 16 %s[persistent=true]".formatted(x, GROUND, x + 1, GROUND + 1, leaves));
		}

		server.runCommand("tp @a 23 %d -2 0 4".formatted(GROUND + 5));
		context.waitTicks(REBUILD_TICKS);

		BufferedImage summer = season(context, server, "summer 7", "row-summer");
		BufferedImage autumn = season(context, server, "autumn 7", "row-autumn");
		season(context, server, "autumn 11", "row-late-autumn");
		context.waitTicks(LITTER_TICKS);
		int litter = litter(server);
		BufferedImage winter = season(context, server, "winter 7", "row-winter");
		season(context, server, "spring 5", "row-spring");
		context.waitTicks(LITTER_TICKS);
		int left = litter(server);
		BufferedImage again = season(context, server, "summer 7", "row-summer-again");

		System.out.printf(Locale.ROOT, "[yearwheel-test] seasons: autumn=%.4f winter=%.4f again=%.4f litter=%d left=%d%n",
			Screens.difference(summer, autumn), Screens.difference(summer, winter), Screens.difference(summer, again), litter, left);
		Screens.check(Screens.difference(summer, autumn) > 0.05, "autumn looks like summer");
		Screens.check(Screens.difference(summer, winter) > 0.05, "winter looks like summer");
		Screens.check(Screens.difference(summer, again) < 0.01, "summer did not come back");
		Screens.check(litter > 5, "no leaf litter under the trees: " + litter);
		Screens.check(left == 0, "leaf litter is still there in spring: " + left);
	}

	private static void forest(ClientGameTestContext context, TestServerContext server) {
		BlockPos forest = server.computeOnServer(minecraft -> findForest(minecraft.overworld()));
		int x = forest.getX();
		int z = forest.getZ();
		context.runOnClient(minecraft -> minecraft.options.renderDistance().set(10));
		server.runCommand("tp @a %d 200 %d".formatted(x, z));
		context.waitTicks(200);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) + HEIGHT;
		System.out.println("[yearwheel-test] forest at " + x + " " + y + " " + z);
		server.runCommand("tp @a %d %d %d %d 16".formatted(x, y, z, YAW));
		context.waitTicks(200);

		if (Boolean.getBoolean("yearwheel.test.look")) {
			for (int yaw = 0; yaw < 360; yaw += 45) {
				server.runCommand("tp @a %d %d %d %d 16".formatted(x, y, z, yaw));
				season(context, server, "autumn 6", "forest-look-" + yaw);
			}

			return;
		}

		if (Screens.scene("smooth")) {
			smooth(context, server);
		}

		if (!Screens.scene("forest")) {
			return;
		}

		for (String date : List.of("spring 8", "summer 7", "autumn 3", "autumn 6", "autumn 11", "winter 7")) {
			season(context, server, date, "forest-" + date.replace(' ', '-'));

			if (date.equals("autumn 6") || date.equals("winter 7")) {
				context.waitTicks(LITTER_TICKS);
				Screens.shot(context, "forest-" + date.replace(' ', '-'));
			}
		}

		server.runCommand("time set 500");
		context.waitTicks(5);
		season(context, server, "spring 8", "forest-spring-morning");
		season(context, server, "autumn 6", "forest-autumn-morning");
		server.runCommand("time set 18000");
		context.waitTicks(5);
		season(context, server, "summer 7", "forest-summer-night");
		season(context, server, "winter 7", "forest-winter-night");
	}

	/** Stage 3 in a real forest: snow and ice of winter, a blizzard, and nothing left behind in spring. */
	private static void snow(ClientGameTestContext context, TestServerContext server) {
		BlockPos forest = server.computeOnServer(minecraft -> findForest(minecraft.overworld()));
		int x = forest.getX();
		int z = forest.getZ();
		context.runOnClient(minecraft -> minecraft.options.renderDistance().set(10));
		server.runCommand("tp @a %d 200 %d".formatted(x, z));
		context.waitTicks(200);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z - 14));
		// A clearing with a pond in front of the camera, with magma under one end of it.
		server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 12, y, z - 26, x + 12, y + 14, z - 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(x - 12, y - 3, z - 26, x + 12, y - 2, z - 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:grass_block".formatted(x - 12, y - 1, z - 26, x + 12, y - 1, z - 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:water".formatted(x - 8, y - 1, z - 20, x + 8, y - 1, z - 8));
		server.runCommand("fill %d %d %d %d %d %d minecraft:magma_block".formatted(x + 5, y - 2, z - 15, x + 5, y - 2, z - 13));
		server.runCommand("tp @a %d %d %d %d 30".formatted(x, y + 8, z, YAW));
		context.waitTicks(200);
		season(context, server, "summer 7", "snow-before");
		context.waitTicks(LITTER_TICKS);
		int water = count(server, forest, y, Blocks.WATER);

		season(context, server, "winter 8", "snow-winter-early");
		context.waitTicks(LITTER_TICKS);
		Screens.shot(context, "snow-winter");
		int snow = count(server, forest, y, Blocks.SNOW);
		int ice = count(server, forest, y, Blocks.ICE);
		int open = count(server, forest, y, Blocks.WATER);
		System.out.println("[yearwheel-test] winter: snow=" + snow + " ice=" + ice + " open water=" + open + " of " + water);
		Screens.check(snow > 100, "no snow in winter: " + snow);
		Screens.check(ice > 50, "the pond did not freeze: " + ice);
		Screens.check(open > 0, "no hole over the magma");

		server.runCommand("weather thunder");
		context.waitTicks(200);
		Screens.shot(context, "snow-blizzard");
		System.out.println("[yearwheel-test] server tick ms during a blizzard: " + tickTimes(server));
		server.runCommand("weather clear");
		context.waitTicks(150);

		server.runCommand("season set spring 9");
		System.out.println("[yearwheel-test] server tick ms while catching up: " + tickTimes(server));
		season(context, server, "spring 9", "snow-spring-early");
		context.waitTicks(LITTER_TICKS);
		Screens.shot(context, "snow-spring");
		int snowLeft = count(server, forest, y, Blocks.SNOW);
		int after = count(server, forest, y, Blocks.WATER);
		System.out.println("[yearwheel-test] spring: snow=" + snowLeft + " ice=" + count(server, forest, y, Blocks.ICE) + " water=" + after);
		Screens.check(snowLeft == 0, "snow left in spring: " + snowLeft);
		Screens.check(after == water, "water before winter " + water + ", after " + after);
	}

	/** Average and worst of the last server ticks, after letting some pass. */
	static String tickTimes(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			long[] times = minecraft.getTickTimesNanos();
			return String.format(Locale.ROOT, "average %.2f, worst %.2f", java.util.Arrays.stream(times).average().orElse(0) / 1e6,
				java.util.Arrays.stream(times).max().orElse(0) / 1e6);
		});
	}

	/** Blocks of a kind in and around the clearing. */
	private static int count(TestServerContext server, BlockPos center, int y, net.minecraft.world.level.block.Block block) {
		return server.computeOnServer(minecraft -> {
			ServerLevel level = minecraft.overworld();
			int count = 0;

			for (BlockPos pos : BlockPos.betweenClosed(center.getX() - 12, y - 1, center.getZ() - 26, center.getX() + 12, y + 14, center.getZ() - 2)) {
				if (level.getBlockState(pos).is(block)) {
					count++;
				}
			}

			return count;
		});
	}

	private static void biome(ClientGameTestContext context, TestServerContext server, String name) {
		BlockPos place = server.computeOnServer(minecraft -> findBiome(minecraft.overworld(), "minecraft:" + name));
		int x = place.getX();
		int z = place.getZ();
		context.runOnClient(minecraft -> minecraft.options.renderDistance().set(10));
		server.runCommand("tp @a %d 220 %d".formatted(x, z));
		context.waitTicks(240);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z)) + HEIGHT;

		for (String date : List.of("spring 8", "summer 7", "autumn 6", "winter 7")) {
			server.runCommand("tp @a %d %d %d 0 16".formatted(x, y, z));
			season(context, server, date, "biome-wait");

			for (int yaw = 0; yaw < 360; yaw += 90) {
				server.runCommand("tp @a %d %d %d %d 16".formatted(x, y, z, yaw));
				context.waitTicks(20);
				Screens.shot(context, name + "-" + date.replace(' ', '-') + "-" + yaw);
			}
		}
	}

	/** The nearest place of the biome that is not a river, with as much of the same biome around as possible. */
	static BlockPos findBiome(ServerLevel level, String name) {
		BlockPos best = null;
		int bestCount = 0;

		for (BlockPos cell : BlockPos.spiralAround(BlockPos.ZERO, 70, net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH)) {
			int x = cell.getX() * 128;
			int z = cell.getZ() * 128;

			if (!level.getUncachedBiome(x, 100, z).getRegisteredName().equals(name)) {
				continue;
			}

			int count = 0;

			for (int point = 0; point < 25; point++) {
				count += level.getUncachedBiome(x + (point % 5 - 2) * 40, 100, z + (point / 5 - 2) * 40).getRegisteredName().equals(name) ? 1 : 0;
			}

			if (count > bestCount) {
				bestCount = count;
				best = new BlockPos(x, 80, z);
			}

			if (count >= 23) {
				break;
			}
		}

		if (best == null) {
			throw new AssertionError("no " + name + " nearby");
		}

		return best;
	}

	/** A place with forest all around, not a grove at the edge of a desert. */
	static BlockPos findForest(ServerLevel level) {
		var biomes = level.getChunkSource().getGenerator().getBiomeSource().createUncachedResolver(level.getChunkSource().randomState());

		for (int ring = 0; ring < 60; ring++) {
			for (int x = -ring; x <= ring; x++) {
				for (int z = -ring; z <= ring; z += Math.abs(x) == ring ? 1 : Math.max(1, ring * 2)) {
					int forest = 0;

					for (int point = 0; point < 25; point++) {
						int blockX = x * 128 + (point % 5 - 2) * 40;
						int blockZ = z * 128 + (point / 5 - 2) * 40;
						var biome = biomes.getNoiseBiome(blockX >> 2, 80 >> 2, blockZ >> 2);
						forest += biome.is(Biomes.FOREST) || biome.is(Biomes.BIRCH_FOREST) ? 1 : 0;
					}

					if (forest >= 20) {
						return new BlockPos(x * 128, 80, z * 128);
					}
				}
			}
		}

		throw new AssertionError("no forest found");
	}

	/** One ordinary step of the picture must not make frames longer in a way a player would notice. */
	private static void smooth(ClientGameTestContext context, TestServerContext server) {
		int limit = context.computeOnClient(minecraft -> minecraft.options.framerateLimit().get());
		context.runOnClient(minecraft -> {
			// Otherwise the game idles at 30 frames per second and hides short stutters.
			minecraft.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			minecraft.options.enableVsync().set(false);
			minecraft.options.framerateLimit().set(260);
		});
		season(context, server, "autumn 6", "forest-smooth");
		context.waitTicks(LITTER_TICKS);
		double[] calm = frames(context, 100);
		server.runCommand("season add 1");
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() > 0);
		double[] busy = frames(context, 100);
		System.out.printf(Locale.ROOT, "[yearwheel-test] frame ms, average / 99%% / worst: calm %.2f / %.2f / %.2f, redraw %.2f / %.2f / %.2f%n",
			calm[0], calm[1], calm[2], busy[0], busy[1], busy[2]);
		context.runOnClient(minecraft -> minecraft.options.framerateLimit().set(limit));
		Screens.check(busy[1] < Math.max(16.7, calm[1] * 1.5), "redrawing the season stutters: " + busy[1] + " ms");
	}

	/** Average, 99th percentile and worst time between frames over some ticks. */
	private static double[] frames(ClientGameTestContext context, int ticks) {
		context.runOnClient(minecraft -> {
			FRAMES.clear();
			recording = true;
		});
		context.waitTicks(ticks);
		return context.computeOnClient(minecraft -> {
			recording = false;
			double[] ms = new double[FRAMES.size() - 1];

			for (int i = 0; i < ms.length; i++) {
				ms[i] = (FRAMES.get(i + 1) - FRAMES.get(i)) / 1e6;
			}

			java.util.Arrays.sort(ms);
			return new double[]{java.util.Arrays.stream(ms).average().orElseThrow(), ms[(int) (ms.length * 0.99)], ms[ms.length - 1]};
		});
	}

	/** Frames in a real desert, on a day like any other, in a sandstorm and while the dunes move, and in the Nether. */
	private static void pace(ClientGameTestContext context, TestServerContext server) {
		var config = dev.yearwheel.Yearwheel.config();
		BlockPos desert = server.computeOnServer(minecraft -> findBiome(minecraft.overworld(), "minecraft:desert"));
		int limit = context.computeOnClient(minecraft -> minecraft.options.framerateLimit().get());
		context.runOnClient(minecraft -> {
			minecraft.options.renderDistance().set(10);
			minecraft.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
			minecraft.options.enableVsync().set(false);
			minecraft.options.framerateLimit().set(260);
		});
		server.runCommand("tp @a %d 200 %d".formatted(desert.getX(), desert.getZ()));
		context.waitTicks(300);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, desert.getX(), desert.getZ()));
		server.runCommand("tp @a %d %d %d 0 12".formatted(desert.getX(), y + 5, desert.getZ()));
		season(context, server, "summer 6", "pace-desert");
		context.waitTicks(LITTER_TICKS);
		double usual = report(context, server, "desert", 400)[1];
		double speed = config.sand.heapSpeed;

		try {
			config.sand.heapSpeed = 0;
			server.runCommand("weather thunder");
			context.waitTicks(300);
			double still = report(context, server, "storm without heaps", 400)[1];
			config.sand.heapSpeed = speed;
			double storm = report(context, server, "first minute of the storm", 1200)[1];
			Screens.shot(context, "pace-storm");
			Screens.check(storm < Math.max(16.7, still * 1.5), "sand on the move stutters: " + storm + " ms, without it " + still);
		} finally {
			config.sand.heapSpeed = speed;
		}

		server.runCommand("weather clear");
		context.waitTicks(300);
		server.runCommand("season add 3");
		double dunes = report(context, server, "three days later, dunes move", 600)[1];
		Screens.check(dunes < Math.max(16.7, usual * 1.5), "dunes on the move stutter: " + dunes + " ms, usually " + usual);
		BlockPos hell = server.computeOnServer(minecraft -> {
			ServerLevel nether = minecraft.getLevel(net.minecraft.world.level.Level.NETHER);
			return nether.findClosestBiome3d(biome -> biome.is(Biomes.NETHER_WASTES), new BlockPos(0, 40, 0), 3000, 32, 64).getFirst();
		});
		server.runCommand("execute in minecraft:the_nether run tp @a %d 40 %d 0 5".formatted(hell.getX(), hell.getZ()));
		context.waitTicks(500);
		Screens.shot(context, "pace-nether");
		double nether = report(context, server, "Nether", 400)[1];
		Screens.check(nether < 16.7, "the Nether stutters: " + nether + " ms");
		context.runOnClient(minecraft -> minecraft.options.framerateLimit().set(limit));
	}

	private static double[] report(ClientGameTestContext context, TestServerContext server, String name, int ticks) {
		double[] ms = frames(context, ticks);
		System.out.printf(Locale.ROOT, "[yearwheel-test] pace, %s: frame ms, average / 99%% / worst %.2f / %.2f / %.2f, server tick ms %s%n", name, ms[0], ms[1], ms[2], tickTimes(server));
		return ms;
	}

	private static BufferedImage season(ClientGameTestContext context, TestServerContext server, String date, String name) {
		server.runCommand("season set " + date);
		long ticks = server.computeOnServer(dev.yearwheel.calendar.SeasonService::ticks);
		context.waitFor(minecraft -> ClientSeason.calendarTicks() == ticks);
		context.waitTicks(3);
		context.runOnClient(minecraft -> SeasonalAtmosphere.settle());
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() == 0, 2000);
		context.waitTicks(REBUILD_TICKS);
		return Screens.shot(context, name);
	}

	/** Blocks of leaf litter around the row of trees. */
	private static int litter(TestServerContext server) {
		return server.computeOnServer(minecraft -> {
			ServerLevel level = minecraft.overworld();
			int count = 0;

			for (BlockPos pos : BlockPos.betweenClosed(-2, GROUND, 14, 50, GROUND, 28)) {
				if (level.getBlockState(pos).is(Blocks.LEAF_LITTER)) {
					count++;
				}
			}

			return count;
		});
	}
}
