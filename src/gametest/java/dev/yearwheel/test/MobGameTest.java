package dev.yearwheel.test;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.mobs.AnimalService;
import dev.yearwheel.mobs.AnimalState;
import dev.yearwheel.mobs.Animals;
import dev.yearwheel.mobs.FrostRules;
import dev.yearwheel.mobs.HerdService;
import dev.yearwheel.mobs.Monsters;
import dev.yearwheel.mobs.VillageService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Animals in barns and in the open, herds over a year and villages around their fires. */
public final class MobGameTest {
	/** Server ticks of a whole day and night. */
	private static final int CYCLE = CalendarMath.DAY_TICKS;

	@GameTest(skyAccess = true, padding = 8)
	public void aBarnOfFiveCowsSurvivesAWinterNight(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		long was = SeasonService.ticks(level.getServer());
		long midwinter = CalendarMath.ticksOf(Season.WINTER, 6, Yearwheel.config().calendar);
		SeasonService.setTicks(level.getServer(), midwinter);
		// Walls also keep out the chill of a snowfall, and the weather of the test world is its own.
		float rain = level.getRainLevel(1);
		level.setRainLevel(0);

		try {
			HeatGameTest.room(helper, 7, 3, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS);
			List<Cow> cows = new ArrayList<>();

			for (int i = 0; i < 5; i++) {
				cows.add(cow(helper, new BlockPos(2 + i, 2, 2 + i)));
			}

			Cow cow = cows.getFirst();
			BlockPos pos = cow.blockPosition().above();
			double open = WorldClimate.ambient(level, pos, SeasonService.ticks(level.getServer()), Yearwheel.config()).total();
			double warmth = Temperatures.at(level, pos) - open;
			HeatGameTest.log("five cows in a closed barn are %.1f degrees warmer than the air outside (%.1f)", warmth, open);
			HeatGameTest.check(helper, warmth > 7.5 && warmth < 8.5, "a barn of five gives " + warmth);

			YearwheelConfig config = Yearwheel.config();
			ClimateModel.Profile plains = WorldClimate.cachedProfile(level.getBiome(pos), config.climate);
			Night barn = nights(plains, midwinter, warmth, config);
			Night field = nights(plains, midwinter, 0, config);
			HeatGameTest.log("health lost by the end of each winter day: barn %s, open field %s", barn.lost(), field.lost());
			HeatGameTest.check(helper, barn.lost().getLast() == 0, "the barn cows freeze: " + barn.lost());
			HeatGameTest.check(helper, field.lost().get(0) > 0 && field.lost().get(0) < 5, "one night takes " + field.lost().get(0));
			HeatGameTest.check(helper, field.lost().get(1) < 10 && field.lost().get(2) >= 10, "the cow in the open dies on another night: " + field.lost());

			// And for real: the coldest hour in the barn leaves it unhurt, the same hour outside does not.
			float health = cow.getHealth();

			for (int i = 0; i < 1000; i++) {
				step(level, cow, -10 + warmth);
			}

			HeatGameTest.check(helper, cow.getHealth() == health, "the barn cow lost health");
			cow.setCustomName(Component.literal("Zorka"));

			for (int i = 0; i < 2000 && cow.isAlive(); i++) {
				step(level, cow, -10);
			}

			HeatGameTest.check(helper, !cow.isAlive(), "a named cow cannot die of cold");
		} finally {
			discard(helper);
			level.setRainLevel(rain);
			SeasonService.setTicks(level.getServer(), was);
		}

		helper.succeed();
	}

	private record Night(List<Double> lost) {
	}

	/** Three days and nights of a lone cow on a plain, starting at dusk, as the server ticks. */
	private static Night nights(ClimateModel.Profile profile, long calendar, double warmth, YearwheelConfig config) {
		double dayTime = 12000;
		int exposure = 0;
		double lost = 0;
		double healed = 0;
		List<Double> totals = new ArrayList<>();

		for (int tick = 1; tick <= 3 * CYCLE; tick++) {
			dayTime += CalendarMath.clockRate(calendar, (long) dayTime, config);

			if (tick % 20 == 0) {
				double air = ClimateModel.temperature(profile, new ClimateModel.Point(CalendarMath.seasonPosition(calendar, config.calendar),
					(long) dayTime, 64, 0, 0, 0), config.climate).total();
				FrostRules.Step step = FrostRules.step(exposure, lost, air + warmth, config.mobs.coldBelow, config.mobs.hotAbove, 20, 10, config.mobs);
				exposure = step.exposure();
				lost = step.lost();
				healed += step.heal();
			}

			if (tick % CYCLE == 0) {
				totals.add(lost + healed);
			}
		}

		return new Night(totals);
	}

