package dev.yearwheel.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.client.body.BodyHud;
import dev.yearwheel.client.heat.TemperatureOverlay;
import dev.yearwheel.client.season.SeasonalAtmosphere;
import dev.yearwheel.client.season.SeasonalLook;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.climate.NetherClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.mobs.VillageService;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.RoofSnow;
import dev.yearwheel.nature.SandDrifts;
import dev.yearwheel.nature.SeasonSnow;
import dev.yearwheel.nature.StormDrifts;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.GraphicsPreset;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Frames for the pictures of the README, only on request: -Pscene=showcase, or one part with -Pscene=showcase-year.
 * tools/make_showcase.py turns them into the files in docs/images.
 */
public final class ShowcaseClientTest implements FabricClientGameTest {
	private static final String PREFIX = "showcase";
	/** -Pdraft=true: the same scenes, small and plain. */
	static final boolean DRAFT = Boolean.getBoolean("yearwheel.test.draft");
	/** Twice the size on the page or more: scaling down makes the edges smooth. */
	static final int WIDTH = DRAFT ? 1280 : 2560;
	static final int HEIGHT = DRAFT ? 720 : 1440;
	private static final int RENDER_DISTANCE = DRAFT ? 14 : 32;
	/** The scenes that show one mechanic each: -Pscene=showcase-mechanics. */
	private static final String MECHANICS = PREFIX + "-mechanics";
	/** Steps of the heat in a minute. */
	static final int MINUTE = 240;

	private static final Map<String, BlockPos> CLEARINGS = new HashMap<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		String scene = System.getProperty("yearwheel.test.scene", "");

		if (!scene.startsWith(PREFIX)) {
			return;
		}

