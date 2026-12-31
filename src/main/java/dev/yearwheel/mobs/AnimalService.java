package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyService;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.mixin.MobAccessor;
import dev.yearwheel.nature.NatureService;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

/** Animals near players: cold and heat hurt them, and the cold slows their young and their eggs. */
public final class AnimalService {
	public static final int STEP_TICKS = 20;

	private AnimalService() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> tick(level, level.getGameTime()));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Animal animal && Animals.feels(animal)) {
				GoalSelector goals = ((MobAccessor) animal).yearwheel$goalSelector();

				// The same animal comes by again when its chunk is needed once more before it was put away.
				if (goals.getAvailableGoals().stream().noneMatch(goal -> goal.getGoal() instanceof SeekComfortGoal)) {
					goals.addGoal(5, new SeekComfortGoal(animal));
				}
			}
		});
		// Frozen animals give half of what they would.
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
			var source = context.getOptional(LootContextParams.DAMAGE_SOURCE);

			if (entity instanceof Animal && source != null && source.is(BodyService.COLD)) {
				drops.forEach(stack -> stack.setCount(stack.getCount() / 2 + (context.getRandom().nextBoolean() ? stack.getCount() % 2 : 0)));
				drops.removeIf(ItemStack::isEmpty);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(VillageService::allowDamage);
	}

	/** One tick for those whose turn it is. */
	public static void tick(ServerLevel level, long now) {
		if (!Yearwheel.config().mobs.enabled || !NatureService.active(level)) {
			return;
		}


		List<Entity> turn = new ArrayList<>();

		// A step may turn a monster into another or drop something, and the game's own list must not change while it is read.
		for (Entity entity : level.getAllEntities()) {
			if ((now + entity.getId()) % STEP_TICKS == 0 && (entity instanceof Animal || entity instanceof Monster)) {
				turn.add(entity);
			}
		}

		for (Entity entity : turn) {
			if (!entity.isAlive()) {
				continue;
			}

			if (entity instanceof Animal animal && Animals.feels(animal)) {
				if (Animals.known(level, animal.blockPosition()) && near(level, animal)) {
					step(level, animal, Animals.temperature(animal), STEP_TICKS);
				}
			} else {
				Monsters.step(level, entity, STEP_TICKS);
			}
		}
	}

	/** Only where the heat field is computed: far away and in unloaded chunks nobody dies. */
	private static boolean near(ServerLevel level, Animal animal) {
		int reach = Yearwheel.config().heat.radiusChunks;

		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && Math.abs(player.chunkPosition().x() - animal.chunkPosition().x()) <= reach
				&& Math.abs(player.chunkPosition().z() - animal.chunkPosition().z()) <= reach) {
				return true;
			}
		}

		return false;
	}

	/** Some ticks of one animal at a temperature. */
	public static void step(ServerLevel level, Animal animal, double temperature, int ticks) {
		YearwheelConfig.Mobs config = Yearwheel.config().mobs;
		AnimalState state = Animals.state(animal);

		if ((animal.hasCustomName() || animal.isLeashed()) && !state.home()) {
			state = state.atHome();
		}

		double coldBelow = Animals.coldBelow(animal);
		double hotAbove = Animals.hotAbove(animal);
		FrostRules.Step result = FrostRules.step(state.exposure(), state.lost(), temperature, coldBelow, hotAbove, ticks, animal.getMaxHealth(), config);
		double lost = result.lost();

		if (result.heal() > 0) {
			animal.heal((float) result.heal());
		}

		if (result.damage() > 0) {
			lost -= result.damage() - hurt(level, animal, state.home(), result.damage(), temperature < coldBelow);
		}

		AnimalState next = state.cold(result.exposure(), lost);

		if (!next.equals(AnimalState.NONE) || animal.hasAttached(AnimalState.TYPE)) {
			animal.setAttached(AnimalState.TYPE, next);
		}

		if (temperature < coldBelow) {
			shiver(level, animal);
		}

		if (temperature < config.idleBelow) {
			idle(animal, ticks);
		}
	}

	/** Returns the health that was really taken: pets and the last of a herd keep some. */
	private static double hurt(ServerLevel level, Animal animal, boolean home, double damage, boolean cold) {
		YearwheelConfig.Mobs config = Yearwheel.config().mobs;
		float health = animal.getHealth();
		float floor = 0;

		if (Animals.pet(animal)) {
			floor = config.petsCanFreeze ? 0 : (float) (config.petFloor * animal.getMaxHealth());
		} else if (!home && health <= damage && !HerdService.mayDie(level, animal)) {
			floor = 1;
		}

		float taken = (float) Math.min(damage, health - floor);

		if (taken <= 0) {
			return 0;
		}

		// The game may refuse the damage, right after another hit for one.
		animal.hurtServer(level, level.damageSources().source(cold ? BodyService.COLD : BodyService.HEAT), taken);
		return health - Math.max(0, animal.getHealth());
	}

	private static void shiver(ServerLevel level, Animal animal) {
		level.sendParticles(ParticleTypes.SNOWFLAKE, animal.getX(), animal.getY() + animal.getBbHeight() * 0.8, animal.getZ(), 8, 0.35, 0.25, 0.35, 0.01);

		if (animal.getRandom().nextInt(8) == 0) {
			animal.playSound(SoundEvents.PLAYER_HURT_FREEZE, 0.25F, 1.6F);
		}
	}

	/** In the cold babies grow half as fast and hens lay rarely. */
	private static void idle(Animal animal, int ticks) {
		if (animal.isBaby()) {
			animal.setAge(animal.getAge() - ticks / 2);
		}

		if (animal instanceof Chicken chicken && !chicken.isBaby()) {
			chicken.eggTime += (int) Math.round(ticks * (1 - 1 / Yearwheel.config().mobs.eggSlow));
		}
	}

	/** An autumn meal for winter. Returns false if the animal does not need one. */
	public static boolean fatten(Animal animal, Player player) {
		ServerLevel level = (ServerLevel) animal.level();
		long ticks = SeasonService.ticks(level.getServer());
		YearwheelConfig config = Yearwheel.config();

		if (!config.mobs.enabled || !Animals.feels(animal) || animal.isBaby() || CalendarMath.season(ticks, config.calendar) != Season.AUTUMN) {
			return false;
		}

		long year = CalendarMath.year(ticks, config.calendar);

		if (Animals.state(animal).mealsIn(year) >= config.mobs.fatteningMeals) {
			return false;
		}

		animal.setAttached(AnimalState.TYPE, Animals.state(animal).fed(year));
		level.sendParticles(ParticleTypes.HAPPY_VILLAGER, animal.getX(), animal.getY() + animal.getBbHeight(), animal.getZ(), 6, 0.4, 0.3, 0.4, 0);
		return true;
	}

	/** Fed, bred or born from such parents. */
	public static void tame(Animal animal) {
		if (animal.level() instanceof ServerLevel && Animals.feels(animal) && !Animals.state(animal).home()) {
			animal.setAttached(AnimalState.TYPE, Animals.state(animal).atHome());
		}
	}

	/** Spring: half the pause between litters and sometimes twins. */
	public static void afterBreeding(ServerLevel level, Animal parent, Animal partner, AgeableMob child) {
		YearwheelConfig config = Yearwheel.config();
		tame(parent);
		tame(partner);

		if (child instanceof Animal young) {
			tame(young);
		}

		if (!config.mobs.enabled || CalendarMath.season(SeasonService.ticks(level.getServer()), config.calendar) != Season.SPRING) {
			return;
		}

		int pause = (int) Math.round(parent.getAge() * config.mobs.springPause);
		parent.setAge(pause);
		partner.setAge(pause);

		if (child != null && parent.getRandom().nextDouble() < config.mobs.springTwins) {
			AgeableMob twin = parent.getBreedOffspring(level, partner);

			if (twin instanceof Animal young) {
				young.setBaby(true);
				young.snapTo(parent.getX(), parent.getY(), parent.getZ(), 0, 0);
				tame(young);
				level.addFreshEntityWithPassengers(young);
			}
		}
	}
}