	@GameTest(skyAccess = true, padding = 8)
	public void aWildHerdSurvivesTheWinterAndGrowsBack(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		long was = SeasonService.ticks(level.getServer());
		YearwheelConfig config = Yearwheel.config();
		long winter = CalendarMath.ticksOf(Season.WINTER, 6, config.calendar);
		SeasonService.setTicks(level.getServer(), winter);

		try {
			List<Cow> cows = new ArrayList<>();

			for (int i = 0; i < 8; i++) {
				// All in one spot: a herd is counted by region, and a region border may cross the test.
				cows.add(cow(helper, new BlockPos(3, 2, 3)));
			}

			HerdService.look(level, winter);

			// A winter colder than anything, far longer than it takes to die.
			for (int step = 0; step < 2600; step++) {
				for (Cow cow : cows) {
					if (cow.isAlive()) {
						step(level, cow, -30);
					}
				}
			}

			long left = cows.stream().filter(Cow::isAlive).count();
			HeatGameTest.log("of 8 wild cows %d are left after winter", left);
			HeatGameTest.check(helper, left == 4, "winter leaves " + left);

			long year = CalendarMath.yearTicks(config.calendar);
			long early = year + CalendarMath.ticksOf(Season.SPRING, config.mobs.herdBirthDay - 1, config.calendar);
			HerdService.look(level, early);
			HeatGameTest.check(helper, herd(helper) == 4, "calves before the ninth day of spring");

			for (long tick = year + CalendarMath.ticksOf(Season.SPRING, config.mobs.herdBirthDay, config.calendar);
				tick < year + CalendarMath.ticksOf(Season.SUMMER, 1, config.calendar); tick += 600) {
				HerdService.look(level, tick);
			}

			int grown = herd(helper);
			HeatGameTest.log("by the end of spring the herd is %d", grown);
			HeatGameTest.check(helper, grown >= 8 && grown <= 9, "the herd is " + grown);
		} finally {
			discard(helper);
			SeasonService.setTicks(level.getServer(), was);
		}

		helper.succeed();
	}

