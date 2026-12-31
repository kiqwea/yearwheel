package dev.yearwheel.nature;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.LeafLitterService;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.weather.Precipitation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Drives the changes of the world: precipitation, a slow walk over the chunks around players, catching up of chunks
 * that come back, and putting everything back for {@code /season restore}.
 */
public final class NatureService {
	private static final int CATCH_UP_PER_TICK = 2;
	private static final int DUNE_VISITS = 10;
	private static final int MINUTE_TICKS = 1200;
	/** Time that goes by faster than this was skipped: by sleeping, by a command, by the clock. */
	private static final int JUMP_TICKS = 200;
	/** The last visit of a chunk is noted this often. */
	private static final int NOTE_TICKS = CalendarMath.DAY_TICKS / 2;
	/** The same for falling snow, while it falls. */
	private static final int SNOW_NOTE_TICKS = 400;

	/** How often chunks far from everybody are looked at, and how many of them at a time. */
	private static final int FAR_TICKS = 100;
	private static final int FAR_LOOKS = 10;

	private static final Map<ServerLevel, Set<Long>> LOADED = new HashMap<>();
	private static final Map<ServerLevel, LinkedHashSet<Long>> WAITING = new HashMap<>();
	private static final Map<ServerLevel, Long> LAST_TICKS = new HashMap<>();
	/** Loaded chunks that have not lived through skipped time yet, and the moment it began, negative if it went back. */
	private static final Map<ServerLevel, Map<Long, Long>> SKIPPED = new HashMap<>();

	private NatureService() {
	}

	public static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			long pos = chunk.getPos().pack();
			LOADED.computeIfAbsent(level, key -> new HashSet<>()).add(pos);

