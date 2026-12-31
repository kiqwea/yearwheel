package dev.yearwheel.test;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.RoofSnow;
import dev.yearwheel.nature.SeasonSnow;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/**
 * A short film of one player and one storm, seen from outside: -Pscene=showcase-film, some shots with -Ptake=03,08.
 * Everything in it is done by the rules of the game and the mod; only waiting is left out: the snow of a long storm falls
 * at once, the heat runs ahead between pictures, and a roof does not wait minutes to fall. Every group of shots builds its place
 * anew, so it can be shot alone. tools/make_film.py puts the frames together.
 */
final class FilmScene {
	/** Pictures in two ticks: 30 in a second of the game. */
	private static final int PICTURES = 3;
	private static final int MINUTE = ShowcaseClientTest.MINUTE;
	private static final int WOOD = 0;
	private static final int CAMPFIRE = 1;
	private static final int EMPTY = 2;
	private static final int SHOVEL = 4;

	/** The thaw, in ticks for a day. tools/make_film.py knows both numbers, in pictures. */
	private static final int DAY_TICKS = 8;
	private static final int DAY_BLEND = 6;

	private final ClientGameTestContext context;
	private final TestServerContext server;
	private BlockPos site;
	private Homestead home;
	private BlockPos doorway;
	/** The middle of the threshold, the fire and the corners of the room. */
	private Vec3 door;
	private Vec3 hearth;

	private Path folder;
	private int picture;
	private int ticks;
	private final AtomicInteger unwritten = new AtomicInteger();
	/** Where the player turns their head to, a little on every tick. */
	private Vec3 aim;
	private Move move;
	/** The air whose warmth the thermometer of the film shows, null for the player's. */
	private BlockPos probe;
	/** Where the inside of the house is measured for the picture of its warmth. */
	private boolean measured;
	/** For every picture the camera and the thermometer, for the drawings the tool puts over it. */
	private final StringBuilder track = new StringBuilder();
	private double degrees;
	private String air = "";
	private int moved;

	/** One move of the camera: from one place to another, and from one thing in the middle of the picture to another. */
	private record Move(Vec3 from, Vec3 to, Vec3 lookFrom, Vec3 lookTo, int ticks) {
	}

	private FilmScene(ClientGameTestContext context, TestServerContext server) {
		this.context = context;
		this.server = server;
	}

	static void film(ClientGameTestContext context, TestServerContext server) {
		new FilmScene(context, server).shoot();
	}

	private void shoot() {
		Map<String, Runnable> takes = new LinkedHashMap<>();
		takes.put("01,02", this::autumn);
		takes.put("03", this::blizzard);
		takes.put("04,05,06", this::fire);
		takes.put("18,07", this::chimney);
		takes.put("08,09", this::warmth);
		takes.put("19", this::section);
		takes.put("10,11,12", this::shed);
		takes.put("13,14", this::morning);
		takes.put("16,17", this::barn);
		takes.put("15", this::thaw);
		String wanted = System.getProperty("yearwheel.test.take", "");
		List<String> failed = new ArrayList<>();
		var config = Yearwheel.config();
		var usual = new YearwheelConfig();
		double breath = config.visuals.breathBelow;
		config.wind.from = 180;
		config.visuals.breathBelow = usual.visuals.breathBelow;
		config.body.graceMinutes = 1_000_000;
		// A blizzard like most of them: in the worst ones nobody sees the house.
		config.weather.severeStorms = false;

		try {
			takes.forEach((name, take) -> {
				if (!wanted.isEmpty() && java.util.Collections.disjoint(List.of(wanted.split(",")), List.of(name.split(",")))) {
					return;
				}

				try {
					take.run();
					this.close();
					System.out.println("[yearwheel-test] film: " + name + " done");
				} catch (RuntimeException | AssertionError e) {
					System.out.println("[yearwheel-test] film: take " + name + " failed");
					e.printStackTrace(System.out);
					failed.add(name);
				} finally {
					this.context.getInput().releaseKey(options -> options.keyUp);
					this.context.getInput().releaseKey(options -> options.keySprint);
					this.context.getInput().releaseKey(options -> options.keyAttack);
					FilmCamera.view = null;
					FilmCamera.slice = null;
				}
			});
		} finally {
			config.wind.from = -1;
			config.visuals.breathBelow = breath;
			config.body.graceMinutes = usual.body.graceMinutes;
			config.roofs = usual.roofs;
			config.weather.severeStorms = usual.weather.severeStorms;
			config.heat.frostInside = usual.heat.frostInside;
			config.heat.smoke.campfire = usual.heat.smoke.campfire;
			this.server.runCommand("effect clear @a");
			this.server.runCommand("gamemode spectator @a");
		}

		Screens.check(failed.isEmpty(), "takes failed: " + failed);
	}

