package dev.yearwheel.nature;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.DeciduousLeaves;
import dev.yearwheel.foliage.FoliageModel;
import dev.yearwheel.weather.Drought;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FlowerBedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Grass dries, flowers fade and both come back on the same spot. Which plant goes when follows from the average
 * temperature of the day and the position, so a chunk that was away catches up in one pass. Also the petals of spring and
 * the mushrooms of a rainy autumn, which are gone with their season.
 */
public final class WildPlants {
	private static final double DRY_RANGE = 6;
	private static final double FADE_RANGE = 5;
	private static final double VANISH_RANGE = 10;
	private static final double VANISH_SHARE = 0.5;
	private static final double REGROW_SPREAD = 3;

	private WildPlants() {
	}

	public static boolean isDryGrass(BlockState state) {
		return state.is(Blocks.SHORT_DRY_GRASS) || state.is(Blocks.TALL_DRY_GRASS);
	}

	/** @param mean average temperature of the day at a position */
	public static void update(ServerLevel level, LevelChunk chunk, long calendarTicks, ToDoubleFunction<BlockPos> mean, YearwheelConfig config) {
		fade(level, chunk, mean, config);
		recorded(level, chunk, calendarTicks, mean, config);
		seasonal(level, chunk, calendarTicks, mean, config);
	}

	private static void fade(ServerLevel level, LevelChunk chunk, ToDoubleFunction<BlockPos> mean, YearwheelConfig config) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			cursor.set(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1, z);
			BlockState state = level.getBlockState(cursor);
			boolean grass = state.is(ModTags.WILD_GRASS);

			if (!grass && !state.is(ModTags.FROST_FLOWERS) || upperHalf(state) || hardy(level, cursor, config)) {
				continue;
			}

			BlockPos pos = cursor.immutable();
			double temperature = mean.applyAsDouble(pos);
			double share = grass
				? (config.plants.grassDriesBelow - temperature) / DRY_RANGE
				: (config.plants.flowersFadeBelow - temperature) / FADE_RANGE;
			ChunkRecords.Plant known = ChunkRecords.plant(chunk, ChunkRecords.pack(pos));

			// Petals of this spring go by their own rule.
			if (share <= 0 || FoliageModel.hash(x, 11, z) >= share || known != null && known.kind() == ChunkRecords.Kind.TEMPORARY) {
				continue;
			}

			ChunkRecords.putPlant(chunk, new ChunkRecords.Plant(ChunkRecords.pack(pos), state, ChunkRecords.Kind.WILD));
			boolean tall = state.getBlock() instanceof DoublePlantBlock;

			if (tall) {
				ChunkRecords.set(level, pos.above(), Blocks.AIR.defaultBlockState());
			}

