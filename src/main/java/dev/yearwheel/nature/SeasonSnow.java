package dev.yearwheel.nature;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.LeafLitterService;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;

/** Snow piles up in layers and melts away without water. Only layers are touched, never full snow blocks. */
public final class SeasonSnow {
	/** Game ticks between two visits of one column by precipitation at random tick speed 1. */
	private static final double COLUMN_VISIT = 48 * 256;
	/** Game ticks between two random ticks of one block at random tick speed 1. */
	private static final double BLOCK_VISIT = 4096;

	private static final int DOOR_DISTANCE = 2;
	private static final int OPEN_DISTANCE = 3;
	/** A heap rises over so many blocks from a door to its full height. */
	private static final int DOOR_SLOPE = 3;
	/** Some snow gets even behind a wall, at this share of the usual speed. */
	private static final double LEAST_BEHIND = 0.25;

	private SeasonSnow() {
	}

	/** One visit of falling snow to the cell above the ground. */
	public static void fall(ServerLevel level, BlockPos pos, boolean blizzard, RandomSource random, YearwheelConfig config) {
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);

		if (!piles(level)) {
			return;
		}

		Pile pile = blizzard ? storm(level, pos, Winds.at(level, pos), config) : new Pile(limit(level, pos, config), 1);
		double amount = COLUMN_VISIT / speed / (config.snow.secondsPerLayer * 20) * (blizzard ? config.snow.blizzardSpeed * pile.speed * worse(Winds.severity(level), config) : 1);
		int layers = (int) amount + (random.nextDouble() < amount % 1 ? 1 : 0);

