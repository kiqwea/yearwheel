package dev.yearwheel.client.season;

import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.DeciduousLeaves;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.ColorResolverRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * Colors and bare branches for the current date. The date moves in steps; after a step the chunks are redrawn a few
 * sections per tick, from the player outwards.
 */
public final class SeasonalLook {
	private static final int CHUNKS_PER_TICK = 64;
	/** Returned by the game where it has no biome. */
	private static final int NO_CLIMATE = -1;

	private static volatile @Nullable SeasonView view;
	/** A constant object: the game and Sodium cache blended values per resolver. */
	private static final ColorResolver CLIMATE = (biome, x, z) -> {
		SeasonView current = view;
		return current == null ? NO_CLIMATE : current.climate(biome);
	};

	/** Everything that changes its look, to skip sections without any of it. Other leaves show another side when those beside them get bare. */
	private static final Set<Block> SEASONAL = Set.of(
		Blocks.GRASS_BLOCK, Blocks.SHORT_GRASS, Blocks.TALL_GRASS, Blocks.FERN, Blocks.LARGE_FERN, Blocks.BUSH,
		Blocks.PINK_PETALS, Blocks.WILDFLOWERS, Blocks.VINE, Blocks.SPRUCE_LEAVES,
		Blocks.OAK_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.BIRCH_LEAVES, Blocks.PALE_OAK_LEAVES, Blocks.CHERRY_LEAVES);

	private static final Deque<ChunkPos> PENDING = new ArrayDeque<>();
	private static @Nullable ClientLevel level;
	private static long step = Long.MIN_VALUE;
	private static boolean configChanged;

	private SeasonalLook() {
	}

	public static void register() {
		ColorResolverRegistry.register(CLIMATE);
		ClientTickEvents.END_LEVEL_TICK.register(SeasonalLook::tick);
		// A world that has been left must not stay in memory.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			level = null;
			view = null;
		});
	}

	public static void configChanged() {
		configChanged = true;
	}

	/** Chunks still waiting to be redrawn. */
	public static int pendingChunks() {
		return PENDING.size();
	}

	static @Nullable SeasonView view() {
		return view;
	}

	private static void tick(ClientLevel current) {
		long ticks = ClientSeason.calendarTicks();

		if (current != level || configChanged) {
			level = current;
			configChanged = false;
			step = Long.MIN_VALUE;
			PENDING.clear();
			view = null;
		}

		if (ticks < 0 || current.dimension() == Level.NETHER || current.dimension() == Level.END) {
			return;
		}

		YearwheelConfig config = ClientSeason.config();
		long now = Math.floorDiv(ticks, (long) config.visuals.stepTicks);

		if (now != step) {
			step = now;
			long date = now * config.visuals.stepTicks;
			SeasonView old = view;

			if (old == null) {
				view = new SeasonView(current, date, config);
				current.clearTintCaches();
			} else {
				view = old.at(date);
			}

			queueChunks();
		}

		redraw(current, config.visuals.redrawSectionsPerTick);
	}

	/** Puts one chunk in front of the queue: its ground has warmed up or cooled down. */
	public static void redraw(ChunkPos pos) {
		PENDING.remove(pos);
		PENDING.addFirst(pos);
	}

	private static void queueChunks() {
		Minecraft minecraft = Minecraft.getInstance();
		ChunkPos center = ChunkPos.containing(BlockPos.containing(minecraft.gameRenderer.mainCamera().position()));
		int radius = minecraft.options.getEffectiveRenderDistance() + 1;
		List<ChunkPos> chunks = new ArrayList<>();

		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				chunks.add(new ChunkPos(center.x() + x, center.z() + z));
			}
		}

		chunks.sort(Comparator.comparingInt(chunk -> {
			int x = chunk.x() - center.x();
			int z = chunk.z() - center.z();
			return x * x + z * z;
		}));
		PENDING.clear();
		PENDING.addAll(chunks);
	}

	private static void redraw(ClientLevel level, int sections) {
		int left = sections;

		for (int i = 0; i < CHUNKS_PER_TICK && left > 0 && !PENDING.isEmpty(); i++) {
			ChunkPos pos = PENDING.poll();
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());

			if (chunk == null) {
				continue;
			}

			for (int index = 0; index < chunk.getSectionsCount(); index++) {
				if (chunk.getSection(index).maybeHas(state -> SEASONAL.contains(state.getBlock()) || state.getBlock() instanceof LeavesBlock)) {
					Minecraft.getInstance().levelExtractor.setSectionDirty(pos.x(), chunk.getSectionYFromSectionIndex(index), pos.z());
					left--;
				}
			}
		}
	}

	private static int climate(BlockAndTintGetter level, BlockPos pos) {
		return level.getBlockTint(pos, CLIMATE);
	}

	static int grass(int natural, BlockAndTintGetter level, BlockPos pos) {
		SeasonView current = view;

		if (current == null) {
			return natural;
		}

		int climate = climate(level, pos);
		return climate == NO_CLIMATE ? natural : current.grass(natural, climate, pos);
	}

	/** Color of a deciduous leaf block. For species with a colored texture {@code natural} is white. */
	public static int leaves(BlockState state, int natural, BlockAndTintGetter level, BlockPos pos) {
		SeasonView current = view;

		if (current == null || !DeciduousLeaves.follows(state)) {
			return natural;
		}

		int climate = climate(level, pos);
		return climate == NO_CLIMATE ? natural : current.leaves(state, natural, climate, pos);
	}

	static int spruce(BlockState state, int natural, BlockAndTintGetter level, BlockPos pos) {
		SeasonView current = view;

		if (current == null || state.getValue(LeavesBlock.PERSISTENT)) {
			return natural;
		}

		BlockState above = level.getBlockState(pos.above());

		// Only the outer layer of the crown catches frost.
		if (above.getBlock() instanceof LeavesBlock || above.canOcclude()) {
			return natural;
		}

		int climate = climate(level, pos);
		return climate == NO_CLIMATE ? natural : dev.yearwheel.foliage.FoliageModel.mix(natural, 0xF4FAFF, current.spruceFrost(climate, pos));
	}

	public static boolean bare(BlockState state, BlockAndTintGetter level, BlockPos pos) {
		SeasonView current = view;

		if (current == null || !DeciduousLeaves.follows(state)) {
			return false;
		}

		int climate = climate(level, pos);
		return climate != NO_CLIMATE && current.bare(climate, pos);
	}

	/** Strength of the leaf fall at a leaf block, 0 to 1. */
	public static double leafFall(BlockState state, ClientLevel level, BlockPos pos) {
		SeasonView current = view;

		if (current == null || !DeciduousLeaves.follows(state)) {
			return 0;
		}

		int climate = climate(level, pos);
		return climate == NO_CLIMATE ? 0 : current.leafFall(climate, pos);
	}
}
