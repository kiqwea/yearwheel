package dev.yearwheel.nature;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatLevel;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Water that dries in the heat and comes back with the rain. It makes no difference who has put it there. Rain fills
 * hollows in ground that holds water, and gives a lake back what it has lost, never more.
 */
public final class Waters {
	/** Minutes between two visits of one column at random tick speed 1. */
	private static final double VISIT_MINUTES = 48 * 256 / 1200.0;
	/** The part of a day in which it is about as hot as at noon, in ticks of its clock, and the minutes it lasts. */
	private static final int HOT_FROM = 5000;
	private static final int HOT_TO = 11000;
	private static final double HOT_MINUTES = 5;
	private static final int BOIL_REACH = 24;
	private static final int BOIL_TICKS = 20;

	private Waters() {
	}

	private static boolean active(ServerLevel level) {
		return Yearwheel.config().water.enabled && Yearwheel.config().weather.enabled && NatureService.active(level);
	}

	/** What decides how fast water dries: the air above it, the sun on it and the heat of sources in it. */
	public static double surface(Level level, BlockPos water) {
		YearwheelConfig config = SidedSeason.config(level);
		BlockPos above = water.above();
		double air = WorldClimate.openAir(level, above, SidedSeason.ticks(level), config);
		boolean sun = level.isBrightOutside() && !level.isRaining() && level.canSeeSky(above);
		return air + (sun ? config.water.sun : 0) + Math.max(HeatField.offset(level, water), HeatField.offset(level, above));
	}

	/** Share of a block that dries in a minute, before the size of the water counts. */
	public static double loss(Level level, BlockPos water, boolean puddle) {
		Wind wind = Winds.at(level, water);
		return WaterModel.loss(surface(level, water), wind.strength(), puddle, SidedSeason.config(level).water);
	}

	/** Blocks of water at the surface that hang together, counted no further than what never dries, which is also what is taken for granted at the edge of the loaded land. */
	public static int body(Level level, BlockPos start) {
		int most = SidedSeason.config(level).water.lakeBlocks + 1;
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayFIFOQueue next = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		seen.add(start.asLong());
		next.enqueue(start.asLong());

		while (!next.isEmpty() && seen.size() < most) {
			long at = next.dequeueLong();

			for (Direction side : Direction.Plane.HORIZONTAL) {
				long to = BlockPos.offset(at, side);

				if (seen.contains(to)) {
					continue;
				}

				// It goes on where nobody can see it: this may be the bank of a river.
				if (!level.isLoaded(cursor.set(to))) {
					return most;
				}

				if (source(level.getBlockState(cursor))) {
					seen.add(to);
					next.enqueue(to);
				}
			}
		}

		return Math.min(most, seen.size());
	}

	/** Rivers, seas and the like: too much water for one summer. */
	public static boolean endless(Level level, int body) {
		return body > SidedSeason.config(level).water.lakeBlocks;
	}

	private static boolean source(BlockState state) {
		return state.getFluidState().is(FluidTags.WATER) && state.getFluidState().isSource();
	}

	private static double visitMinutes(ServerLevel level) {
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
		return speed <= 0 ? 0 : VISIT_MINUTES / speed;
	}

	/**
	 * One visit to a column.
	 *
	 * @param top the first free cell above ground and water
	 */
	static void visit(ServerLevel level, BlockPos top, boolean rain, RandomSource random, YearwheelConfig config) {
		if (!active(level)) {
			return;
		}

		double minutes = visitMinutes(level);

		if (rain) {
			if (!refill(level, top.getX(), top.getZ(), minutes / config.water.refillMinutes, random)) {
				puddle(level, top, minutes, random, config);
			}

			return;
		}

		BlockPos water = top.below();

		if (SeasonIce.isStillWater(level.getBlockState(water))) {
			dry(level, water, minutes, random, config);
		}
	}

	private static void dry(ServerLevel level, BlockPos water, double minutes, RandomSource random, YearwheelConfig config) {
		LevelChunk chunk = level.getChunkAt(water);
		boolean puddle = ChunkRecords.has(chunk, ChunkRecords.PUDDLES, water);
		double loss = loss(level, water, puddle);

		if (loss <= 0) {
			return;
		}

		int body = body(level, water);

		if (!endless(level, body) && random.nextDouble() < loss * minutes * WaterModel.share(body, banks(level, water), config.water)
			&& !SeasonIce.aboveMagma(level, water, config)) {
			remove(level, chunk, water);
		}
	}