			BlockState dry = (tall ? Blocks.TALL_DRY_GRASS : Blocks.SHORT_DRY_GRASS).defaultBlockState();
			ChunkRecords.set(level, pos, grass && dry.canSurvive(level, pos) ? dry : Blocks.AIR.defaultBlockState());
		}
	}

	private static void recorded(ServerLevel level, LevelChunk chunk, long calendarTicks, ToDoubleFunction<BlockPos> mean, YearwheelConfig config) {
		Season season = CalendarMath.season(calendarTicks, config.calendar);
		boolean drought = Drought.at(calendarTicks, SeasonService.windSalt(level.getServer()), config) > 0;

		for (ChunkRecords.Plant record : ChunkRecords.plants(chunk)) {
			BlockPos pos = ChunkRecords.unpack(record.pos(), chunk.getPos());
			BlockState current = level.getBlockState(pos);

			switch (record.kind()) {
				case WILD, FIELD -> {
					double temperature = mean.applyAsDouble(pos);
					double hash = FoliageModel.hash(pos.getX(), 17, pos.getZ());

					if (!drought && temperature > config.plants.regrowAbove + hash * REGROW_SPREAD) {
						restore(level, chunk, pos, record);
					} else if (isDryGrass(current)) {
						double share = Math.min(VANISH_SHARE, (config.plants.grassVanishBelow - temperature) / VANISH_RANGE);

						if (hash < share) {
							ChunkRecords.set(level, pos, Blocks.AIR.defaultBlockState());
						}
					}
				}
				case TEMPORARY, TAKEN -> {
					boolean over = record.state().getBlock() instanceof FlowerBedBlock
						? season != Season.SPRING
						: season == Season.SPRING || season == Season.SUMMER || mean.applyAsDouble(pos) < config.plants.grassDriesBelow;

					if (over) {
						if (record.kind() == ChunkRecords.Kind.TEMPORARY && current.is(record.state().getBlock())) {
							ChunkRecords.set(level, pos, Blocks.AIR.defaultBlockState());
						}

						ChunkRecords.removePlant(chunk, record.pos());
					}
				}
				case DEAD_CROP -> {
					if (!isDryGrass(current) && !current.is(Blocks.SNOW) && !current.isAir()) {
						ChunkRecords.removePlant(chunk, record.pos());
					}
				}
			}
		}
	}

	/** Puts a recorded plant back if its place is free and still suits it. */
	public static void restore(ServerLevel level, LevelChunk chunk, BlockPos pos, ChunkRecords.Plant record) {
		BlockState current = level.getBlockState(pos);
		BlockState state = record.state();

		if (!current.isAir() && !isDryGrass(current)) {
			return;
		}

		boolean tall = state.getBlock() instanceof DoublePlantBlock;

		if (tall && !level.getBlockState(pos.above()).isAir()) {
			return;
		}

		ChunkRecords.set(level, pos, Blocks.AIR.defaultBlockState());

		if (!state.canSurvive(level, pos)) {
			ChunkRecords.set(level, pos, current);
			return;
		}

		ChunkRecords.set(level, pos, state);

		if (tall) {
			ChunkRecords.set(level, pos.above(), state.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER));
		}

		ChunkRecords.removePlant(chunk, record.pos());
	}

	private static void seasonal(ServerLevel level, LevelChunk chunk, long calendarTicks, ToDoubleFunction<BlockPos> mean, YearwheelConfig config) {
		Season season = CalendarMath.season(calendarTicks, config.calendar);
		boolean petals = season == Season.SPRING && CalendarMath.day(calendarTicks, config.calendar) > config.calendar.seasonLengthDays / 3;
		boolean mushrooms = season == Season.AUTUMN && level.isRaining();

		if (!petals && !mushrooms) {
			return;
		}

		int day = SeasonIce.day(calendarTicks);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			double hash = petals ? FoliageModel.hash(x, 13, z) : FoliageModel.hash(x, 1000 + day, z);

			if (hash >= (petals ? config.plants.petalCoverage : config.plants.mushroomCoverage)) {
				continue;
			}

			cursor.set(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1, z);
			BlockPos pos = cursor.immutable();

			if (!level.getBlockState(pos).isAir() || ChunkRecords.plant(chunk, ChunkRecords.pack(pos)) != null
				|| !level.getBlockState(pos.below()).is(BlockTags.SUBSTRATE_OVERWORLD)
				|| hardy(level, pos, config) || mean.applyAsDouble(pos) < config.plants.regrowAbove
				|| !WorldClimate.wet(level.getBiome(pos), calendarTicks, config)) {
				continue;
			}

			BlockState plant;
			int variant = (int) (FoliageModel.hash(x, 19, z) * 8);

			if (petals) {
				plant = (variant < 4 ? Blocks.PINK_PETALS : Blocks.WILDFLOWERS).defaultBlockState()
					.setValue(FlowerBedBlock.FACING, Direction.from2DDataValue(variant));
			} else if (underTree(level, pos)) {
				plant = (variant < 5 ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM).defaultBlockState();
			} else {
				continue;
			}

			if (plant.canSurvive(level, pos)) {
				ChunkRecords.set(level, pos, plant);
				ChunkRecords.putPlant(chunk, new ChunkRecords.Plant(ChunkRecords.pack(pos), plant, ChunkRecords.Kind.TEMPORARY));
			}
		}
	}

	private static boolean underTree(ServerLevel level, BlockPos pos) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ());

		for (int y = pos.getY() + 1; y < Math.min(top, pos.getY() + 16); y++) {
			if (DeciduousLeaves.follows(level.getBlockState(pos.atY(y)))) {
				return true;
			}
		}

		return false;
	}

	/** Wild plants of snowy biomes are used to the cold. */
	private static boolean hardy(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return WorldClimate.cachedProfile(level.getBiome(pos), config.climate).base() < config.plants.hardyBelowBase;
	}

	private static boolean upperHalf(BlockState state) {
		return state.getBlock() instanceof DoublePlantBlock && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
	}
}
