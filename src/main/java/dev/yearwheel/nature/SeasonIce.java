package dev.yearwheel.nature;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.heat.Temperatures;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.material.Fluids;

/**
 * Water freezes from the shore inwards and thaws in spring. Ice recorded here was water of
 * this place; all other ice melts as well, but slowly and only from the sides that warm air or a warm block touches.
 */
public final class SeasonIce {
	private static final int BREAK_EFFECT = 2001;

	/** Game ticks between two random ticks of one block at random tick speed 1. */
	private static final double BLOCK_VISIT = 4096;

	private SeasonIce() {
	}

	public static boolean isIce(BlockState state) {
		return state.is(Blocks.ICE) || state.is(Blocks.BRITTLE_ICE);
	}

	/** Open still water next to something else than water, with no magma underneath. */
	public static boolean canFreeze(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		if (!isStillWater(level.getBlockState(pos)) || level.getBrightness(LightLayer.BLOCK, pos) >= 10) {
			return false;
		}

		boolean surrounded = level.isWaterAt(pos.west()) && level.isWaterAt(pos.east()) && level.isWaterAt(pos.north()) && level.isWaterAt(pos.south());
		return !surrounded && !aboveMagma(level, pos, config);
	}

	public static boolean isStillWater(BlockState state) {
		return state.getBlock() instanceof LiquidBlock && state.getFluidState().isSourceOfType(Fluids.WATER);
	}

	/** Looks down through the water of the column and of those around it. */
	public static boolean aboveMagma(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		int spread = config.ice.magmaSpread;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int x = -spread; x <= spread; x++) {
			for (int z = -spread; z <= spread; z++) {
				for (int down = 0; down <= config.ice.magmaDepth; down++) {
					BlockState state = level.getBlockState(cursor.set(pos.getX() + x, pos.getY() - down, pos.getZ() + z));

					if (state.is(Blocks.MAGMA_BLOCK)) {
						return true;
					}

					if (!state.getFluidState().is(FluidTags.WATER)) {
						break;
					}
				}
			}
		}

