package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

/** Skeletons turn into strays and zombies into frostbitten ones in a blizzard, zombies into husks in scorching sun. */
public final class Monsters {
	private Monsters() {
	}

	/** Some ticks of one monster. */
	public static void step(ServerLevel level, Entity entity, int ticks) {
		boolean zombie = entity.getType() == EntityTypes.ZOMBIE;

		if (!zombie && entity.getType() != EntityTypes.SKELETON) {
			return;
		}

		Mob mob = (Mob) entity;
		BlockPos pos = mob.blockPosition();

		if (mob.isNoAi() || !level.canSeeSky(pos.above())) {
			reset(mob);
			return;
		}

		YearwheelConfig.Mobs config = Yearwheel.config().mobs;

		if (zombie && level.isBrightOutside() && !level.isRaining() && Temperatures.at(level, pos) > config.huskAbove) {
			convert(mob, EntityTypes.HUSK);
		} else if (blizzard(level, pos)) {
			AnimalState state = mob.getAttachedOrElse(AnimalState.TYPE, AnimalState.NONE);
			int exposure = state.exposure() + ticks;

			if (exposure >= config.freezeConversionSeconds * 20) {
				if (zombie) {
					convert(mob, EntityTypes.FROSTBITE);
				} else {
					convert(mob, EntityTypes.STRAY);
				}
			} else {
				mob.setAttached(AnimalState.TYPE, state.cold(exposure, 0));
			}
		} else {
			reset(mob);
		}
	}

	private static void reset(Mob mob) {
		if (mob.hasAttached(AnimalState.TYPE)) {
			mob.removeAttached(AnimalState.TYPE);
		}
	}

	/** A storm in freezing air. */
	public static boolean blizzard(ServerLevel level, BlockPos pos) {
		if (level.getThunderLevel(1) < 0.9F || !level.isRaining()) {
			return false;
		}

		ClimateModel.Temperature air = WorldClimate.ambient(level, pos, SeasonService.ticks(level.getServer()), Yearwheel.config());
		return air.weather() <= Yearwheel.config().climate.blizzard * 0.9;
	}

	private static <T extends Mob> void convert(Mob mob, EntityType<T> to) {
		mob.convertTo(to, ConversionParams.single(mob, true, true), converted -> converted.removeAttached(AnimalState.TYPE));
	}
}
