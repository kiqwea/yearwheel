package dev.yearwheel.heat;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.mobs.Animals;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * What walls do for the air behind them, without any source of heat. Rain and the wind of a blizzard only cool air that
 * is open to the sky, so a closed place does not feel them, and in a small one the warmth of a body stays.
 *
 * <p>Animals shut in warm it too.
 *
 * <p>Both follow from the way the air takes: it is followed from a place until it meets the open sky.
 */
public final class ClosedAir {
	private static final int KEEP_TICKS = 20;
	/** The biggest barn, in cells of air, and how far from a place in it an animal is looked for. */
	private static final int BARN_CELLS = 600;
	private static final int BARN_SPAN = 16;
	private static final Map<ServerLevel, Known> KNOWN = new IdentityHashMap<>();

	/**
	 * @param shade share of the weather that does not get here
	 * @param cells all the air of a closed place, null if it is open or goes on for too long
	 * @param loss  what its walls let through for every degree
	 */
	private record Place(double shade, @Nullable LongOpenHashSet cells, double loss) {
	}

	private static final Place OPEN = new Place(0, null, 0);

	private static final class Known {
		final Long2ObjectOpenHashMap<Place> places = new Long2ObjectOpenHashMap<>();
		final Long2ObjectOpenHashMap<LongOpenHashSet> barns = new Long2ObjectOpenHashMap<>();
		long since;
	}

	private ClosedAir() {
	}

	static void forgetAll() {
		KNOWN.clear();
	}

	/** Walls have changed. */
	static void forget(ServerLevel level) {
		Known known = KNOWN.get(level);

		if (known != null) {
			known.places.clear();
			known.barns.clear();
		}
	}

	/** Degrees a place is warmer than the open air next to it. */
	public static double warmth(ServerLevel level, BlockPos pos) {
		if (level.dimension() == net.minecraft.world.level.Level.NETHER || level.dimension() == net.minecraft.world.level.Level.END) {
			return 0;
		}

		double weather = level.getRainLevel(1) > 0
			? WorldClimate.ambient(level, pos, SidedSeason.ticks(level), Yearwheel.config()).feltWeather() : 0;
		boolean bodies = Yearwheel.config().heat.bodyHeat > 0 && near(level, pos);
		boolean herd = animalsNear(level, pos);

		double warmth = herd ? animalWarmth(level, pos) : 0;

		if (weather == 0 && !bodies) {
			return warmth;
		}

		Place place = place(level, pos);
		warmth -= weather * place.shade;

		if (bodies && place.cells != null && place.loss > 0) {
			int inside = 0;

			for (ServerPlayer player : level.players()) {
				if (warm(player) && (place.cells.contains(BlockPos.asLong(player.getBlockX(), player.getBlockY(), player.getBlockZ()))
					|| place.cells.contains(BlockPos.containing(player.getEyePosition()).asLong()))) {
					inside++;
				}
			}

			warmth += Math.min(Yearwheel.config().heat.bodyHeatMost, inside * Yearwheel.config().heat.bodyHeat / place.loss);
		}

		return warmth;
	}

	/** Share of the weather that walls and the way to the open sky keep off a place, 0 in the open and 1 in a closed room. */
	public static double shade(ServerLevel level, BlockPos pos) {
		return place(level, pos).shade;
	}

	private static boolean near(ServerLevel level, BlockPos pos) {
		int reach = Yearwheel.config().heat.windReach + 2;

		for (ServerPlayer player : level.players()) {
			if (warm(player) && player.blockPosition().closerThan(pos, reach)) {
				return true;
			}
		}

		return false;
	}

	private static boolean animalsNear(ServerLevel level, BlockPos pos) {
		// Out in the open there is nothing to keep their warmth.
		if (!Yearwheel.config().mobs.enabled || Yearwheel.config().mobs.animalHeat <= 0 || open(level, pos)) {
			return false;
		}

		return !level.getEntitiesOfClass(Animal.class, new AABB(pos).inflate(Yearwheel.config().heat.windReach), Animals::feels).isEmpty();
	}