		return false;
	}

	/** Turns water into seasonal ice. Far from the shore it starts thin. */
	public static void freeze(ServerLevel level, LevelChunk chunk, BlockPos pos, long calendarTicks, int daysAgo, YearwheelConfig config) {
		boolean thin = daysAgo < config.ice.thinDays && farFromShore(level, pos, config);
		ChunkRecords.setWeather(level, pos, (thin ? Blocks.BRITTLE_ICE : Blocks.ICE).defaultBlockState());
		ChunkRecords.putIce(chunk, new ChunkRecords.Ice(ChunkRecords.pack(pos), day(calendarTicks) - daysAgo));
	}

	/** A random tick of a piece of seasonal ice. */
	public static void tick(ServerLevel level, BlockPos pos, double temperature, long calendarTicks, RandomSource random, YearwheelConfig config) {
		LevelChunk chunk = level.getChunkAt(pos);
		ChunkRecords.Ice record = ChunkRecords.ice(chunk, ChunkRecords.pack(pos));

		if (record == null) {
			meltPlaced(level, pos, random, config);
			return;
		}

		BlockState state = level.getBlockState(pos);

		if (temperature > config.ice.meltAbove) {
			if (state.is(Blocks.ICE) && farFromShore(level, pos, config)) {
				ChunkRecords.setWeather(level, pos, Blocks.BRITTLE_ICE.defaultBlockState());
			} else if (random.nextDouble() < config.ice.thawChance) {
				thaw(level, chunk, pos);
			}
		} else if (temperature < config.ice.freezeBelow && state.is(Blocks.BRITTLE_ICE)
			// After the date was set back, the day it froze is still to come: it has been there for long.
			&& (record.day() > day(calendarTicks) || day(calendarTicks) - record.day() >= config.ice.thinDays)) {
			ChunkRecords.setWeather(level, pos, Blocks.ICE.defaultBlockState());
		}
	}

	/** Ice that melts, seasonal or not. */
	public static boolean melts(BlockState state) {
		return isIce(state) || lasts(state);
	}

	/** Kinds of ice that vanilla never melts. */
	public static boolean lasts(BlockState state) {
		return state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE);
	}

	/** How much of a block of ice is gone after some seconds at a temperature; from 1 on all of it. */
	public static double melted(BlockState state, double temperature, double seconds, YearwheelConfig.Ice config) {
		if (temperature <= config.meltAbove) {
			return 0;
		}

		double lasts = state.is(Blocks.PACKED_ICE) ? config.packedLasts : state.is(Blocks.BLUE_ICE) ? config.blueLasts : 1;
		return seconds / (config.secondsPerMelt * lasts) * (1 + (temperature - config.meltAbove) / config.meltDoublesAt);
	}

	/** A random tick of ice the seasons did not make. */
	private static void meltPlaced(ServerLevel level, BlockPos pos, RandomSource random, YearwheelConfig config) {
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
		double temperature = warmestSide(level, pos, config);

		if (speed > 0 && random.nextDouble() < melted(level.getBlockState(pos), temperature, BLOCK_VISIT / speed / 20, config.ice)) {
			toWater(level, pos);
		}
	}

	/** Air, water and heated blocks that touch the ice. Ice deep inside of a pile is safe until its turn. */
	private static double warmestSide(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		boolean everlasting = everlasting(level, pos, config);
		double warmest = Double.NEGATIVE_INFINITY;

		for (Direction side : Direction.values()) {
			BlockPos next = pos.relative(side);

			if (!level.isLoaded(next)) {
				continue;
			}

			byte material = HeatField.material(level.getBlockState(next));
			double heat = HeatField.offset(level, next);
			boolean touches = HeatMaterial.isAir(material) || HeatMaterial.isWater(material);

			// A cellar needs a while to get cold again after its owner has come back.
			if (heat > 0 || touches && !everlasting && (level.canSeeSky(next) || HeatField.settled(level, next))) {
				warmest = Math.max(warmest, Temperatures.at(level, next));
			}
		}

		return warmest;
	}

	private static boolean everlasting(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return SeasonSnow.permanent(level, pos)
			|| WorldClimate.cachedProfile(level.getBiome(pos), config.climate).base() < config.ice.everlastingBelowBase;
	}

	private static void toWater(ServerLevel level, BlockPos pos) {
		ChunkRecords.setWeather(level, pos, Blocks.WATER.defaultBlockState());
		level.neighborChanged(pos, Blocks.WATER, null);
	}

	/** What placed ice lost to the days a chunk was away. Only under the open sky: how cold a cellar was nobody knows. */
	static void meltMissed(ServerLevel level, LevelChunk chunk, long from, long ticks, YearwheelConfig config) {
		LevelChunkSection[] sections = chunk.getSections();
		Set<Integer> seasonal = null;

		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];

			if (section.hasOnlyAir() || !section.maybeHas(SeasonIce::melts)) {
				continue;
			}

			if (seasonal == null) {
				seasonal = ChunkRecords.ices(chunk).stream().map(ChunkRecords.Ice::pos).collect(Collectors.toSet());
			}

			int bottom = chunk.getSectionYFromSectionIndex(index) << 4;

			// From the top down: what lies under melted ice gets its share of the same days.
			for (int cell = 4095; cell >= 0; cell--) {
				BlockState state = section.getBlockState(cell & 15, cell >> 8, cell >> 4 & 15);

				if (!melts(state)) {
					continue;
				}

				BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + (cell & 15), bottom + (cell >> 8), chunk.getPos().getMinBlockZ() + (cell >> 4 & 15));

				if (seasonal.contains(ChunkRecords.pack(pos)) || !openToTheSky(level, pos) || everlasting(level, pos, config)) {
					continue;
				}

				double melted = 0;

				for (long time = from; time < ticks; time += CalendarMath.DAY_TICKS) {
					double seconds = Math.min(CalendarMath.DAY_TICKS, ticks - time) / 20.0;
					melted += melted(state, CatchUp.mean(level, pos.above(), time, config), seconds, config.ice);
				}

				if (level.getRandom().nextDouble() < 1 - Math.exp(-melted)) {
					toWater(level, pos);
				}
			}
		}
	}

	private static boolean openToTheSky(ServerLevel level, BlockPos pos) {
		for (Direction side : Direction.values()) {
			BlockPos next = pos.relative(side);

			if (level.isLoaded(next) && level.canSeeSky(next) && HeatMaterial.isAir(HeatField.material(level.getBlockState(next)))) {
				return true;
			}
		}

		return false;
	}

	public static void thaw(ServerLevel level, LevelChunk chunk, BlockPos pos) {
		if (isIce(level.getBlockState(pos))) {
			toWater(level, pos);
		}

		ChunkRecords.removeIce(chunk, ChunkRecords.pack(pos));
	}

	/**
	 * Thin ice gave way. Vanilla leaves air behind; seasonal ice was water and becomes water again.
	 *
	 * @return false when this ice is not seasonal
	 */
	public static boolean breakThin(ServerLevel level, BlockPos pos, BlockState state) {
		LevelChunk chunk = level.getChunkAt(pos);

		if (ChunkRecords.ice(chunk, ChunkRecords.pack(pos)) == null) {
			return false;
		}

		level.levelEvent(BREAK_EFFECT, pos, Block.getId(state));
		level.playSound(null, pos, SoundEvents.BRITTLE_ICE_CRACK, SoundSource.BLOCKS);
		thaw(level, chunk, pos);
		return true;
	}

	public static boolean farFromShore(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		int distance = config.ice.thinFromShore;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int x = -distance; x <= distance; x++) {
			for (int z = -distance; z <= distance; z++) {
				BlockState state = level.getBlockState(cursor.set(pos.getX() + x, pos.getY(), pos.getZ() + z));

				if (!(state.getBlock() instanceof IceBlock) && !state.getFluidState().is(FluidTags.WATER)) {
					return false;
				}
			}
		}

		return true;
	}

	static int day(long calendarTicks) {
		return (int) (calendarTicks / CalendarMath.DAY_TICKS);
	}
}
