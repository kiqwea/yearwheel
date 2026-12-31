package dev.yearwheel.nature;

import dev.yearwheel.config.YearwheelConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Villagers of hot lands put a roof over the water between their fields: in the shade it does not dry. Posts stand on the
 * solid ends of a row of water, and a single block among the fields gets a lid. Each roof is built once, whoever takes it down is left alone.
 */
public final class WaterCanopy {
	public static final TagKey<Biome> DRY_LANDS = SandDrifts.biomes("dry_lands");
	private static final int LONGEST = 12;
	private static final int HEIGHT = 3;
	private static final int SLOPE = 12;

	private WaterCanopy() {
	}

	/** Looks over the water of a chunk and builds what is missing. */
	public static void build(ServerLevel level, LevelChunk chunk, YearwheelConfig config) {
		if (!config.water.enabled || !config.water.villageRoofs) {
			clear(level, chunk);
			return;
		}

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			BlockPos water = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);

			if (SeasonIce.isStillWater(chunk.getBlockState(water)) && level.getBiome(water).is(DRY_LANDS) && byField(level, water)
				&& inVillage(level, water)
				&& !Waters.endless(level, Waters.body(level, water))) {
				roof(level, water);
			}
		}
	}

	/** Fields and streets follow the ground up and down, out of the box the game keeps for them: only the column counts. */
	public static boolean inVillage(ServerLevel level, BlockPos pos) {
		for (int up = -SLOPE; up <= SLOPE; up += 2) {
			if (level.structureManager().getStructureWithPieceAt(pos.above(up), StructureTags.VILLAGE) != null) {
				return true;
			}
		}

		return false;
	}

	private static boolean byField(ServerLevel level, BlockPos water) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (level.getBlockState(water.relative(side)).is(Blocks.FARMLAND)) {
				return true;
			}
		}

		return false;
	}

	/** Builds over the row of water a block belongs to, or puts a lid on it where fields leave no room for posts. */
	public static boolean roof(ServerLevel level, BlockPos water) {
		LevelChunk chunk = level.getChunkAt(water);

		for (int up = 1; up <= HEIGHT; up++) {
			if (ChunkRecords.has(chunk, ChunkRecords.CANOPIES, water.above(up))) {
				return false;
			}
		}

		if (roof(level, water, Direction.EAST) || roof(level, water, Direction.SOUTH)) {
			return true;
		}

		if (!level.getBlockState(water.above()).isAir()) {
			return false;
		}

		place(level, water.above(), slab(level, water));
		return true;
	}

	private static BlockState slab(ServerLevel level, BlockPos water) {
		return (level.getBiome(water).is(BiomeTags.IS_SAVANNA) ? Blocks.ACACIA_SLAB : Blocks.SANDSTONE_SLAB).defaultBlockState();
	}

	private static boolean roof(ServerLevel level, BlockPos water, Direction along) {
		BlockPos from = end(level, water, along.getOpposite());
		BlockPos to = end(level, water, along);

		if (from == null || to == null) {
			return false;
		}

		int length = Math.abs(to.getX() - from.getX()) + Math.abs(to.getZ() - from.getZ());
		boolean sand = !level.getBiome(water).is(BiomeTags.IS_SAVANNA);
		BlockState post = (sand ? Blocks.SANDSTONE_WALL : Blocks.ACACIA_FENCE).defaultBlockState();
		BlockState top = slab(level, water);
		List<BlockPos> posts = new ArrayList<>();
		List<BlockPos> slabs = new ArrayList<>();

		for (int step = 0; step <= length; step++) {
			BlockPos base = from.relative(along, step);

			for (int up = 1; up <= HEIGHT; up++) {
				BlockPos cell = base.above(up);

				if (!level.getBlockState(cell).isAir() || ChunkRecords.has(level.getChunkAt(cell), ChunkRecords.CANOPIES, cell)) {
					return false;
				}

				if (up == HEIGHT) {
					slabs.add(cell);
				} else if (step == 0 || step == length) {
					posts.add(cell);
				}
			}
		}

		posts.forEach(pos -> place(level, pos, post));
		slabs.forEach(pos -> place(level, pos, top));
		return true;
	}

	private static void place(ServerLevel level, BlockPos pos, BlockState state) {
		ChunkRecords.note(level.getChunkAt(pos), ChunkRecords.CANOPIES, pos);
		ChunkRecords.setWeather(level, pos, Block.updateFromNeighbourShapes(state, level, pos));
	}

	/** The solid block at the end of a row of water, null if there is none to stand on. */
	private static BlockPos end(ServerLevel level, BlockPos water, Direction way) {
		for (int step = 1; step <= LONGEST; step++) {
			BlockPos pos = water.relative(way, step);

			if (!level.isLoaded(pos)) {
				return null;
			}

			BlockState state = level.getBlockState(pos);

			if (!SeasonIce.isStillWater(state)) {
				return !state.is(BlockTags.LEAVES) && state.isFaceSturdy(level, pos, Direction.UP) ? pos : null;
			}
		}

		return null;
	}

	static int clear(ServerLevel level, LevelChunk chunk) {
		int count = 0;

		for (int packed : List.copyOf(ChunkRecords.waters(chunk, ChunkRecords.CANOPIES))) {
			BlockPos pos = ChunkRecords.unpack(packed, chunk.getPos());
			BlockState state = level.getBlockState(pos);

			if (state.is(Blocks.SANDSTONE_WALL) || state.is(Blocks.SANDSTONE_SLAB) || state.is(Blocks.ACACIA_FENCE) || state.is(Blocks.ACACIA_SLAB)) {
				ChunkRecords.setWeather(level, pos, Blocks.AIR.defaultBlockState());
				count++;
			}

			ChunkRecords.forget(chunk, ChunkRecords.CANOPIES, pos);
		}

		return count;
	}
}
