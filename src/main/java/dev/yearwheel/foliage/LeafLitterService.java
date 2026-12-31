package dev.yearwheel.foliage;

import com.mojang.serialization.Codec;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeafLitterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Puts vanilla leaf litter under trees in autumn and takes the same litter away by spring. How much litter a column has
 * follows from the date alone, so a chunk that was not loaded for months catches up on the first visit.
 */
public final class LeafLitterService {
	/**
	 * Positions where the mod has put litter since the last spring, packed by {@link #pack}. A position stays here when
	 * a player clears it, so the litter does not come back the same autumn.
	 */
	public static final AttachmentType<List<Integer>> PLACED = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "leaf_litter"), Codec.INT.listOf());

	private static final int MAX_FALL = 24;
	private static final Map<Holder<Biome>, ClimateModel.Profile> PROFILES = new HashMap<>();

	private LeafLitterService() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(LeafLitterService::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PROFILES.clear());
	}

	private static void tick(ServerLevel level) {
		YearwheelConfig config = Yearwheel.config();

		if (!config.visuals.placeLeafLitter || level.dimension() == Level.NETHER || level.dimension() == Level.END
			|| SeasonService.paused(level.getServer())) {
			return;
		}

		int side = config.visuals.leafLitterRadiusChunks * 2 + 1;
		// One chunk around every player per tick, in turn.
		int turn = (int) Math.floorMod(level.getGameTime(), (long) side * side);
		Set<ChunkPos> done = new HashSet<>();

		for (ServerPlayer player : level.players()) {
			ChunkPos center = player.chunkPosition();
			ChunkPos pos = new ChunkPos(center.x() + turn % side - side / 2, center.z() + turn / side - side / 2);

			if (done.add(pos) && level.shouldTickBlocksAt(pos.pack())) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());

				if (chunk != null) {
					update(level, chunk, SeasonService.ticks(level.getServer()), config);
				}
			}
		}
	}

	/** Brings the litter of a chunk to the state of the given date. */
	public static void update(ServerLevel level, LevelChunk chunk, long calendarTicks, YearwheelConfig config) {
		// Switched off: what lies there already goes.
		if (!config.visuals.placeLeafLitter) {
			clear(level, chunk);
			return;
		}

		double position = CalendarMath.seasonPosition(calendarTicks, config.calendar);
		List<Integer> saved = chunk.getAttachedOrElse(PLACED, List.of());
		IntOpenHashSet placed = new IntOpenHashSet(saved);
		boolean changed = false;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int packed : saved) {
			unpack(packed, chunk.getPos(), pos);

			if (wanted(level, pos, position, config) == 0) {
				if (level.getBlockState(pos).is(Blocks.LEAF_LITTER)) {
					set(level, pos, Blocks.AIR.defaultBlockState());
				}

				placed.remove(packed);
				changed = true;
			}
		}

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			int ground = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
			int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
			pos.set(x, ground, z);
			int packed = pack(pos);
			boolean known = placed.contains(packed);

			if (!known && top < ground) {
				continue;
			}

			int amount = wanted(level, pos, position, config);

			if (amount == 0) {
				continue;
			}

			BlockState current = level.getBlockState(pos);

			if (known) {
				// Only grows: bare trees in late autumn must not take the leaves back.
				if (current.is(Blocks.LEAF_LITTER) && current.getValue(LeafLitterBlock.AMOUNT) < amount) {
					set(level, pos, current.setValue(LeafLitterBlock.AMOUNT, amount));
				}
			} else if (current.isAir() && level.getBlockState(pos.below()).is(BlockTags.SUBSTRATE_OVERWORLD) && underTree(level, pos, top)) {
				int facing = (int) (FoliageModel.hash(x, 7, z) * 4);
				set(level, pos, Blocks.LEAF_LITTER.defaultBlockState()
					.setValue(LeafLitterBlock.FACING, net.minecraft.core.Direction.from2DDataValue(facing))
					.setValue(LeafLitterBlock.AMOUNT, amount));
				placed.add(packed);
				changed = true;
			}
		}

		if (changed) {
			if (placed.isEmpty()) {
				chunk.removeAttached(PLACED);
			} else {
				chunk.setAttached(PLACED, List.copyOf(placed));
			}
		}
	}

	/** Takes away all litter the mod has placed in a chunk. */
	public static int clear(ServerLevel level, LevelChunk chunk) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int count = 0;

		for (int packed : chunk.getAttachedOrElse(PLACED, List.of())) {
			unpack(packed, chunk.getPos(), pos);

			if (level.getBlockState(pos).is(Blocks.LEAF_LITTER)) {
				set(level, pos, Blocks.AIR.defaultBlockState());
				count++;
			}
		}

		chunk.removeAttached(PLACED);
		return count;
	}

	/** Segments of litter for a column, 0 to 4. */
	private static int wanted(ServerLevel level, BlockPos pos, double position, YearwheelConfig config) {
		double threshold = FoliageModel.hash(pos.getX(), 3, pos.getZ());

		if (threshold >= config.visuals.leafLitterCoverage) {
			return 0;
		}

		ClimateModel.Profile profile = PROFILES.computeIfAbsent(level.getBiome(pos), biome -> WorldClimate.profile(biome, config.climate));
		FoliageModel.Place place = new FoliageModel.Place(profile.base(), profile.seasonality());

		if (profile.fixed() != null || FoliageModel.leafCycle(place, config.visuals) < 0.5) {
			return 0;
		}

		double tree = FoliageModel.treePosition(position, place, pos.getY(), FoliageModel.treeNoise(pos.getX(), pos.getZ()), config);
		double excess = FoliageModel.litter(tree, config.visuals) * config.visuals.leafLitterCoverage - threshold;
		return excess <= 0 ? 0 : Math.min(4, 1 + (int) (excess / config.visuals.leafLitterCoverage * 5));
	}

	private static boolean underTree(ServerLevel level, BlockPos ground, int top) {
		BlockPos.MutableBlockPos cursor = ground.mutable();

		for (int y = ground.getY() + 1; y <= Math.min(top, ground.getY() + MAX_FALL); y++) {
			if (DeciduousLeaves.follows(level.getBlockState(cursor.setY(y)))) {
				return true;
			}
		}

		return false;
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
	}

	private static int pack(BlockPos pos) {
		return pos.getY() << 8 | (pos.getZ() & 15) << 4 | pos.getX() & 15;
	}

	private static void unpack(int packed, ChunkPos chunk, BlockPos.MutableBlockPos pos) {
		pos.set(chunk.getMinBlockX() + (packed & 15), packed >> 8, chunk.getMinBlockZ() + (packed >> 4 & 15));
	}
}