	/** Whether water in a place is what a rain has left. */
	public static boolean isPuddle(ServerLevel level, BlockPos pos) {
		return ChunkRecords.has(level.getChunkAt(pos), ChunkRecords.PUDDLES, pos);
	}

	private static int banks(ServerLevel level, BlockPos water) {
		int banks = 0;

		for (Direction side : Direction.Plane.HORIZONTAL) {
			banks += level.getBlockState(water.relative(side)).getFluidState().is(FluidTags.WATER) ? 0 : 1;
		}

		return banks;
	}

	/** Dries up one block and remembers it, unless it was only a puddle. */
	static void remove(ServerLevel level, LevelChunk chunk, BlockPos water) {
		if (!ChunkRecords.forget(chunk, ChunkRecords.PUDDLES, water)) {
			ChunkRecords.note(chunk, ChunkRecords.DRIED, water);
		}

		ChunkRecords.setWeather(level, water, Blocks.AIR.defaultBlockState());
	}

	/** Gives the lowest dried block of a column back. */
	private static boolean refill(ServerLevel level, int x, int z, double chance, RandomSource random) {
		LevelChunk chunk = level.getChunk(x >> 4, z >> 4);
		int column = (z & 15) << 4 | x & 15;
		int lowest = Integer.MAX_VALUE;

		for (int packed : ChunkRecords.waters(chunk, ChunkRecords.DRIED)) {
			if ((packed & 255) == column) {
				lowest = Math.min(lowest, packed);
			}
		}

		if (lowest == Integer.MAX_VALUE) {
			return false;
		}

		if (random.nextDouble() < chance) {
			fill(level, chunk, ChunkRecords.unpack(lowest, chunk.getPos()));
		}

		return true;
	}

	/** Puts water back where it has dried, if nothing else is there by now. */
	private static void fill(ServerLevel level, LevelChunk chunk, BlockPos pos) {
		// Somebody has built over the dry bed: no water in their cellar, not even when the mod is taken away.
		if (builtOver(chunk, pos)) {
			return;
		}

		ChunkRecords.forget(chunk, ChunkRecords.DRIED, pos);

		// The wind may have covered the bed with sand.
		if (level.getBlockState(pos).getBlock() instanceof SandLayerBlock) {
			SandDrifts.set(level, pos, 0, dev.yearwheel.ModBlocks.BLOWN_SAND);
		}

		BlockState state = level.getBlockState(pos);

		if ((state.isAir() || state.is(Blocks.WATER)) && !level.getBlockState(pos.below()).isAir()) {
			ChunkRecords.setWeather(level, pos, Blocks.WATER.defaultBlockState());
		}
	}

	/** Whether something is in a place or above it. What flows there from the rest of the water does not count. */
	private static boolean builtOver(LevelChunk chunk, BlockPos pos) {
		for (int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15); y >= pos.getY(); y--) {
			BlockState state = chunk.getBlockState(pos.atY(y));

			if (!state.isAir() && !state.is(Blocks.WATER)) {
				return true;
			}
		}

