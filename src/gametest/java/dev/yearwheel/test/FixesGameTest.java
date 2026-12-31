package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.body.BodyService;
import dev.yearwheel.body.BodyState;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.mixin.MobAccessor;
import dev.yearwheel.mobs.HerdData;
import dev.yearwheel.mobs.HerdService;
import dev.yearwheel.mobs.VillageService;
import dev.yearwheel.nature.CatchUp;
import dev.yearwheel.nature.ChunkRecords;
import dev.yearwheel.nature.Growth;
import dev.yearwheel.nature.NatureService;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.TagValueOutput;

/** One test for every mistake found in the review of version 1. */
public final class FixesGameTest {
	/** Snow falls all the time. */
	private static final FallHistory SNOWY = FallHistory.of(new FallHistory.Fall(Long.MIN_VALUE / 2, Long.MAX_VALUE / 2, false));
	private static long date(Season season) {
		return CalendarMath.ticksOf(season, 6, Yearwheel.config().calendar);
	}

	/** Runs in one tick with another date and puts the old one back. */
	private static void on(GameTestHelper helper, Season season, Runnable test) {
		MinecraftServer server = helper.getLevel().getServer();
		long was = SeasonService.ticks(server);
		SeasonService.setTicks(server, date(season));

		try {
			test.run();
		} finally {
			SeasonService.setTicks(server, was);
		}
	}

