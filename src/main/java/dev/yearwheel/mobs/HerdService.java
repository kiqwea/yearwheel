package dev.yearwheel.mobs;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.NatureService;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;

/** Keeps wild herds alive: winter takes at most half of them and spring brings them back. */
public final class HerdService {
	private static final int LOOK_TICKS = 200;

	private HerdService() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % LOOK_TICKS == 0 && Yearwheel.config().mobs.enabled && NatureService.active(level)) {
				look(level, SeasonService.ticks(level.getServer()));
			}
		});
	}

	private static HerdData data(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(HerdData.TYPE);
	}

	private static String key(Animal animal) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()) + "|" + (animal.chunkPosition().x() >> 2) + "|" + (animal.chunkPosition().z() >> 2);
	}

	private static boolean wild(Entity entity) {
		return entity instanceof Animal animal && animal.isAlive() && animal.is(Animals.FREEZES) && !Animals.pet(animal)
			&& !Animals.state(animal).home() && !animal.hasCustomName() && !animal.isLeashed();
	}

	private static Map<String, List<Animal>> herds(ServerLevel level) {
		Map<String, List<Animal>> herds = new HashMap<>();

		for (Entity entity : level.getAllEntities()) {
			if (wild(entity)) {
				herds.computeIfAbsent(key((Animal) entity), key -> new ArrayList<>()).add((Animal) entity);
			}
		}

		return herds;
	}

	private static long adults(List<Animal> herd) {
		return herd.stream().filter(animal -> !animal.isBaby()).count();
	}

	/** The winter of a herd: the year index of its numbers is that of the autumn before. */
	private static HerdData.Herd winter(HerdData data, String key, long year, int adults) {
		HerdData.Herd herd = data.herds.get(key);

		if (herd == null || herd.year() != year) {
			herd = new HerdData.Herd(year, adults, 0, 0);
		} else if (adults + herd.deaths() > herd.size()) {
			// More of the region has loaded since the first look.
			herd = new HerdData.Herd(year, adults + herd.deaths(), herd.deaths(), herd.born());
		} else {
			return herd;
		}

		data.herds.put(key, herd);
		data.setDirty();
		return herd;
	}

	/** Whether the cold may take this wild animal; if so it is counted. */
	public static boolean mayDie(ServerLevel level, Animal animal) {
		YearwheelConfig config = Yearwheel.config();
		String key = key(animal);
		List<Animal> herd = herds(level).getOrDefault(key, List.of(animal));
		int adults = (int) adults(herd);
		HerdData data = data(level);
		HerdData.Herd numbers = winter(data, key, CalendarMath.year(SeasonService.ticks(level.getServer()), config.calendar), adults);

		if (animal.isBaby()) {
			return adults >= config.mobs.herdFewest;
		}

		if (adults <= config.mobs.herdFewest || numbers.deaths() + 1 > Math.floor(numbers.size() * config.mobs.herdLosses)) {
			return false;
		}

		data.herds.put(key, new HerdData.Herd(numbers.year(), numbers.size(), numbers.deaths() + 1, numbers.born()));
		data.setDirty();
		return true;
	}

	/** Counts the herds in winter and lets those that lost members grow back in spring and summer. */
	public static void look(ServerLevel level, long ticks) {
		YearwheelConfig config = Yearwheel.config();
		Season season = CalendarMath.season(ticks, config.calendar);
		long year = CalendarMath.year(ticks, config.calendar);
		HerdData data = data(level);

		// Herds of earlier years have nothing to grow back from: the list would get longer with every winter and journey.
		if (data.herds.values().removeIf(herd -> herd.year() < year - 1)) {
			data.setDirty();
		}

		if (season == Season.WINTER) {
			herds(level).forEach((key, herd) -> winter(data, key, year, (int) adults(herd)));
			return;
		}

		if (season == Season.AUTUMN || season == Season.SPRING && CalendarMath.day(ticks, config.calendar) < config.mobs.herdBirthDay) {
			return;
		}

		herds(level).forEach((key, herd) -> {
			HerdData.Herd numbers = data.herds.get(key);

			if (numbers == null || numbers.year() != year - 1 || numbers.deaths() == 0
				|| Math.abs(ticks - numbers.born()) < config.mobs.herdBirthDays * CalendarMath.DAY_TICKS) {
				return;
			}

			int missing = (int) Math.round(numbers.size() * (1 + config.mobs.herdSurplus)) - herd.size();
			List<Animal> parents = herd.stream().filter(animal -> !animal.isBaby()).toList();

			for (int pair = 0; pair < Math.min(missing, parents.size() / 2); pair++) {
				birth(level, parents.get(pair * 2), parents.get(pair * 2 + 1));
			}

			data.herds.put(key, new HerdData.Herd(numbers.year(), numbers.size(), numbers.deaths(), ticks));
			data.setDirty();
		});
	}

	private static void birth(ServerLevel level, Animal parent, Animal partner) {
		AgeableMob child = parent.getBreedOffspring(level, partner);

		if (child != null) {
			child.setBaby(true);
			child.snapTo(parent.getX(), parent.getY(), parent.getZ(), 0, 0);
			level.addFreshEntityWithPassengers(child);
		}
	}
}