	/** Begins a shot, a folder of its own with pictures counted from zero. */
	private void open(String shot) {
		this.close();
		this.folder = Path.of(System.getProperty("yearwheel.test.film"), ShowcaseClientTest.DRAFT ? "draft" : "final", shot);

		try {
			Files.createDirectories(this.folder);

			try (var old = Files.list(this.folder)) {
				for (Path file : old.toList()) {
					Files.delete(file);
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		this.picture = 0;
		this.ticks = 0;
		this.track.setLength(0);
		this.measure();
	}

	/** Reads the warmth as the mod counts it. */
	private void measure() {
		BlockPos place = this.probe != null ? this.probe : this.context.computeOnClient(minecraft -> minecraft.player.blockPosition().above());
		this.degrees = this.server.computeOnServer(minecraft -> Temperatures.at(minecraft.overworld(), place));

		if (this.measured && this.ticks % 2 == 0) {
			this.air = this.server.computeOnServer(minecraft -> {
				StringBuilder cells = new StringBuilder();

				for (int w = 0; w <= 5; w++) {
					for (int u = 1; u <= 7; u++) {
						BlockPos cell = this.home.at(u, w, 3);
						boolean open = minecraft.overworld().getBlockState(cell).getCollisionShape(minecraft.overworld(), cell).isEmpty();
						cells.append(open ? String.format(Locale.ROOT, " %d:%d:%.1f", u, w, Temperatures.at(minecraft.overworld(), cell)) : "");
					}
				}

				return cells.toString();
			});
		}
	}

	/** Only a whole shot has this file, with the number of its pictures. */
	private void close() {
		if (this.folder == null) {
			return;
		}

		this.context.waitFor(minecraft -> this.unwritten.get() == 0);

		try {
			BlockPos origin = this.home.at(0, 0, 0);
			Files.writeString(this.folder.resolve("track.txt"), "%d %d %d%n".formatted(origin.getX(), origin.getY(), origin.getZ()) + this.track);
			Files.writeString(this.folder.resolve("done.txt"), Integer.toString(this.picture));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}

		System.out.println("[yearwheel-test] film: shot " + this.folder.getFileName() + ", " + this.picture + " pictures");
		this.folder = null;
	}

	/** Late in autumn somebody carries wood home, and at the door the first snow falls. */
	private void autumn() {
		this.build("autumn 9", true);
		this.command("time set 10300");
		this.place(this.door.add(-2, 0, 14.5), 180);
		this.slot(WOOD);
		Vec3 from = this.home.point(8.5, 2.4, -16);
		this.settle(from, this.door.add(0, 1.6, 9));
		this.open("01");
		this.camera(from, this.home.point(7, 3, -13), this.door.add(0, 1.6, 9), this.door.add(0.5, 1.8, 3), 66);
		this.walk(this.door.add(-1.2, 0, 4), false, 66);

		// The same place some days later, near and from below: the first flakes.
		ShowcaseClientTest.date(this.context, this.server, "winter 3", 0);
		this.place(this.door.add(0, 0, 2.2), 160);
		this.command("weather rain");
		this.context.waitTicks(60);
		this.aim = this.door.add(-5, 5, 8);
		this.settle(this.door.add(-1.8, 1.3, 4.4), this.door.add(0, 1.9, 2.2));
		this.open("02");
		this.camera(this.door.add(-1.8, 1.3, 4.4), this.door.add(-1.5, 1.4, 4), this.door.add(0, 1.8, 2.2), this.door.add(0, 1.9, 2.2), 46);
		this.roll(46);
	}

	/** Through the blizzard to the door. It hides everything farther than a few steps: the camera stays near. */
	private void blizzard() {
		this.build("winter 5", false);
		this.command("time set 9500");
		this.command("weather thunder");
		this.context.waitTicks(130);
		this.snowfall(8);
		this.place(this.door.add(-1.8, 1, 12), 180);
		this.slot(WOOD);
		this.settle(this.door.add(2.4, 2, 8), this.door.add(-1.8, 1.4, 12));
		this.open("03");
		this.camera(this.door.add(2.4, 2, 8), this.door.add(2.3, 2.1, 4.6), null, null, 60);
		this.walk(this.door.add(0, 0, 1.5), true, 64);
		this.click(this.doorway.above());
		this.walk(this.door.add(0, 0, -1.6), false, 16);
	}

	/** A fire without a way out for its smoke: it gathers under the ceiling, until the chimney is opened. */
	private void fire() {
		this.build("winter 5", false);
		this.evening();
		this.place(this.home.point(6.5, 0, 3.3), 180);
		this.slot(CAMPFIRE);
		this.aim = this.hearth;
		Vec3 low = this.home.point(3.4, 1.5, 2.6);
		this.probe = this.home.at(4, 1, 3);
		Vec3 fire = this.home.point(6.7, 0.8, 4.2);
		this.settle(low, fire);
		this.open("04");
		this.camera(low, this.home.point(3.7, 1.3, 2.6), fire, fire.add(0, -0.1, 0), 48);
		this.roll(14);
		this.click(null);
		this.roll(4);

		if (!this.burning()) {
			System.out.println("[yearwheel-test] film: the player did not place the campfire");
			this.set(this.home.at(Homestead.HEARTH), "campfire[signal_fire=true]");
		}

		this.roll(30);

		// The smoke rises, and the eyes go up with it.
		this.aim = Vec3.atCenterOf(this.home.at(Homestead.DAMPER)).add(0, -0.4, 0);
		this.burn(50, 12);
		this.open("05");
		Vec3 below = this.home.point(1.5, 1.5, 1.5);
		this.camera(below, this.home.point(1.8, 1.7, 1.7), this.home.point(6, 2.4, 4), this.home.point(5.8, 3.1, 4), 50);

		for (int i = 0; i < 50; i++) {
			ShowcaseClientTest.advance(this.server, 6);
			this.roll(1);
		}

		this.slot(EMPTY);
		this.place(this.home.point(7, 0, 2.9), 180);
		this.aim = Vec3.atCenterOf(this.home.at(Homestead.DAMPER)).add(0, -0.4, 0);
		this.turn(20);
		this.open("06");
		this.camera(this.home.point(5.75, 0.35, 3.45), this.home.point(5.6, 0.45, 3.3), this.home.point(6.9, 1.7, 4.8), this.home.point(6.9, 1.8, 4.7), 64);
		this.roll(14);
		this.click(null);
		this.roll(3);

		if (!this.server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(this.home.at(Homestead.DAMPER)).getValue(TrapDoorBlock.OPEN))) {
			System.out.println("[yearwheel-test] film: the player did not open the chimney");
			this.damper();
		}

		for (int i = 0; i < 44; i++) {
			ShowcaseClientTest.advance(this.server, 8);
			this.roll(1);
		}
	}

	/** And out of the chimney into the storm. */
	private void chimney() {
		this.build("winter 5", true);
		this.command("time set 12500");
		this.command("weather thunder");
		this.snowfall(6);
		this.context.waitTicks(130);
		Vec3 top = this.home.point(7, 10, 5);
		this.probe = this.doorway.south(4);
		// The house in the blizzard with light in its windows, then the chimney alone.
		Vec3 yard = this.home.point(-1.5, 3.2, -8);
		this.settle(yard, this.home.point(4.5, 5, 2));
		this.open("18");
		this.camera(yard, this.home.point(-0.5, 3.8, -7.5), this.home.point(4.5, 5, 2), this.home.point(5, 6, 2), 66);
		this.roll(66);
		this.settle(top.add(-4, 1.4, 5), top);
		this.open("07");
		this.camera(top.add(-4, 1.4, 5), top.add(-5, 2.2, 5.4), top.add(-0.5, 0, 0), top.add(-0.5, 0.8, 0), 50);
		this.roll(50);
	}

	/** What the fire does to the house: frost flowers on the window of a warm room, and the snow leaves the roof. */
	private void warmth() {
		this.build("winter 5", false);
		this.evening();
		this.damper();
		this.command("gamerule random_tick_speed 0");
		this.set(this.home.at(Homestead.HEARTH), "campfire[signal_fire=true]");
		this.place(this.home.point(6, 0, 3), 180);
		this.slot(EMPTY);
		this.aim = this.hearth.add(0, 0.4, 0);
		Yearwheel.config().heat.smoke.campfire = 0.04;
		ShowcaseClientTest.advance(this.server, 10 * MINUTE);
		this.probe = this.home.at(4, 1, 3);
		// The window over the bookshelf, from the room.
		Vec3 pane = this.home.point(3.5, 2, 6);
		Vec3 near = this.home.point(4.6, 2.1, 4);
		this.settle(near, pane);
		this.open("09");
		this.camera(near, this.home.point(4, 2, 4.3), pane, pane, 44);
		this.roll(44);
		this.command("weather clear");
		this.command("time set 11800");
		this.context.waitTicks(160);
		this.probe = this.doorway.south(4);
		Vec3 roof = this.home.point(4, 4.5, 1);
		this.settle(this.home.point(-3, 5.5, -8), roof);
		this.open("08");
		this.camera(this.home.point(-3, 5.5, -8), this.home.point(-1.5, 6.5, -8), roof, roof.add(0, 0.5, 0), 80);
		this.roll(8);
		this.command("gamerule random_tick_speed 250");

		for (int i = 0; i < 72; i++) {
			ShowcaseClientTest.advance(this.server, 6);
			this.roll(1);
		}

		this.command("gamerule random_tick_speed 3");
	}

	/**
	 * The house without its front, while the fire warms it. The tool colours the air by the warmth that is measured here.
	 * Barriers stand where the wall was: nobody sees them, and the heat takes them for glass.
	 */
	private void section() {
		this.build("winter 7", false);
		this.evening();
		this.damper();
		// A clear night after the snow, and no frost on walls that are not there.
		this.command("weather clear");
		this.command("time set 13400");
		Yearwheel.config().heat.frostInside = 1000;
		this.home.cut(this.server);
		this.context.waitTicks(100);
		this.place(this.home.point(2, 0, 3.6), 270);
		this.slot(EMPTY);
		this.aim = this.hearth.add(0, 0.6, 0);
		this.probe = this.home.at(4, 1, 3);
		this.measured = true;
		Vec3 look = this.home.point(4, 3.3, 3);
		this.settle(this.home.point(4, 3.3, -5.6), look);
		this.open("19");
		this.camera(this.home.point(4, 3.3, -5.6), this.home.point(4, 3.3, -4.6), look, look, 140);
		this.roll(16);
		this.set(this.home.at(Homestead.HEARTH), "campfire[signal_fire=true]");

		for (int i = 0; i < 120; i++) {
			ShowcaseClientTest.advance(this.server, 12);
			this.roll(1);
		}
	}

	/** The roof of the shed has no beams and nobody heats it: cracks and dust, and down it comes with its snow. */
	private void shed() {
		this.build("winter 5", true);
		this.command("time set 2500");
		this.command("kill @e[type=!minecraft:player]");
		this.context.waitTicks(5);
		this.command("kill @e[type=minecraft:item]");
		this.place(this.home.point(6.5, 0, 3.3), 180);
		this.probe = this.home.at(-9, 1, 6);
		BoundingBox shed = BoundingBox.fromCorners(this.home.at(-13, 0, 2), this.home.at(-5, 2, 10));
		BlockPos middle = new BlockPos((shed.minX() + shed.maxX()) / 2, shed.maxY() + 2, (shed.minZ() + shed.maxZ()) / 2);
		this.command("weather thunder");
		var roofs = Yearwheel.config().roofs;
		int layers = roofs.layers;
		// The roof holds until the camera is there.
		roofs.layers = 100;

		for (int i = 0; i < 80 && this.server.computeOnServer(minecraft -> SeasonSnow.depth(minecraft.overworld(), middle)) < 8; i++) {
			this.snowfall(4);
			this.context.waitTicks(4);
		}

		ShowcaseClientTest.advance(this.server, 4 * MINUTE);
		this.command("weather clear");
		Vec3 center = Vec3.atBottomCenterOf(middle);
		Vec3 front = new Vec3(center.x + 1.3, shed.minY() + 1.7, shed.maxZ() + 0.3);
		this.settle(front, center.add(0, -2.4, 0));
		roofs.layers = layers;
		roofs.warningMinSeconds = 3.3;
		roofs.warningMaxSeconds = 5;
		roofs.breaksPerMinute = 1000;
		int warned = this.server.computeOnServer(minecraft -> {
			var level = minecraft.overworld();
			int count = 0;

			for (BlockPos pos : BlockPos.betweenClosed(shed.minX(), middle.getY(), shed.minZ(), shed.maxX(), middle.getY(), shed.maxZ())) {
				count += RoofSnow.warn(level, pos, level.getRandom()) ? 1 : 0;
			}

			return count;
		});
		System.out.println("[yearwheel-test] film: " + warned + " blocks of the shed in danger");
		Screens.check(warned > 0, "the roof of the shed holds");
		this.context.waitTicks(16);
		// Near the ceiling first, then all of the shed.
		this.open("10");
		this.camera(front.add(0.6, -0.6, -1.3), front.add(0.5, -0.5, -1.7), center.add(0, -1.2, 0.5), center.add(0, -1.1, 0), 44);
		this.roll(44);
		this.open("11");
		this.camera(front, front.add(0, 0.1, -0.3), center.add(0, -1.9, 0), center.add(0, -3, 0), 76);
		this.roll(76);
		Vec3 above = center.add(-1.5, 4.5, 6.5);
		this.settle(above, center);
		this.open("12");
		this.camera(above, above.add(0.4, 0.8, -0.8), center, center.add(0, -0.8, 0), 40);
		this.roll(40);
	}

	/** The morning after: the door opens to a drift, and has to be dug free. */
	private void morning() {
		this.build("winter 5", true);
		this.command("weather thunder");
		this.context.waitTicks(20);

		for (int i = 0; i < 30; i++) {
			this.snowfall(2);
			this.context.waitTicks(4);
		}

		Yearwheel.config().heat.smoke.campfire = 0.04;
		ShowcaseClientTest.advance(this.server, 10 * MINUTE);
		this.command("weather clear");
		this.context.waitTicks(200);
		this.command("time set 1000");
		this.place(this.door.add(0.35, 0, -1.6), 0);
		this.slot(SHOVEL);
		this.aim = Vec3.atCenterOf(this.doorway.above());
		Vec3 behind = this.home.point(1.5, 2.1, 4.5);
		this.settle(behind, this.door.add(0, 1.2, 0));
		this.open("13");
		this.camera(behind, this.home.point(1.6, 1.9, 3.7), this.door.add(0, 1, 0), this.door.add(0, 0.9, 0), 60);
		this.roll(12);
		this.click(this.doorway.above());
		this.roll(16);
		// Nobody jumps over a drift under the top of a door.
		this.dig(this.doorway.south().above());
		this.dig(this.doorway.south());
		this.roll(10);
		this.dig(this.doorway.south(2).above());
		Vec3 yard = this.door.add(4.5, 2, 8);
		this.settle(yard, this.door.add(0, 1.3, 0));
		this.open("14");
		this.camera(yard, this.door.add(5, 3.4, 10), this.door.add(0, 1.3, 0), this.door.add(0, 1.4, 2), 64);
		this.walk(this.door.add(0, 0, 4.5), false, 44);
		this.aim = this.door.add(6, 5, 9);
		this.roll(26);
	}

	/**
	 * The barn in the snow, and the animals in it, close together and breathing. They alone keep it some degrees warmer
	 * than the yard; in such a frost that is still cold enough to see their breath.
	 */
	private void barn() {
		this.build("winter 8", true);
		this.command("kill @e[type=!minecraft:player]");
		this.context.waitTicks(5);
		this.command("kill @e[type=minecraft:item]");
		this.home.herd(this.server);
		// The coldest hour, clear before dawn: in the barn it is warmer, and still cold enough to see the breath.
		this.command("time set 23000");
		this.snowfall(5);
		this.context.waitTicks(100);
		BlockPos middle = this.home.at(15, 0, 4);
		this.place(this.home.point(6, 0, 3), 180);
		Vec3 sill = Vec3.atBottomCenterOf(this.home.at(Homestead.BARN_DOOR));
		this.probe = this.doorway.south(4);
		this.settle(sill.add(4.2, 2.6, 8), sill.add(0, 2.4, 0));
		this.open("16");
		this.camera(sill.add(4.2, 2.6, 8), sill.add(3.2, 2.3, 6.4), sill.add(0, 2.4, 0), sill.add(0, 2.2, 0), 50);
		this.roll(50);
		Vec3 eye = this.home.point(15.4, 1.5, 1.9);
		this.probe = middle;
		this.settle(eye, this.home.point(15, 0.9, 5));
		this.open("17");
		this.camera(eye, this.home.point(15.2, 1.3, 2.3), this.home.point(15, 0.9, 5), this.home.point(15, 0.9, 5), 90);
		this.roll(90);
		var degrees = this.server.computeOnServer(minecraft -> new double[]{Temperatures.at(minecraft.overworld(), middle), Temperatures.at(minecraft.overworld(), this.doorway.south(4))});
		System.out.println("[yearwheel-test] film: the barn has " + degrees[0] + ", the yard " + degrees[1]);
	}

	/** And spring: a few pictures of every day, blended by the tool. */
	private void thaw() {
		this.build("winter 9", true);
		this.snowfall(6);
		this.context.waitTicks(20);
		this.command("time set 4000");
		this.place(this.door.add(0.5, 1, 3), 330);
		this.slot(WOOD);
		this.probe = this.doorway.south(4);
		List<String> days = List.of("winter 9", "winter 11", "winter 12", "spring 1", "spring 1", "spring 1", "spring 1", "spring 2", "spring 4", "spring 7", "spring 10", "summer 2");
		Vec3 from = this.door.add(3.5, 2.6, 9);
		Vec3 to = this.home.point(4, 8.5, -20);
		Vec3 lookTo = this.home.point(1.5, 0.8, -2);
		this.settle(from, this.door.add(1.5, 1.8, 0));
		this.open("15");
		this.camera(from, to, this.door.add(1.5, 1.8, 0), lookTo, DAY_TICKS * days.size() + 34);

		// Neighbouring days are shot along the same piece of the way for DAY_BLEND ticks: the tool fades one into the other there.
		for (int i = 0; i < days.size(); i++) {
			if (i > 0 && days.get(i).equals(days.get(i - 1))) {
				// The snow melts layer by layer, only faster.
				this.command("gamerule random_tick_speed 150");
				this.context.waitTicks(20);
				this.command("gamerule random_tick_speed 3");
				this.context.waitTicks(20);
			} else {
				ShowcaseClientTest.date(this.context, this.server, days.get(i), 60);
			}

			if (i == 7) {
				this.replace("coarse_dirt", "dirt_path");
			}

			this.sow(List.of("spring 4", "spring 7", "spring 10", "summer 2").indexOf(days.get(i)));
			this.moved = i * DAY_TICKS;
			this.roll(DAY_TICKS + (i == days.size() - 1 ? 34 : DAY_BLEND));
		}
	}

	private void command(String command) {
		this.server.runCommand(command);
	}

	private void set(BlockPos pos, String block) {
		this.command("setblock %d %d %d minecraft:%s".formatted(pos.getX(), pos.getY(), pos.getZ(), block));
	}

	/** Heat and smoke of so many ticks without pictures. */
	private void burn(int length, int steps) {
		for (int i = 0; i < length; i++) {
			ShowcaseClientTest.advance(this.server, steps);
			this.turn(1);
		}
	}

	/** Digs with what is in the hand until the cell is free. */
	private void dig(BlockPos pos) {
		this.aim = Vec3.atBottomCenterOf(pos).add(0, 0.2, 0);
		this.context.getInput().holdKey(options -> options.keyAttack);

		for (int i = 0; i < 20 && !this.free(pos); i++) {
			this.roll(1);
		}

		this.context.getInput().releaseKey(options -> options.keyAttack);
	}

	/** The homestead, new, and the player with their things. @param fire whether the fire burns under an open chimney */
	private void build(String date, boolean fire) {
		if (this.site == null) {
			this.site = this.server.computeOnServer(minecraft -> Homestead.site(minecraft.overworld(), SeasonsClientTest.findForest(minecraft.overworld())));
		}

		this.command("gamemode spectator @a");
		this.command("weather clear");
		this.command("time set 5000");
		this.command("gamerule fire_spread_radius_around_player 0");
		this.command("kill @e[type=!minecraft:player]");
		this.command("tp @a %d %d %d 180 20".formatted(this.site.getX(), this.site.getY() + 14, this.site.getZ() + 14));
		this.context.waitTicks(240);
		ShowcaseClientTest.date(this.context, this.server, date, 100);
		this.home = Homestead.build(this.server, this.site, fire);
		this.home.animals(this.server);
		this.doorway = this.home.at(Homestead.DOOR);

		if (date.startsWith("winter")) {
			this.home.bare(this.server);
			this.replace("farmland", "dirt");
		}

		this.door = Vec3.atBottomCenterOf(this.doorway);
		this.hearth = Vec3.atBottomCenterOf(this.home.at(Homestead.HEARTH));
		// Leaves of the trees that were cut fall.
		this.command("gamerule random_tick_speed 300");
		this.context.waitTicks(100);
		this.command("gamerule random_tick_speed 3");
		this.probe = null;
		this.measured = false;
		Yearwheel.config().heat.smoke.campfire = new YearwheelConfig().heat.smoke.campfire;
		Yearwheel.config().heat.frostInside = new YearwheelConfig().heat.frostInside;
		this.command("kill @e[type=minecraft:item]");
		// What the last shots have left of warmth and smoke goes, or the fire warms the house.
		ShowcaseClientTest.advance(this.server, 6 * MINUTE);
		this.server.runCommand("gamemode survival @a");
		this.server.runCommand("effect give @a minecraft:regeneration infinite 2 true");
		this.server.runCommand("clear @a");
		this.server.runCommand("item replace entity @a hotbar.0 with minecraft:oak_log 12");
		this.server.runCommand("item replace entity @a hotbar.1 with minecraft:campfire");
		this.server.runCommand("item replace entity @a hotbar.4 with minecraft:iron_shovel[enchantments={\"minecraft:efficiency\":2}]");
		String[] clothes = {null, "chestplate", "leggings", "boots"};
		int[] colors = {0, 0x9E3B2C, 0x3D4A5C, 0x4A3524};

		for (int i = 1; i < clothes.length; i++) {
			this.server.runCommand("item replace entity @a armor.%s with minecraft:leather_%s[dyed_color=%d]".formatted(LiningClientTest.SLOTS[i], clothes[i], colors[i]));
		}

		this.context.waitTicks(20);
	}

	private void replace(String from, String to) {
		BlockPos a = this.home.at(-22, -1, 20);
		BlockPos b = this.home.at(20, 1, -20);
		this.command("fill %d %d %d %d %d %d minecraft:%s replace minecraft:%s".formatted(a.getX(), a.getY(), a.getZ(), b.getX(), b.getY(), b.getZ(), to, from));
	}

	/** Dusk and snow behind the windows: the light of the fire is the warmest thing there is. */
	private void evening() {
		this.command("time set 12600");
		this.command("weather rain");
		this.snowfall(3);
		this.context.waitTicks(60);
	}

	/** The snow of a storm, on all of the homestead at once. */
	private void snowfall(int falls) {
		this.server.runOnServer(minecraft -> {
			var level = minecraft.overworld();

			for (BlockPos column : BlockPos.betweenClosed(this.home.at(-20, 0, 18), this.home.at(18, 0, -19))) {
				for (int fall = 0; fall < falls; fall++) {
					SeasonSnow.fall(level, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column), true, level.getRandom(), Yearwheel.config());
				}
			}
		});
	}

	/** The winter took the field: it is sown again in spring and grows until summer. */
	private void sow(int step) {
		if (step < 0) {
			return;
		}

		String[] rows = {"wheat", "wheat", "carrots", "potatoes", "carrots", "wheat", "wheat"};

		for (int row = 0; row < rows.length; row++) {
			BlockPos from = this.home.at(4, 0, -10 + row);
			BlockPos to = this.home.at(12, 0, -10 + row);
			this.command("fill %d %d %d %d %d %d minecraft:farmland[moisture=7] replace minecraft:dirt".formatted(from.getX(), from.getY() - 1, from.getZ(), to.getX(), to.getY() - 1, to.getZ()));

			for (BlockPos pos : BlockPos.betweenClosed(from, to)) {
				if (row != 3 || pos.getX() != this.home.at(8, 0, 0).getX()) {
					this.command("execute if block %d %d %d minecraft:farmland run setblock %d %d %d minecraft:%s[age=%d]".formatted(pos.getX(), pos.getY() - 1, pos.getZ(),
						pos.getX(), pos.getY(), pos.getZ(), rows[row], new int[]{1, 3, 5, 7}[step]));
				}
			}
		}

		this.context.waitTicks(4);
	}

	private void damper() {
		this.set(this.home.at(Homestead.DAMPER), "spruce_trapdoor[facing=south,half=bottom,open=true]");
	}

	private boolean burning() {
		return this.server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(this.home.at(Homestead.HEARTH)).is(Blocks.CAMPFIRE));
	}