	@GameTest(skyAccess = true, padding = 8)
	public void waterCoolsInTheHeat(GameTestHelper helper) {
		helper.setBiome(Biomes.DESERT);

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 6, 4, 6)) {
			boolean pool = pos.getX() > 0 && pos.getX() < 6 && pos.getZ() > 0 && pos.getZ() < 6 && pos.getY() > 1;
			helper.setBlock(pos, pool ? Blocks.WATER : Blocks.SANDSTONE);
		}

		ServerPlayer player = BodyGameTest.join(helper);
		BlockPos middle = helper.absolutePos(new BlockPos(3, 2, 3));
		player.snapTo(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5);
		helper.runAfterDelay(5, () -> {
			player.snapTo(middle.getX() + 0.5, middle.getY(), middle.getZ() + 0.5);
			player.baseTick();
			on(helper, Season.SUMMER, () -> {
				BodyService.set(player, BodyState.RESTED);
				BodyService.step(player, 5);
				HeatGameTest.check(helper, player.isInWater(), "the player is not in the water");
				HeatGameTest.check(helper, BodyService.state(player).wet() > 0, "a bath in the desert leaves the player dry");
			});
			BodyGameTest.leave(helper, player);
			helper.succeed();
		});
	}

	@GameTest
	public void hazeIsNotSaved(GameTestHelper helper) {
		ServerPlayer player = BodyGameTest.join(helper);
		player.addPostEffect(BodyService.HAZE);
		player.addPostEffect(Identifier.withDefaultNamespace("creeper"));
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
		player.saveWithoutId(output);
		String saved = String.valueOf(output.buildResult().get("post_effects"));
		HeatGameTest.check(helper, !saved.contains("heat_haze") && saved.contains("creeper"), "saved: " + saved);
		HeatGameTest.check(helper, player.getPostEffects().contains(BodyService.HAZE), "saving took the haze from the player");
		BodyGameTest.leave(helper, player);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void skippedTimeKeepsToTheSnowRule(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		BlockPos floor = new BlockPos(3, 1, 3);
		helper.setBlock(floor, Blocks.STONE);
		GameRules rules = level.getGameRules();
		int was = rules.get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT);
		var chunk = level.getChunkAt(helper.absolutePos(floor));

		try {
			rules.set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, 0, level.getServer());
			CatchUp.run(level, chunk, date(Season.WINTER), date(Season.AUTUMN), SNOWY, Yearwheel.config());
			HeatGameTest.check(helper, helper.getBlockState(floor.above()).isAir(), "snow although the rule forbids it");
			rules.set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, 1, level.getServer());
			CatchUp.run(level, chunk, date(Season.WINTER), date(Season.AUTUMN), SNOWY, Yearwheel.config());
			HeatGameTest.check(helper, helper.getBlockState(floor.above()).is(Blocks.SNOW), "no snow with the usual rule");
		} finally {
			rules.set(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT, was, level.getServer());
		}

		helper.succeed();
	}

	@GameTest(padding = 8)
	public void aRestoredWorldIsLeftAlone(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		BlockPos sand = new BlockPos(3, 2, 3);
		helper.setBlock(sand.below(), Blocks.STONE);
		helper.setBlock(sand, Blocks.SAND);
		helper.setBlock(sand.east(), Blocks.LAVA);
		BlockPos crop = helper.absolutePos(new BlockPos(1, 2, 1));
		HeatLevel heat = new HeatLevel(level, Yearwheel.config().heat, pos -> 20);
		heat.hold(helper.absolutePos(sand));
		heat.advance(10);
		double seconds = Yearwheel.config().heat.sandToGlassSeconds;

		on(helper, Season.WINTER, () -> {
			HeatGameTest.check(helper, !Growth.boneMealWorks(level, crop, Blocks.WHEAT.defaultBlockState()), "bone meal works in the frost");

			try {
				Yearwheel.config().heat.sandToGlassSeconds = 0.5;
				SeasonService.setPaused(level.getServer(), true);
				HeatGameTest.check(helper, Growth.boneMealWorks(level, crop, Blocks.WHEAT.defaultBlockState()), "bone meal refused after a restore");

				for (int i = 0; i < 60; i++) {
					heat.tick();
				}

				helper.assertBlockPresent(Blocks.SAND, sand);
				SeasonService.setPaused(level.getServer(), false);

				for (int i = 0; i < 60; i++) {
					heat.tick();
				}

				helper.assertBlockPresent(Blocks.GLASS, sand);
			} finally {
				Yearwheel.config().heat.sandToGlassSeconds = seconds;
				SeasonService.setPaused(level.getServer(), false);
			}
		});
		ServerLevel end = level.getServer().getLevel(Level.END);
		HeatGameTest.check(helper, Growth.boneMealWorks(end, new BlockPos(0, 80, 0), Blocks.PUMPKIN_STEM.defaultBlockState()), "bone meal refused in the End");
		helper.succeed();
	}

	/** Looking for a village makes the game wait for a chunk, and others finish loading in the meantime. */
	@GameTest(skyAccess = true, padding = 8)
	public void chunksMayLoadDuringTheCatchUp(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		ChunkPos center = level.getChunkAt(helper.absolutePos(new BlockPos(3, 1, 3))).getPos();
		List<LevelChunk> chunks = new ArrayList<>();

		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				LevelChunk chunk = level.getChunk(center.x() + x, center.z() + z);

				if (Math.abs(x) < 2 && Math.abs(z) < 2) {
					chunk.removeAttached(ChunkRecords.LAST_SEEN);
					chunks.add(chunk);
				}
			}
		}

		// Whatever waits already goes first.
		for (int i = 0; i < 2000 && NatureService.waiting(level) > 0; i++) {
			NatureService.tick(level);
		}

		chunks.forEach(chunk -> chunk.removeAttached(ChunkRecords.LAST_SEEN));
		chunks.forEach(chunk -> ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(level, chunk, false));
		int[] loaded = {0};
		CatchUpHook.during = caught -> {
			loaded[0]++;
			ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(level, caught, false);
		};

		try {
			NatureService.tick(level);
		} finally {
			CatchUpHook.during = null;
		}

		HeatGameTest.check(helper, loaded[0] >= 2, "chunks caught up in one tick: " + loaded[0]);
		helper.succeed();
	}

	@GameTest
	public void oldHerdsAreForgotten(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		HerdData data = level.getDataStorage().computeIfAbsent(HerdData.TYPE);
		long ticks = 5 * CalendarMath.yearTicks(config.calendar) + CalendarMath.ticksOf(Season.AUTUMN, 1, config.calendar);
		long year = CalendarMath.year(ticks, config.calendar);
		var before = new java.util.HashMap<>(data.herds);
		data.herds.put("test|old", new HerdData.Herd(year - 2, 8, 4, 0));
		data.herds.put("test|last", new HerdData.Herd(year - 1, 8, 4, 0));
		HerdService.look(level, ticks);
		boolean old = data.herds.containsKey("test|old");
		boolean last = data.herds.containsKey("test|last");
		data.herds.clear();
		data.herds.putAll(before);
		HeatGameTest.check(helper, !old && last, "old herd kept: " + old + ", last winter kept: " + last);
		helper.succeed();
	}

	@GameTest
	public void anAnimalLoadedAgainSeeksComfortOnce(GameTestHelper helper) {
		Cow cow = helper.spawn(EntityTypes.COW, new BlockPos(1, 2, 1));
		ServerEntityEvents.ENTITY_LOAD.invoker().onLoad(cow, helper.getLevel());
		long goals = ((MobAccessor) cow).yearwheel$goalSelector().getAvailableGoals().stream()
			.filter(goal -> goal.getGoal().getClass().getSimpleName().equals("SeekComfortGoal")).count();
		cow.discard();
		HeatGameTest.check(helper, goals == 1, "goals: " + goals);
		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aFireWithoutItsBellIsNotForgotten(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 7, 1, 7)) {
			helper.setBlock(pos, Blocks.DIRT);
		}

		BlockPos bell = new BlockPos(3, 2, 3);
		BlockPos at = helper.absolutePos(bell);
		helper.setBlock(bell, Blocks.BELL);
		VillageService.update(helper.getLevel(), at, date(Season.WINTER), -6);
		helper.setBlock(bell, Blocks.AIR);
		HeatGameTest.check(helper, VillageService.bellsAndFires(helper.getLevel()).contains(at), "nobody looks after the fire");
		VillageService.update(helper.getLevel(), at, date(Season.SPRING), 10);
		HeatGameTest.check(helper, !VillageService.bellsAndFires(helper.getLevel()).contains(at), "the fire burns on");
		helper.succeed();
	}

	/** On a full server there may be no room for one more fire. As soon as there is, it has to warm. */
	@GameTest(skyAccess = true, padding = 12)
	public void aFireThatFoundNoRoomWarmsLater(GameTestHelper helper) {
		YearwheelConfig.Heat config = ConfigIO.parse("{}").heat;
		config.maxSections = 0;
		HeatGameTest.room(helper, 5, 3, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
		helper.setBlock(new BlockPos(3, 2, 3), Blocks.CAMPFIRE);
		HeatLevel heat = new HeatLevel(helper.getLevel(), config, pos -> 0);
		BlockPos near = helper.absolutePos(new BlockPos(3, 3, 3));
		int players = helper.getLevel().players().size();
		heat.hold(near);
		heat.advance(20);
		// Players of other tests make room for themselves.
		HeatGameTest.check(helper, players > 0 || heat.offset(near) == 0, "there was room after all");
		config.maxSections = 700;
		heat.advance(200);
		HeatGameTest.check(helper, heat.offset(near) > 5, "the fire stays cold: " + heat.offset(near));
		HeatGameTest.room(helper, 5, 3, Blocks.AIR, Blocks.AIR);
		helper.succeed();
	}

	/** A game that crashes or is killed leaves behind what was saved last: without the mod its day must run normally. */
	@GameTest
	public void theSpeedOfTheDayIsNotSaved(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		var clock = server.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
		float own = server.clockManager().getInstance(clock).rate();
		float saved = server.clockManager().packState().clocks().get(clock).rate();
		server.clockManager().setRate(clock, 3);
		float chosen = server.clockManager().packState().clocks().get(clock).rate();
		server.clockManager().setRate(clock, own);
		HeatGameTest.check(helper, own != 1 && saved == 1, "speed of a winter day: " + own + ", saved: " + saved);
		HeatGameTest.check(helper, chosen == 3, "a speed set by /time rate is saved as " + chosen);
		helper.succeed();
	}
}
