package dev.yearwheel.nature;

import dev.yearwheel.ModBlocks;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Sand on the move: dunes on open sand, see {@link DuneModel}, and what storms leave, see {@link StormDrifts}. Both are
 * layers on top of the land. Dunes keep away from whatever somebody has built, heaps leave doors free.
 */
public final class SandDrifts {
	/** Where dunes stand, and where wind carries sand at all. */
	public static final TagKey<Biome> DUNES = biomes("dunes");
	public static final TagKey<Biome> SANDY = biomes("sandy");

	/** Heaps lie this close to a wall, dunes begin further away. */
	private static final int WALL_ROOM = 4;
	/** Layers a dune may be higher with every block away from what it must not bury. */
	private static final int TAPER = 5;
	private static final int MOST_CELLS = 4;
	/** What the wind moves in a day at most, on the steep side of a dune. */
	static final int LAYERS_PER_DAY = 8;
	private static final int STREAKS = 5003;
	/** Out of reach for {@link #TAPER}. */
	private static final byte FAR = 64;

	private SandDrifts() {
	}

	static TagKey<Biome> biomes(String name) {
		return TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(dev.yearwheel.Yearwheel.MOD_ID, name));
	}

	private static boolean isLayer(BlockState state) {
		return state.getBlock() instanceof SandLayerBlock;
	}

	/** Layers of blown sand from this cell up. */
	public static int depth(ServerLevel level, BlockPos pos) {
		BlockPos.MutableBlockPos cursor = pos.mutable();
		int depth = 0;

		for (int cell = 0; cell < MOST_CELLS; cell++, cursor.move(0, 1, 0)) {
			BlockState state = level.getBlockState(cursor);

			if (!isLayer(state)) {
				break;
			}

			depth += state.getValue(SandLayerBlock.LAYERS);

			if (state.getValue(SandLayerBlock.LAYERS) < 8) {
				break;
			}
		}

		return depth;
	}

	/** Sets the depth of the sand from a cell up, as far as there is only air above. */
	public static void set(ServerLevel level, BlockPos pos, int depth, SandLayerBlock kind) {
		int present = depth(level, pos);

		// What gets lower goes from the top, or the upper cells would lose their hold.
		for (int cell = MOST_CELLS - 1; cell >= 0 && depth < present; cell--) {
			cell(level, pos.above(cell), Math.clamp(depth - cell * 8, 0, 8), kind);
		}

		for (int cell = 0; cell < MOST_CELLS && depth > present; cell++) {
			int layers = Math.clamp(depth - cell * 8, 0, 8);

			if (layers == 0 || !cell(level, pos.above(cell), layers, kind)) {
				return;
			}
		}
	}

	private static boolean cell(ServerLevel level, BlockPos pos, int layers, SandLayerBlock kind) {
		BlockState old = level.getBlockState(pos);
		boolean sand = isLayer(old);

		if (!sand && !old.isAir()) {
			return false;
		}

		if (layers == 0) {
			if (sand) {
				ChunkRecords.set(level, pos, Blocks.AIR.defaultBlockState());
			}

			return true;
		}

		BlockState state = (sand ? old : kind.defaultBlockState()).setValue(SandLayerBlock.LAYERS, layers);

		if (state == old) {
			return true;
		}

		if (!state.canSurvive(level, pos)) {
			return false;
		}

		if (!sand || layers > old.getValue(SandLayerBlock.LAYERS)) {
			Block.pushEntitiesUp(old, state, level, pos);
		}

		ChunkRecords.set(level, pos, state);
		return true;
	}

	/**
	 * Moves the dunes of a chunk to where they belong at a date. All chunks around it have to be loaded.
	 *
	 * @param most layers a column may change by after a time nobody was here, so that one night does not bury a path
	 *             somebody has dug; 0 for the regular visit, when a column changes by a layer now and then
	 */
	public static void dunes(ServerLevel level, LevelChunk chunk, long ticks, int most, YearwheelConfig config) {
		if (!config.sand.enabled) {
			clear(level, chunk);
			return;
		}

		if (level.getGameRules().get(GameRules.RANDOM_TICK_SPEED) <= 0 || !hasDunes(chunk)) {
			return;
		}

		Ground ground = null;
		int salt = SeasonService.windSalt(level.getServer());
		RandomSource random = level.getRandom();

		for (int column = 0; column < 256; column++) {
			int x = chunk.getPos().getMinBlockX() + (column & 15);
			int z = chunk.getPos().getMinBlockZ() + (column >> 4);
			int target = config.sand.dunes && config.wind.enabled ? DuneModel.layers(x, z, ticks, salt, config) : 0;
			BlockPos pos = new BlockPos(x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1, z);
			int present = depth(level, pos);

			if (target == present || most == 0 && random.nextInt(3) != 0) {
				continue;
			}

			// Looking around is what costs, and between the dunes there is nothing to look for.
			ground = ground == null ? new Ground(level, chunk, config.sand.duneLayers) : ground;
			target = Math.min(target, ground.most(column & 15, column >> 4));

			// Close to walls and steps the sand belongs to the heaps.
			if (target < present && (ground.byWall(column & 15, column >> 4) || StormDrifts.near(level, pos, 1))
				|| target > present && WaterCanopy.inVillage(level, pos)) {
				continue;
			}

			int step = most > 0 ? Math.clamp(target - present, -most, most) : Integer.signum(target - present) * (1 + Math.abs(target - present) / 8);

			if (step != 0) {
				set(level, pos, present + step, kind(level, pos));
			}
		}
	}

	private static boolean hasDunes(LevelChunk chunk) {
		for (int x = 0; x < 16; x += 5) {
			for (int z = 0; z < 16; z += 5) {
				if (biome(chunk, x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z).is(DUNES)) {
					return true;
				}
			}
		}

		return false;
	}

	private static Holder<Biome> biome(LevelChunk chunk, int x, int y, int z) {
		return chunk.getBiome(chunk.getPos().getMinBlockX() + (x & 15), y, chunk.getPos().getMinBlockZ() + (z & 15));
	}

	private static SandLayerBlock kind(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos.below()).is(Blocks.RED_SAND) || level.getBiome(pos).is(BiomeTags.IS_BADLANDS) ? ModBlocks.BLOWN_RED_SAND : ModBlocks.BLOWN_SAND;
	}

	/** How far every column of a chunk is from walls and other things of people, and from plants, water and the end of the sand. */
	private static final class Ground {
		private final int margin;
		private final int side;
		private final byte[] fromWalls;
		private final byte[] fromEdges;

		Ground(ServerLevel level, LevelChunk chunk, int highest) {
			this.margin = Math.min(15, WALL_ROOM + (highest + TAPER - 1) / TAPER);
			this.side = 16 + 2 * this.margin;
			this.fromWalls = new byte[this.side * this.side];
			this.fromEdges = new byte[this.side * this.side];
			Arrays.fill(this.fromWalls, FAR);
			Arrays.fill(this.fromEdges, FAR);
			int[] heights = new int[this.side * this.side];
			boolean[] cactus = new boolean[this.side * this.side];
			LevelChunk[] chunks = new LevelChunk[9];

			for (int i = 0; i < 9; i++) {
				chunks[i] = level.getChunkSource().getChunkNow(chunk.getPos().x() + i % 3 - 1, chunk.getPos().z() + i / 3 - 1);
			}

			BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

			for (int i = 0; i < heights.length; i++) {
				int x = i % this.side - this.margin;
				int z = i / this.side - this.margin;
				LevelChunk at = chunks[(x >> 4) + 1 + ((z >> 4) + 1) * 3];

				if (at == null) {
					this.fromWalls[i] = 0;
					continue;
				}

				heights[i] = at.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
				cursor.set(at.getPos().getMinBlockX() + (x & 15), heights[i], at.getPos().getMinBlockZ() + (z & 15));
				BlockState below = at.getBlockState(cursor);
				BlockState on = at.getBlockState(cursor.move(0, 1, 0));
				cactus[i] = below.is(Blocks.CACTUS);
				boolean sand = below.is(Blocks.SAND) || below.is(Blocks.RED_SAND);
				boolean natural = sand || cactus[i] || !below.getFluidState().isEmpty() || below.is(WorldClimate.NATURAL_TERRAIN);
				boolean free = on.isAir() || isLayer(on);

				if (!natural || !free && !on.canBeReplaced() && !on.is(Blocks.SUGAR_CANE)) {
					this.fromWalls[i] = 0;
				} else if (!sand || !free || !biome(at, x, heights[i], z).is(DUNES)) {
					this.fromEdges[i] = 0;
				}
			}

			for (int i = 0; i < heights.length; i++) {
				if (i % this.side + 1 < this.side) {
					this.cliff(heights, cactus, i, i + 1);
				}

				if (i + this.side < heights.length) {
					this.cliff(heights, cactus, i, i + this.side);
				}
			}

			this.spread(this.fromWalls);
			this.spread(this.fromEdges);
		}

		private void cliff(int[] heights, boolean[] cactus, int one, int other) {
			if (!cactus[one] && !cactus[other] && Math.abs(heights[one] - heights[other]) > 1) {
				this.fromWalls[one] = 0;
				this.fromWalls[other] = 0;
			}
		}

		/** Distances in steps to any of the eight neighbours, in two sweeps. */
		private void spread(byte[] distance) {
			for (int i = 0; i < distance.length; i++) {
				int x = i % this.side;
				this.nearer(distance, i, x > 0 ? i - 1 : -1);
				this.nearer(distance, i, i - this.side);
				this.nearer(distance, i, x > 0 ? i - this.side - 1 : -1);
				this.nearer(distance, i, x + 1 < this.side ? i - this.side + 1 : -1);
			}

			for (int i = distance.length - 1; i >= 0; i--) {
				int x = i % this.side;
				this.nearer(distance, i, x + 1 < this.side ? i + 1 : -1);
				this.nearer(distance, i, i + this.side);
				this.nearer(distance, i, x + 1 < this.side ? i + this.side + 1 : -1);
				this.nearer(distance, i, x > 0 ? i + this.side - 1 : -1);
			}
		}

		private void nearer(byte[] distance, int at, int other) {
			if (other >= 0 && other < distance.length && distance[other] + 1 < distance[at]) {
				distance[at] = (byte) (distance[other] + 1);
			}
		}

		private int index(int x, int z) {
			return x + this.margin + (z + this.margin) * this.side;
		}

		int most(int x, int z) {
			int i = this.index(x, z);
			return Math.max(0, Math.min((this.fromEdges[i] - 1) * TAPER, (this.fromWalls[i] - WALL_ROOM) * TAPER));
		}

		boolean byWall(int x, int z) {
			return this.fromWalls[this.index(x, z)] <= WALL_ROOM;
		}
	}

	/**
	 * A sandstorm at the cell above the ground: heaps grow before whatever it blows at, streaks along the wind lie on open
	 * sand, and what an earlier wind has left in its way goes.
	 *
	 * @param layers a column may change by
	 * @return whether it has changed
	 */
	static boolean blow(ServerLevel level, BlockPos pos, Wind wind, double severity, int layers, YearwheelConfig config) {
		int present = depth(level, pos);
		int wanted = Math.max(bank(level, pos, wind, severity, config), streak(level, pos, wind, severity, config));

		if (wanted > present) {
			int target = Math.min(wanted, heap(level, pos, wind, severity, config));

			if (target > present) {
				set(level, pos, Math.min(target, present + layers), kind(level, pos));
				return true;
			}
		} else if (wanted == 0 && present > 0) {
			int left = Math.max(rest(level, pos, config), present - layers);

			if (left < present && Winds.reaches(level, pos.above(), wind, false) > 0.6) {
				set(level, pos, left, kind(level, pos));
				return true;
			}
		}

		return false;
	}

	/** Layers a storm can heap up in a column. */
	public static int heap(ServerLevel level, BlockPos pos, Wind wind, double severity, YearwheelConfig config) {
		int bank = bank(level, pos, wind, severity, config);
		int streak = streak(level, pos, wind, severity, config);

		if (bank <= 0 && streak <= 0 || level.getBlockState(pos.below()).is(BlockTags.LEAVES) || !SeasonSnow.open(level, pos, config)) {
			return 0;
		}

		double reached = Winds.reaches(level, pos.above(), wind, false);
		int layers = Math.max((int) Math.round(bank * reached), reached > 0.8 ? streak : 0);
		return Math.min(layers, SeasonSnow.overDoor(level, pos));
	}

	private static int bank(ServerLevel level, BlockPos pos, Wind wind, double severity, YearwheelConfig config) {
		YearwheelConfig.Sand sand = config.sand;
		int most = (int) Math.round(sand.heapLayers + (Math.max(sand.heapLayers, sand.severeHeapLayers) - sand.heapLayers) * severity);
		return (int) Math.round(StormDrifts.bank(level, pos, wind, most, (int) Math.round(6 * severity), sand.heapSlope) * wind.strength());
	}

	/** Low streaks on open sand. They keep to one of eight directions, or they would run about while the wind turns. */
	private static int streak(ServerLevel level, BlockPos pos, Wind wind, double severity, YearwheelConfig config) {
		int side = (int) Math.round(wind.from() / 45) % 8;
		Wind even = Wind.from(side * 45, 1);
		double along = pos.getX() * even.x() + pos.getZ() * even.z();
		double across = pos.getZ() * even.x() - pos.getX() * even.z();
		double noise = SnowDrifts.noise(along / 14, across / 3.5, STREAKS + side);

		if (noise <= 0.5) {
			return 0;
		}

		BlockState below = level.getBlockState(pos.below());
		return below.is(Blocks.SAND) || below.is(Blocks.RED_SAND) || below.is(WorldClimate.NATURAL_TERRAIN)
			? (int) Math.round(Math.min(1, (noise - 0.5) / 0.3) * config.sand.streakLayers * (1 + severity)) : 0;
	}

	/** What lies in a column for good: the dune, but none at walls. */
	private static int rest(ServerLevel level, BlockPos pos, YearwheelConfig config) {
		return config.sand.dunes && config.wind.enabled && level.getBiome(pos).is(DUNES) && !StormDrifts.near(level, pos, 16)
			? DuneModel.layers(pos.getX(), pos.getZ(), SeasonService.ticks(level.getServer()), SeasonService.windSalt(level.getServer()), config) : 0;
	}

	/** After a storm its heaps get lower, little by little. */
	static void settle(ServerLevel level, LevelChunk chunk, double layers, YearwheelConfig config) {
		if (layers <= 0) {
			return;
		}

		for (int column = 0; column < 256; column++) {
			int lost = StormDrifts.round(level.getRandom(), layers);

			if (lost > 0) {
				BlockPos pos = top(chunk, column);
				int present = depth(level, pos);
				int left = present == 0 ? 0 : Math.max(rest(level, pos, config), present - lost);

				if (left < present) {
					set(level, pos, left, kind(level, pos));
				}
			}
		}
	}

	/** The last storm over a chunk nobody was near, and the days since: the sand lies as if somebody had been here. */
	static void catchUp(ServerLevel level, LevelChunk chunk, long from, long ticks, YearwheelConfig config) {
		if (!config.sand.enabled || level.getGameRules().get(GameRules.RANDOM_TICK_SPEED) <= 0) {
			return;
		}

		long storm = SeasonService.lastStorm(level.getServer());

		if (storm >= from && storm < ticks && config.weather.sandstorms && config.wind.enabled) {
			Wind wind = Winds.ofStorm(level, storm);
			double severity = Winds.severity(level, storm);

			for (int column = 0; column < 256; column++) {
				BlockPos pos = top(chunk, column);
				Holder<Biome> biome = level.getBiome(pos);

				if (biome.is(SANDY) && !WorldClimate.wet(biome, storm, config)) {
					blow(level, pos, wind, severity, MOST_CELLS * 8, config);
				}
			}
		}

		settle(level, chunk, (double) (ticks - Math.clamp(storm, from, ticks)) / CalendarMath.DAY_TICKS * 20 * config.sand.heapFade, config);
	}

	private static BlockPos top(LevelChunk chunk, int column) {
		int x = column & 15;
		int z = column >> 4;
		return new BlockPos(chunk.getPos().getMinBlockX() + x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1, chunk.getPos().getMinBlockZ() + z);
	}

	/** Takes all blown sand of a chunk away: the land below is as it was. */
	public static int clear(ServerLevel level, LevelChunk chunk) {
		int count = 0;
		LevelChunkSection[] sections = chunk.getSections();

		for (int index = sections.length - 1; index >= 0; index--) {
			LevelChunkSection section = sections[index];

			if (section.hasOnlyAir() || !section.maybeHas(SandDrifts::isLayer)) {
				continue;
			}

			int bottom = chunk.getSectionYFromSectionIndex(index) << 4;

			for (int cell = 4095; cell >= 0; cell--) {
				if (isLayer(section.getBlockState(cell & 15, cell >> 8, cell >> 4 & 15))) {
					ChunkRecords.set(level, new BlockPos(chunk.getPos().getMinBlockX() + (cell & 15), bottom + (cell >> 8),
						chunk.getPos().getMinBlockZ() + (cell >> 4 & 15)), Blocks.AIR.defaultBlockState());
					count++;
				}
			}
		}

		return count;
	}
}