	private boolean free(BlockPos pos) {
		return this.server.computeOnServer(minecraft -> minecraft.overworld().getBlockState(pos).isAir());
	}

	private void place(Vec3 at, int yaw) {
		this.aim = null;
		this.command(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %d 5", at.x, at.y, at.z, yaw));
		this.context.waitTicks(20);
	}

	private void slot(int slot) {
		this.context.getInput().pressKey(options -> options.keyHotbarSlots[slot]);
		this.context.waitTicks(12);
	}

	/** Uses what the player looks at. */
	private void click(BlockPos pos) {
		if (pos != null) {
			this.context.getInput().lookAt(pos);
		}

		this.context.getInput().pressKey(options -> options.keyUse);
	}

	/** Puts the camera there early: what is seen from there is built, and the fog of a storm goes when it is under a roof. */
	private void settle(Vec3 eye, Vec3 target) {
		FilmCamera.look(eye, target);
		this.turn(160);
	}

	private void camera(Vec3 from, Vec3 to, Vec3 lookFrom, Vec3 lookTo, int length) {
		this.move = new Move(from, to, lookFrom, lookTo, length);
		this.moved = 0;
		this.point(0);
	}

	private void point(float part) {
		double done = Math.clamp((this.moved + part) / this.move.ticks, 0, 1);
		double smooth = done * done * (3 - 2 * done);

		if (this.move.lookFrom == null) {
			// After the player.
			Vec3 player = this.context.computeOnClient(minecraft -> minecraft.player.getPosition(part));
			FilmCamera.look(this.move.from.lerp(this.move.to, smooth), player.add(0, 1.2, 0));
			return;
		}

		FilmCamera.look(this.move.from.lerp(this.move.to, smooth), this.move.lookFrom.lerp(this.move.lookTo, smooth));
	}

	/** Real time: every tick one or two pictures. */
	private void roll(int length) {
		for (int i = 0; i < length; i++) {
			this.turn(1);
			this.measure();

			for (int n = 0; n < PICTURES; n++) {
				float time = n * 2F / PICTURES;

				if ((int) time == this.ticks % 2) {
					float part = time % 1;
					this.point(part);
					this.capture(part);
				}
			}

			this.ticks++;
			this.moved++;
		}
	}

	/** A picture between two ticks. The one of the test framework lets the game go on for a tick while it waits for the file. */
	private void capture(float part) {
		Path file = this.folder.resolve(String.format(Locale.ROOT, "%04d.png", this.picture++));
		this.unwritten.incrementAndGet();
		FilmCamera.View view = FilmCamera.view;
		this.track.append(String.format(Locale.ROOT, "%.3f %.3f %.3f %.3f %.3f %.2f%s%n", view.eye().x, view.eye().y, view.eye().z, view.yaw(), view.pitch(),
			this.degrees, this.measured ? this.air : ""));
		this.context.runOnClient(minecraft -> {
			DeltaTracker time = new DeltaTracker() {
				@Override
				public float getGameTimeDeltaTicks() {
					return part;
				}

				@Override
				public float getGameTimeDeltaPartialTick(boolean ignoreFrozen) {
					return part;
				}

				@Override
				public float getRealtimeDeltaTicks() {
					return part;
				}
			};
			minecraft.gameRenderer.update(time);
			minecraft.gameRenderer.extract(time, true);
			minecraft.gameRenderer.render();
			RenderSystem.getDevice().createCommandEncoder().submit();
			Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), image -> {
				try (image) {
					image.writeToFile(file);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				} finally {
					this.unwritten.decrementAndGet();
				}
			});
		});
	}

	/** Ticks in which the player turns towards what they look at. */
	private void turn(int length) {
		for (int i = 0; i < length; i++) {
			if (this.aim != null) {
				float[] now = this.context.computeOnClient(minecraft -> new float[]{minecraft.player.getYRot(), minecraft.player.getXRot(),
					(float) minecraft.player.getEyePosition().x, (float) minecraft.player.getEyePosition().y, (float) minecraft.player.getEyePosition().z});
				double dx = this.aim.x - now[2];
				double dy = this.aim.y - now[3];
				double dz = this.aim.z - now[4];
				float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
				float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
				this.context.getInput().lookAt(now[0] + Mth.wrapDegrees(yaw - now[0]) * 0.25F, now[1] + (pitch - now[1]) * 0.25F);
			}

			this.context.waitTick();
		}
	}

	/** The player walks with the keys, as anybody would, and jumps where the snow is too high to step on. */
	private void walk(Vec3 to, boolean sprint, int most) {
		this.context.getInput().holdKey(options -> options.keyUp);

		if (sprint) {
			this.context.getInput().holdKey(options -> options.keySprint);
		}

		int used = 0;

		for (; used < most; used++) {
			Vec3 at = this.context.computeOnClient(minecraft -> minecraft.player.position());

			if (Math.hypot(to.x - at.x, to.z - at.z) < 0.4) {
				break;
			}

			this.aim = new Vec3(to.x, at.y + 1.3, to.z);

			boolean stuck = this.context.computeOnClient(minecraft -> minecraft.player.horizontalCollision && minecraft.player.onGround());

			if (stuck) {
				this.context.getInput().holdKey(options -> options.keyJump);
			}

			this.roll(1);

			if (stuck) {
				this.context.getInput().releaseKey(options -> options.keyJump);
			}
		}

		System.out.println("[yearwheel-test] film: walked " + used + " ticks of " + most);
		this.context.getInput().releaseKey(options -> options.keyUp);

		if (sprint) {
			this.context.getInput().releaseKey(options -> options.keySprint);
		}
	}
}
