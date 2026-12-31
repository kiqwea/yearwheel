package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.NatureService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** A campfire at the bell for the cold days, villagers around it, and indoors when it is too hot or dark. */
public final class VillageService {
	private static final int FIRE_TICKS = 600;
	private static final int WALK_TICKS = 100;
	private static final int BELL_REACH = 96;
	private static final int FIRE_REACH = 6;
	private static final int CLEAR = 3;

	private VillageService() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (!Yearwheel.config().mobs.enabled || !NatureService.active(level)) {
				return;
			}

			if (level.getGameTime() % FIRE_TICKS == 0) {
				long ticks = SeasonService.ticks(level.getServer());

				for (BlockPos bell : bellsAndFires(level)) {
					update(level, bell, ticks, WorldClimate.dailyMean(level, bell.above(), ticks, Yearwheel.config()));
				}
			}

			if (level.getGameTime() % WALK_TICKS == 0) {
				gather(level);
			}
		});
	}

	/** Bells near players, and those with a fire of ours that may have to go. */
	private static List<BlockPos> bells(ServerLevel level) {
		List<BlockPos> bells = new ArrayList<>();

		for (ServerPlayer player : level.players()) {
			level.getPoiManager().findAll(type -> type.is(PoiTypes.MEETING), pos -> true, player.blockPosition(), BELL_REACH, PoiManager.Occupancy.ANY)
				.filter(pos -> !bells.contains(pos) && level.isLoaded(pos))
				.forEach(pos -> bells.add(pos.immutable()));
		}

		return bells;
	}

	/** Also places where a bell has been: the fire at it still has to go in spring. */
	public static List<BlockPos> bellsAndFires(ServerLevel level) {
		List<BlockPos> bells = bells(level);
		data(level).villages.forEach((key, village) -> {
			BlockPos bell = BlockPos.of(Long.parseLong(key));

			if (village.fire() != 0 && !bells.contains(bell) && level.isLoaded(bell)) {
				bells.add(bell);
			}
		});
		return bells;
	}

	private static HerdData data(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(HerdData.TYPE);
	}

	/** Lights or takes away the fire of one bell, by the mean temperature of the day there. */
	public static void update(ServerLevel level, BlockPos bell, long ticks, double mean) {
		YearwheelConfig config = Yearwheel.config();
		HerdData data = data(level);
		String key = Long.toString(bell.asLong());
		HerdData.Village village = data.villages.getOrDefault(key, new HerdData.Village(0, -1));
		long year = CalendarMath.year(ticks, config.calendar);

		if (village.fire() != 0) {
			BlockPos fire = BlockPos.of(village.fire());

			if (!level.isLoaded(fire)) {
				return;
			}

			boolean there = level.getBlockState(fire).is(Blocks.CAMPFIRE);

			if (!there) {
				// Somebody took it: leave the village alone until next year.
				put(data, key, new HerdData.Village(0, year));
			} else if (mean > config.mobs.fireAwayAbove || !config.mobs.villageFires) {
				level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
				put(data, key, new HerdData.Village(0, village.given()));
			}
		} else if (config.mobs.villageFires && mean < config.mobs.fireBelow && village.given() != year) {
			BlockPos spot = spot(level, bell);

			if (spot != null) {
				level.setBlockAndUpdate(spot, Blocks.CAMPFIRE.defaultBlockState());
				put(data, key, new HerdData.Village(spot.asLong(), village.given()));
			}
		}
	}

	private static void put(HerdData data, String key, HerdData.Village village) {
		data.villages.put(key, village);
		data.setDirty();
	}

	/** The nearest free, flat, open place to the bell with nothing that burns around. */
	private static BlockPos spot(ServerLevel level, BlockPos bell) {
		BlockPos best = null;
		double distance = Double.MAX_VALUE;

		for (BlockPos pos : BlockPos.betweenClosed(bell.offset(-FIRE_REACH, -3, -FIRE_REACH), bell.offset(FIRE_REACH, 2, FIRE_REACH))) {
			double away = pos.distSqr(bell);

			if (away < distance && away >= 4 && free(level, pos)) {
				best = pos.immutable();
				distance = away;
			}
		}

		return best;
	}

	private static boolean free(ServerLevel level, BlockPos pos) {
		BlockState at = level.getBlockState(pos);
		BlockState below = level.getBlockState(pos.below());

		if (!(at.isAir() || at.is(Blocks.SNOW)) || !below.isFaceSturdy(level, pos.below(), Direction.UP) || below.ignitedByLava()
			|| below.is(Blocks.FARMLAND) || below.is(Blocks.DIRT_PATH) || !level.getBlockState(pos.above()).isAir() || !level.canSeeSky(pos.above())) {
			return false;
		}

		for (BlockPos near : BlockPos.betweenClosed(pos.offset(-CLEAR, 0, -CLEAR), pos.offset(CLEAR, CLEAR, CLEAR))) {
			BlockState state = level.getBlockState(near);

			if (state.ignitedByLava() && !state.canBeReplaced()) {
				return false;
			}
		}

		return true;
	}

	/** Villagers stand around the fire by day, and go home early from the heat and the winter dusk. */
	private static void gather(ServerLevel level) {
		YearwheelConfig config = Yearwheel.config();
		long ticks = SeasonService.ticks(level.getServer());
		boolean winter = CalendarMath.season(ticks, config.calendar) == Season.WINTER;
		long dayTime = Math.floorMod(level.getOverworldClockTime(), (long) CalendarMath.DAY_TICKS);

		Map<String, HerdData.Village> villages = data(level).villages;
		List<BlockPos> bells = bells(level);
		villages.keySet().stream().map(key -> BlockPos.of(Long.parseLong(key)))
			.filter(bell -> !bells.contains(bell) && level.isLoaded(bell)).forEach(bells::add);

		for (BlockPos bell : bells) {
			HerdData.Village village = villages.get(Long.toString(bell.asLong()));
			BlockPos fire = village == null || village.fire() == 0 ? null : BlockPos.of(village.fire());

			for (Villager villager : level.getEntitiesOfClass(Villager.class, new AABB(bell).inflate(32, 8, 32))) {
				if (!villager.isAlive() || villager.isSleeping() || villager.isTrading() || villager.getRandom().nextBoolean()) {
					continue;
				}

				boolean hot = level.canSeeSky(villager.blockPosition()) && Temperatures.at(level, villager.blockPosition()) > config.mobs.villagersHideAbove;

				if (hot || winter && dayTime > 10000 && dayTime < 13000) {
					villager.getBrain().getMemory(MemoryModuleType.HOME).map(GlobalPos::pos)
						.ifPresent(home -> walk(villager, home, 2));
				} else if (fire != null && level.isBrightOutside()) {
					double angle = villager.getId() * 2.399963;
					BlockPos place = BlockPos.containing(fire.getX() + 0.5 + 2.5 * Math.cos(angle), fire.getY(), fire.getZ() + 0.5 + 2.5 * Math.sin(angle));
					double away = villager.distanceToSqr(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);

					if (away > 4) {
						walk(villager, place, 1);
					}
				}
			}
		}
	}

	private static void walk(Villager villager, BlockPos to, int close) {
		villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, 0.5F, close));
	}

	/** Nobody of a village is hurt by the fire the mod lit for them. */
	public static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof Villager) || !source.is(DamageTypes.CAMPFIRE) || !(entity.level() instanceof ServerLevel level)) {
			return true;
		}

		for (HerdData.Village village : data(level).villages.values()) {
			if (village.fire() != 0 && BlockPos.of(village.fire()).closerThan(entity.blockPosition(), 2)) {
				return false;
			}
		}

		return true;
	}
}
