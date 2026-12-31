package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;

/** Animals in the frost and in a barn, a village around its fire, monsters of the blizzard and of the heat. */
public final class MobClientTest implements FabricClientGameTest {
	private static final int GROUND = -60;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Screens.scene("mobs")) {
			return;
		}

		// Minutes of play in seconds: the real loop runs, only its patience is short.
		var config = Yearwheel.config();
		int settle = config.heat.settleSeconds;
		double grace = config.mobs.graceSeconds;
		double hurt = config.mobs.hurtSeconds;
		config.heat.settleSeconds = 5;
		config.mobs.graceSeconds = 5;
		config.mobs.hurtSeconds = 10;

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			// Or the vignette and the hotbar of the small window show on the screenshots.
			context.getInput().resizeWindow(1280, 720);

			for (String rule : new String[]{"advance_time", "advance_weather", "spawn_mobs", "send_command_feedback"}) {
				server.runCommand("gamerule " + rule + " false");
			}

			server.runCommand("difficulty normal");
			server.runCommand("gamemode creative @a");
			server.runCommand("effect give @a minecraft:night_vision infinite 0 true");
			server.runCommand("season set winter 6");
			server.runCommand("weather clear");
			animals(context, server);
			village(context, server);
			blizzard(context, server);
			heat(context, server);
		} finally {
			config.heat.settleSeconds = settle;
			config.mobs.graceSeconds = grace;
			config.mobs.hurtSeconds = hurt;
		}

		System.out.println("[yearwheel-test] mobs passed");
	}

	private static void animals(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("time set 21000");
		server.runCommand("tp @a 0 %d -6 0 20".formatted(GROUND + 3));
		context.waitTicks(100);
		// A closed barn with a window to look through, and a field.
		server.runCommand("fill 8 %d 4 16 %d 12 minecraft:oak_planks hollow".formatted(GROUND - 1, GROUND + 3));
		server.runCommand("fill 11 %d 4 13 %d 4 minecraft:glass".formatted(GROUND + 1, GROUND + 1));

		for (int i = 0; i < 5; i++) {
			server.runCommand("summon minecraft:cow %d %d %d {PersistenceRequired:1b}".formatted(10 + i, GROUND, 7 + i % 3));
			server.runCommand("summon minecraft:cow %d %d %d {PersistenceRequired:1b,Tags:[field]}".formatted(-8 + i * 3, GROUND, 8 + i % 2 * 4));
		}

		context.waitTicks(900);
		List<Float> barn = cows(server, true);
		List<Float> field = cows(server, false);
		log("cows after 45 seconds of frost: barn %s, field %s", barn, field);
		server.runCommand("execute at @e[type=minecraft:cow,tag=field,limit=1] run tp @a ~-3 ~1 ~-4 -37 20");
		context.waitTicks(40);
		Screens.shot(context, "mobs-frozen-field");
		server.runCommand("tp @a 9.5 %d 5.5 -45 20".formatted(GROUND));
		context.waitTicks(30);
		Screens.shot(context, "mobs-barn");
		Screens.check(barn.size() == 5 && barn.stream().allMatch(value -> value == 10), "cows in the barn: " + barn);
		Screens.check(!field.isEmpty() && field.stream().anyMatch(value -> value < 10), "cows in the field feel nothing: " + field);
		server.runCommand("kill @e[type=minecraft:cow]");
		server.runCommand("kill @e[type=minecraft:item]");
	}

	private static void village(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("time set 3000");
		server.runCommand("tp @a 40 %d 34 0 30".formatted(GROUND + 7));
		context.waitTicks(100);
		server.runCommand("setblock 40 %d 46 minecraft:bell".formatted(GROUND));

		for (int i = 0; i < 5; i++) {
			server.runCommand("summon minecraft:villager %d %d %d {PersistenceRequired:1b}".formatted(33 + i * 3, GROUND, 40 + i % 2 * 9));
		}

		context.waitTicks(1500);
		BlockPos fire = server.computeOnServer(minecraft -> {
			for (BlockPos pos : BlockPos.betweenClosed(34, GROUND - 1, 40, 46, GROUND + 1, 52)) {
				if (minecraft.overworld().getBlockState(pos).is(Blocks.CAMPFIRE)) {
					return pos.immutable();
				}
			}

			return null;
		});
		Screens.check(fire != null, "no campfire at the bell");
		// They come, stroll off and come back: a minute tells more than a moment.
		List<Double> away = new java.util.ArrayList<>();

		for (int look = 0; look < 24; look++) {
			context.waitTicks(50);
			away.addAll(server.computeOnServer(minecraft -> minecraft.overworld().getEntities(EntityTypes.VILLAGER, Entity::isAlive).stream()
				.map(villager -> Math.sqrt(villager.distanceToSqr(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5))).toList()));
		}

		double near = (double) away.stream().filter(value -> value < 5).count() / away.size();
		log("share of a minute the villagers are within 5 blocks of the fire: %.2f, on average %.1f blocks away", near, away.stream().mapToDouble(value -> value).average().orElse(99));
		List<Float> health = server.computeOnServer(minecraft -> minecraft.overworld().getEntities(EntityTypes.VILLAGER, Entity::isAlive)
			.stream().map(LivingEntity::getHealth).toList());
		log("campfire at %s, health of the villagers %s", fire, health);
		server.runCommand("tp @a %d %d %d 0 35".formatted(fire.getX(), GROUND + 5, fire.getZ() - 7));
		context.waitTicks(30);
		Screens.shot(context, "mobs-village-fire");
		Screens.check(health.size() == 5 && health.stream().allMatch(value -> value == 20), "villagers are hurt: " + health);
		Screens.check(near >= 0.5, "villagers do not come to the fire: " + near);
		server.runCommand("kill @e[type=minecraft:villager]");
	}

	private static void blizzard(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("time set 18000");
		server.runCommand("tp @a 0 %d 60 0 15".formatted(GROUND + 1));
		context.waitTicks(60);
		server.runCommand("weather thunder");
		server.runCommand("summon minecraft:skeleton -2 %d 65 {PersistenceRequired:1b,Rotation:[180f,0f]}".formatted(GROUND));
		server.runCommand("summon minecraft:zombie 2 %d 65 {PersistenceRequired:1b,Rotation:[180f,0f]}".formatted(GROUND));
		context.waitTicks(900);
		int strays = count(server, EntityTypes.STRAY);
		int frostbitten = count(server, EntityTypes.FROSTBITE);
		log("after a blizzard: %d stray, %d frostbitten", strays, frostbitten);
		server.runCommand("execute at @e[type=minecraft:stray,limit=1] run tp @a ~2 ~0.5 ~-5 0 5");
		context.waitTicks(20);
		Screens.shot(context, "mobs-blizzard");
		Screens.check(strays == 1 && frostbitten == 1, "after the blizzard: " + strays + " stray, " + frostbitten + " frostbitten");
		server.runCommand("kill @e[type=!minecraft:player]");
		server.runCommand("weather clear");
	}

	private static void heat(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("season set summer 6");
		server.runCommand("time set 8000");
		server.runCommand("tp @a 0 %d 100 0 15".formatted(GROUND + 1));
		context.waitTicks(100);
		server.runCommand("fillbiome -20 %d 90 20 %d 120 minecraft:desert".formatted(GROUND - 4, GROUND + 8));
		server.runCommand("fill -12 %d 100 12 %d 115 minecraft:sand".formatted(GROUND - 1, GROUND - 1));
		context.waitTicks(40);
		server.runCommand("summon minecraft:zombie 0 %d 106 {PersistenceRequired:1b,Rotation:[180f,0f]}".formatted(GROUND));
		context.waitTicks(100);
		int husks = count(server, EntityTypes.HUSK);
		String state = server.computeOnServer(minecraft -> minecraft.overworld().getEntities(EntityTypes.HUSK, Entity::isAlive).stream()
			.map(husk -> "fire " + husk.getRemainingFireTicks() + ", health " + husk.getHealth()).toList().toString());
		log("in the desert at noon: %d husk, %s", husks, state);
		server.runCommand("execute at @e[type=minecraft:husk,limit=1] run tp @a ~ ~0.5 ~-4 0 10");
		context.waitTicks(20);
		Screens.shot(context, "mobs-heat");
		Screens.check(husks == 1, "no husk: " + husks);
	}

	/** Health of the cows inside the walls of the barn, or of those outside them. */
	private static List<Float> cows(TestServerContext server, boolean inside) {
		return server.computeOnServer(minecraft -> minecraft.overworld().getEntities(EntityTypes.COW,
				cow -> cow.isAlive() && inside == (cow.getX() > 9 && cow.getX() < 16 && cow.getZ() > 5 && cow.getZ() < 12))
			.stream().map(LivingEntity::getHealth).toList());
	}

	private static int count(TestServerContext server, EntityType<? extends Entity> type) {
		return server.computeOnServer(minecraft -> minecraft.overworld().getEntities(type, Entity::isAlive).size());
	}

	private static void log(String format, Object... values) {
		System.out.printf(Locale.ROOT, "[yearwheel-test] " + format + "%n", values);
	}
}