		return false;
	}

	/** Fills the hollow around a cell, if it is small, open to the sky and does not leak. */
	private static void puddle(ServerLevel level, BlockPos start, double minutes, RandomSource random, YearwheelConfig config) {
		if (config.water.puddleBlocks <= 0 || !level.getBlockState(start).isAir() || !holds(level, start.below(), true)) {
			return;
		}

		List<BlockPos> cells = hollow(level, start, config.water.puddleBlocks);

		if (cells.isEmpty() || random.nextDouble() >= minutes / config.water.puddleMinutes / cells.size()) {
			return;
		}

		for (BlockPos cell : cells) {
			ChunkRecords.note(level.getChunkAt(cell), ChunkRecords.PUDDLES, cell);
		}

		for (BlockPos cell : cells) {
			ChunkRecords.setWeather(level, cell, Blocks.WATER.defaultBlockState());
		}
	}

	/** The cells of a hollow one block deep, empty if water would run out of it. Pits and yards behind walls are none. */
	public static List<BlockPos> hollow(ServerLevel level, BlockPos start, int most) {
		List<BlockPos> cells = new ArrayList<>();
		LongOpenHashSet seen = new LongOpenHashSet();
		boolean low = false;
		cells.add(start.immutable());
		seen.add(start.asLong());

		for (int i = 0; i < cells.size(); i++) {
			BlockPos cell = cells.get(i);

			if (level.getHeight(Heightmap.Types.MOTION_BLOCKING, cell.getX(), cell.getZ()) != cell.getY() || !holds(level, cell.below(), true)) {
				return List.of();
			}

			for (Direction side : Direction.Plane.HORIZONTAL) {
				BlockPos next = cell.relative(side);

				if (!level.isLoaded(next)) {
					return List.of();
				}

				if (level.getBlockState(next).isAir()) {
					if (seen.add(next.asLong())) {
						if (cells.size() >= most) {
							return List.of();
						}

						cells.add(next);
					}
				} else if (!holds(level, next, false)) {
					return List.of();
				} else {
					low |= level.getBlockState(next.above()).getCollisionShape(level, next.above()).isEmpty();
				}
			}
		}

		return low ? cells : List.of();
	}

	/** Earth, clay and stone hold water at the bottom of a hollow; its sides may be any whole block that does not leak. */
	private static boolean holds(ServerLevel level, BlockPos pos, boolean bottom) {
		BlockState state = level.getBlockState(pos);
		return state.is(ModTags.HOLDS_WATER) || !bottom && state.isCollisionShapeFullBlock(level, pos)
			&& !state.is(ModTags.LEAKS) && !state.is(BlockTags.LEAVES);
	}

	/**
	 * Whether water must not become a source here by itself. Otherwise what is left of a pond would fill it up again
	 * faster than any sun can dry it.
	 */
	public static boolean staysLow(ServerLevel level, BlockPos pos) {
		if (!active(level)) {
			return false;
		}

		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);

		if (chunk == null) {
			return false;
		}

		return (ChunkRecords.has(chunk, ChunkRecords.DRIED, pos) || loss(level, pos, false) > 0) && !endless(level, body(level, pos));
	}

	/** Water that touches a glowing block boils away, whatever the weather. */
	static void boil(ServerLevel level, YearwheelConfig config) {
		HeatLevel heat = HeatField.of(level);

		if (heat == null || level.getGameTime() % BOIL_TICKS != 0 || config.water.boilSeconds <= 0 || !active(level)) {
			return;
		}

		for (ServerPlayer player : level.players()) {
			boil(level, heat, player.blockPosition(), config);
		}
	}

	/** One second of boiling around a place. */
	public static void boil(ServerLevel level, HeatLevel heat, BlockPos center, YearwheelConfig config) {
		LongOpenHashSet boiling = new LongOpenHashSet();
		heat.glowing(center, BOIL_REACH, (pos, strength) -> {
			for (Direction side : Direction.values()) {
				BlockPos water = pos.relative(side);

				if (SeasonIce.isStillWater(level.getBlockState(water))) {
					boiling.add(water.asLong());
				}
			}
		});

		for (long at : boiling) {
			BlockPos water = BlockPos.of(at);

			if (level.getRandom().nextDouble() < BOIL_TICKS / 20.0 / config.water.boilSeconds && !endless(level, body(level, water))) {
				remove(level, level.getChunkAt(water), water);
			}
		}
	}

	/** What the days since the last visit have done to the water of a chunk. */
	static void catchUp(ServerLevel level, LevelChunk chunk, long from, long ticks, YearwheelConfig config) {
		// Without random ticks nothing dries while somebody is there, so nothing has dried meanwhile either.
		if (!active(level) || visitMinutes(level) == 0) {
			return;
		}

		// Two lands can meet in one chunk, and their weather was not the same.
		Map<Holder<Biome>, Missed> missed = new HashMap<>();
		Function<BlockPos, Missed> at = pos -> missed.computeIfAbsent(level.getBiome(pos), biome -> Missed.of(level, pos, biome, from, ticks, config));
		RandomSource random = level.getRandom();

		for (int packed : List.copyOf(ChunkRecords.waters(chunk, ChunkRecords.PUDDLES))) {
			BlockPos pos = ChunkRecords.unpack(packed, chunk.getPos());

			if (random.nextDouble() < at.apply(pos).puddles && SeasonIce.isStillWater(level.getBlockState(pos))) {
				remove(level, chunk, pos);
			}
		}

		dryMissed(level, chunk, at, random, config);
		int[] filled = new int[256];

		// From the bottom up, in every column as many layers as it has rained for.
		for (int packed : ChunkRecords.waters(chunk, ChunkRecords.DRIED).stream().sorted().toList()) {
			BlockPos pos = ChunkRecords.unpack(packed, chunk.getPos());

			if (filled[packed & 255] + random.nextDouble() < at.apply(pos).rained) {
				fill(level, chunk, pos);
				filled[packed & 255]++;
			} else {
				filled[packed & 255] = 1000;
			}
		}
	}

	/**
	 * What days nobody was near have done to water in one land. Rain fills up what is missing, but a lake cannot be emptier
	 * than dry: the two do not simply cancel out.
	 *
	 * @param dried   layers a block on its own has lost
	 * @param rained  layers the rain has given back since
	 * @param puddles the same as {@code dried} for a puddle
	 */
	private record Missed(double dried, double rained, double puddles) {
		static Missed of(ServerLevel level, BlockPos pos, Holder<Biome> biome, long from, long ticks, YearwheelConfig config) {
			double amplitude = WorldClimate.cachedProfile(biome, config.climate).dailyAmplitude();
			double dried = 0;
			double rained = 0;
			double puddles = 0;

			for (long time = from; time < ticks; time += CalendarMath.DAY_TICKS) {
				double share = Math.min(1, (double) (ticks - time) / CalendarMath.DAY_TICKS);
				double noon = WorldClimate.dailyMean(level, pos, time, config) + amplitude + config.water.sun;
				double hot = HOT_MINUTES * noons(time, Math.min(ticks, time + CalendarMath.DAY_TICKS));
				double loss = WaterModel.loss(noon, 0.3, false, config.water) * hot;
				puddles += WaterModel.loss(noon, 0.3, true, config.water) * hot;

				if (loss > 0) {
					dried += Math.max(0, loss - rained);
					rained = Math.max(0, rained - loss);
				} else if (hot > 0 && WaterModel.loss(noon, 0.3, false, config.water) == 0 && WorldClimate.wet(biome, time, config)) {
					rained += config.water.catchUpPerDay * share;
				}
			}

			return new Missed(dried, rained, puddles);
		}
	}

	/** How many hot middles of a day lie between two moments: none in a night somebody has slept through. */
	public static double noons(long from, long to) {
		return (hotTicks(to) - hotTicks(from)) / (double) (HOT_TO - HOT_FROM);
	}

	private static long hotTicks(long ticks) {
		return Math.floorDiv(ticks, (long) CalendarMath.DAY_TICKS) * (HOT_TO - HOT_FROM)
			+ Math.clamp(Math.floorMod(ticks, (long) CalendarMath.DAY_TICKS) - HOT_FROM, 0, HOT_TO - HOT_FROM);
	}

	private static void dryMissed(ServerLevel level, LevelChunk chunk, Function<BlockPos, Missed> missed, RandomSource random, YearwheelConfig config) {
		Long2IntOpenHashMap bodies = new Long2IntOpenHashMap();
		List<BlockPos> dry = new ArrayList<>();

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			BlockPos water = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);

			double layers = SeasonIce.isStillWater(chunk.getBlockState(water)) ? missed.apply(water).dried : 0;

			if (layers <= 0) {
				continue;
			}

			// Neighbours in one row belong together: no need to count a river again for each of them.
			int body = bodies.getOrDefault(water.west().asLong(), bodies.getOrDefault(water.north().asLong(), 0));
			body = body == 0 ? body(level, water) : body;
			bodies.put(water.asLong(), body);

			// Looking for magma is the costly part and comes last: most water that hangs together is a river or a sea.
			if (endless(level, body) || SeasonIce.aboveMagma(level, water, config)) {
				continue;
			}

			double share = layers * WaterModel.share(body, 2, config.water);

			for (int down = 0; down < Math.floor(share + random.nextDouble()); down++) {
				if (SeasonIce.isStillWater(chunk.getBlockState(water.below(down)))) {
					dry.add(water.below(down));
				}
			}
		}

		for (BlockPos water : dry) {
			remove(level, chunk, water);
		}
	}

	/** Puts all water back and takes the puddles away. */
	public static int restore(ServerLevel level, LevelChunk chunk) {
		List<Integer> dried = new ArrayList<>(ChunkRecords.waters(chunk, ChunkRecords.DRIED));
		List<Integer> puddles = List.copyOf(ChunkRecords.waters(chunk, ChunkRecords.PUDDLES));
		Collections.sort(dried);

		for (int packed : dried) {
			fill(level, chunk, ChunkRecords.unpack(packed, chunk.getPos()));
		}

		for (int packed : puddles) {
			BlockPos pos = ChunkRecords.unpack(packed, chunk.getPos());

			if (level.getBlockState(pos).is(Blocks.WATER)) {
				remove(level, chunk, pos);
			}

			ChunkRecords.forget(chunk, ChunkRecords.PUDDLES, pos);
		}

		return dried.size() + puddles.size();
	}
}