	/**
	 * Every animal shut in with the air warms it, whatever the walls. A barn may be larger than the way the wind gets, so
	 * it is followed through to its walls on its own.
	 */
	private static double animalWarmth(ServerLevel level, BlockPos pos) {
		LongOpenHashSet barn = barn(level, pos);

		if (barn == null) {
			return 0;
		}

		int inside = 0;

		for (Animal animal : level.getEntitiesOfClass(Animal.class, new AABB(pos).inflate(BARN_SPAN), Animals::feels)) {
			if (barn.contains(animal.blockPosition().asLong()) || barn.contains(BlockPos.containing(animal.getEyePosition()).asLong())) {
				inside++;
			}
		}

		return Math.min(Yearwheel.config().mobs.animalHeatMost, inside * Yearwheel.config().mobs.animalHeat);
	}

	/** All the air of the closed place around, or null if it is open or bigger than a barn. */
	private static @Nullable LongOpenHashSet barn(ServerLevel level, BlockPos start) {
		Known known = known(level);

		if (known.barns.containsKey(start.asLong())) {
			return known.barns.get(start.asLong());
		}

		LongOpenHashSet seen = new LongOpenHashSet();
		boolean closed = HeatMaterial.isAir(material(level, start));
		LongArrayFIFOQueue now = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		seen.add(start.asLong());
		now.enqueue(start.asLong());

		while (closed && !now.isEmpty()) {
			long at = now.dequeueLong();

			for (Direction side : Direction.values()) {
				long next = BlockPos.offset(at, side);

				if (seen.contains(next) || !HeatMaterial.isAir(material(level, cursor.set(next)))) {
					continue;
				}

				if (open(level, cursor) || seen.size() >= BARN_CELLS) {
					closed = false;
					break;
				}

				seen.add(next);
				now.enqueue(next);
			}
		}

		LongOpenHashSet barn = closed ? seen : null;

		// Every corner of a room, and every cell seen on the way to the open, gets the same answer.
		for (long cell : seen) {
			known.barns.put(cell, barn);
		}

		return barn;
	}

	private static boolean warm(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator();
	}

	private static Known known(ServerLevel level) {
		Known known = KNOWN.computeIfAbsent(level, key -> new Known());

		if (Math.abs(level.getGameTime() - known.since) >= KEEP_TICKS) {
			known.places.clear();
			known.barns.clear();
			known.since = level.getGameTime();
		}

		return known;
	}

	private static Place place(ServerLevel level, BlockPos pos) {
		Known known = known(level);
		Place place = known.places.get(pos.asLong());

		if (place == null) {
			place = follow(level, pos);
			known.places.put(pos.asLong(), place);

			// Every corner of a closed room is as closed as the others.
			if (place.cells != null) {
				for (long cell : place.cells) {
					known.places.put(cell, place);
				}
			}
		}

		return place;
	}

	private static Place follow(ServerLevel level, BlockPos start) {
		if (!HeatMaterial.isAir(material(level, start)) || open(level, start)) {
			return OPEN;
		}

		int reach = Yearwheel.config().heat.windReach;
		HeatLevel heat = HeatField.of(level);
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayFIFOQueue now = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		double loss = 0;
		seen.add(start.asLong());
		now.enqueue(start.asLong());

		for (int way = 1; way <= reach && !now.isEmpty(); way++) {
			for (int left = now.size(); left > 0; left--) {
				long at = now.dequeueLong();

				for (Direction side : Direction.values()) {
					long next = BlockPos.offset(at, side);

					if (seen.contains(next)) {
						continue;
					}

					byte material = material(level, cursor.set(next));

					if (!HeatMaterial.isAir(material)) {
						loss += heat == null ? 0 : heat.airTo(material);
						continue;
					}

					if (open(level, cursor)) {
						return new Place((way - 1.0) / reach, null, 0);
					}

					seen.add(next);
					now.enqueue(next);
				}
			}
		}

		return now.isEmpty() ? new Place(1, seen, loss) : new Place(1, null, 0);
	}

	/** Where nothing is loaded nobody can look: taken for a wall. */
	private static byte material(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk == null ? HeatMaterial.EARTH : BlockHeat.material(BlockHeat.code(chunk.getBlockState(pos)));
	}

	private static boolean open(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk != null && pos.getY() > chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15);
	}
}