			if (hasSeasons(level)) {
				WAITING.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(pos);
			}
		});
		ServerChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
			long pos = chunk.getPos().pack();
			LOADED.getOrDefault(level, Set.of()).remove(pos);
			skipped(level).remove(pos);

			if (WAITING.containsKey(level)) {
				WAITING.get(level).remove(pos);
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(NatureService::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			WAITING.clear();
			LAST_TICKS.clear();
			SKIPPED.clear();
			WorldClimate.forgetProfiles();
		});
		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> WorldClimate.forgetProfiles());
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server) {
				// Vanilla would leave a hole of air; seasonal thin ice gives the water back instead.
				if (state.is(Blocks.BRITTLE_ICE) && SeasonIce.breakThin(server, pos, state)) {
					return false;
				}

				if (!player.getAbilities().instabuild) {
					Growth.harvestRemains(server, pos, state);
				}
			}

			return true;
		});
	}

	private static boolean hasSeasons(Level level) {
		return level.dimension() != Level.NETHER && level.dimension() != Level.END;
	}

	/** Whether the mod changes this world at the moment. */
	public static boolean active(ServerLevel level) {
		return hasSeasons(level) && !SeasonService.paused(level.getServer());
	}

	/** Called before any block of a server chunk changes, also by the mod itself. */
	public static void beforeChange(ServerLevel level, LevelChunk chunk, BlockPos pos, BlockState next) {
		BlockState old = chunk.getBlockState(pos);

		if (old == next) {
			return;
		}

		ChunkRecords.beforeChange(chunk, pos, old, next);

		if (hasSeasons(level)) {
			HeatField.beforeChange(level, chunk, pos, old, next);
			Shelter.beforeChange(level, chunk, pos, old, next);
		}
	}

	/** Replaces the game's own precipitation: freezing, snow and filling of cauldrons by temperature. */
	public static void precipitate(ServerLevel level, BlockPos column) {
		YearwheelConfig config = Yearwheel.config();
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, column);
		BlockPos below = top.below();
		BlockState ground = level.getBlockState(below);

		if (SeasonIce.isStillWater(ground) && Temperatures.atSurfaceOf(level, below) < config.ice.freezeBelow && SeasonIce.canFreeze(level, below, config)) {
			SeasonIce.freeze(level, level.getChunkAt(below), below, SeasonService.ticks(level.getServer()), 0, config);
		}

		Waters.visit(level, top, level.isRaining() && Precipitation.at(level, top) == Biome.Precipitation.RAIN, level.getRandom(), config);

		if (!level.isRaining()) {
			return;
		}

		noteSnow(level, top);
		Biome.Precipitation precipitation = Precipitation.at(level, top);

		if (precipitation == null) {
			precipitation = level.getBiome(top).value().getPrecipitationAt(below, level.getSeaLevel());
		}

		if (precipitation == Biome.Precipitation.SNOW && Temperatures.underSnow(level, top) <= 0) {
			SeasonSnow.fall(level, top, level.isThundering(), level.getRandom(), config);
		}

		if (precipitation != Biome.Precipitation.NONE) {
			BlockState state = level.getBlockState(below);
			state.getBlock().handlePrecipitation(state, level, below, precipitation);
		}
	}

	/** Remembers that the chunk gets its share of this fall, so that it is not given it once more when a player comes closer. */
	private static void noteSnow(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkAt(pos);
		long ticks = SeasonService.ticks(level.getServer());
		long since = Math.max(past(chunk, ChunkRecords.LAST_SEEN, ticks), past(chunk, ChunkRecords.SNOWED, ticks));

		if (since < 0 || ticks - since <= SNOW_NOTE_TICKS || skipped(level).containsKey(chunk.getPos().pack())) {
			return;
		}

		// Falls it has not been there for are still to be made up for. The end of the last one was not noted, that is none.
		long missed = SeasonService.falls(level.getServer()).between(since, ticks - 2 * SNOW_NOTE_TICKS).stream().mapToLong(fall -> fall.to() - fall.from()).sum();

		if (missed <= 2 * SNOW_NOTE_TICKS) {
			chunk.setAttached(ChunkRecords.SNOWED, ticks);
		}
	}

	/** A noted moment, negative if there is none or the calendar has been set back since. */
	static long past(LevelChunk chunk, AttachmentType<Long> note, long ticks) {
		Long noted = chunk.getAttached(note);
		return noted == null || noted > ticks ? -1 : noted;
	}

	public static void tick(ServerLevel level) {
		if (!active(level)) {
			return;
		}

		YearwheelConfig config = Yearwheel.config();
		long ticks = SeasonService.ticks(level.getServer());
		noticeJump(level, ticks);
		LinkedHashSet<Long> waiting = WAITING.get(level);

		if (waiting != null) {
			// Taken out first: a look for a village may wait for a chunk, and every chunk that loads meanwhile joins the list.
			List<Long> turn = waiting.stream().limit(CATCH_UP_PER_TICK).toList();
			turn.forEach(waiting::remove);

			for (long packed : turn) {
				ChunkPos pos = ChunkPos.unpack(packed);
				LevelChunk chunk = surrounded(level, pos);

				// Chunks without neighbours wait until those are loaded, see farAway.
				if (chunk != null && behind(level, chunk, ticks)) {
					catchUp(level, chunk, ticks, config);
				}
			}
		}

		walk(level, ticks, config);

		if (level.getGameTime() % FAR_TICKS == 0) {
			farAway(level, ticks, config);
		}

		Waters.boil(level, config);
	}

	/** Chunks that have not caught up yet, for tests. */
	public static int waiting(ServerLevel level) {
		return WAITING.containsKey(level) ? WAITING.get(level).size() : 0;
	}

	/** Skipped time brings no random ticks: every loaded chunk has to make up for it, those near players first. */
	private static void noticeJump(ServerLevel level, long ticks) {
		Long last = LAST_TICKS.put(level, ticks);

		if (last == null || ticks >= last && ticks - last <= JUMP_TICKS) {
			return;
		}

		Map<Long, Long> skipped = skipped(level);
		record Skipping(long chunk, int distance) {
		}

		List<Skipping> chunks = new ArrayList<>();

		for (long packed : LOADED.getOrDefault(level, Set.of())) {
			skipped.merge(packed, ticks < last ? -1 : last, Math::min);
			ChunkPos pos = ChunkPos.unpack(packed);
			int distance = Integer.MAX_VALUE;

			for (ServerPlayer player : level.players()) {
				distance = Math.min(distance, Math.max(Math.abs(pos.x() - player.chunkPosition().x()), Math.abs(pos.z() - player.chunkPosition().z())));
			}

			chunks.add(new Skipping(packed, distance));
		}

		// Worked out before: a full server has tens of thousands of chunks to sort.
		chunks.sort(Comparator.comparingInt(Skipping::distance));
		LinkedHashSet<Long> waiting = WAITING.computeIfAbsent(level, key -> new LinkedHashSet<>());
		waiting.clear();
		chunks.forEach(chunk -> waiting.add(chunk.chunk));
	}

	/**
	 * Loaded chunks the walk does not get to, because they are too far from everybody: one can see them, and they must not
	 * stay in the season they were loaded in.
	 */
	private static void farAway(ServerLevel level, long ticks, YearwheelConfig config) {
		List<LevelChunk> looks = new ArrayList<>();

		for (long packed : LOADED.getOrDefault(level, Set.of())) {
			ChunkPos pos = ChunkPos.unpack(packed);
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());

			if (chunk == null) {
				continue;
			}

			if (behind(level, chunk, ticks)) {
				if (surrounded(level, pos) != null) {
					WAITING.computeIfAbsent(level, key -> new LinkedHashSet<>()).add(packed);
				}
			} else if (looks.size() < FAR_LOOKS && Math.abs(ticks - chunk.getAttached(ChunkRecords.LAST_SEEN)) > NOTE_TICKS
				&& level.shouldTickBlocksAt(packed) && surrounded(level, pos) != null) {
				looks.add(chunk);
			}
		}

		// Weather and random ticks have been there all the time, only the plants have to follow the date.
		for (LevelChunk chunk : looks) {
			LeafLitterService.update(level, chunk, ticks, config);
			WildPlants.update(level, chunk, ticks, pos -> CatchUp.mean(level, pos, ticks, config), config);
			chunk.setAttached(ChunkRecords.LAST_SEEN, ticks);
		}
	}

	/** One chunk around every player per tick, in turn. */
	private static void walk(ServerLevel level, long ticks, YearwheelConfig config) {
		int side = config.visuals.leafLitterRadiusChunks * 2 + 1;
		int turn = (int) Math.floorMod(level.getGameTime() + side * side / 2, (long) side * side);
		Set<ChunkPos> done = new HashSet<>();

		for (ServerPlayer player : level.players()) {
			ChunkPos center = player.chunkPosition();
			ChunkPos pos = new ChunkPos(center.x() + turn % side - side / 2, center.z() + turn / side - side / 2);
			LevelChunk chunk = done.add(pos) && level.shouldTickBlocksAt(pos.pack()) ? surrounded(level, pos) : null;

			if (chunk != null) {
				visit(level, chunk, ticks, config);
			}
		}
	}

	/** The regular visit of a chunk near a player. */
	public static void visit(ServerLevel level, LevelChunk chunk, long ticks, YearwheelConfig config) {
		if (behind(level, chunk, ticks)) {
			catchUp(level, chunk, ticks, config);
			return;
		}

		WildPlants.update(level, chunk, ticks, pos -> CatchUp.mean(level, pos, ticks, config), config);

		int side = config.visuals.leafLitterRadiusChunks * 2 + 1;
		StormDrifts.visit(level, chunk, (double) side * side / MINUTE_TICKS, config);

		// They creep: a look at every tenth visit is plenty.
		if (level.getRandom().nextInt(DUNE_VISITS) == 0) {
			SandDrifts.dunes(level, chunk, ticks, 0, config);
			WaterCanopy.build(level, chunk, config);

			// Switched off in the settings: what has dried so far comes back.
			if (!config.water.enabled || !config.weather.enabled) {
				Waters.restore(level, chunk);
			}
		}

		Long lastSeen = chunk.getAttached(ChunkRecords.LAST_SEEN);

		// Not on every visit: the chunk would have to be saved again and again.
		if (lastSeen == null || Math.abs(ticks - lastSeen) > NOTE_TICKS) {
			chunk.setAttached(ChunkRecords.LAST_SEEN, ticks);
		}
	}

	private static boolean behind(ServerLevel level, LevelChunk chunk, long ticks) {
		return skipped(level).containsKey(chunk.getPos().pack()) || stale(chunk, ticks);
	}

	private static Map<Long, Long> skipped(ServerLevel level) {
		return SKIPPED.computeIfAbsent(level, key -> new HashMap<>());
	}

	/** Longer ago than a chunk near a player is ever left without a note. */
	private static boolean stale(LevelChunk chunk, long ticks) {
		Long lastSeen = chunk.getAttached(ChunkRecords.LAST_SEEN);
		return lastSeen == null || Math.abs(ticks - lastSeen) > NOTE_TICKS * 3L / 2;
	}

	private static void catchUp(ServerLevel level, LevelChunk chunk, long ticks, YearwheelConfig config) {
		Long lastSeen = chunk.getAttached(ChunkRecords.LAST_SEEN);
		Long skippedFrom = skipped(level).remove(chunk.getPos().pack());
		long from = lastSeen == null ? -1 : lastSeen;

		// The chunk has lived until the jump, though its note may be older.
		if (skippedFrom != null && lastSeen != null && (skippedFrom < 0 || !stale(chunk, skippedFrom))) {
			from = skippedFrom;
		}

		CatchUp.run(level, chunk, ticks, from, SeasonService.falls(level.getServer()), config);
		chunk.setAttached(ChunkRecords.LAST_SEEN, ticks);
	}

	/** The chunk, if it and all chunks around it are loaded: looking over its edge must not load anything. */
	private static LevelChunk surrounded(ServerLevel level, ChunkPos pos) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				if (level.getChunkSource().getChunkNow(pos.x() + x, pos.z() + z) == null) {
					return null;
				}
			}
		}

		return level.getChunkSource().getChunkNow(pos.x(), pos.z());
	}

	/** Gives grass, flowers and water back in all loaded chunks, before the mod is removed. */
	public static int restore(MinecraftServer server) {
		int count = 0;

		for (ServerLevel level : server.getAllLevels()) {
			for (long packed : List.copyOf(LOADED.getOrDefault(level, Set.of()))) {
				ChunkPos pos = ChunkPos.unpack(packed);
				LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());

				if (chunk != null) {
					count += restore(level, chunk);
				}
			}
		}

		return count;
	}

	public static int restore(ServerLevel level, LevelChunk chunk) {
		int count = 0;

		for (ChunkRecords.Ice ice : ChunkRecords.ices(chunk)) {
			SeasonIce.thaw(level, chunk, ChunkRecords.unpack(ice.pos(), chunk.getPos()));
			count++;
		}

		for (ChunkRecords.Plant plant : ChunkRecords.plants(chunk)) {
			BlockPos pos = ChunkRecords.unpack(plant.pos(), chunk.getPos());

			if (level.getBlockState(pos).is(Blocks.SNOW)) {
				SeasonSnow.set(level, pos, 0);
			}

			switch (plant.kind()) {
				case WILD, FIELD -> WildPlants.restore(level, chunk, pos, plant);
				case TEMPORARY -> {
					if (level.getBlockState(pos).is(plant.state().getBlock())) {
						ChunkRecords.set(level, pos, Blocks.AIR.defaultBlockState());
					}

					ChunkRecords.removePlant(chunk, plant.pos());
				}
				default -> {
				}
			}

			count++;
		}

		return count + LeafLitterService.clear(level, chunk) + SandDrifts.clear(level, chunk) + WaterCanopy.clear(level, chunk) + Waters.restore(level, chunk);
	}
}