	@GameTest(skyAccess = true, padding = 8, maxTicks = 2600)
	public void villagersStandByTheirFireUnhurt(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		YearwheelConfig config = Yearwheel.config();
		long winter = CalendarMath.ticksOf(Season.WINTER, 6, config.calendar);
		BlockPos bell = new BlockPos(8, 2, 8);

		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 16, 1, 16)) {
			helper.setBlock(pos, Blocks.DIRT);
		}

		helper.setBlock(bell, Blocks.BELL);
		BlockPos where = helper.absolutePos(bell);
		VillageService.update(level, where, winter, -6);
		BlockPos fire = fire(helper);
		HeatGameTest.check(helper, fire != null, "no campfire by the bell");
		HeatGameTest.check(helper, fire.distManhattan(bell) <= 12 && fire.distManhattan(bell) >= 2, "the fire is at " + fire);
		List<Villager> villagers = new ArrayList<>();

		for (int i = 0; i < 4; i++) {
			villagers.add(helper.spawn(EntityTypes.VILLAGER, fire.offset(i == 0 ? 0 : i - 1, 1, i == 0 ? 0 : 2)));
		}

		helper.runAfterDelay(2400, () -> {
			for (Villager villager : villagers) {
				HeatGameTest.check(helper, villager.getHealth() == villager.getMaxHealth(), "a villager was hurt: " + villager.getHealth());
				HeatGameTest.check(helper, villager.isAlive(), "a villager died");
			}

			VillageService.update(level, where, winter, 4);
			HeatGameTest.check(helper, fire(helper) == null, "the fire burns on in the thaw");
			VillageService.update(level, where, winter, -6);
			BlockPos again = fire(helper);
			HeatGameTest.check(helper, again != null, "no campfire in the next frost");
			helper.setBlock(again, Blocks.AIR);
			VillageService.update(level, where, winter, -6);
			VillageService.update(level, where, winter, -6);
			HeatGameTest.check(helper, fire(helper) == null, "a fire the player took away came back the same winter");
			VillageService.update(level, where, winter + CalendarMath.yearTicks(config.calendar), -6);
			HeatGameTest.check(helper, fire(helper) != null, "no campfire next winter");
			villagers.forEach(Villager::discard);
			helper.succeed();
		});
	}

	@GameTest(skyAccess = true, padding = 8)
	public void coldSlowsYoungAndTurnsSkeletonsIntoStrays(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		ServerLevel level = helper.getLevel();
		long was = SeasonService.ticks(level.getServer());
		float rain = level.getRainLevel(1);
		float thunder = level.getThunderLevel(1);
		SeasonService.setTicks(level.getServer(), CalendarMath.ticksOf(Season.WINTER, 6, Yearwheel.config().calendar));

		try {
			Cow calf = cow(helper, new BlockPos(2, 2, 2));
			calf.setBaby(true);
			AnimalService.step(level, calf, 0, 20);
			HeatGameTest.check(helper, calf.getAge() == -24010, "a cold calf grew to " + calf.getAge());
			HeatGameTest.check(helper, !cow(helper, new BlockPos(5, 2, 5)).canFallInLove(), "a cold cow wants calves");

			level.setRainLevel(1);
			level.setThunderLevel(1);
			var skeleton = helper.spawn(EntityTypes.SKELETON, new BlockPos(3, 2, 3));
			HeatGameTest.check(helper, Monsters.blizzard(level, skeleton.blockPosition()), "no blizzard");

			for (int i = 0; i < 40 && skeleton.isAlive(); i++) {
				Monsters.step(level, skeleton, 20);
			}

			HeatGameTest.check(helper, !skeleton.isAlive(), "the skeleton did not change");
			HeatGameTest.check(helper, !helper.getEntities(EntityTypes.STRAY).isEmpty(), "no stray");
		} finally {
			level.setRainLevel(rain);
			level.setThunderLevel(thunder);
			discard(helper);
			SeasonService.setTicks(level.getServer(), was);
		}

		helper.succeed();
	}

	/** A blizzard that catches a crowd: every change adds a monster to the world and takes one away. */
	@GameTest(skyAccess = true, padding = 8)
	public void aCrowdOfSkeletonsTurnsInOneBlizzard(GameTestHelper helper) {
		helper.setBiome(Biomes.PLAINS);
		List<Skeleton> skeletons = new ArrayList<>();

		for (int i = 0; i < 300; i++) {
			Skeleton skeleton = helper.spawn(EntityTypes.SKELETON, new BlockPos(3, 3, 3));
			skeleton.setAttached(AnimalState.TYPE, AnimalState.NONE.cold(20 * 60, 0));
			skeletons.add(skeleton);
		}

		HomeGameTest.inABlizzard(helper, () -> {
			for (int now = 0; now < AnimalService.STEP_TICKS; now++) {
				AnimalService.tick(helper.getLevel(), now);
			}
		});
		long left = skeletons.stream().filter(Skeleton::isAlive).count();
		discard(helper);
		HeatGameTest.check(helper, left == 0, left + " skeletons of 300 did not turn");
		helper.succeed();
	}

	/** A second of a cow at a temperature. */
	private static void step(ServerLevel level, Cow cow, double temperature) {
		AnimalService.step(level, cow, temperature, 20);
	}

	private static Cow cow(GameTestHelper helper, BlockPos pos) {
		Cow cow = helper.spawn(EntityTypes.COW, pos);
		cow.setNoAi(true);
		cow.removeAttached(AnimalState.TYPE);
		return cow;
	}

	private static int herd(GameTestHelper helper) {
		return (int) helper.getEntities(EntityTypes.COW).stream().filter(Animal::isAlive).count();
	}

	private static BlockPos fire(GameTestHelper helper) {
		for (BlockPos pos : BlockPos.betweenClosed(0, 1, 0, 16, 5, 16)) {
			BlockState state = helper.getBlockState(pos);

			if (state.is(Blocks.CAMPFIRE)) {
				return pos.immutable();
			}
		}

		return null;
	}

	private static void discard(GameTestHelper helper) {
		helper.getEntities(EntityTypes.COW).forEach(Animal::discard);
		helper.getEntities(EntityTypes.STRAY).forEach(stray -> stray.discard());
		helper.getEntities(EntityTypes.SKELETON).forEach(skeleton -> skeleton.discard());
	}
}
