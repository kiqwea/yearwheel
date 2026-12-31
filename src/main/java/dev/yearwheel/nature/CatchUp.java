package dev.yearwheel.nature;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.LeafLitterService;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.weather.Winds;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Brings a chunk nobody has seen for a while to the state of today: snow and ice as deep as the weather of those days
 * would have made them, fallen leaves and wild plants by the date, and unprotected crops dead if a frost went by.
 */
public final class CatchUp {
	/** How far back a chunk without history is judged, and the most ever looked back. */
	private static final int UNKNOWN_DAYS = 12;
	private static final int MAX_DAYS = 24;
	/** A frost takes crops by chance. After a shorter time, like one night of sleep, most would still be alive. */
	private static final long CROPS_AFTER = CalendarMath.DAY_TICKS * 3L / 2;

	private CatchUp() {
	}

	/** @param lastSeen calendar ticks of the last visit, negative when the chunk has none */
	public static void run(ServerLevel level, LevelChunk chunk, long ticks, long lastSeen, YearwheelConfig config) {
		long from = lastSeen < 0 || lastSeen > ticks
			? ticks - (long) UNKNOWN_DAYS * CalendarMath.DAY_TICKS
			: Math.max(lastSeen, ticks - (long) MAX_DAYS * CalendarMath.DAY_TICKS);
		// Villagers have had their roofs all along: a village seen for the first time in summer still has its water.
		WaterCanopy.build(level, chunk, config);
		Waters.catchUp(level, chunk, from, ticks, config);
		ice(level, chunk, ticks, config);

		if (lastSeen >= 0 && ticks - lastSeen > CROPS_AFTER) {
			crops(level, chunk, from, ticks, config);
		}

		if (lastSeen >= 0) {
			SeasonIce.meltMissed(level, chunk, from, ticks, config);
		}

		LeafLitterService.update(level, chunk, ticks, config);
		snow(level, chunk, from, ticks, config);
		SandDrifts.catchUp(level, chunk, from, ticks, config);
		SandDrifts.dunes(level, chunk, ticks, (int) Math.ceil((double) (ticks - from) / CalendarMath.DAY_TICKS * SandDrifts.LAYERS_PER_DAY), config);
		WildPlants.update(level, chunk, ticks, pos -> mean(level, pos, ticks, config), config);
	}

	public static double mean(ServerLevel level, BlockPos pos, long ticks, YearwheelConfig config) {
		return WorldClimate.dailyMean(level, pos, ticks, config) + HeatField.offset(level, pos);
	}

	/**
	 * For water and the ice on it: warm water keeps itself open in cold air. Ice counts as a source of cold and would keep
	 * itself frozen, so of the two the warmer one decides.
	 */
	private static double surfaceMean(ServerLevel level, BlockPos water, long ticks, YearwheelConfig config) {
		return Math.max(mean(level, water, ticks, config), mean(level, water.above(), ticks, config));
	}

	private static void snow(ServerLevel level, LevelChunk chunk, long from, long ticks, YearwheelConfig config) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		boolean piles = SeasonSnow.piles(level);

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			cursor.set(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1, z);
			BlockPos pos = cursor.immutable();
			meltUnderTree(level, pos.atY(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1), pos, from, ticks, config);
			Holder<Biome> biome = level.getBiome(pos);
			int present = SeasonSnow.depth(level, pos);
			boolean wet = piles && WorldClimate.wet(biome, ticks, config);

			if (!wet && present == 0) {
				continue;
			}

			double layers = layers(level, pos, present, wet, from, ticks, config);
			int result = round(level, layers);