		if (layers > 0) {
			grow(level, pos, depth(level, pos) + layers, pile.most);
		}
	}

	/** How much more snow a storm of some severity brings. */
	static double worse(double severity, YearwheelConfig config) {
		return 1 + (config.weather.severeSnow - 1) * severity;
	}

	/** Whether the game rules let snow pile up at all. */
	static boolean piles(ServerLevel level) {
		return level.getGameRules().get(GameRules.RANDOM_TICK_SPEED) > 0 && level.getGameRules().get(GameRules.MAX_SNOW_ACCUMULATION_HEIGHT) > 0;
	}

	public static void add(ServerLevel level, BlockPos pos, int layers, YearwheelConfig config) {
		grow(level, pos, depth(level, pos) + layers, limit(level, pos, config));
	}

	private static void grow(ServerLevel level, BlockPos pos, int wanted, int most) {
		int total = Math.min(wanted, most);

		if (total > depth(level, pos)) {
			set(level, pos, total);
		}
	}

	/** Layers of snow from this cell up: a drift reaches into the cell above. */
	public static int depth(ServerLevel level, BlockPos pos) {
		int layers = layers(level.getBlockState(pos));
		return layers == 8 ? 8 + layers(level.getBlockState(pos.above())) : layers;
	}

	private static int layers(BlockState state) {
		return state.is(Blocks.SNOW) ? state.getValue(SnowLayerBlock.LAYERS) : 0;
	}

	/** Sets the depth of the snow from a cell up, 0 to remove it. Does nothing where snow cannot lie. */
	public static void set(ServerLevel level, BlockPos pos, int depth) {
		BlockPos above = pos.above();

		if (depth <= 8 && layers(level.getBlockState(pos)) == 8 && level.getBlockState(above).is(Blocks.SNOW)) {
			ChunkRecords.setWeather(level, above, Blocks.AIR.defaultBlockState());
		}

		cell(level, pos, Math.min(depth, 8));

		if (depth > 8 && layers(level.getBlockState(pos)) == 8) {
			cell(level, above, Math.min(depth, SnowDrifts.DEEPEST) - 8);
		}
	}

	private static void cell(ServerLevel level, BlockPos pos, int layers) {
		BlockState state = level.getBlockState(pos);
		int present = layers(state);

		if (layers == 0 && present > 0) {
			ChunkRecords.setWeather(level, pos, Blocks.AIR.defaultBlockState());
		} else if (layers > 0 && layers != present) {
			put(level, pos, state, layers);
		}
	}

	/**
	 * @param most  layers a blizzard can pile up in a column
	 * @param speed how much faster than on even ground it does: what gets deeper grows along with the snow around it
	 */
	public record Pile(int most, double speed) {
	}

	/** What a blizzard can pile up here in the wind of this moment. */
	public static int stormLimit(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return storm(level, pos, Winds.at(level, pos), config).most;
	}

	/**
	 * What the wind of a blizzard makes of a column. It heaps the snow up against whatever it blows at, leaves little behind
	 * one, and in the open makes drifts. Villagers keep their village passable, by a door it is never deeper than usual,
	 * and roofs have none of this.
	 */
	public static Pile storm(ServerLevel level, BlockPos pos, Wind wind, YearwheelConfig config) {
		return storm(level, pos, wind, Winds.severity(level), config);
	}

	static Pile storm(ServerLevel level, BlockPos pos, Wind wind, double severity, YearwheelConfig config) {
		int usual = limit(level, pos, config);

		if (usual != config.snow.maxGroundLayers || !open(level, pos, config)) {
			return new Pile(usual, 1);
		}

		int even = Math.max(usual, SnowDrifts.even(pos.getX(), pos.getZ(), config.snow));
		// At the height of the head, so that a step in the ground is no wall. Trees do not keep the snow off.
		double reached = wind.strength() > 0 ? Winds.reaches(level, pos.above(), wind, false) : 1;
		int bank = (int) Math.round(bank(level, pos, wind, severity, config) * reached);

		bank = bank > usual ? Math.min(bank, usual + overDoor(level, pos)) : bank;

		if (bank > even) {
			return new Pile(bank, (double) bank / even);
		}

		if (reached < 1) {
			return new Pile(SnowDrifts.lee(even, reached, config.snow), Math.max(LEAST_BEHIND, reached));
		}

		int deep = SnowDrifts.deep(pos.getX(), pos.getZ(), SeasonService.ticks(level.getServer()) / CalendarMath.yearTicks(config.calendar), config.snow);
		int most = deep > even && inTheOpen(level, pos) ? deep : even;
		return new Pile(most, (double) most / even);
	}

	/** Whether the wind may heap anything up here: not on roofs, by doors and in villages. */
	static boolean open(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return !roof(level, pos, config) && !byDoor(level, pos)
			&& !WaterCanopy.inVillage(level, pos);
	}

	/** Layers in front of an obstacle, 0 without one. The worst storms bury low fences and windows. */
	static int bank(ServerLevel level, BlockPos pos, Wind wind, double severity, YearwheelConfig config) {
		YearwheelConfig.Snow snow = config.snow;
		int most = (int) Math.round(snow.bankLayers + (Math.max(snow.bankLayers, snow.severeBankLayers) - snow.bankLayers) * severity);
		int over = (int) Math.round(snow.bankOver * (1 + severity));
		return (int) Math.round(StormDrifts.bank(level, pos, wind, most, over, snow.bankSlope) * wind.strength());
	}

	/** Layers a heap may have over what usually lies by a door: none next to it, more with every step away. */
	static int overDoor(ServerLevel level, BlockPos pos) {
		int nearest = DOOR_SLOPE + 1;

		for (BlockPos near : BlockPos.betweenClosed(pos.offset(-DOOR_SLOPE, -1, -DOOR_SLOPE), pos.offset(DOOR_SLOPE, 1, DOOR_SLOPE))) {
			if (level.isLoaded(near) && level.getBlockState(near).is(BlockTags.DOORS)) {
				nearest = Math.min(nearest, Math.max(Math.abs(near.getX() - pos.getX()), Math.abs(near.getZ() - pos.getZ())));
			}
		}

		return nearest > DOOR_SLOPE ? 32 : Math.max(0, nearest - DOOR_DISTANCE) * 5;
	}

	private static boolean byDoor(ServerLevel level, BlockPos pos) {
		for (BlockPos near : BlockPos.betweenClosed(pos.offset(-DOOR_DISTANCE, -1, -DOOR_DISTANCE), pos.offset(DOOR_DISTANCE, 1, DOOR_DISTANCE))) {
			if (level.isLoaded(near) && level.getBlockState(near).is(BlockTags.DOORS)) {
				return true;
			}
		}

		return false;
	}

	private static boolean inTheOpen(ServerLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int x = -OPEN_DISTANCE; x <= OPEN_DISTANCE; x++) {
			for (int z = -OPEN_DISTANCE; z <= OPEN_DISTANCE; z++) {
				cursor.set(pos.getX() + x, pos.getY(), pos.getZ() + z);

				if (!level.isLoaded(cursor) || Math.abs(level.getHeight(Heightmap.Types.MOTION_BLOCKING, cursor.getX(), cursor.getZ()) - pos.getY()) > 1) {
					return false;
				}
			}
		}

		return true;
	}

	/** A roof holds more than the ground: there is air under the block that carries the snow. */
	public static int limit(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return level.getBlockState(pos.below()).is(BlockTags.LEAVES) ? config.snow.maxLeafLayers
			: roof(level, pos, config) ? config.snow.maxRoofLayers : config.snow.maxGroundLayers;
	}

	private static boolean roof(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		for (int down = 1; down <= config.snow.roofAirWithin; down++) {
			BlockPos inside = pos.below(down + 1);

			// Below the world is no room.
			if (!level.isOutsideBuildHeight(inside) && level.getBlockState(inside).isAir()) {
				return true;
			}
		}

		return false;
	}

	/** Snow that lies all year in vanilla is not melted by the season, only by sources of heat. */
	public static boolean permanent(ServerLevel level, BlockPos pos) {
		return level.getBiome(pos).value().coldEnoughToSnow(pos, level.getSeaLevel());
	}

	/** A random tick of a snow layer: takes layers away now and then, faster in warmer air. */
	public static void melt(ServerLevel level, BlockPos pos, double temperature, RandomSource random, YearwheelConfig config) {
		BlockState state = level.getBlockState(pos);
		int speed = level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);

		if (!state.is(Blocks.SNOW) || temperature <= 0 || speed <= 0 || permanent(level, pos) && Math.max(HeatField.offset(level, pos), HeatField.offset(level, pos.below())) <= 0) {
			return;
		}

		// A drift melts as one column, at the pace of a single cell: it outlasts the snow around it.
		if (layers(level.getBlockState(pos.below())) == 8) {
			return;
		}

		// On hot ground more than one layer goes at a visit: random ticks alone are too rare to keep up.
		double amount = BLOCK_VISIT / speed / (config.snow.secondsPerMelt * 20) * (1 + temperature / config.snow.meltDoublesAt);
		int melted = (int) amount + (random.nextDouble() < amount % 1 ? 1 : 0);

		if (melted > 0) {
			set(level, pos, Math.max(0, depth(level, pos) - melted));
		}
	}

	/** Snow that has lost what carried it: lands on the first thing below. */
	static void drop(ServerLevel level, BlockPos from, int layers) {
		BlockState snow = Blocks.SNOW.defaultBlockState();

		for (BlockPos pos = from; !level.isOutsideBuildHeight(pos); pos = pos.below()) {
			BlockState state = level.getBlockState(pos);

			if ((state.isAir() || state.is(Blocks.SNOW)) && (state.is(Blocks.SNOW) || snow.canSurvive(level, pos))) {
				int total = Math.min(8, layers(state) + layers);
				BlockState pile = snow.setValue(SnowLayerBlock.LAYERS, total);
				Block.pushEntitiesUp(state, pile, level, pos);
				ChunkRecords.setWeather(level, pos, pile);
				return;
			}

			// Water, fire and the like swallow it, anything else it cannot lie on as well.
			if (!state.isAir()) {
				return;
			}
		}
	}

	private static void put(ServerLevel level, BlockPos pos, BlockState state, int layers) {
		BlockState snow = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);

		if (state.is(Blocks.SNOW)) {
			Block.pushEntitiesUp(state, snow, level, pos);
		} else if (!(state.isAir() || coveredByFirstSnow(level, pos, state)) || level.getBrightness(LightLayer.BLOCK, pos) >= 10
			|| !snow.canSurvive(level, pos)) {
			return;
		}

		ChunkRecords.setWeather(level, pos, snow);
	}

	/** Fallen leaves of the mod and grass it has dried disappear under the snow. */
	private static boolean coveredByFirstSnow(ServerLevel level, BlockPos pos, BlockState state) {
		LevelChunk chunk = level.getChunkAt(pos);

		if (state.is(Blocks.LEAF_LITTER)) {
			return chunk.getAttachedOrElse(LeafLitterService.PLACED, java.util.List.of()).contains(ChunkRecords.pack(pos));
		}

		return WildPlants.isDryGrass(state) && ChunkRecords.plant(chunk, ChunkRecords.pack(pos)) != null;
	}
}
