package dev.yearwheel.heat;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.mobs.Animals;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ChunkPos;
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
		/** By section. Walls do not matter to it. */
		final Long2ObjectOpenHashMap<List<Animal>> animals = new Long2ObjectOpenHashMap<>();
		/** By column, see {@link OpenSky#below}. */
		final Long2IntOpenHashMap skies = new Long2IntOpenHashMap();
		final OpenSky sky;
		long since;

		Known(ServerLevel level) {
			this.sky = new OpenSky(level);
			this.skies.defaultReturnValue(Integer.MIN_VALUE);
		}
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
			known.skies.clear();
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
		double warmth = animalWarmth(level, pos);

		if (weather == 0 && !bodies) {
			return warmth;
		}

		Place place = place(level, pos);
		return warmth - weather * place.shade + (bodies ? bodyWarmth(level, place) : 0);
	}

	/**
	 * The same for every cell of a box at once, in the order x, then z, then y. Asked one by one, every block of a cave would
	 * look for the way out on its own.
	 */
	public static double[] warmth(ServerLevel level, BlockPos corner, int width, int height) {
		double[] result = new double[width * width * height];

		if (level.dimension() == net.minecraft.world.level.Level.NETHER || level.dimension() == net.minecraft.world.level.Level.END) {
			return result;
		}

		double[] shade = level.getRainLevel(1) > 0 ? shade(level, corner, width, height) : null;
		LongOpenHashSet rooms = Yearwheel.config().heat.bodyHeat > 0 ? rooms(level, corner, width, height) : new LongOpenHashSet();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int i = 0; i < result.length; i++) {
			pos.set(corner.getX() + i % width, corner.getY() + i / (width * width), corner.getZ() + i / width % width);
			double warmth = animalWarmth(level, pos);

			if (shade != null && shade[i] > 0) {
				warmth -= WorldClimate.ambient(level, pos, SidedSeason.ticks(level), Yearwheel.config()).feltWeather() * shade[i];
			}

			if (rooms.contains(pos.asLong()) && near(level, pos)) {
				warmth += bodyWarmth(level, place(level, pos));
			}

			result[i] = warmth;
		}

		return result;
	}

	private static double bodyWarmth(ServerLevel level, Place place) {
		if (place.cells == null || place.loss <= 0) {
			return 0;
		}

		int inside = 0;

		for (ServerPlayer player : level.players()) {
			if (warm(player) && (place.cells.contains(BlockPos.asLong(player.getBlockX(), player.getBlockY(), player.getBlockZ()))
				|| place.cells.contains(BlockPos.containing(player.getEyePosition()).asLong()))) {
				inside++;
			}
		}

		return Math.min(Yearwheel.config().heat.bodyHeatMost, inside * Yearwheel.config().heat.bodyHeat / place.loss);
	}

	/** The closed places players near a box are in: from one end of such a place to the other it is twice {@code windReach} at most. */
	private static LongOpenHashSet rooms(ServerLevel level, BlockPos corner, int width, int height) {
		int reach = Yearwheel.config().heat.windReach;
		LongOpenHashSet rooms = new LongOpenHashSet();
		AABB box = new AABB(corner).expandTowards(width - 1, height - 1, width - 1).inflate(reach + 3);

		for (ServerPlayer player : level.players()) {
			if (warm(player) && box.contains(player.position())) {
				for (BlockPos start : List.of(player.blockPosition(), BlockPos.containing(player.getEyePosition()))) {
					if (!rooms.contains(start.asLong())) {
						LongOpenHashSet room = room(level, start, 2 * reach);

						// It counts as closed when all of it is near enough to its middle. That answer then holds for every corner.
						if (!room.isEmpty() && place(level, BlockPos.of(middle(room))).cells != null) {
							rooms.addAll(room);
						}
					}
				}
			}
		}

		return rooms;
	}

	/** The block of a room that is nearest to the block farthest from it. */
	private static long middle(LongOpenHashSet room) {
		int[] most = new int[8];
		java.util.Arrays.fill(most, Integer.MIN_VALUE);

		for (long cell : room) {
			for (int corner = 0; corner < 8; corner++) {
				most[corner] = Math.max(most[corner], towards(cell, corner));
			}
		}

		long middle = room.iterator().nextLong();
		int least = Integer.MAX_VALUE;

		for (long cell : room) {
			int farthest = 0;

			for (int corner = 0; corner < 8; corner++) {
				farthest = Math.max(farthest, most[corner] - towards(cell, corner));
			}

			if (farthest < least) {
				least = farthest;
				middle = cell;
			}
		}

		return middle;
	}

	private static int towards(long cell, int corner) {
		return ((corner & 1) == 0 ? BlockPos.getX(cell) : -BlockPos.getX(cell)) + ((corner & 2) == 0 ? BlockPos.getY(cell) : -BlockPos.getY(cell))
			+ ((corner & 4) == 0 ? BlockPos.getZ(cell) : -BlockPos.getZ(cell));
	}

	/** All the air a place hangs together with, nothing if it is open or goes on for longer. */
	private static LongOpenHashSet room(ServerLevel level, BlockPos start, int reach) {
		LongOpenHashSet seen = new LongOpenHashSet();

		if (!HeatMaterial.isAir(material(level, start)) || open(level, start)) {
			return seen;
		}

		LongArrayFIFOQueue now = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		seen.add(start.asLong());
		now.enqueue(start.asLong());

		for (int way = 0; !now.isEmpty(); way++) {
			if (way > reach) {
				return new LongOpenHashSet();
			}

			for (int left = now.size(); left > 0; left--) {
				long at = now.dequeueLong();

				for (Direction side : Direction.values()) {
					long next = BlockPos.offset(at, side);

					if (seen.contains(next) || !HeatMaterial.isAir(material(level, cursor.set(next)))) {
						continue;
					}

					if (open(level, cursor)) {
						return new LongOpenHashSet();
					}

					seen.add(next);
					now.enqueue(next);
				}
			}
		}

		return seen;
	}

	/** {@link #shade(ServerLevel, BlockPos)} for a box: the way is followed from all the open air at once. */
	private static double[] shade(ServerLevel level, BlockPos corner, int width, int height) {
		int reach = Yearwheel.config().heat.windReach;
		int side = width + 2 * reach;
		int tall = height + 2 * reach;
		boolean[] air = new boolean[side * side * tall];
		byte[] steps = new byte[air.length];
		int[] queue = new int[air.length];
		int end = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int i = 0; i < air.length; i++) {
			cursor.set(corner.getX() - reach + i % side, corner.getY() - reach + i / (side * side), corner.getZ() - reach + i / side % side);
			air[i] = HeatMaterial.isAir(material(level, cursor));

			if (air[i] && open(level, cursor)) {
				steps[i] = 1;
				queue[end++] = i;
			}
		}

		// Counted from 1, so that 0 stays for what the open air does not reach.
		for (int at = 0; at < end && steps[queue[at]] <= reach; at++) {
			int i = queue[at];
			int x = i % side;
			int z = i / side % side;
			int y = i / (side * side);
			int[] next = {x > 0 ? i - 1 : -1, x + 1 < side ? i + 1 : -1, z > 0 ? i - side : -1, z + 1 < side ? i + side : -1,
				y > 0 ? i - side * side : -1, y + 1 < tall ? i + side * side : -1};

			for (int to : next) {
				if (to >= 0 && air[to] && steps[to] == 0) {
					steps[to] = (byte) (steps[i] + 1);
					queue[end++] = to;
				}
			}
		}

		double[] result = new double[width * width * height];

		for (int i = 0; i < result.length; i++) {
			int inside = i % width + reach + (i / width % width + reach) * side + (i / (width * width) + reach) * side * side;
			result[i] = !air[inside] || steps[inside] == 1 ? 0 : steps[inside] == 0 ? 1 : (steps[inside] - 2.0) / reach;
		}

		return result;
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

	/**
	 * Every animal shut in with the air warms it, whatever the walls. A barn may be larger than the way the wind gets, so
	 * it is followed through to its walls on its own.
	 */
	private static double animalWarmth(ServerLevel level, BlockPos pos) {
		YearwheelConfig.Mobs config = Yearwheel.config().mobs;

		// Out in the open there is nothing to keep their warmth.
		if (!config.enabled || config.animalHeat <= 0 || open(level, pos)) {
			return 0;
		}

		List<Animal> animals = animalsAround(level, pos);

		if (animals.isEmpty() || !anyWithin(animals, new AABB(pos).inflate(Yearwheel.config().heat.windReach))) {
			return 0;
		}

		LongOpenHashSet barn = barn(level, pos);

		if (barn == null) {
			return 0;
		}

		AABB span = new AABB(pos).inflate(BARN_SPAN);
		double warmth = 0;

		for (Animal animal : animals) {
			if (warmth < config.animalHeatMost && animal.isAlive() && animal.getBoundingBox().intersects(span)
				&& (barn.contains(animal.blockPosition().asLong()) || barn.contains(BlockPos.containing(animal.getEyePosition()).asLong()))) {
				warmth += config.animalHeat;
			}
		}

		return Math.min(config.animalHeatMost, warmth);
	}

	private static boolean anyWithin(List<Animal> animals, AABB box) {
		for (Animal animal : animals) {
			if (animal.isAlive() && animal.getBoundingBox().intersects(box)) {
				return true;
			}
		}

		return false;
	}

	/** Those a place in the same section may be warmed by. Asking the game for every block of a barn would be slow. */
	private static List<Animal> animalsAround(ServerLevel level, BlockPos pos) {
		return known(level).animals.computeIfAbsent(SectionPos.asLong(pos),
			key -> level.getEntitiesOfClass(Animal.class, new AABB(SectionPos.of(key).origin()).expandTowards(15, 15, 15).inflate(BARN_SPAN), Animals::feels));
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
		Known known = KNOWN.computeIfAbsent(level, Known::new);

		if (Math.abs(level.getGameTime() - known.since) >= KEEP_TICKS) {
			known.places.clear();
			known.barns.clear();
			known.animals.clear();
			known.skies.clear();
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

		if (chunk == null || pos.getY() <= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15)) {
			return false;
		}

		// A chimney lets no storm into the room below it.
		Known known = known(level);
		long column = ChunkPos.pack(pos.getX(), pos.getZ());
		int below = known.skies.get(column);

		if (below == Integer.MIN_VALUE) {
			below = known.sky.below(chunk, pos.getX(), pos.getZ());
			known.skies.put(column, below);
		}

		return pos.getY() > below;
	}
}