			if (result != present && !(result < present && SeasonSnow.permanent(level, pos))) {
				SeasonSnow.set(level, pos, result);
			}
		}
	}

	/** Snow does not fall under a crown, but it can be there from before the tree has grown. */
	private static void meltUnderTree(ServerLevel level, BlockPos ground, BlockPos top, long from, long ticks, YearwheelConfig config) {
		BlockState state = level.getBlockState(ground);

		if (ground.getY() >= top.getY() || !state.is(Blocks.SNOW) || SeasonSnow.permanent(level, ground)) {
			return;
		}

		int present = SeasonSnow.depth(level, ground);
		int result = round(level, layers(level, ground, present, false, from, ticks, config));

		if (result < present) {
			SeasonSnow.set(level, ground, result);
		}
	}

	/** Up or down by chance: many short times must add up to the same as one long time. */
	private static int round(ServerLevel level, double layers) {
		return (int) Math.floor(layers + level.getRandom().nextDouble());
	}

	/** Snow also feels the block it lies on, as in {@link dev.yearwheel.heat.Temperatures#underSnow}: a warm floor stays bare. */
	private static double snowMean(ServerLevel level, BlockPos pos, long ticks, YearwheelConfig config) {
		return WorldClimate.dailyMean(level, pos, ticks, config) + Math.max(HeatField.offset(level, pos), HeatField.offset(level, pos.below()));
	}

	/** Day by day: freezing days add snow, warm ones take it away. */
	private static double layers(ServerLevel level, BlockPos pos, int present, boolean wet, long from, long ticks, YearwheelConfig config) {
		double layers = present;
		double most = Math.max(present, SeasonSnow.limit(level, pos, config));
		long storm = SeasonService.lastStorm(level.getServer());

		for (long time = from; time < ticks; time += CalendarMath.DAY_TICKS) {
			double share = Math.min(1, (double) (ticks - time) / CalendarMath.DAY_TICKS);
			double mean = snowMean(level, pos, time, config);

			if (mean < config.snow.snowBelow) {
				layers += wet ? config.snow.catchUpLayersPerDay * share : 0;
			} else {
				layers -= mean * config.snow.catchUpMeltPerDegree * share;
			}

			if (wet && storm >= time && storm < Math.min(ticks, time + CalendarMath.DAY_TICKS) && mean < config.snow.snowBelow) {
				// The wind is known for every moment, so the snow lies on the same side of a wall as if somebody had been here.
				SeasonSnow.Pile pile = SeasonSnow.storm(level, pos, Winds.ofStorm(level, storm), Winds.severity(level, storm), config);
				layers += config.snow.catchUpLayersPerStorm * pile.speed() * SeasonSnow.worse(Winds.severity(level, storm), config);
				most = Math.max(most, Math.min(pile.most(), layers));
			}

			layers = Math.max(0, Math.min(most, layers));
		}

		return layers;
	}

	private static void ice(ServerLevel level, LevelChunk chunk, long ticks, YearwheelConfig config) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (ChunkRecords.Ice record : ChunkRecords.ices(chunk)) {
			BlockPos pos = ChunkRecords.unpack(record.pos(), chunk.getPos());

			if (surfaceMean(level, pos, ticks, config) > config.ice.meltAbove + 1) {
				SeasonIce.thaw(level, chunk, pos);
			}
		}

		// Looking for magma under every column is costly in an ocean: most places have none around at all.
		boolean magma = magmaAround(level, chunk);

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			cursor.set(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15), z);
			BlockPos pos = cursor.immutable();

			// The whole surface at once: a long frost has had time to reach the middle.
			if (SeasonIce.isStillWater(level.getBlockState(pos)) && level.getBrightness(LightLayer.BLOCK, pos.above()) < 10
				&& surfaceMean(level, pos, ticks, config) < config.ice.freezeBelow && !(magma && SeasonIce.aboveMagma(level, pos, config))) {
				SeasonIce.freeze(level, chunk, pos, ticks, frozenDays(level, pos, ticks, config), config);
			}
		}
	}

	/** For how many days it has been freezing here, so a frost that has just begun leaves thin ice. */
	private static int frozenDays(ServerLevel level, BlockPos pos, long ticks, YearwheelConfig config) {
		int enough = (int) Math.ceil(config.ice.thinDays);
		int days = 0;

		while (days < enough && surfaceMean(level, pos, ticks - (long) (days + 1) * CalendarMath.DAY_TICKS, config) < config.ice.freezeBelow) {
			days++;
		}

		return days;
	}

	private static boolean magmaAround(ServerLevel level, LevelChunk chunk) {
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				LevelChunk near = level.getChunkSource().getChunkNow(chunk.getPos().x() + x, chunk.getPos().z() + z);

				for (LevelChunkSection section : near == null ? chunk.getSections() : near.getSections()) {
					if (section.maybeHas(state -> state.is(Blocks.MAGMA_BLOCK))) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private static void crops(ServerLevel level, LevelChunk chunk, long from, long ticks, YearwheelConfig config) {
		ToDoubleFunction<BlockPos> coldest = pos -> {
			ClimateModel.Profile profile = WorldClimate.cachedProfile(level.getBiome(pos), config.climate);
			double lowest = Double.MAX_VALUE;

			for (long time = from; time < ticks; time += CalendarMath.DAY_TICKS / 2) {
				lowest = Math.min(lowest, mean(level, pos, time, config) - profile.dailyAmplitude());
			}

			return lowest;
		};
		LevelChunkSection[] sections = chunk.getSections();

		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];

			if (section.hasOnlyAir() || !section.maybeHas(CropRules::isCrop)) {
				continue;
			}

			int bottom = chunk.getSectionYFromSectionIndex(index) << 4;

			for (int cell = 0; cell < 4096; cell++) {
				BlockState state = section.getBlockState(cell & 15, cell >> 8, cell >> 4 & 15);

				if (!CropRules.isCrop(state)) {
					continue;
				}

				BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + (cell & 15), bottom + (cell >> 8),
					chunk.getPos().getMinBlockZ() + (cell >> 4 & 15));

				if (Shelter.sheltered(chunk, pos)) {
					continue;
				}

				// Deep underground the season is not felt.
				if (WorldClimate.depth(level, pos, config.climate.undergroundFadeEnd) < config.climate.undergroundFadeStart
					&& coldest.applyAsDouble(pos) < CropRules.of(state, config).diesBelow - 1) {
					Growth.die(level, pos, state);
				}
			}
		}
	}
}
