package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.Temperatures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.chicken.ChickenVariants;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.CowVariants;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.pig.PigVariants;
import net.minecraft.world.entity.animal.sheep.Sheep;

/** Which animals the climate concerns, and how much each of them stands. */
public final class Animals {
	/** Farm animals: they freeze to death. */
	public static final TagKey<EntityType<?>> FREEZES = tag("freezes");
	/** Animals that only get weak, unless the config says otherwise. */
	public static final TagKey<EntityType<?>> PETS = tag("pets");
	public static final TagKey<EntityType<?>> THICK_COAT = tag("thick_coat");
	public static final TagKey<EntityType<?>> HEAT_PROOF = tag("heat_proof");

	private Animals() {
	}

	private static TagKey<EntityType<?>> tag(String name) {
		return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, name));
	}

	public static boolean feels(Animal animal) {
		return animal.is(FREEZES) || animal.is(PETS);
	}

	public static boolean pet(Animal animal) {
		return animal.is(PETS) || animal instanceof AbstractHorse
			|| animal instanceof TamableAnimal tamable && tamable.isTame();
	}

	/** The temperature the animal is in, with the warmth of others pressing against it. */
	public static double temperature(Animal animal) {
		ServerLevel level = (ServerLevel) animal.level();
		BlockPos pos = BlockPos.containing(animal.getX(), animal.getY() + animal.getBbHeight() * 0.6, animal.getZ());
		double huddle = level.getEntitiesOfClass(Animal.class, animal.getBoundingBox().inflate(1, 0.5, 1),
			other -> other != animal && other.isAlive() && feels(other)).isEmpty() ? 0 : Yearwheel.config().mobs.huddle;
		return Temperatures.at(level, pos) + huddle;
	}

	public static double coldBelow(Animal animal) {
		YearwheelConfig.Mobs config = Yearwheel.config().mobs;
		double below = hardy(animal) ? config.hardyColdBelow : config.coldBelow;

		if (animal instanceof Sheep sheep && !sheep.isSheared()) {
			below -= config.woolDegrees;
		}

		if (fattened(animal)) {
			below -= config.fattenedDegrees;
		}

		return below;
	}

	public static double hotAbove(Animal animal) {
		if (animal.is(HEAT_PROOF)) {
			return Double.POSITIVE_INFINITY;
		}

		ServerLevel level = (ServerLevel) animal.level();
		BlockPos pos = animal.blockPosition();
		boolean relief = !level.canSeeSky(pos) || animal.isInWater() || water(level, pos);
		return relief ? Double.POSITIVE_INFINITY : Yearwheel.config().mobs.hotAbove;
	}

	/** Water right next to a place is enough to cool off. */
	public static boolean water(ServerLevel level, BlockPos pos) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos next = pos.relative(side);

			if (level.getFluidState(next).is(FluidTags.WATER) || level.getFluidState(next.below()).is(FluidTags.WATER)) {
				return true;
			}
		}

		return false;
	}

	private static boolean hardy(Animal animal) {
		return animal.is(THICK_COAT)
			|| animal instanceof Cow cow && cow.getVariant().is(CowVariants.COLD)
			|| animal instanceof Pig pig && pig.getVariant().is(PigVariants.COLD)
			|| animal instanceof Chicken chicken && chicken.getVariant().is(ChickenVariants.COLD);
	}

	/** Fed well enough in autumn: holds until spring comes. */
	public static boolean fattened(Animal animal) {
		ServerLevel level = (ServerLevel) animal.level();
		long ticks = SeasonService.ticks(level.getServer());
		YearwheelConfig config = Yearwheel.config();
		Season season = CalendarMath.season(ticks, config.calendar);
		return (season == Season.AUTUMN || season == Season.WINTER)
			&& animal.getAttachedOrElse(AnimalState.TYPE, AnimalState.NONE).mealsIn(CalendarMath.year(ticks, config.calendar)) >= config.mobs.fatteningMeals;
	}

	public static AnimalState state(Animal animal) {
		return animal.getAttachedOrElse(AnimalState.TYPE, AnimalState.NONE);
	}

	/** Below this temperature animals do not breed, grow or lay much. */
	public static boolean cold(Animal animal) {
		return Yearwheel.config().mobs.enabled && animal.level() instanceof ServerLevel && feels(animal)
			&& temperature(animal) < Yearwheel.config().mobs.idleBelow;
	}

	/** Whether the heat has had the time to form, so nobody freezes in a barn that is only being computed. */
	public static boolean known(ServerLevel level, BlockPos pos) {
		return HeatField.settled(level, pos);
	}
}
