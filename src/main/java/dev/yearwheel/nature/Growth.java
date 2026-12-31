package dev.yearwheel.nature;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;

/** Random ticks of crops, saplings and fields: the temperature of the cell decides, not the name of the season. */
public final class Growth {
	private Growth() {
	}

	/** How many times the game's own random tick should run: 0, 1 or 2. A crop may die here instead of growing. */
	public static int runs(ServerLevel level, BlockPos pos, BlockState state, RandomSource random) {
		boolean crop = CropRules.isCrop(state);
		boolean dormant = !crop && state.is(ModTags.WINTER_DORMANT);
		boolean field = state.is(Blocks.FARMLAND);

		if (!crop && !dormant && !field || !NatureService.active(level)) {
			return 1;
		}

		long ticks = SidedSeason.ticks(level);
		YearwheelConfig config = SidedSeason.config(level);
		Season season = CalendarMath.season(ticks, config.calendar);

		// Fields without water dry twice as fast in summer.
		if (field) {
			// A village field that waits for spring must not turn to dirt while its water is frozen.
			ChunkRecords.Plant above = ChunkRecords.plant(level.getChunkAt(pos), ChunkRecords.pack(pos.above()));

			if (above != null && above.kind() == ChunkRecords.Kind.FIELD) {
				return 0;
			}

			return season == Season.SUMMER ? 2 : 1;
		}

		if (dormant) {
			double temperature = Temperatures.at(level, pos);

			if (temperature < config.plants.dormantBelow) {
				return 0;
			}

			boolean spring = season == Season.SPRING && state.is(BlockTags.SAPLINGS) && temperature >= 10 && temperature <= 24;
			return spring ? times(config.plants.springSaplingBoost, random) : 1;
		}

		if (state.getBlock() instanceof DoublePlantBlock && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER) {
			return 1;
		}

		YearwheelConfig.Crop likes = CropRules.of(state, config);
		BlockState ground = level.getBlockState(pos.below());
		boolean dry = ground.getValueOrElse(FarmlandBlock.MOISTURE, 0) == 0;

		Shelter.Warmth warmth = Shelter.check(level, pos, config);
		double temperature = Temperatures.background(level, pos) + warmth.offset();

		if (warmth.mayDie() && random.nextDouble() < CropRules.deathChance(likes, temperature, dry, config.plants)) {
			die(level, pos, state);
			return 0;
		}

		return times(CropRules.growth(likes, temperature, config.plants), random);
	}

	public static boolean boneMealWorks(Level level, BlockPos pos, BlockState state) {
		// A client knows too little about the warmth of a place to refuse.
		if (!(level instanceof ServerLevel server) || !CropRules.isCrop(state) || !NatureService.active(server)) {
			return true;
		}

		YearwheelConfig config = SidedSeason.config(level);
		return Temperatures.at(level, pos) >= CropRules.of(state, config).minGrow;
	}

	/** The crop is lost and leaves dry grass. A village field will be sown again in spring. */
	public static void die(ServerLevel level, BlockPos pos, BlockState state) {
		LevelChunk chunk = level.getChunkAt(pos);
		boolean village = level.structureManager().getStructureWithPieceAt(pos, StructureTags.VILLAGE) != null;
		// A field sown again starts from a young stem, not from one that has lost its fruit.
		BlockState young = (state.is(Blocks.ATTACHED_MELON_STEM) ? Blocks.MELON_STEM
			: state.is(Blocks.ATTACHED_PUMPKIN_STEM) ? Blocks.PUMPKIN_STEM : state.getBlock()).defaultBlockState();

		if (state.getBlock() instanceof DoublePlantBlock && level.getBlockState(pos.above()).is(state.getBlock())) {
			ChunkRecords.set(level, pos.above(), Blocks.AIR.defaultBlockState());
		}

		BlockState dead = Blocks.SHORT_DRY_GRASS.defaultBlockState();
		ChunkRecords.putPlant(chunk, new ChunkRecords.Plant(ChunkRecords.pack(pos), young,
			village ? ChunkRecords.Kind.FIELD : ChunkRecords.Kind.DEAD_CROP));
		ChunkRecords.set(level, pos, dead.canSurvive(level, pos) ? dead : Blocks.AIR.defaultBlockState());
	}

	/** Somebody is about to clear the remains of a dead crop. */
	public static void harvestRemains(ServerLevel level, BlockPos pos, BlockState state) {
		if (!WildPlants.isDryGrass(state)) {
			return;
		}

		ChunkRecords.Plant record = ChunkRecords.plant(level.getChunkAt(pos), ChunkRecords.pack(pos));

		if (record != null && record.kind() == ChunkRecords.Kind.DEAD_CROP
			&& level.getRandom().nextDouble() < SidedSeason.config(level).plants.deadCropSeedChance) {
			Block.popResource(level, pos, record.state().getCloneItemStack(level, pos, false));
		}
	}

	private static int times(double factor, RandomSource random) {
		return (int) factor + (random.nextDouble() < factor % 1 ? 1 : 0);
	}
}