		try (TestSingleplayerContext world = context.worldBuilder().setUseConsistentSettings(false).adjustSettings(settings -> {
			settings.setSeed("yearwheel");
			settings.setAllowCommands(true);
		}).create()) {
			TestServerContext server = world.getServer();
			SeasonsClientTest.prepare(context, server);
			server.runCommand("gamerule send_command_feedback false");
			// The best the game can draw by itself, without shaders.
			context.runOnClient(minecraft -> {
				minecraft.options.applyGraphicsPreset(DRAFT ? GraphicsPreset.FANCY : GraphicsPreset.FABULOUS);
				minecraft.options.renderDistance().set(RENDER_DISTANCE);
				minecraft.options.biomeBlendRadius().set(DRAFT ? 3 : 7);
				minecraft.options.particles().set(ParticleStatus.ALL);
				// A cold player is slow, and the picture would draw nearer.
				minecraft.options.fovEffectScale().set(0.0);
				System.out.printf("[yearwheel-test] graphics: %s, distance %d, transparency %s, filtering %s, anisotropy %d, leaves %s, blend %d%n",
					minecraft.options.graphicsPreset().get(), minecraft.options.getEffectiveRenderDistance(), minecraft.options.improvedTransparency().get(),
					minecraft.options.textureFiltering().get(), minecraft.options.maxAnisotropyValue(), minecraft.options.cutoutLeaves().get(), minecraft.options.biomeBlendRadius().get());
			});
			// The display of the body is laid out for the window.
			context.getInput().resizeWindow(WIDTH, HEIGHT);
			context.waitTicks(100);
			System.out.println("[yearwheel-test] graphics: effective distance "
				+ context.computeOnClient(minecraft -> minecraft.options.getEffectiveRenderDistance() + ", asked " + minecraft.options.renderDistance().get())
				+ ", server " + server.computeOnServer(minecraft -> minecraft.getPlayerList().getViewDistance()));
			// Pictures from the eyes of the player: their breath would hang in front of the camera.
			Yearwheel.config().visuals.breathBelow = -100;
			System.setProperty("yearwheel.test.numbers", "true");

			Map<String, Scene> scenes = new LinkedHashMap<>();
			scenes.put("heat", ShowcaseClientTest::heat);
			scenes.put("smoke", ShowcaseClientTest::smoke);
			scenes.put("copper", ShowcaseClientTest::copper);
			scenes.put("freeze", ShowcaseClientTest::freeze);
			scenes.put("drifts", ShowcaseClientTest::drifts);
			scenes.put("roof", ShowcaseClientTest::roof);
			scenes.put("village", ShowcaseClientTest::village);
			scenes.put("water", ShowcaseClientTest::water);
			scenes.put("lining", ShowcaseClientTest::lining);
			scenes.put("nether", ShowcaseClientTest::nether);
			scenes.put("drought", ShowcaseClientTest::drought);
			List<String> mechanics = List.copyOf(scenes.keySet());
			scenes.put("farm", ShowcaseClientTest::farm);
			scenes.put("year", ShowcaseClientTest::year);
			scenes.put("film", FilmScene::film);
			scenes.put("homestead", ShowcaseClientTest::homestead);
			scenes.put("home", ShowcaseClientTest::warmHome);
			scenes.put("storm", ShowcaseClientTest::storm);
			scenes.put("fields", ShowcaseClientTest::fields);
			scenes.put("hot", ShowcaseClientTest::hot);
			scenes.put("blizzard", ShowcaseClientTest::blizzard);
			scenes.put("leaves", ShowcaseClientTest::leaves);
			scenes.put("biomes", ShowcaseClientTest::biomes);
			List<String> failed = new ArrayList<>();

			scenes.forEach((name, shoot) -> {
				if (!part(scene, name) && !(scene.equals(MECHANICS) && mechanics.contains(name))) {
					return;
				}

				// One scene that goes wrong does not cost the others.
				try {
					shoot.shoot(context, server);
					System.out.println("[yearwheel-test] showcase: " + name + " done");
				} catch (RuntimeException | AssertionError e) {
					System.out.println("[yearwheel-test] showcase: " + name + " failed");
					e.printStackTrace(System.out);
					failed.add(name);
				}
			});
			Screens.check(failed.isEmpty(), "scenes failed: " + failed);
		}
	}

	private interface Scene {
		void shoot(ClientGameTestContext context, TestServerContext server);
	}

	private static boolean part(String scene, String name) {
		return scene.equals(PREFIX) || scene.equals(PREFIX + "-" + name);
	}

	/** One place in the forest through a year with its weather, always from the same point: nothing moves but the year. */
	private static void year(ClientGameTestContext context, TestServerContext server) {
		date(context, server, "spring 3", 20);
		BlockPos forest = go(context, server, server.computeOnServer(minecraft -> SeasonsClientTest.findForest(minecraft.overworld())), 180);
		server.runCommand("gamerule fire_spread_radius_around_player 0");
		BlockPos view = server.computeOnServer(minecraft -> minecraft.getPlayerList().getPlayers().getFirst().blockPosition());
		Vec3 eye = new Vec3(view.getX() + 0.5, view.getY() + 9, view.getZ() + 0.5);
		stand(context, server, eye, eye.add(0, -Math.tan(Math.toRadians(12)) * 10, -10));
		Film film = new Film(context, "year").measure(server, view.below(3));
		int x = view.getX();
		int z = view.getZ();

		for (String day : List.of("spring 3", "spring 7")) {
			date(context, server, day, 200);
			showDate(context, server);
			film.shoot(5, 2);
		}

		server.runCommand("weather rain");
		context.waitTicks(130);
		film.shoot(8, 2);
		server.runCommand("weather clear");
		date(context, server, "summer 5", 200);
		showDate(context, server);
		film.shoot(6, 2);

		// A summer night.
		for (int time = 11000; time <= 25000; time += 700) {
			server.runCommand("time set " + time);
			context.waitTicks(8);
			film.shoot(1, 0);
		}

		server.runCommand("time set 5000");
		date(context, server, "summer 10", 200);
		showDate(context, server);
		server.runCommand("weather thunder");
		context.waitTicks(130);
		film.shoot(5, 2);
		server.runCommand("summon minecraft:lightning_bolt %d %d %d".formatted(x - 14, view.getY(), z - 44));
		context.waitTicks(1);
		film.shoot(7, 1);
		server.runCommand("weather clear");

		for (String day : List.of("autumn 3", "autumn 6")) {
			date(context, server, day, 200);
			showDate(context, server);
			film.shoot(6, 2);
		}

		date(context, server, "autumn 8", 200);
		showDate(context, server);
		film.shoot(12, 2);
		date(context, server, "autumn 12", 200);
		showDate(context, server);
		film.shoot(5, 2);
		date(context, server, "winter 3", 200);
		showDate(context, server);
		film.shoot(5, 2);
		server.runCommand("weather thunder");
		context.waitTicks(130);
		film.shoot(14, 2);
		server.runCommand("weather clear");
		date(context, server, "winter 9", 200);
		showDate(context, server);
		film.shoot(6, 2);

		for (String day : List.of("spring 1", "spring 2")) {
			date(context, server, day, 200);
			showDate(context, server);
			film.shoot(4, 2);
		}

		leave(context, server);
	}

	/** Pictures of the home from the places the other scenes look from. */
	private static void homestead(ClientGameTestContext context, TestServerContext server) {
		date(context, server, "summer 2", 20);
		context.runOnClient(minecraft -> minecraft.options.applyGraphicsPreset(GraphicsPreset.FANCY));
		Homestead home = home(context, server, true);
		Film film = new Film(context, "homestead");

		try {
			for (String moment : List.of("summer 2;1500", "autumn 7;11500", "winter 7;13000")) {
				String[] parts = moment.split(";");
				date(context, server, parts[0], 200);
				server.runCommand("time set " + parts[1]);
				context.waitTicks(40);
				look(context, home.point(-3, 6, -19), home.point(0, 2, 0));
				film.shoot(1, 0);
				look(context, home.point(12, 3, -13), home.point(3, 2.5, 1));
				film.shoot(1, 0);
				look(context, home.point(-16, 7, -14), home.point(-1, 1, 1));
				film.shoot(1, 0);
			}

			look(context, home.point(1.2, 2.4, 1.2), home.point(6.5, 0.7, 5));
			film.shoot(1, 0);
			look(context, home.point(7, 2.6, 1), home.point(1.5, 0.6, 4.5));
			film.shoot(1, 0);

			// The barn: from the yard, and inside with the herd.
			server.runCommand("kill @e[type=!minecraft:player]");
			context.waitTicks(5);
			server.runCommand("kill @e[type=minecraft:item]");
			home.herd(server);
			BlockPos inside = home.at(15, 0, 3);
			server.runCommand("tp @a %d %d %d".formatted(inside.getX(), inside.getY(), inside.getZ()));
			context.waitTicks(200);
			double[] air = server.computeOnServer(minecraft -> new double[]{Temperatures.at(minecraft.overworld(), home.at(15, 1, 4)), Temperatures.at(minecraft.overworld(), home.at(15, 1, -4))});
			System.out.println("[yearwheel-test] barn " + air[0] + ", yard " + air[1]);
			look(context, home.point(9.5, 2.6, -2.5), home.point(15, 2.4, 1));
			film.shoot(1, 0);
			look(context, home.point(13.4, 2.2, 2.4), home.point(16, 0.7, 6.5));
			film.shoot(1, 0);
			look(context, home.point(-5.4, 1.9, 2.4), home.point(-10.5, 1.2, 8));
			film.shoot(1, 0);
		} finally {
			FilmCamera.view = null;
		}
	}

	/** One slow move of the camera, a picture every two ticks. The parts of a film are named by it: "home-frost-000". */
	private static final class Pan {
		private final ClientGameTestContext context;
		private final Film film;
		private final Vec3[] way;
		private final int length;
		private int frame;

		/** @param way eye and target at the start, eye and target at the end */
		Pan(ClientGameTestContext context, String name, int length, Vec3... way) {
			this.context = context;
			this.film = new Film(context, name);
			this.length = length;
			this.way = way;
			this.move();
			context.waitTicks(20);
		}

		private void move() {
			double part = Math.min(1, (double) this.frame / Math.max(1, this.length - 1));
			FilmCamera.look(this.way[0].lerp(this.way[2], part), this.way[1].lerp(this.way[3], part));
		}

		void shoot(int frames) {
			for (int i = 0; i < frames; i++) {
				this.move();
				this.context.waitTicks(2);
				this.film.shoot(1, 0);
				this.frame++;
			}
		}
	}

	private static Homestead home(ClientGameTestContext context, TestServerContext server, boolean chimney) {
		BlockPos site = server.computeOnServer(minecraft -> Homestead.site(minecraft.overworld(), SeasonsClientTest.findForest(minecraft.overworld())));
		System.out.println("[yearwheel-test] homestead at " + site);
		server.runCommand("gamerule fire_spread_radius_around_player 0");
		server.runCommand("tp @a %d %d %d 180 20".formatted(site.getX(), site.getY() + 14, site.getZ() + 14));
		context.waitTicks(240);
		server.runCommand("gamerule spawn_mobs false");
		server.runCommand("kill @e[type=!minecraft:player]");
		Homestead home = Homestead.build(server, site, chimney);
		home.animals(server);
		server.runCommand("kill @e[type=minecraft:item]");
		// Leaves of the trees that were cut fall.
		server.runCommand("gamerule random_tick_speed 300");
		context.waitTicks(100);
		server.runCommand("gamerule random_tick_speed 3");
		return home;
	}

	/**
	 * The room as a player sees it who has the numbers of the mod switched on: key H for the air, a thermometer in the hand
	 * for the blocks. Dark and cold, then the fire is lit, and it gets warm under the roof long before it does at the floor.
	 */
	private static void warmHome(ClientGameTestContext context, TestServerContext server) {
		date(context, server, "winter 6", 20);
		Homestead home = home(context, server, false);
		date(context, server, "winter 7", 200);
		server.runCommand("time set 12900");
		home.bare(server);
		server.runCommand("kill @e[type=!minecraft:player]");
		context.waitTicks(5);
		server.runCommand("kill @e[type=minecraft:item]");
		BlockPos hearth = home.at(Homestead.HEARTH);
		BlockPos damper = home.at(Homestead.DAMPER);
		BlockPos stove = home.at(4, 0, 5);
		BlockPos lamp = home.at(4, 2, 3);
		BlockPos barrel = home.at(1, 0, 1);
		BlockPos lantern = home.at(1, 1, 1);
		// The player stands in the corner of the barrel, with the whole room before them.
		server.runCommand("setblock %d %d %d minecraft:air".formatted(lantern.getX(), lantern.getY(), lantern.getZ()));
		server.runCommand("setblock %d %d %d minecraft:air".formatted(barrel.getX(), barrel.getY(), barrel.getZ()));
		// Smoke would hang in front of the numbers.
		context.runOnClient(minecraft -> minecraft.options.particles().set(ParticleStatus.MINIMAL));
		server.runCommand("gamemode creative @a");
		server.runCommand("tp @a %d %d %d 226 -7".formatted(barrel.getX(), barrel.getY(), barrel.getZ()));
		context.waitTicks(20);
		context.getInput().pressKey(InputConstants.KEY_H);
		context.waitFor(minecraft -> TemperatureOverlay.count() > 0);

		try {
			// The same twice, to choose from: the air alone, then blocks and air.
			for (String name : List.of("home-air", "home")) {
				server.runCommand("item replace entity @a weapon.mainhand with " + (name.equals("home") ? "yearwheel:thermometer" : "minecraft:air"));
				server.runCommand("setblock %d %d %d minecraft:air".formatted(hearth.getX(), hearth.getY(), hearth.getZ()));
				server.runCommand("setblock %d %d %d minecraft:spruce_trapdoor[facing=south,half=bottom,open=false]".formatted(damper.getX(), damper.getY(), damper.getZ()));
				server.runCommand("setblock %d %d %d minecraft:furnace[facing=south]".formatted(stove.getX(), stove.getY(), stove.getZ()));
				server.runCommand("setblock %d %d %d minecraft:air".formatted(lamp.getX(), lamp.getY(), lamp.getZ()));

				// Until the house is as cold as the yard again.
				for (int minute = 0; minute < 40 && server.computeOnServer(minecraft -> HeatField.offset(minecraft.overworld(), home.at(3, 5, 3))) > 0.5; minute++) {
					advance(server, MINUTE);
				}

				context.waitTicks(60);
				Film film = new Film(context, name).measure(server, home.at(3, 4, 3));
				film.shoot(6, 5);
				server.runCommand("setblock %d %d %d minecraft:campfire[signal_fire=true]".formatted(hearth.getX(), hearth.getY(), hearth.getZ()));
				server.runCommand("setblock %d %d %d minecraft:spruce_trapdoor[facing=south,half=bottom,open=true]".formatted(damper.getX(), damper.getY(), damper.getZ()));
				server.runCommand("setblock %d %d %d minecraft:furnace[facing=south,lit=true]".formatted(stove.getX(), stove.getY(), stove.getZ()));
				server.runCommand("setblock %d %d %d minecraft:lantern[hanging=true] strict".formatted(lamp.getX(), lamp.getY(), lamp.getZ()));

				for (int i = 0; i < 64; i++) {
					// Slowly at first, when the heat goes up.
					advance(server, 2 + i * i / 45);
					// The numbers of the client are renewed every few ticks.
					context.waitTicks(11);
					film.shoot(1, 0);
				}

				System.out.printf(Locale.ROOT, "[yearwheel-test] home: %.1f under the roof, %.1f at the floor%n",
					server.computeOnServer(minecraft -> Temperatures.at(minecraft.overworld(), home.at(3, 4, 3))),
					server.computeOnServer(minecraft -> Temperatures.at(minecraft.overworld(), home.at(3, 0, 3))));
			}
		} finally {
			context.getInput().pressKey(InputConstants.KEY_H);
			context.runOnClient(minecraft -> minecraft.options.particles().set(ParticleStatus.ALL));
			server.runCommand("clear @a");
			server.runCommand("gamemode spectator @a");
		}
	}

	/** Snow of a storm on the homestead, by the rules of the mod. */
	private static void snow(TestServerContext server, Homestead home, int falls) {
		server.runOnServer(minecraft -> {
			var level = minecraft.overworld();

			for (BlockPos column : BlockPos.betweenClosed(home.at(-22, 0, 18), home.at(20, 0, -18))) {
				for (int fall = 0; fall < falls; fall++) {
					SeasonSnow.fall(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column), true, level.getRandom(), Yearwheel.config());
				}
			}
		});
	}

	/** One view of the yard: evening, a blizzard that heaps snow against everything in its way, a clear morning, and the roof of the shed falls. */
	private static void storm(ClientGameTestContext context, TestServerContext server) {
		var config = Yearwheel.config();
		wind(context, 200);
		date(context, server, "winter 3", 20);
		Homestead home = home(context, server, true);
		date(context, server, "winter 4", 200);
		home.bare(server);
		server.runCommand("kill @e[type=!minecraft:player]");
		context.waitTicks(5);
		server.runCommand("kill @e[type=minecraft:item]");
		BlockPos player = home.at(-2, 7, -4);
		server.runCommand("tp @a %d %d %d".formatted(player.getX(), player.getY(), player.getZ()));
		server.runCommand("time set 11600");
		BlockPos from = home.at(Homestead.SHED_FROM).above();
		BlockPos to = home.at(Homestead.SHED_TO).above();

		try {
			stand(context, server, home.point(-5.2, 7.6, -3.2), home.point(-9.4, 2.2, 5));
			Film film = new Film(context, "storm").measure(server, home.at(-2, 1, -3));
			fresh(context, server);
			context.waitTicks(25);
			film.shoot(8, 2);
			// The hardest storms hide the house itself. The fog is drawn from the client's own copy of the settings.
			config.weather.severeStorms = false;
			context.runOnClient(minecraft -> ClientSeason.config().weather.severeStorms = false);
			server.runCommand("weather thunder");

			for (int i = 0; i < 40; i++) {
				if (i > 6) {
					drift(server, home.at(-4, 0, 2), 0.5);
				}

				if (i > 14) {
					snow(server, home, i % 3 == 0 ? 1 : 0);
				}

				if (i % 5 == 0) {
					fresh(context, server);
				}

				context.waitTicks(5);
				film.shoot(1, 0);
			}

			// The roof carries what a long storm leaves.
			server.runOnServer(minecraft -> BlockPos.betweenClosed(from, to).forEach(pos -> {
				for (int i = 0; i < 60 && SeasonSnow.depth(minecraft.overworld(), pos) < 8; i++) {
					SeasonSnow.fall(minecraft.overworld(), pos.immutable(), true, minecraft.overworld().getRandom(), config);
				}
			}));
			server.runCommand("weather clear");

			for (int i = 0; i < 10; i++) {
				fresh(context, server);
				context.waitTicks(14);
				film.shoot(1, 0);
			}

			server.runCommand("time set 1000");
			fresh(context, server);
			context.waitTicks(40);
			film.shoot(8, 2);
			config.roofs.warningMinSeconds = 2;
			config.roofs.warningMaxSeconds = 3;
			int warned = server.computeOnServer(minecraft -> {
				int count = 0;

				for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
					count += RoofSnow.warn(minecraft.overworld(), pos.immutable(), minecraft.overworld().getRandom()) ? 1 : 0;
				}

				return count;
			});
			System.out.println("[yearwheel-test] storm: " + warned + " blocks of the shed in danger");
			for (int i = 0; i < 45; i++) {
				if (i % 10 == 0) {
					fresh(context, server);
				}

				context.waitTicks(2);
				film.shoot(1, 0);
			}
		} finally {
			var usual = new YearwheelConfig();
			wind(context, -1);
			config.weather.severeStorms = usual.weather.severeStorms;
			context.runOnClient(minecraft -> ClientSeason.config().weather.severeStorms = usual.weather.severeStorms);
			config.roofs.warningMinSeconds = usual.roofs.warningMinSeconds;
			config.roofs.warningMaxSeconds = usual.roofs.warningMaxSeconds;
			leave(context, server);
			server.runCommand("weather clear");
		}
	}

	/** Minutes of a storm that heaps sand and snow, on the land around a place. */
	private static void drift(TestServerContext server, BlockPos middle, double minutes) {
		server.runOnServer(minecraft -> {
			var level = minecraft.overworld();

			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					StormDrifts.visit(level, level.getChunk((middle.getX() >> 4) + dx, (middle.getZ() >> 4) + dz), minutes, Yearwheel.config());
				}
			}
		});
	}

	/** The field from sowing to snow. Plants grow by random ticks, only faster. */
	private static void fields(ClientGameTestContext context, TestServerContext server) {
		date(context, server, "spring 6", 20);
		Homestead home = home(context, server, true);
		server.runCommand("tp @a %d %d %d".formatted(home.at(4, 9, -2).getX(), home.at(4, 9, -2).getY(), home.at(4, 9, -2).getZ()));
		BlockPos from = home.at(Homestead.FIELD_FROM);
		BlockPos to = home.at(Homestead.FIELD_TO);

		for (String crop : List.of("wheat", "carrots", "potatoes")) {
			for (int age = 7; age > 0; age--) {
				server.runCommand("fill %d %d %d %d %d %d minecraft:%s[age=0] replace minecraft:%s[age=%d]".formatted(from.getX(), from.getY(), from.getZ(),
					to.getX(), to.getY(), to.getZ(), crop, crop, age));
			}
		}

		try {
			stand(context, server, home.point(11, 4.2, -16), home.point(5.4, 1.4, -4));
			Film film = new Film(context, "fields").measure(server, home.at(8, 1, -8));
			server.runCommand("time set 1500");
			context.waitTicks(20);
			showDate(context, server);
			film.shoot(8, 2);
			server.runCommand("weather rain");
			context.waitTicks(120);
			film.shoot(5, 2);
			grow(context, server, 40);
			film.shoot(5, 2);
			server.runCommand("weather clear");

			for (String moment : List.of("spring 11;2500;80", "summer 5;5000;120", "summer 11;11700;160", "autumn 7;10900;0", "autumn 12;13000;0", "winter 5;1500;0", "winter 9;12800;0")) {
				String[] parts = moment.split(";");
				date(context, server, parts[0], 160);
				server.runCommand("time set " + parts[1]);
				grow(context, server, Integer.parseInt(parts[2]));
				context.waitTicks(30);
				showDate(context, server);
				film.shoot(10, 2);
			}
		} finally {
			leave(context, server);
		}
	}

	private static void grow(ClientGameTestContext context, TestServerContext server, int ticks) {
		if (ticks > 0) {
			server.runCommand("gamerule random_tick_speed 400");
			context.waitTicks(ticks);
			server.runCommand("gamerule random_tick_speed 3");
		}
	}

	/** One view of an old well in the desert: a sandstorm comes, heaps sand against everything in its way, and goes. */
	private static void hot(ClientGameTestContext context, TestServerContext server) {
		var config = Yearwheel.config();
		wind(context, 190);

		try {
			date(context, server, "summer 3", 20);
			BlockPos place = server.computeOnServer(minecraft -> SeasonsClientTest.findBiome(minecraft.overworld(), "minecraft:desert"));
			BlockPos site = server.computeOnServer(minecraft -> Homestead.site(minecraft.overworld(), place));
			server.runCommand("tp @a %d %d %d 180 20".formatted(site.getX(), site.getY() + 16, site.getZ() + 10));
			context.waitTicks(240);
			int x = site.getX();
			int z = site.getZ();
			int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, x, z));
			// An old well, half in ruins, with palms of acacia and cacti around.
			server.runCommand("fill %d %d %d %d %d %d minecraft:cut_sandstone".formatted(x - 2, y - 2, z - 2, x + 2, y - 1, z + 2));
			server.runCommand("fill %d %d %d %d %d %d minecraft:cut_sandstone_slab".formatted(x - 2, y, z - 2, x + 2, y, z + 2));
			server.runCommand("fill %d %d %d %d %d %d minecraft:water".formatted(x - 1, y - 1, z - 1, x + 1, y - 1, z + 1));
			server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 1, y, z - 1, x + 1, y, z + 1));

			for (int[] post : new int[][]{{-2, -2, 2}, {2, -2, 2}, {-2, 2, 2}, {2, 2, 2}}) {
				server.runCommand("fill %d %d %d %d %d %d minecraft:chiseled_sandstone".formatted(x + post[0], y, z + post[1], x + post[0], y + post[2], z + post[1]));
			}

			server.runCommand("fill %d %d %d %d %d %d minecraft:smooth_sandstone_slab".formatted(x - 3, y + 3, z - 3, x + 3, y + 3, z + 3));
			server.runCommand("fill %d %d %d %d %d %d minecraft:cut_sandstone".formatted(x - 1, y + 3, z - 1, x + 1, y + 3, z + 1));
			// What is left of a wall, stones and cacti.
			int[][] ruins = {{-9, -1, 3}, {-8, -1, 3}, {-7, -1, 2}, {-6, -1, 1}, {-9, 0, 2}, {-9, 1, 1}, {6, -4, 2}, {7, -4, 1}, {8, 2, 1}, {-5, 4, 1}};

			for (int[] ruin : ruins) {
				server.runOnServer(minecraft -> {
					var level = minecraft.overworld();
					BlockPos foot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x + ruin[0], 0, z + ruin[1]));

					for (int up = 0; up < ruin[2]; up++) {
						level.setBlockAndUpdate(foot.above(up), (up % 2 == 0 ? Blocks.SANDSTONE : Blocks.CUT_SANDSTONE).defaultBlockState());
					}
				});
			}

			for (int[] cactus : new int[][]{{5, 3}, {-12, -5}, {11, -7}}) {
				server.runOnServer(minecraft -> {
					var level = minecraft.overworld();
					BlockPos foot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x + cactus[0], 0, z + cactus[1]));
					level.setBlock(foot, Blocks.CACTUS.defaultBlockState(), 2);
					level.setBlock(foot.above(), Blocks.CACTUS.defaultBlockState(), 2);
				});
			}

			server.runCommand("time set 9800");
			Vec3 middle = Vec3.atLowerCornerOf(site.atY(y));
			stand(context, server, middle.add(-6.5, 3.6, 10.5), middle.add(-1, 0.9, -1));
			Film film = new Film(context, "hot").measure(server, site.atY(y + 1).offset(-3, 0, 4));
			fresh(context, server);
			context.waitTicks(25);
			film.shoot(10, 2);
			config.weather.severeStorms = false;
			context.runOnClient(minecraft -> ClientSeason.config().weather.severeStorms = false);
			server.runCommand("weather thunder");

			for (int i = 0; i < 50; i++) {
				if (i > 8) {
					drift(server, site, 0.35);
				}

				if (i % 5 == 0) {
					fresh(context, server);
				}

				context.waitTicks(4);
				film.shoot(1, 0);
			}

			server.runCommand("weather clear");

			for (int i = 0; i < 16; i++) {
				fresh(context, server);
				context.waitTicks(12);
				film.shoot(1, 0);
			}

			film.shoot(12, 2);
		} finally {
			wind(context, -1);
			var usual = new YearwheelConfig();
			config.weather.severeStorms = usual.weather.severeStorms;
			context.runOnClient(minecraft -> ClientSeason.config().weather.severeStorms = usual.weather.severeStorms);
			leave(context, server);
			server.runCommand("weather clear");
		}
	}

	/**
	 * A still camera, with the player behind it on a barrier that cannot be seen: the thermometer and the wind sign of the mod
	 * show what a player at this place sees.
	 */
	private static void stand(ClientGameTestContext context, TestServerContext server, Vec3 eye, Vec3 target) {
		Vec3 ahead = target.subtract(eye).multiply(1, 0, 1).normalize();
		Vec3 feet = eye.subtract(ahead.scale(1.6)).subtract(0, 1.6, 0);
		BlockPos cell = BlockPos.containing(feet);
		FilmCamera.look(eye, target);
		server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(cell.getX(), cell.getY(), cell.getZ(), cell.getX(), cell.getY() + 1, cell.getZ()));
		server.runCommand("setblock %d %d %d minecraft:barrier".formatted(cell.getX(), cell.getY() - 1, cell.getZ()));
		server.runCommand("gamemode survival @a");
		server.runCommand(String.format(Locale.ROOT, "tp @a %d %d %d %.1f %.1f", cell.getX(), cell.getY(), cell.getZ(), FilmCamera.view.yaw(), FilmCamera.view.pitch()));
		Yearwheel.config().body.graceMinutes = 1_000_000;
		ShowcaseHud.only = true;
		// Not from the eyes, or the hand is in the picture.
		context.runOnClient(minecraft -> minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		hud(context, true);
		context.waitTicks(40);
	}

	/** For the server and for the client, which draws its sign and the slant of the rain from a copy of its own. */
	private static void wind(ClientGameTestContext context, double from) {
		Yearwheel.config().wind.from = from;
		context.runOnClient(minecraft -> ClientSeason.config().wind.from = from);
	}

	private static void leave(ClientGameTestContext context, TestServerContext server) {
		FilmCamera.view = null;
		ShowcaseHud.only = false;
		context.runOnClient(minecraft -> minecraft.options.setCameraType(CameraType.FIRST_PERSON));
		hud(context, false);
		Yearwheel.config().body.graceMinutes = new YearwheelConfig().body.graceMinutes;
		server.runCommand("gamemode spectator @a");
	}

	/** What a body feels after some minutes in this air, without waiting for them: cold in the frost, hot in the heat, not yet hurt. */
	private static void fresh(ClientGameTestContext context, TestServerContext server) {
		server.runOnServer(minecraft -> {
			var player = minecraft.getPlayerList().getPlayers().getFirst();
			double air = Temperatures.at(player.level(), player.blockPosition());
			BodyService.set(player, new BodyState(air < -3 ? -42 : air < 5 ? -20 : air > 35 ? 44 : air > 30 ? 20 : 0, 0, 0));
		});
	}

	/** Shows the date, the season and the wind, as the key J does. */
	private static void showDate(ClientGameTestContext context, TestServerContext server) {
		fresh(context, server);
		context.waitTicks(25);
		context.getInput().pressKey(InputConstants.KEY_J);
		context.waitTicks(3);
	}

	private static void look(ClientGameTestContext context, Vec3 eye, Vec3 target) {
		FilmCamera.look(eye, target);
		context.waitTicks(15);
	}

	private static void dunes(TestServerContext server) {
		server.runOnServer(minecraft -> {
			var level = minecraft.overworld();
			var middle = minecraft.getPlayerList().getPlayers().getFirst().chunkPosition();

			for (int dx = -7; dx <= 7; dx++) {
				for (int dz = -7; dz <= 7; dz++) {
					SandDrifts.dunes(level, level.getChunk(middle.x() + dx, middle.z() + dz), SeasonService.ticks(minecraft), 100, Yearwheel.config());
				}
			}
		});
	}

	/** Rain fills the hollows of the ground, and a hot day dries them. */
	private static void water(ClientGameTestContext context, TestServerContext server) {
		Yearwheel.config().weather.droughtChance = 0;
		BlockPos ground = clearing(context, server, "summer 6");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ();

		for (int[] hollow : new int[][]{{-6, -12, -4, -11}, {0, -15, 2, -14}, {5, -13, 6, -11}, {-1, -9, 1, -8}, {4, -8, 5, -7}, {-6, -8, -5, -7}, {-3, -13, -2, -13}}) {
			server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x + hollow[0], y - 1, z + hollow[1], x + hollow[2], y - 1, z + hollow[3]));
		}

		server.runCommand("tp @a %d %d %d 180 35".formatted(x, y + 5, z - 2));
		context.waitTicks(40);
		BlockPos near = ground.offset(-8, 0, -17);
		BlockPos far = ground.offset(9, 0, -5);
		Film film = new Film(context, "water");
		film.shoot(3, 4);
		server.runCommand("weather rain");
		context.waitTicks(120);

		for (int i = 0; i < 10; i++) {
			film.shoot(1, 0);
			visits(server, near, far, 7);
			context.waitTicks(5);
		}

		server.runCommand("weather clear");
		context.waitTicks(140);
		film.shoot(3, 4);
		server.runCommand("time set 8000");
		context.waitTicks(20);

		for (int i = 0; i < 14; i++) {
			film.shoot(1, 0);
			visits(server, near, far, 2);
			context.waitTicks(8);
		}

		Yearwheel.config().weather.droughtChance = new YearwheelConfig().weather.droughtChance;
	}

	/** A summer without rain on the plains: the grass turns yellow, and a fire runs through it with the wind. */
	private static void drought(ClientGameTestContext context, TestServerContext server) {
		var config = Yearwheel.config();
		config.weather.droughtChance = 1;
		config.wind.from = 270;

		try {
			BlockPos ground = clearing(context, server, "plains", "spring 11");
			int x = ground.getX();
			int y = ground.getY();
			int z = ground.getZ();
			server.runOnServer(minecraft -> {
				var level = minecraft.overworld();

				for (BlockPos pos : BlockPos.betweenClosed(x - 12, y, z - 26, x + 12, y, z - 4)) {
					if (level.getRandom().nextInt(3) > 0) {
						level.setBlockAndUpdate(pos, Blocks.SHORT_GRASS.defaultBlockState());
					}
				}
			});
			server.runCommand("tp @a %d %d %d 180 24".formatted(x, y + 6, z - 1));
			context.waitTicks(100);
			Film film = new Film(context, "drought");
			film.shoot(3, 4);
			date(context, server, "summer 3", 200);
			film.shoot(2, 4);
			date(context, server, "summer 7", 200);
			film.shoot(3, 4);
			server.runCommand("gamerule fire_spread_radius_around_player 128");
			server.runOnServer(minecraft -> {
				for (int side = -1; side <= 1; side++) {
					minecraft.overworld().setBlockAndUpdate(new BlockPos(x - 3, y, z - 11 + side), Blocks.FIRE.defaultBlockState());
				}
			});

			film.shoot(36, 16);
			server.runCommand("gamerule fire_spread_radius_around_player 0");
			server.runCommand("fill %d %d %d %d %d %d minecraft:air replace minecraft:fire".formatted(x - 24, y - 4, z - 34, x + 24, y + 5, z + 6));
		} finally {
			config.wind.from = -1;
			config.weather.droughtChance = new YearwheelConfig().weather.droughtChance;
		}
	}

	/** The lands of the Nether, each with its own temperature on the thermometer in the corner. */
	private static void nether(ClientGameTestContext context, TestServerContext server) {
		Film film = new Film(context, "nether");
		server.runCommand("effect give @a minecraft:night_vision infinite 0 true");

		try {
			for (String land : List.of("soul_sand_valley", "warped_forest", "crimson_forest", "basalt_deltas")) {
				BlockPos at = server.computeOnServer(minecraft -> {
					var level = minecraft.getLevel(Level.NETHER);
					var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(land));
					var found = level.findClosestBiome3d(biome -> biome.is(key), new BlockPos(0, 70, 0), 3000, 32, 64);
					return found == null ? null : found.getFirst();
				});
				Screens.check(at != null, "no " + land);
				server.runCommand("gamemode spectator @a");
				server.runCommand("execute in minecraft:the_nether run tp @a %d 90 %d".formatted(at.getX(), at.getZ()));
				context.waitTicks(100);
				// Firm ground in the middle of this land with the widest view.
				Spot spot = server.computeOnServer(minecraft -> {
					var level = minecraft.getLevel(Level.NETHER);
					var climate = Yearwheel.config().climate;
					double own = climate.netherBiomes.get("minecraft:" + land);
					Spot best = null;

					for (BlockPos pos : BlockPos.betweenClosed(at.offset(-40, 34 - at.getY(), -40), at.offset(40, 100 - at.getY(), 40))) {
						if ((pos.getX() + pos.getZ()) % 2 != 0 || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir()
							|| !level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below())) {
							continue;
						}

						for (Direction side : Direction.Plane.HORIZONTAL) {
							int room = 0;

							while (room < 30 && level.getBlockState(pos.above(2).relative(side, room + 1)).isAir()) {
								room++;
							}

							if ((best == null || room > best.room) && NetherClimate.background(level, pos, climate) == own && NetherClimate.lava(level, pos, climate) == 0) {
								best = new Spot(pos.immutable(), side, room);
							}
						}
					}

					return best;
				});
				Screens.check(spot != null, "nowhere to stand in the " + land);
				server.runCommand("gamemode creative @a");
				server.runCommand("execute in minecraft:the_nether run tp @a %d %d %d %d 8".formatted(spot.pos.getX(), spot.pos.getY(), spot.pos.getZ(), (int) spot.side.toYRot()));
				hud(context, true);
				context.waitTicks(100);
				film.shoot(1, 0);
				hud(context, false);
			}
		} finally {
			hud(context, false);
			server.runCommand("effect clear @a");
			server.runCommand("gamemode spectator @a");
			server.runCommand("execute in minecraft:overworld run tp @a 0 200 0");
			context.waitTicks(100);
		}
	}

	private record Spot(BlockPos pos, Direction side, int room) {
	}

	/** Armor without a lining and the same armor with leather of three colors sewn in. */
	private static void lining(ClientGameTestContext context, TestServerContext server) {
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ() - 12;
		String[] armor = {"iron", "diamond", "netherite"};
		String[] colors = {"", "11546150", "16383998"};
		server.runCommand("tp @a %d %d %d 180 14".formatted(x, y, z + 3));
		Film film = new Film(context, "lining");

		for (int i = 0; i < armor.length; i++) {
			server.runCommand("summon minecraft:mannequin %d.0 %d %d.5 {Tags:[\"look%d\"],Rotation:[0f,0f],NoGravity:1b}".formatted(x - 1 + i * 2, y, z, i));
		}

		for (int round = 0; round < 2; round++) {
			for (int i = 0; i < armor.length; i++) {
				for (int piece = 0; piece < 4; piece++) {
					server.runCommand("item replace entity @e[tag=look%d] armor.%s with %s".formatted(i, LiningClientTest.SLOTS[piece],
						LiningClientTest.item(armor[i], piece, round == 0 ? null : colors[i], "")));
				}
			}

			context.waitTicks(40);
			film.shoot(1, 0);
		}
	}

	/** A blizzard in real time. */
	private static void blizzard(ClientGameTestContext context, TestServerContext server) {
		go(context, server, server.computeOnServer(minecraft -> SeasonsClientTest.findForest(minecraft.overworld())), 180);
		date(context, server, "winter 7", 400);
		server.runCommand("weather thunder");
		context.waitTicks(200);
		realTime(context, "blizzard", 40);
		server.runCommand("weather clear");
		context.waitTicks(150);
	}

	private static void leaves(ClientGameTestContext context, TestServerContext server) {
		BlockPos forest = server.computeOnServer(minecraft -> SeasonsClientTest.findForest(minecraft.overworld()));
		go(context, server, forest, 0);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, forest.getX(), forest.getZ())) + 2;

		for (int yaw = 0; yaw < 360; yaw += 90) {
			server.runCommand("tp @a %d %d %d %d 0".formatted(forest.getX(), y, forest.getZ(), yaw));
			date(context, server, "autumn 7", 400);
			realTime(context, "leaves-" + yaw, 30);
		}
	}

	/** An unprotected field when the date jumps to winter. Random ticks are sped up for the plants that survive the jump. */
	private static void farm(ClientGameTestContext context, TestServerContext server) {
		BlockPos forest = server.computeOnServer(minecraft -> SeasonsClientTest.findForest(minecraft.overworld()));
		date(context, server, "autumn 4", 20);
		go(context, server, forest, 180);
		int x = forest.getX();
		int z = forest.getZ();
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z - 14));
		server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 12, y, z - 26, x + 12, y + 14, z - 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:grass_block".formatted(x - 12, y - 1, z - 26, x + 12, y - 1, z - 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:farmland[moisture=7]".formatted(x - 6, y - 1, z - 18, x + 6, y - 1, z - 10));
		server.runCommand("fill %d %d %d %d %d %d minecraft:water".formatted(x - 6, y - 1, z - 14, x + 6, y - 1, z - 14));
		server.runCommand("fill %d %d %d %d %d %d minecraft:wheat[age=7]".formatted(x - 6, y, z - 18, x + 6, y, z - 15));
		server.runCommand("fill %d %d %d %d %d %d minecraft:carrots[age=7]".formatted(x - 6, y, z - 13, x - 1, y, z - 10));
		server.runCommand("fill %d %d %d %d %d %d minecraft:potatoes[age=7]".formatted(x, y, z - 13, x + 6, y, z - 10));
		server.runCommand("tp @a %d %d %d 180 35".formatted(x, y + 6, z - 3));
		date(context, server, "autumn 5", 200);

		for (int i = 0; i < 6; i++) {
			shot(context, String.format(Locale.ROOT, "farm-%02d", i));
		}

		date(context, server, "winter 6", 0);
		server.runCommand("gamerule random_tick_speed 60");

		for (int i = 6; i < 46; i++) {
			shot(context, String.format(Locale.ROOT, "farm-%02d", i));
			context.waitTicks(12);
		}

		server.runCommand("gamerule random_tick_speed 3");
	}

	/** A cold cabin in winter: a campfire is lit under a chimney, and the numbers in the air climb. */
	private static void heat(ClientGameTestContext context, TestServerContext server) {
		BlockPos corner = cabin(context, server, "winter 7");
		int x = corner.getX();
		int y = corner.getY();
		int z = corner.getZ();
		server.runCommand("setblock %d %d %d minecraft:air".formatted(x + 2, y + 4, z + 2));
		server.runCommand("setblock %d %d %d minecraft:campfire[lit=false]".formatted(x + 2, y, z + 2));
		context.waitTicks(60);
		context.getInput().pressKey(InputConstants.KEY_H);
		context.waitFor(minecraft -> TemperatureOverlay.count() > 0);
		context.waitTicks(40);

		for (int i = 0; i < 4; i++) {
			shot(context, String.format(Locale.ROOT, "heat-%02d", i));
		}

		server.runCommand("setblock %d %d %d minecraft:campfire".formatted(x + 2, y, z + 2));

		for (int i = 4; i < 28; i++) {
			advance(server, MINUTE / 6);
			context.waitTicks(12);
			shot(context, String.format(Locale.ROOT, "heat-%02d", i));
		}

		context.getInput().pressKey(InputConstants.KEY_H);
		context.waitFor(minecraft -> TemperatureOverlay.count() == 0);
	}

	/** Real time, every second: a player without warm clothes in the snow at dusk, then somebody lights the campfire. */
	private static void freeze(ClientGameTestContext context, TestServerContext server) {
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ() - 8;
		double grace = Yearwheel.config().body.graceMinutes;
		Yearwheel.config().body.graceMinutes = 0;
		server.runCommand("time set 13200");
		server.runCommand("setblock %d %d %d minecraft:campfire[lit=false]".formatted(x, y, z - 3));
		server.runCommand("clear @a");
		server.runCommand("tp @a %d %d %d 180 18".formatted(x, y + 1, z));
		hud(context, true);
		server.runCommand("gamemode survival @a");
		context.waitTicks(40);
		int frame = 0;

		try {
			for (int i = 0; i < 60 && warmth(context) > -80; i++) {
				shot(context, String.format(Locale.ROOT, "freeze-%02d", frame++));
				context.waitTicks(20);
			}

			System.out.println("[yearwheel-test] showcase: warmth " + warmth(context) + " after " + frame + " seconds");
			server.runCommand("setblock %d %d %d minecraft:campfire".formatted(x, y, z - 3));

			for (int i = 0; i < 38 && warmth(context) < -5; i++) {
				shot(context, String.format(Locale.ROOT, "freeze-%02d", frame++));
				context.waitTicks(20);
			}

			System.out.println("[yearwheel-test] showcase: warmth " + warmth(context) + " at the fire, frame " + frame);
		} finally {
			Yearwheel.config().body.graceMinutes = grace;
			server.runCommand("gamemode spectator @a");
			hud(context, false);
		}
	}

	private static float warmth(ClientGameTestContext context) {
		return context.computeOnClient(minecraft -> BodyHud.body() == null ? 0 : (float) BodyHud.body().warmth());
	}

	private static void hud(ClientGameTestContext context, boolean shown) {
		context.runOnClient(minecraft -> {
			if (minecraft.gui.hud.isHidden() == shown) {
				minecraft.gui.hud.toggle();
			}
		});
	}

	/** A blizzard buries a cabin. The snow of a long storm falls within the scene, by the rules of the mod. */
	private static void drifts(ClientGameTestContext context, TestServerContext server) {
		// Against the wall with the door, which the picture shows.
		Yearwheel.config().wind.from = 180;
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ();
		server.runCommand("fill %d %d %d %d %d %d minecraft:air replace minecraft:snow".formatted(x - 12, y, z - 26, x + 12, y, z - 2));
		hut(server, x - 3, y, z - 20, "spruce_planks", "spruce_log", "spruce_door");
		server.runCommand("fill %d %d %d %d %d %d minecraft:spruce_fence".formatted(x + 6, y, z - 16, x + 6, y, z - 8));
		// Its smoke leans with the wind.
		server.runCommand("setblock %d %d %d minecraft:hay_block".formatted(x + 5, y - 1, z - 9));
		server.runCommand("setblock %d %d %d minecraft:campfire[signal_fire=true]".formatted(x + 5, y, z - 9));
		server.runCommand("tp @a %d %d %d 246 12".formatted(x - 9, y + 2, z - 9));
		context.waitTicks(200);
		shot(context, "drifts-00");
		server.runCommand("weather thunder");
		context.waitTicks(150);

		for (int i = 1; i < 36; i++) {
			snowfall(server, ground, 0);
			context.waitTicks(3);
			shot(context, String.format(Locale.ROOT, "drifts-%02d", i));
		}

		server.runCommand("weather clear");
		context.waitTicks(150);
		shot(context, "drifts-36");
		Yearwheel.config().wind.from = -1;
	}

	/** A flat roof of planks under deep snow from inside: cracks, dust, and down it comes. Only the warning is shorter. */
	private static void roof(ClientGameTestContext context, TestServerContext server) {
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ() - 14;
		server.runCommand("fill %d %d %d %d %d %d minecraft:stone_bricks hollow".formatted(x - 5, y - 1, z - 5, x + 5, y + 4, z + 5));
		server.runCommand("fill %d %d %d %d %d %d minecraft:oak_planks".formatted(x - 5, y + 4, z - 5, x + 5, y + 4, z + 5));
		server.runCommand("fill %d %d %d %d %d %d minecraft:glass_pane".formatted(x - 2, y + 1, z - 5, x + 2, y + 2, z - 5));
		server.runCommand("fill %d %d %d %d %d %d minecraft:snow[layers=8]".formatted(x - 5, y + 5, z - 5, x + 5, y + 5, z + 5));

		for (int side : new int[]{-4, 4}) {
			server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + side, y, z - 4));
			server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + side, y, z + 3));
		}

		server.runCommand("tp @a %d %d %d 160 -14".formatted(x + 2, y, z + 4));
		context.waitTicks(60);
		var roofs = Yearwheel.config().roofs;
		double least = roofs.warningMinSeconds;
		double most = roofs.warningMaxSeconds;
		roofs.warningMinSeconds = 5;
		roofs.warningMaxSeconds = 9;

		try {
			shot(context, "roof-00");
			int warned = server.computeOnServer(minecraft -> {
				var level = minecraft.overworld();
				int count = 0;

				for (BlockPos pos : BlockPos.betweenClosed(x - 5, y + 5, z - 5, x + 5, y + 5, z + 5)) {
					count += RoofSnow.warn(level, pos, level.getRandom()) ? 1 : 0;
				}

				return count;
			});
			Screens.check(warned > 0, "the roof holds");

			for (int i = 1; i < 60; i++) {
				context.waitTicks(3);
				shot(context, String.format(Locale.ROOT, "roof-%02d", i));
			}
		} finally {
			roofs.warningMinSeconds = least;
			roofs.warningMaxSeconds = most;
		}
	}

	/** Villagers on a winter evening: a campfire appears at the bell, and they come to it. */
	private static void village(ClientGameTestContext context, TestServerContext server) {
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ() - 14;
		server.runCommand("time set 11600");
		server.runCommand("fill %d %d %d %d %d %d minecraft:dirt_path".formatted(x - 2, y - 1, z - 2, x + 2, y - 1, z + 2));
		server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 2, y, z - 2, x + 2, y, z + 2));
		server.runCommand("setblock %d %d %d minecraft:bell".formatted(x, y, z));

		for (int side : new int[]{-1, 1}) {
			int left = side < 0 ? x - 11 : x + 6;
			server.runCommand("fill %d %d %d %d %d %d minecraft:oak_planks hollow".formatted(left, y - 1, z - 9, left + 5, y + 3, z - 4));
			server.runCommand("fill %d %d %d %d %d %d minecraft:cobblestone".formatted(left, y, z - 9, left + 5, y, z - 4));
			server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(left + 1, y, z - 8, left + 4, y, z - 5));
			server.runCommand("fill %d %d %d %d %d %d minecraft:oak_stairs[facing=north]".formatted(left, y + 4, z - 4, left + 5, y + 4, z - 4));
			server.runCommand("fill %d %d %d %d %d %d minecraft:oak_planks".formatted(left, y + 4, z - 8, left + 5, y + 4, z - 5));
			server.runCommand("fill %d %d %d %d %d %d minecraft:glass_pane".formatted(left + 3, y + 1, z - 4, left + 4, y + 2, z - 4));
			server.runCommand("setblock %d %d %d minecraft:oak_door[facing=south,half=lower]".formatted(left + 1, y, z - 4));
			server.runCommand("setblock %d %d %d minecraft:oak_door[facing=south,half=upper]".formatted(left + 1, y + 1, z - 4));
		}

		String[] biomes = {"plains", "snow", "taiga", "plains", "snow", "taiga"};

		for (int i = 0; i < biomes.length; i++) {
			server.runCommand("summon minecraft:villager %d %d %d {PersistenceRequired:1b,VillagerData:{type:\"minecraft:%s\",profession:\"minecraft:none\",level:1}}"
				.formatted(x - 9 + i * 3 + (i > 2 ? 3 : 0), y, z + (i % 2 == 0 ? 6 : -2), biomes[i]));
		}

		for (int i = 0; i < 4; i++) {
			server.runCommand("summon minecraft:%s %d %d %d {PersistenceRequired:1b}".formatted(i % 2 == 0 ? "cow" : "sheep", x - 8 + i * 5, y, z + 3 + i % 2 * 3));
		}

		server.runCommand("tp @a %d %d %d 180 24".formatted(x, y + 3, z + 9));
		context.waitTicks(40);

		for (int i = 0; i < 5; i++) {
			shot(context, String.format(Locale.ROOT, "village-%02d", i));
			context.waitTicks(5);
		}

		server.runOnServer(minecraft -> {
			var level = minecraft.overworld();
			long ticks = SeasonService.ticks(minecraft);

			for (BlockPos bell : VillageService.bellsAndFires(level)) {
				VillageService.update(level, bell, ticks, WorldClimate.dailyMean(level, bell.above(), ticks, Yearwheel.config()));
			}
		});

		for (int i = 5; i < 50; i++) {
			shot(context, String.format(Locale.ROOT, "village-%02d", i));
			context.waitTicks(10);
		}

		server.runCommand("kill @e[type=minecraft:villager]");
	}

	/** The same cabin without a way out for the smoke, until a block of the roof is taken away. */
	private static void smoke(ClientGameTestContext context, TestServerContext server) {
		BlockPos corner = cabin(context, server, "autumn 7");
		int x = corner.getX();
		int y = corner.getY();
		int z = corner.getZ();
		context.waitTicks(40);
		shot(context, "smoke-00");
		server.runCommand("setblock %d %d %d minecraft:campfire".formatted(x + 2, y, z + 2));

		for (int i = 1; i < 32; i++) {
			if (i == 20) {
				server.runCommand("setblock %d %d %d minecraft:air".formatted(x + 2, y + 4, z + 2));
			}

			advance(server, MINUTE / 6);
			context.waitTicks(8);
			shot(context, String.format(Locale.ROOT, "smoke-%02d", i));
		}
	}

	/** Lava under a copper path on a winter evening: the stone begins to glow and the snow melts along the copper. */
	private static void copper(ClientGameTestContext context, TestServerContext server) {
		BlockPos ground = clearing(context, server, "winter 7");
		int x = ground.getX();
		int y = ground.getY();
		int z = ground.getZ();
		server.runCommand("time set 13500");
		server.runCommand("fill %d %d %d %d %d %d minecraft:stone".formatted(x - 11, y - 3, z - 17, x - 5, y - 1, z - 10));
		server.runCommand("fill %d %d %d %d %d %d minecraft:lava".formatted(x - 9, y - 1, z - 15, x - 6, y - 1, z - 12));
		server.runCommand("fill %d %d %d %d %d %d minecraft:waxed_copper_block".formatted(x - 5, y - 1, z - 14, x + 9, y - 1, z - 13));
		server.runCommand("fill %d %d %d %d %d %d minecraft:snow".formatted(x - 5, y, z - 24, x + 11, y, z - 4));
		// Barriers cannot be seen, and a player who does not fly needs something to stand on.
		server.runCommand("setblock %d %d %d minecraft:barrier".formatted(x, y + 5, z - 4));
		server.runCommand("gamemode creative @a");
		server.runCommand("tp @a %d %d %d 180 42".formatted(x, y + 6, z - 4));
		context.waitTicks(60);
		shot(context, "copper-00");
		server.runCommand("gamerule random_tick_speed 300");

		for (int i = 1; i < 36; i++) {
			advance(server, MINUTE / 5);
			context.waitTicks(30);
			shot(context, String.format(Locale.ROOT, "copper-%02d", i));
		}

		server.runCommand("gamerule random_tick_speed 3");
		server.runCommand("gamemode spectator @a");
		server.runCommand("time set 5000");
	}

	static BlockPos clearing(ClientGameTestContext context, TestServerContext server, String date) {
		return clearing(context, server, "forest", date);
	}

	/** Empty flat ground in a biome, 25 blocks wide. @return the middle of its near edge, the cell above the ground */
	private static BlockPos clearing(ClientGameTestContext context, TestServerContext server, String biome, String date) {
		server.runCommand("gamemode spectator @a");
		server.runCommand("weather clear");
		server.runCommand("time set 5000");
		server.runCommand("gamerule fire_spread_radius_around_player 0");
		server.runCommand("kill @e[type=!minecraft:player]");

		if (!CLEARINGS.containsKey(biome)) {
			BlockPos place = server.computeOnServer(minecraft -> biome.equals("forest") ? SeasonsClientTest.findForest(minecraft.overworld())
				: SeasonsClientTest.findBiome(minecraft.overworld(), "minecraft:" + biome));
			go(context, server, place, 180);
			CLEARINGS.put(biome, server.computeOnServer(minecraft -> place.atY(minecraft.overworld()
				.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, place.getX(), place.getZ() - 14))));
		}

		BlockPos clearing = CLEARINGS.get(biome);
		boolean desert = biome.equals("desert");
		int x = clearing.getX();
		int y = clearing.getY();
		int z = clearing.getZ();
		server.runCommand("tp @a %d %d %d 180 16".formatted(x, y + 8, z));
		context.waitTicks(60);
		date(context, server, date, 200);
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x - 12, y - 4, z - 26, x + 12, y - 2, z - 2, desert ? "sandstone" : "dirt"));
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x - 12, y - 1, z - 26, x + 12, y - 1, z - 2, desert ? "sand" : "grass_block"));
		server.runCommand("fill %d %d %d %d %d %d minecraft:air".formatted(x - 12, y, z - 26, x + 12, y + 14, z - 2));
		server.runCommand("kill @e[type=minecraft:item]");

		if (date.startsWith("winter")) {
			server.runCommand("fill %d %d %d %d %d %d minecraft:snow[layers=2]".formatted(x - 12, y, z - 26, x + 12, y, z - 2));
		}

		// What the last scene has left of warmth and smoke goes.
		advance(server, 6 * MINUTE);
		context.waitTicks(40);
		return clearing;
	}

	/** Frames of one scene. */
	private static final class Film {
		private final ClientGameTestContext context;
		private final String name;
		/** Where in the year each frame is, for the bar below the picture. */
		private final StringBuilder dates = new StringBuilder();
		private int frame;
		/** The air whose temperature is written down with every picture, for the thermometer drawn over it. */
		private BlockPos probe;
		private TestServerContext server;

		Film(ClientGameTestContext context, String name) {
			this.context = context;
			this.name = name;
		}

		Film measure(TestServerContext server, BlockPos probe) {
			this.server = server;
			this.probe = probe;
			return this;
		}

		void shoot(int frames, int ticksBetween) {
			for (int i = 0; i < frames; i++) {
				if (i > 0) {
					this.context.waitTicks(ticksBetween);
				}

				shot(this.context, String.format(Locale.ROOT, "%s-%03d", this.name, this.frame++));
				double year = this.context.computeOnClient(minecraft -> (double) ClientSeason.calendarTicks()
					/ CalendarMath.yearTicks(Yearwheel.config().calendar));
				double degrees = this.probe == null ? 0 : this.server.computeOnServer(minecraft -> Temperatures.at(minecraft.overworld(), this.probe));
				this.dates.append(String.format(Locale.ROOT, "%.4f %.1f%n", year - Math.floor(year), degrees));
			}

			try {
				Files.writeString(Path.of("dates-" + this.name + ".txt"), this.dates.toString());
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		}
	}

	/** What random ticks and rain do to these columns in a long time. */
	private static void visits(TestServerContext server, BlockPos from, BlockPos to, int count) {
		server.runOnServer(minecraft -> {
			for (int i = 0; i < count; i++) {
				for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
					NatureService.precipitate(minecraft.overworld(), pos.immutable());
				}
			}
		});
	}

	static void snowfall(TestServerContext server, BlockPos ground, int falls) {
		server.runOnServer(minecraft -> {
			var level = minecraft.overworld();

			for (BlockPos column : BlockPos.betweenClosed(ground.offset(-12, 0, -26), ground.offset(12, 0, -2))) {
				for (int fall = 0; fall < (falls > 0 ? falls : level.getRandom().nextInt(4) == 0 ? 1 : 0); fall++) {
					SeasonSnow.fall(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column), true, level.getRandom(), Yearwheel.config());
				}
			}
		});
	}

	private static void hut(TestServerContext server, int x, int y, int z, String wall, String post, String door) {
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s hollow".formatted(x, y - 1, z, x + 6, y + 3, z + 6, wall));
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x, y, z + 6, x, y + 3, z + 6, post));
		server.runCommand("fill %d %d %d %d %d %d minecraft:%s".formatted(x + 6, y, z + 6, x + 6, y + 3, z + 6, post));
		server.runCommand("fill %d %d %d %d %d %d minecraft:glass_pane".formatted(x + 4, y + 1, z + 6, x + 5, y + 2, z + 6));
		server.runCommand("setblock %d %d %d minecraft:%s[facing=south,half=lower]".formatted(x + 2, y, z + 6, door));
		server.runCommand("setblock %d %d %d minecraft:%s[facing=south,half=upper]".formatted(x + 2, y + 1, z + 6, door));
		server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + 5, y, z + 4));
	}

	/** A closed room of 7x7 on a clearing, with the player in the corner across from the fireplace. @return the room's outer corner on the floor */
	private static BlockPos cabin(ClientGameTestContext context, TestServerContext server, String date) {
		BlockPos ground = clearing(context, server, date);
		int x = ground.getX() - 4;
		int y = ground.getY();
		int z = ground.getZ() - 18;
		server.runCommand("fill %d %d %d %d %d %d minecraft:spruce_planks hollow".formatted(x, y - 1, z, x + 8, y + 4, z + 8));
		server.runCommand("fill %d %d %d %d %d %d minecraft:glass".formatted(x + 3, y + 1, z, x + 5, y + 2, z));
		server.runCommand("fill %d %d %d %d %d %d minecraft:glass".formatted(x, y + 1, z + 3, x, y + 2, z + 5));
		server.runCommand("fill %d %d %d %d %d %d minecraft:stone_bricks".formatted(x + 1, y - 1, z + 1, x + 3, y - 1, z + 3));
		server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + 7, y, z + 1));
		server.runCommand("setblock %d %d %d minecraft:lantern".formatted(x + 1, y, z + 7));
		server.runCommand("gamemode creative @a");
		server.runCommand("tp @a %d %d %d 135 5".formatted(x + 7, y, z + 7));
		context.waitTicks(40);
		return new BlockPos(x, y, z);
	}

	static void advance(TestServerContext server, int steps) {
		server.runOnServer(minecraft -> HeatField.of(minecraft.overworld()).advance(steps));
	}

	private static void shot(ClientGameTestContext context, String name) {
		Screens.shot(context, name, WIDTH, HEIGHT);
	}

	private static void biomes(ClientGameTestContext context, TestServerContext server) {
		for (String name : List.of("taiga", "savanna", "desert", "jungle", "snowy_plains")) {
			BlockPos place = go(context, server, server.computeOnServer(minecraft -> SeasonsClientTest.findBiome(minecraft.overworld(), "minecraft:" + name)), 0);
			int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, place.getX(), place.getZ())) + 8;

			for (String date : List.of("spring 8", "summer 7", "autumn 6", "winter 8")) {
				date(context, server, date, 400);

				for (int yaw = 0; yaw < 360; yaw += 90) {
					server.runCommand("tp @a %d %d %d %d 16".formatted(place.getX(), y, place.getZ(), yaw));
					context.waitTicks(30);
					shot(context, "biome-" + name + "-" + date.replace(' ', '-') + "-" + yaw);
				}
			}
		}
	}

	private static BlockPos go(ClientGameTestContext context, TestServerContext server, BlockPos place, int yaw) {
		server.runCommand("tp @a %d 220 %d".formatted(place.getX(), place.getZ()));
		context.waitTicks(240);
		int y = server.computeOnServer(minecraft -> minecraft.overworld().getHeight(Heightmap.Types.MOTION_BLOCKING, place.getX(), place.getZ())) + 8;
		server.runCommand("tp @a %d %d %d %d 16".formatted(place.getX(), y, place.getZ(), yaw));
		context.waitTicks(200);
		return place;
	}

	static void date(ClientGameTestContext context, TestServerContext server, String date, int settleTicks) {
		server.runCommand("season set " + date);
		long ticks = server.computeOnServer(SeasonService::ticks);
		context.waitFor(minecraft -> ClientSeason.calendarTicks() == ticks);
		context.waitTicks(3);
		context.runOnClient(minecraft -> SeasonalAtmosphere.settle());
		context.waitFor(minecraft -> SeasonalLook.pendingChunks() == 0, 2000);
		context.waitTicks(20 + settleTicks);
	}

	/** One frame every two ticks. */
	private static void realTime(ClientGameTestContext context, String name, int frames) {
		for (int i = 0; i < frames; i++) {
			shot(context, String.format(Locale.ROOT, "%s-%02d", name, i));
			context.waitTicks(1);
		}
	}
}
