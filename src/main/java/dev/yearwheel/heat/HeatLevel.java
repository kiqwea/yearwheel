package dev.yearwheel.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Heat in one world, around its players. Only sections that hold a source or got warm from one take part. Nothing is
 * saved: after a restart rooms warm up again in a few minutes.
 *
 * <p>A step of the field is spread over several ticks. If it does not fit, the step takes longer and distant sections
 * are computed less often, so a big base slows the heat down and not the server.
 */
public final class HeatLevel {
	private static final int SECOND = 20;
	private static final int SCANS_PER_TICK = 24;
	/** Heat is not saved. Whoever joins or comes from afar does not wait so long for their home to get warm again. */
	private static final int HURRY_SECONDS = 120;
	/** About what a player with a big base and lava below it needs. */
	private static final int PLAYER_SECTIONS = 200;
	private static final int AMBIENT_STEPS = 40;
	/** A still section is looked at once in this many steps. */
	private static final int STILL_STEPS = 8;
	private static final float STILL = 0.001F;
	/** Smoke this thick at the border goes on into the next section; thinner everywhere, it is forgotten. */
	private static final float SMOKE_SPREAD = 0.02F;
	private static final int NEW_SMOKE_STEPS = 8;
	private static final int LIGHT_TICKS = 20;
	private static final int DRAUGHT_SECTIONS = 9;
	/** Instead of a share: open fires smoke as much as they like. */
	private static final float OPEN_FIRE = 2;

	private final ServerLevel level;
	private final YearwheelConfig.Heat config;
	private final ToDoubleFunction<BlockPos> climate;
	private final HeatKernel.Rates rates;
	private final double[] targets = new double[HeatMaterial.COUNT];
	private final double[] airTargets = new double[HeatMaterial.COUNT];
	private final float[] toAir = new float[HeatMaterial.COUNT];
	private final int lightReach;

	private final Long2ObjectOpenHashMap<HeatSection> sections = new Long2ObjectOpenHashMap<>();
	/** Sections near players and the step since when they are. */
	private Long2IntOpenHashMap covered = new Long2IntOpenHashMap();
	private final LongArrayFIFOQueue toScan = new LongArrayFIFOQueue();
	private final LongOpenHashSet toScanSet = new LongOpenHashSet();
	/** Sections with a source that had to stay out. */
	private final LongOpenHashSet refused = new LongOpenHashSet();
	private final List<SectionPos> held = new ArrayList<>();

	private final float[] scratch = new float[HeatKernel.SIZE];
	private final BlockPos.MutableBlockPos draughtCursor = new BlockPos.MutableBlockPos();
	private final Draught draught = new Draught(new Draught.Blocks() {
		@Override
		public boolean air(int x, int y, int z) {
			BlockState state = HeatLevel.this.stateAt(HeatLevel.this.draughtCursor.set(x, y, z));
			return state != null && HeatMaterial.isAir(BlockHeat.material(BlockHeat.code(state)));
		}

		@Override
		public boolean open(int x, int y, int z) {
			LevelChunk chunk = HeatLevel.this.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
			return chunk != null && y > chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
		}
	});
	private final OpenSky sky;
	private final List<HeatSection> queue = new ArrayList<>();
	private int queued;
	private boolean stepping;
	private int step;
	private Wind wind = Wind.CALM;
	private double windShare;
	private long tick;
	private long nextStep;
	private int hurryUntil;

	private final long[] times = new long[100];
	private int thinning = 1;

	/** @param climate background temperature of a block */
	public HeatLevel(ServerLevel level, YearwheelConfig.Heat config, ToDoubleFunction<BlockPos> climate) {
		this.level = level;
		this.sky = new OpenSky(level);
		this.config = config;
		this.climate = climate;
		this.rates = HeatRates.of(config);
		this.covered.defaultReturnValue(-1);

		for (byte material = HeatMaterial.FIRST_SOURCE; material < HeatMaterial.COUNT; material++) {
			YearwheelConfig.HeatSource source = HeatRates.source(config, material);
			this.targets[material] = source.temperature;
			this.airTargets[material] = source.air;
			this.toAir[material] = (float) source.toAir;
		}

		this.lightReach = (int) Math.ceil(Math.max(config.candlelight.getLast()[0], Math.max(config.torchlight.getLast()[0], config.firelight.getLast()[0])));
	}

	// ---- What others ask for

	/** Degrees the sources add at a block. */
	public double offset(BlockPos pos) {
		HeatSection section = this.sections.get(SectionPos.asLong(pos));
		return section == null ? 0 : this.offset(section, HeatKernel.index(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15));
	}

	private double offset(HeatSection section, int cell) {
		double value = section.now == null ? 0 : section.now[cell];

		if (section.torchlight != null && section.torchlight[cell] > 0) {
			value = Math.max(value, Math.min(section.torchlight[cell], this.config.torchLimit - this.ambient(section, cell)));
		}

		if (section.firelight != null && section.firelight[cell] > 0) {
			value = Math.max(value, Math.min(section.firelight[cell], this.config.fireLimit - this.ambient(section, cell)));
		}

		return value;
	}

	/** Thickness of the smoke in a block from 0 to 1. */
	public double smoke(BlockPos pos) {
		HeatSection section = this.sections.get(SectionPos.asLong(pos));
		return section == null || section.smoke == null ? 0 : Math.min(1, thickness(section, HeatKernel.index(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15)));
	}

	/** It goes up a chimney in puffs, so every other step a cell there is empty: the mean of the last two steps. */
	private static float thickness(HeatSection section, int cell) {
		return section.computedSmoke ? (section.smoke[cell] + section.smokeNext[cell]) / 2 : section.smoke[cell];
	}

	public interface SmokeSink {
		void accept(BlockPos pos, float thickness);
	}

	/** Smoke under roofs and in chimneys within a distance, at least this thick. Outdoors the game shows smoke of its own. */
	public void smoky(BlockPos center, int distance, float atLeast, SmokeSink sink) {
		for (HeatSection section : this.sections.values()) {
			if (section.smoke == null || section.materials == null || far(section, center, distance)) {
				continue;
			}

			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					int cell = HeatKernel.index(0, y, z);

					for (int x = 0; x < 16; x++, cell++) {
						if (section.materials[cell] == HeatMaterial.AIR && thickness(section, cell) >= atLeast) {
							sink.accept(position(section, cell), Math.min(1, thickness(section, cell)));
						}
					}
				}
			}
		}
	}

	/** What a wall takes from the air next to it in a step, for every degree. */
	double airTo(byte material) {
		return this.rates.exchange()[HeatMaterial.AIR << HeatKernel.SHIFT | material];
	}

	public double temperature(BlockPos pos) {
		return this.climate.applyAsDouble(pos) + this.offset(pos);
	}

	/** Whether the field around a block has had the time to form, so its answer can be trusted. */
	public boolean settled(BlockPos pos) {
		return this.coveredSteps(SectionPos.asLong(pos)) >= this.config.settleSeconds * SECOND / this.config.stepTicks;
	}

	public boolean covered(long section) {
		return this.covered.containsKey(section);
	}

	/** For how many steps a section has been near a player. */
	public int coveredSteps(long section) {
		int since = this.covered.get(section);
		return since < 0 ? 0 : this.step - since;
	}

	/** Whether there is any heat to speak of in a section. */
	public boolean active(long section) {
		return this.sections.containsKey(section);
	}

	public int stepsPerMinute() {
		return 60 * SECOND / this.config.stepTicks;
	}

	public record Load(int sections, int warm, double averageMs, double worstMs, int thinning) {
	}

	public Load load() {
		int warm = 0;

		for (HeatSection section : this.sections.values()) {
			warm += section.now != null ? 1 : 0;
		}

		return new Load(this.sections.size(), warm, Arrays.stream(this.times).average().orElse(0) / 1e6, Arrays.stream(this.times).max().orElse(0) / 1e6,
			this.thinning);
	}

	public interface GlowSink {
		void accept(BlockPos pos, double temperature);
	}

	/** Solid blocks hot enough to glow within a distance. */
	public void glowing(BlockPos center, int distance, GlowSink sink) {
		for (HeatSection section : this.sections.values()) {
			if (!section.glowing || section.now == null || section.materials == null || far(section, center, distance)) {
				continue;
			}

			for (int y = 0; y < 16; y++) {
				for (int z = 0; z < 16; z++) {
					for (int x = 0; x < 16; x++) {
						int cell = HeatKernel.index(x, y, z);

						if (this.glows(section, cell) && visible(section.materials, cell)) {
							sink.accept(new BlockPos((section.x << 4) + x, (section.y << 4) + y, (section.z << 4) + z),
								section.now[cell] + this.ambient(section, cell));
						}
					}
				}
			}
		}
	}

	private boolean glows(HeatSection section, int cell) {
		byte material = section.materials[cell];
		// The cheap comparison first: hardly any cell is hot.
		return section.now[cell] > this.config.glowAbove - 60 && !HeatMaterial.isAir(material) && !HeatMaterial.isSource(material)
			&& !HeatMaterial.isWater(material) && section.now[cell] + this.ambient(section, cell) > this.config.glowAbove;
	}

	private static boolean visible(byte[] materials, int cell) {
		for (int neighbour : HeatKernel.NEIGHBOURS) {
			byte material = materials[cell + neighbour];

			if (HeatMaterial.isAir(material) || material == HeatMaterial.GLASS || HeatMaterial.isWater(material)) {
				return true;
			}
		}

		return false;
	}

	/** Whether a block burns the feet of those who walk on it: the same blocks that can be seen to glow. */
	public boolean burns(BlockPos pos) {
		HeatSection section = this.sections.get(SectionPos.asLong(pos));
		return section != null && section.now != null && section.materials != null
			&& this.glows(section, HeatKernel.index(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15));
	}

	/** Surfaces of water warm enough to steam in the air above them. */
	public void steaming(BlockPos center, int distance, Consumer<BlockPos> sink) {
		for (HeatSection section : this.sections.values()) {
			if (section.now == null || section.materials == null || far(section, center, distance)) {
				continue;
			}

			for (IntArrayList cells : List.of(section.sources, section.pools)) {
				for (int cell : cells) {
					if (HeatMaterial.isWater(section.materials[cell]) && HeatMaterial.isAir(section.materials[cell + HeatKernel.Y])
						&& section.now[cell] + this.ambient(section, cell) >= this.config.steamAbove) {
						BlockPos pos = position(section, cell);

						if (this.temperature(pos.above()) <= this.config.steamBelow) {
							sink.accept(pos);
						}
					}
				}
			}
		}
	}

	public interface FrostSink {
		/** @param cold temperature of the air on the cold side */
		void accept(BlockPos pos, Direction.Axis axis, double cold);
	}

	/** Single panes between frost and a warm room. A second pane, right behind or after a gap of one block, keeps both clear. */
	public void frosted(BlockPos center, int distance, FrostSink sink) {
		for (HeatSection section : this.sections.values()) {
			if (section.now == null || section.windows.isEmpty() || far(section, center, distance)) {
				continue;
			}

			for (int cell : section.windows) {
				BlockPos pos = position(section, cell);

				for (Direction.Axis axis : Direction.Axis.VALUES) {
					Direction side = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);

					if (!this.airBefore(pos, side) || !this.airBefore(pos, side.getOpposite())) {
						continue;
					}

					double a = this.temperature(pos.relative(side));
					double b = this.temperature(pos.relative(side, -1));

					if (Math.min(a, b) <= this.config.frostBelow && Math.max(a, b) >= this.config.frostInside) {
						sink.accept(pos, axis, Math.min(a, b));
						break;
					}
				}
			}
		}
	}

	/** Air on this side of a pane, and no other pane behind it. */
	private boolean airBefore(BlockPos pane, Direction side) {
		BlockState next = this.stateAt(pane.relative(side));
		BlockState second = this.stateAt(pane.relative(side, 2));
		return next != null && HeatMaterial.isAir(BlockHeat.material(BlockHeat.code(next)))
			&& (second == null || BlockHeat.material(BlockHeat.code(second)) != HeatMaterial.GLASS);
	}

	private static boolean far(HeatSection section, BlockPos center, int distance) {
		return Math.abs((section.x << 4) + 8 - center.getX()) > distance + 8 || Math.abs((section.z << 4) + 8 - center.getZ()) > distance + 8
			|| Math.abs((section.y << 4) + 8 - center.getY()) > distance + 8;
	}

	private static BlockPos position(HeatSection section, int cell) {
		return new BlockPos((section.x << 4) + cellX(cell), (section.y << 4) + cellY(cell), (section.z << 4) + cellZ(cell));
	}

	/** Keeps the surroundings of a block computed without a player, for tests. */
	public void hold(BlockPos pos) {
		this.held.add(SectionPos.of(pos));
	}

	/** Reads all blocks anew, for tests with a field of their own that nobody tells about changes. */
	public void lookAgain() {
		this.sections.values().forEach(section -> section.blocksChanged = true);
	}

	public void release() {
		this.held.clear();
	}

	// ---- Time

	public void tick() {
		long start = System.nanoTime();
		long limit = start + (long) (this.config.hardLimitMs * 1e6);
		this.tick++;

		if (this.tick % SECOND == 1) {
			this.cover();

			if (NatureService.active(this.level)) {
				this.makeGlass();
			}
		}

		this.scan(SCANS_PER_TICK);
		this.rebuild(start + (long) (this.config.budgetMs * 0.5e6), false);

		if (!this.stepping && this.tick >= this.nextStep) {
			this.begin();
			// Somebody has just come: their fires have burned all the time, so the first minutes pass faster.
			this.nextStep = this.tick + (this.step < this.hurryUntil ? 1 : this.config.stepTicks);
		}

		if (this.stepping) {
			int ticksLeft = (int) Math.max(1, this.nextStep - this.tick);
			int until = this.queued + Math.ceilDiv(this.queue.size() - this.queued, ticksLeft);

			while (this.queued < until && System.nanoTime() < limit) {
				this.compute(this.queue.get(this.queued++));
			}

			if (this.queued >= this.queue.size()) {
				this.end();
			}
		}

		this.times[(int) (this.tick % this.times.length)] = System.nanoTime() - start;

		if (this.tick % this.times.length == 0) {
			double average = Arrays.stream(this.times).average().orElse(0) / 1e6;

			if (average > this.config.budgetMs) {
				this.thinning = Math.min(16, this.thinning * 2);
			} else if (average < this.config.budgetMs * 0.4) {
				this.thinning = Math.max(1, this.thinning / 2);
			}
		}
	}

	/** Runs whole steps at once, for tests. */
	public void advance(int steps) {
		while (this.stepping && this.queued < this.queue.size()) {
			this.compute(this.queue.get(this.queued++));
		}

		if (this.stepping) {
			this.end();
		}

		this.cover();

		for (int i = 0; i < steps; i++) {
			this.scan(Integer.MAX_VALUE);
			this.rebuild(Long.MAX_VALUE, true);
			this.begin();
			this.queue.forEach(this::compute);
			this.end();
		}
	}

	private void begin() {
		this.wind = Winds.at(this.level);
		this.windShare = Yearwheel.config().wind.smoke;
		this.stepping = true;
		this.queued = 0;
		this.queue.clear();

		for (HeatSection section : this.sections.values()) {
			section.computed = false;

			if (this.step - section.ambientStep >= AMBIENT_STEPS) {
				Arrays.fill(section.ambient, Float.NaN);
				// Not all sections in the same tick.
				section.ambientStep = this.step + this.level.getRandom().nextInt(AMBIENT_STEPS / 2);
				this.setSources(section);
				this.draw(section);
				// A chimney may go on into a chunk that has only now been loaded.
				section.draughts = null;
			}

			if (section.now == null && section.smoke == null || section.materials == null) {
				continue;
			}

			int turn = this.step + (int) (section.key ^ section.key >>> 20);

			int every = Math.max(this.still(section) ? STILL_STEPS : 1, section.distance > 1 ? this.thinning : 1);

			if (turn % every != 0) {
				continue;
			}

			// Other pairs of cells trade every time, also in a section whose turn only comes on even steps.
			section.odd = (this.step / every & 1) == 1;

			this.queue.add(section);
		}
	}

	private boolean still(HeatSection section) {
		if (section.change > STILL) {
			return false;
		}

		for (int side = 0; side < 6; side++) {
			HeatSection other = this.neighbour(section, side);

			if (other != null && (other.now != null || other.smoke != null) && other.change > STILL) {
				return false;
			}
		}

		return true;
	}

	private void compute(HeatSection section) {
		if (section.materials == null) {
			return;
		}

		section.computedHeat = section.now != null;
		section.computedSmoke = section.smoke != null;
		float most = section.computedHeat ? this.computeHeat(section) : 0;

		if (section.computedSmoke) {
			most = Math.max(most, this.computeSmoke(section));
		}

		section.change = most;
		section.computed = true;
	}

	private float computeSmoke(HeatSection section) {
		section.smokeSteps++;
		System.arraycopy(section.smoke, 0, this.scratch, 0, HeatKernel.SIZE);

		for (int side = 0; side < 6; side++) {
			HeatSection other = this.neighbour(section, side);
			float[] values = other == null ? null : other.smoke;
			int from = FACE_OUTSIDE[side];
			int inside = FACE_INSIDE[side ^ 1];
			// Too far up from the players to be computed at all: smoke leaves a tall chimney there, or it would pile up in it.
			float nobody = side == 1 && !this.covered.containsKey(SectionPos.asLong(section.x, section.y + 1, section.z)) ? 0 : SmokeKernel.ABSENT;

			for (int a = 0; a < 16; a++) {
				for (int b = 0; b < 16; b++) {
					int shift = a * FACE_A[side] + b * FACE_B[side];
					this.scratch[from + shift] = values == null ? nobody : values[inside + shift];
				}
			}
		}

		if (section.draughts == null) {
			section.draughts = new byte[HeatKernel.SIZE];
			this.draught.find(section.draughts, section.x, section.y, section.z, this.config.smoke.draughtReach);
		}

		SmokeKernel.rise(this.scratch, section.materials, section.draughts, this.config.smoke, section.odd);
		SmokeKernel.blow(this.scratch, section.materials, section.draughts, this.wind.x() * this.wind.strength() * this.windShare, this.wind.z() * this.wind.strength() * this.windShare);
		SmokeKernel.step(this.scratch, section.smokeNext, section.materials, section.draughts, this.config.smoke);

		for (int i = 0; i < section.smokers.size(); i++) {
			int cell = section.smokers.getInt(i);
			section.smokeNext[cell] = Math.min(SmokeKernel.full(section.draughts[cell], section.materials[cell]), section.smokeNext[cell] + section.smokeAmounts.getFloat(i) * Math.min(1, section.smokeShares.getFloat(i)));
		}

		float most = 0;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					most = Math.max(most, Math.abs(section.smokeNext[cell] - section.smoke[cell]));
				}
			}
		}

		return most;
	}

	private float computeHeat(HeatSection section) {
		System.arraycopy(section.now, 0, this.scratch, 0, HeatKernel.SIZE);

		for (int side = 0; side < 6; side++) {
			HeatSection other = this.neighbour(section, side);
			float[] values = other == null ? null : other.now;
			int from = FACE_OUTSIDE[side];
			int inside = FACE_INSIDE[side ^ 1];

			for (int a = 0; a < 16; a++) {
				for (int b = 0; b < 16; b++) {
					int shift = a * FACE_A[side] + b * FACE_B[side];
					this.scratch[from + shift] = values == null ? 0 : values[inside + shift];
				}
			}
		}

		HeatKernel.rise(this.scratch, section.materials, this.rates, section.odd);
		HeatKernel.step(this.scratch, section.next, section.materials, this.rates);

		for (int i = 0; i < section.heated.size(); i += 2) {
			int cell = section.heated.getInt(i);
			int source = section.heated.getInt(i + 1);
			float gap = (float) (this.airTargets[source] - this.ambient(section, cell)) - section.next[cell];

			// Fire never cools the air and ice never warms it.
			if (this.targets[source] > 0 ? gap > 0 : gap < 0) {
				section.next[cell] += gap * this.toAir[source];
			}
		}

		for (int i = 0; i < section.draughty.size(); i++) {
			section.next[section.draughty.getInt(i)] *= section.draught.getFloat(i);
		}

		for (int cell : section.pools) {
			section.next[cell] = Math.min(section.next[cell], (float) (this.config.boiling - this.ambient(section, cell)));
		}

		float most = 0;

		// Measured against the field itself: rising air alone trades places for ever without changing anything.
		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					most = Math.max(most, Math.abs(section.next[cell] - section.now[cell]));
				}
			}
		}

		return most;
	}

	private void end() {
		List<HeatSection> done = new ArrayList<>(this.queue.size());

		for (HeatSection section : this.queue) {
			if (!section.computed) {
				continue;
			}

			if (section.computedHeat && section.now != null) {
				float[] old = section.now;
				section.now = section.next;
				section.next = old;
			}

			if (section.computedSmoke && section.smoke != null) {
				float[] old = section.smoke;
				section.smoke = section.smokeNext;
				section.smokeNext = old;
			}

			done.add(section);
		}

		for (HeatSection section : done) {
			if (section.smoke != null && !section.flues.isEmpty()) {
				this.warmThroughChimneys(section);
			}
		}

		for (HeatSection section : done) {
			if ((this.step + section.key & 3) == 0 || section.change <= STILL) {
				if (section.computedSmoke && section.smoke != null) {
					this.inspectSmoke(section);
				}

				// What a neighbour has only just warmed or filled has not had a step yet and looks empty.
				if (section.computedHeat && section.now != null) {
					this.inspect(section);
				} else if (section.now == null && !section.needed()) {
					this.sections.remove(section.key);
				}
			}
		}

		this.step++;
		this.stepping = false;
		this.queue.clear();
	}

	/** A wall with smoke on one side warms the air on the other. Wool and the like keep it in. */
	private void warmThroughChimneys(HeatSection section) {
		YearwheelConfig.Smoke smoke = this.config.smoke;

		for (int cell : section.flues) {
			float thick = thickness(section, cell);

			if (thick < smoke.pipeFrom) {
				continue;
			}

			// The four sides come after down and up.
			for (int side = 2; side < 6; side++) {
				int wall = cell + SIDE_X[side] * HeatKernel.X + SIDE_Z[side] * HeatKernel.Z;

				if (section.materials[wall] == HeatMaterial.INSULATOR) {
					continue;
				}

				int x = (section.x << 4) + cellX(cell) + 2 * SIDE_X[side];
				int y = (section.y << 4) + cellY(cell);
				int z = (section.z << 4) + cellZ(cell) + 2 * SIDE_Z[side];
				HeatSection room = this.open(x >> 4, y >> 4, z >> 4);

				if (room == null) {
					continue;
				}

				if (room.materials == null) {
					room.warm();
					continue;
				}

				int at = HeatKernel.index(x & 15, y & 15, z & 15);

				if (room.materials[at] != HeatMaterial.AIR) {
					continue;
				}

				room.warm();
				double gap = smoke.pipeTemperature - this.ambient(room, at) - room.now[at];

				if (gap > 0) {
					float added = (float) (gap * smoke.pipeRate * Math.min(1, 2 * thick));
					room.now[at] += added;
					room.change = Math.max(room.change, added);
				}
			}
		}
	}

	/** Spreads smoke to the neighbours and forgets a section that has cleared. */
	private void inspectSmoke(HeatSection section) {
		float most = 0;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					most = Math.max(most, thickness(section, cell));
				}
			}
		}

		// What comes up a chimney crosses the border only every other step: give it time to arrive.
		if (most < SMOKE_SPREAD && section.smokers.isEmpty() && section.smokeSteps >= NEW_SMOKE_STEPS) {
			section.smoke = null;
			section.smokeNext = null;
			return;
		}

		for (int side = 0; side < 6; side++) {
			HeatSection other = this.neighbour(section, side);

			if (other != null && other.smoke != null) {
				continue;
			}

			boolean reaches = false;

			for (int a = 0; a < 16 && !reaches; a++) {
				for (int b = 0; b < 16; b++) {
					int cell = FACE_INSIDE[side] + a * FACE_A[side] + b * FACE_B[side];

					if (thickness(section, cell) > SMOKE_SPREAD && HeatMaterial.isAir(section.materials[cell + SIDE_X[side] * HeatKernel.X
						+ SIDE_Y[side] * HeatKernel.Y + SIDE_Z[side] * HeatKernel.Z])) {
						reaches = true;
						break;
					}
				}
			}

			if (reaches) {
				HeatSection next = this.open(section.x + SIDE_X[side], section.y + SIDE_Y[side], section.z + SIDE_Z[side]);

				if (next != null) {
					next.fill();
				}
			}
		}
	}

	/** Looks for glowing blocks, spreads to the neighbours and lets go of a section that has cooled down. */
	private void inspect(HeatSection section) {
		float most = 0;
		section.glowing = false;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					float value = Math.abs(section.now[cell]);

					if (value > most) {
						most = value;
					}

					section.glowing |= value > this.config.glowAbove - 60 && this.glows(section, cell);
				}
			}
		}

		if (most < this.config.spreadAbove / 2 && !section.strong) {
			section.now = null;
			section.next = null;

			if (!section.needed()) {
				this.sections.remove(section.key);
			}

			return;
		}

		if (most < this.config.spreadAbove) {
			return;
		}

		for (int side = 0; side < 6; side++) {
			HeatSection other = this.neighbour(section, side);

			if (other != null && other.now != null) {
				continue;
			}

			float edge = 0;

			for (int a = 0; a < 16; a++) {
				for (int b = 0; b < 16; b++) {
					edge = Math.max(edge, Math.abs(section.now[FACE_INSIDE[side] + a * FACE_A[side] + b * FACE_B[side]]));
				}
			}

			if (edge > this.config.spreadAbove) {
				HeatSection next = this.open(section.x + SIDE_X[side], section.y + SIDE_Y[side], section.z + SIDE_Z[side]);

				if (next != null) {
					next.warm();
				}
			}
		}
	}

	// ---- Which sections take part

	/** Sections near players; those that were near a moment ago may be a chunk farther away. */
	private void cover() {
		Long2IntOpenHashMap next = new Long2IntOpenHashMap(this.covered.size());
		next.defaultReturnValue(-1);

		for (HeatSection section : this.sections.values()) {
			section.distance = Integer.MAX_VALUE;
		}

		for (ServerPlayer player : this.level.players()) {
			this.cover(SectionPos.of(player.blockPosition()), next);
		}

		for (SectionPos center : this.held) {
			this.cover(center, next);
		}

		this.covered = next;
		this.sections.values().removeIf(section -> !next.containsKey(section.key));

		for (HeatSection section : this.sections.values()) {
			for (int side = 0; section.unseen != 0 && side < 6; side++) {
				if ((section.unseen & 1 << side) != 0 && this.level.getChunkSource().getChunkNow(section.x + SIDE_X[side], section.z + SIDE_Z[side]) != null) {
					section.blocksChanged = true;
				}
			}
		}

		if (!this.refused.isEmpty() && this.sections.size() < this.mostSections()) {
			this.refused.forEach(this::scanLater);
			this.refused.clear();
		}
	}

	private void cover(SectionPos center, Long2IntOpenHashMap next) {
		if (!this.covered.containsKey(center.asLong())) {
			this.hurryUntil = this.step + HURRY_SECONDS * SECOND / this.config.stepTicks;
		}

		int radius = this.config.radiusChunks + 1;
		int height = this.config.radiusSections + 1;

		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (this.level.getChunkSource().getChunkNow(center.x() + x, center.z() + z) == null) {
					continue;
				}

				for (int y = -height; y <= height; y++) {
					int sectionY = center.y() + y;

					if (sectionY < this.level.getMinSectionY() || sectionY > this.level.getMaxSectionY()) {
						continue;
					}

					long key = SectionPos.asLong(center.x() + x, sectionY, center.z() + z);
					int since = this.covered.get(key);

					if (since >= 0) {
						next.put(key, since);
					} else if (Math.abs(x) < radius && Math.abs(z) < radius && Math.abs(y) < height && !next.containsKey(key)) {
						next.put(key, this.step);
						this.scanLater(key);
					}

					HeatSection section = this.sections.get(key);

					if (section != null) {
						section.distance = Math.min(section.distance, Math.max(Math.abs(x), Math.abs(z)));
					}
				}
			}
		}
	}

	private void scanLater(long key) {
		if (this.toScanSet.add(key)) {
			this.toScan.enqueue(key);
		}
	}

	private void scan(int most) {
		for (int i = 0; i < most && !this.toScan.isEmpty(); i++) {
			long key = this.toScan.dequeueLong();
			this.toScanSet.remove(key);
			int x = SectionPos.x(key);
			int y = SectionPos.y(key);
			int z = SectionPos.z(key);
			LevelChunkSection blocks = this.blocks(x, y, z);

			if (blocks != null && !blocks.hasOnlyAir() && blocks.maybeHas(state -> BlockHeat.source(BlockHeat.code(state)))) {
				if (this.open(x, y, z) == null) {
					// No room at the moment: a fire must not stay cold for good because of that.
					this.refused.add(key);
				}
			}
		}
	}

	/** More players keep more homes warm at the same time. What that costs in time has its own limit, a step only takes longer. */
	private int mostSections() {
		return Math.max(this.config.maxSections, this.level.players().size() * PLAYER_SECTIONS);
	}

	private @Nullable HeatSection open(int x, int y, int z) {
		long key = SectionPos.asLong(x, y, z);
		HeatSection section = this.sections.get(key);

		if (section == null && this.covered.containsKey(key) && this.sections.size() < this.mostSections()) {
			section = new HeatSection(x, y, z, key);
			section.ambientStep = this.step;
			this.sections.put(key, section);
		}

		return section;
	}

	private @Nullable HeatSection neighbour(HeatSection section, int side) {
		return this.sections.get(SectionPos.asLong(section.x + SIDE_X[side], section.y + SIDE_Y[side], section.z + SIDE_Z[side]));
	}

	private @Nullable LevelChunkSection blocks(int x, int y, int z) {
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(x, z);
		return chunk == null || y < this.level.getMinSectionY() || y > this.level.getMaxSectionY() ? null : chunk.getSection(this.level.getSectionIndexFromSectionY(y));
	}

	// ---- Blocks

	/** Called before a block changes. Growing crops and other changes that mean nothing to heat end here. */
	void blockChanged(LevelChunk chunk, BlockPos pos, BlockState old, BlockState state) {
		long key = SectionPos.asLong(pos);

		if (!this.covered.containsKey(key)) {
			return;
		}

		int before = BlockHeat.code(old);
		int after = BlockHeat.code(state);

		if (before == after) {
			return;
		}

		if (BlockHeat.source(after)) {
			this.scanLater(key);
		}

		int x = pos.getX();
		int y = pos.getY();
		int z = pos.getZ();
		this.dirty(key);

		for (int side = 0; side < 6; side++) {
			this.dirty(SectionPos.asLong(x + SIDE_X[side] >> 4, y + SIDE_Y[side] >> 4, z + SIDE_Z[side] >> 4));
		}

		// One more bucket can make a lake of a pool that reaches into the next sections.
		if (HeatMaterial.isWater(BlockHeat.material(before)) || HeatMaterial.isWater(BlockHeat.material(after))) {
			for (int section = 0; section < 27; section++) {
				this.dirty(SectionPos.asLong((x >> 4) + section % 3 - 1, (y >> 4) + section / 9 - 1, (z >> 4) + section / 3 % 3 - 1));
			}
		}

		if (HeatMaterial.isAir(BlockHeat.material(before)) != HeatMaterial.isAir(BlockHeat.material(after)) || BlockHeat.roof(before) != BlockHeat.roof(after)) {
			this.draughtChanged(x >> 4, y >> 4, z >> 4);
		}

		// A new roof or a hole in it changes the air all the way down.
		if (BlockHeat.roof(before) != BlockHeat.roof(after) && y >= chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15)) {
			for (int down = 0; down <= this.config.radiusSections * 2 + 2; down++) {
				// Walls of a chimney as well: they count for the columns beside them.
				for (int column = 0; column < 4; column++) {
					this.dirty(SectionPos.asLong(x + (column % 2 == 0 ? -OpenSky.AROUND : OpenSky.AROUND) >> 4, (y >> 4) - down,
						z + (column < 2 ? -OpenSky.AROUND : OpenSky.AROUND) >> 4));
				}
			}
		}
	}

	/** Forgets where chimneys draw around a section and in the ones below it: a lid counts all the way down. */
	private void draughtChanged(int x, int y, int z) {
		for (int down = -1; down <= DRAUGHT_SECTIONS; down++) {
			for (int column = 0; column < 9; column++) {
				HeatSection section = this.sections.get(SectionPos.asLong(x + column % 3 - 1, y - down, z + column / 3 - 1));

				if (section != null) {
					section.draughts = null;
				}
			}
		}
	}

	private void dirty(long key) {
		HeatSection section = this.sections.get(key);

		if (section != null) {
			section.blocksChanged = true;
		}
	}

	private void rebuild(long until, boolean now) {
		List<HeatSection> changed = new ArrayList<>();

		for (HeatSection section : this.sections.values()) {
			if (section.blocksChanged || section.lightChanged || section.draughtChanged && section.now != null) {
				changed.add(section);
			}
		}

		for (HeatSection section : changed) {
			if (System.nanoTime() >= until) {
				return;
			}

			// The step in progress reads the materials of its sections.
			if (section.blocksChanged && !this.stepping) {
				this.look(section);
			}
		}

		for (HeatSection section : changed) {
			if (System.nanoTime() >= until) {
				return;
			}

			// Read by the step in progress as well. A cold section can wait until it gets warm.
			if (section.draughtChanged && section.now != null && !section.blocksChanged && !this.stepping) {
				this.blow(section);
			}

			if (section.lightChanged && (now || this.tick - section.lightTick >= LIGHT_TICKS)) {
				this.shine(section);
			}

			if (!section.needed()) {
				this.sections.remove(section.key);
			}
		}
	}

	/** Reads the blocks of a section and of the layer around it. */
	private void look(HeatSection section) {
		section.blocksChanged = false;
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(section.x, section.z);
		LevelChunkSection blocks = this.blocks(section.x, section.y, section.z);

		if (chunk == null || blocks == null) {
			return;
		}

		byte[] before = section.materials;
		byte[] materials = new byte[HeatKernel.SIZE];
		boolean litBefore = !section.torches.isEmpty() || !section.fires.isEmpty();
		section.sources.clear();
		section.heated.clear();
		section.torches.clear();
		section.candles.clear();
		section.fires.clear();
		section.sandAtLava.clear();
		section.pools.clear();
		section.windows.clear();
		IntArrayList sand = new IntArrayList();
		IntArrayList water = new IntArrayList();
		IntArrayList columns = new IntArrayList();
		section.strong = false;
		int bottom = section.y << 4;

		for (int z = 0; z < 16; z++) {
			for (int x = 0; x < 16; x++) {
				int top = this.sky.below(chunk, (section.x << 4) + x, (section.z << 4) + z);

				for (int y = 0; y < 16; y++) {
					int code = BlockHeat.code(blocks.getBlockState(x, y, z));
					int cell = HeatKernel.index(x, y, z);
					byte material = BlockHeat.material(code);

					if (material == HeatMaterial.AIR && bottom + y > top) {
						material = HeatMaterial.OPEN_AIR;
					}

					materials[cell] = material;

					if (HeatMaterial.isSource(material)) {
						section.sources.add(cell);
						section.strong |= material != HeatMaterial.ICE;
					} else if (material == HeatMaterial.WATER) {
						water.add(cell);

						if (BlockHeat.magmaColumn(code)) {
							columns.add(cell);
						}
					} else if (material == HeatMaterial.GLASS) {
						section.windows.add(cell);
					}

					if (BlockHeat.torch(code) || BlockHeat.candles(code) > 0) {
						section.torches.add(cell);
						section.candles.add(BlockHeat.candles(code));
					} else if (BlockHeat.flame(code)) {
						section.fires.add(cell);
					}

					if (BlockHeat.smelts(code)) {
						sand.add(cell);
					}
				}
			}
		}

		this.lookAround(section, materials);
		this.lookAtWater(section, materials, water, columns);
		section.materials = materials;
		this.draughtChanged(section.x, section.y, section.z);
		this.lookForSmoke(section, blocks);

		if (section.strong) {
			section.warm();
		}

		if (section.now != null && before != null) {
			for (int cell = 0; cell < HeatKernel.SIZE; cell++) {
				// A taken lava block must not leave a cell of glowing air behind.
				if (HeatMaterial.isSource(before[cell]) && before[cell] != materials[cell]) {
					section.now[cell] = 0;
				}
			}
		}

		section.change = 1;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					if (!HeatMaterial.isAir(materials[cell])) {
						continue;
					}

					for (int neighbour : HeatKernel.NEIGHBOURS) {
						if (HeatMaterial.isSource(materials[cell + neighbour])) {
							section.heated.add(cell);
							section.heated.add(materials[cell + neighbour]);
						}
					}
				}
			}
		}

		if (!section.heated.isEmpty() && section.sources.isEmpty()) {
			section.warm();
		}

		for (int cell : sand) {
			for (int neighbour : HeatKernel.NEIGHBOURS) {
				if (materials[cell + neighbour] == HeatMaterial.LAVA) {
					section.sandAtLava.add(cell);
					break;
				}
			}
		}

		this.lookForOpenings(section);
		this.setSources(section);
		boolean lit = !section.torches.isEmpty() || !section.fires.isEmpty();

		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					HeatSection other = lit && this.shinesInto(section, x, y, z)
						? this.open(section.x + x, section.y + y, section.z + z)
						: this.sections.get(SectionPos.asLong(section.x + x, section.y + y, section.z + z));

					if (other != null && (lit || litBefore || other.torchlight != null || other.firelight != null || other == section && this.litAround(section))) {
						other.lightChanged = true;
					}
				}
			}
		}
	}

	/** Finds where fires send their smoke, also one right below the section, and the chimneys. */
	private void lookForSmoke(HeatSection section, LevelChunkSection blocks) {
		section.smokers.clear();
		section.smokeAmounts.clear();
		section.smokeShares.clear();
		section.flues.clear();

		if (!this.config.smoke.enabled) {
			section.smoke = null;
			section.smokeNext = null;
			return;
		}

		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		LevelChunkSection below = this.blocks(section.x, section.y - 1, section.z);
		boolean under = below != null && below.maybeHas(state -> BlockHeat.smokes(BlockHeat.code(state)));
		boolean inside = blocks.maybeHas(state -> BlockHeat.smokes(BlockHeat.code(state)));

		for (int y = under ? -1 : 0; (under || inside) && y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					BlockState state = y < 0 ? below.getBlockState(x, 15, z) : blocks.getBlockState(x, y, z);

					if (BlockHeat.smokes(BlockHeat.code(state))) {
						this.smokeFrom(section, cursor, x, y, z, state);
					}
				}
			}
		}

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					if (HeatMaterial.isAir(section.materials[cell]) && SmokeKernel.flue(section.materials, cell)) {
						section.flues.add(cell);
					}
				}
			}
		}

		if (!section.smokers.isEmpty()) {
			section.fill();
			this.draw(section);
		}
	}

	/**
	 * A stove burns much cleaner than an open fire: on its own it only makes a haze and then adds nothing more. Every
	 * other stove in the same air lets it get thicker.
	 */
	private void draw(HeatSection section) {
		for (int i = 0; i < section.smokers.size(); i++) {
			if (section.smokeShares.getFloat(i) != OPEN_FIRE) {
				section.smokeShares.set(i, this.roomForHaze(position(section, section.smokers.getInt(i))));
			}
		}
	}

	private float roomForHaze(BlockPos start) {
		LongOpenHashSet seen = new LongOpenHashSet();
		LongOpenHashSet stoves = new LongOpenHashSet();
		LongArrayFIFOQueue now = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		double thickest = 0;
		seen.add(start.asLong());
		now.enqueue(start.asLong());

		for (int way = 0; way < this.config.smoke.hazeReach && !now.isEmpty(); way++) {
			for (int left = now.size(); left > 0; left--) {
				long at = now.dequeueLong();
				thickest = Math.max(thickest, this.smoke(cursor.set(at)));

				for (int side = 0; side < 6; side++) {
					long next = BlockPos.offset(at, SIDE_X[side], SIDE_Y[side], SIDE_Z[side]);

					if (seen.contains(next)) {
						continue;
					}

					BlockState state = this.stateAt(cursor.set(next));
					int code = state == null ? HeatMaterial.EARTH : BlockHeat.code(state);

					if (HeatMaterial.isAir(BlockHeat.material(code))) {
						seen.add(next);
						now.enqueue(next);
					} else if (BlockHeat.material(code) == HeatMaterial.FURNACE) {
						stoves.add(next);
					}
				}
			}
		}

		double limit = this.config.smoke.haze * Math.max(1, stoves.size());
		return limit >= 1 ? 1 : (float) Math.clamp(2 * (1 - thickest / limit), 0, 1);
	}

	/** Smoke goes into the air above a fire, or to its sides if something lies on top. */
	private void smokeFrom(HeatSection section, BlockPos.MutableBlockPos cursor, int x, int y, int z, BlockState state) {
		boolean stove = BlockHeat.material(BlockHeat.code(state)) == HeatMaterial.FURNACE;
		float amount = (float) (stove ? this.config.smoke.furnace : state.getBlock() instanceof BaseFireBlock ? this.config.smoke.fire : this.config.smoke.campfire);

		// The section above looks for itself.
		if (y == 15) {
			HeatSection above = this.open(section.x, section.y + 1, section.z);

			if (above != null) {
				above.blocksChanged = true;
			}

			return;
		}

		if (HeatMaterial.isAir(section.materials[HeatKernel.index(x, y + 1, z)])) {
			section.smokers.add(HeatKernel.index(x, y + 1, z));
			section.smokeAmounts.add(amount);
			section.smokeShares.add(stove ? 1 : OPEN_FIRE);
			return;
		}

		for (int side = 2; side < 6 && y >= 0; side++) {
			int toX = x + SIDE_X[side];
			int toZ = z + SIDE_Z[side];

			if (toX >= 0 && toX < 16 && toZ >= 0 && toZ < 16 && HeatMaterial.isAir(section.materials[HeatKernel.index(toX, y, toZ)])) {
				section.smokers.add(HeatKernel.index(toX, y, toZ));
				section.smokeAmounts.add(amount / 4);
				section.smokeShares.add(stove ? 1 : OPEN_FIRE);
			}
		}
	}

	private void lookForOpenings(HeatSection section) {
		boolean before = !section.openings.isEmpty();
		section.openings.clear();

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int cell = HeatKernel.index(0, y, z);

				for (int end = cell + 16; cell < end; cell++) {
					if (section.materials[cell] != HeatMaterial.AIR) {
						continue;
					}

					for (int neighbour : HeatKernel.NEIGHBOURS) {
						if (section.materials[cell + neighbour] == HeatMaterial.OPEN_AIR) {
							section.openings.add(cell);
							break;
						}
					}
				}
			}
		}

		section.draughtChanged = true;

		if (before || !section.openings.isEmpty()) {
			this.around(section, other -> other.draughtChanged = true);
		}
	}

	/** The section and those that touch it, as far as they take part. */
	private void around(HeatSection section, Consumer<HeatSection> action) {
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					HeatSection other = this.sections.get(SectionPos.asLong(section.x + x, section.y + y, section.z + z));

					if (other != null) {
						action.accept(other);
					}
				}
			}
		}
	}

	/** Follows the air from every opening inwards. The way counts, not the distance: a closed door or a corner helps. */
	private void blow(HeatSection section) {
		section.draughtChanged = false;
		section.draughty.clear();
		section.draught.clear();
		int reach = Math.clamp(this.config.draughtReach, 0, 15);

		if (this.config.draught <= 0 || reach == 0) {
			return;
		}

		int side = 16 + 2 * reach;
		BitSet seen = new BitSet(side * side * side);
		IntArrayList now = new IntArrayList();
		this.around(section, other -> {
			for (int cell : other.openings) {
				int x = (other.x - section.x) * 16 + cellX(cell) + reach;
				int y = (other.y - section.y) * 16 + cellY(cell) + reach;
				int z = (other.z - section.z) * 16 + cellZ(cell) + reach;

				if (x >= 0 && y >= 0 && z >= 0 && x < side && y < side && z < side && !seen.get((y * side + z) * side + x)) {
					seen.set((y * side + z) * side + x);
					now.add((y * side + z) * side + x);
				}
			}
		});
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int way = 0; way < reach && !now.isEmpty(); way++) {
			float stays = (float) (1 - this.config.draught * (reach - way) / reach);
			IntArrayList next = new IntArrayList();

			for (int at : now) {
				int x = at % side;
				int y = at / (side * side);
				int z = at / side % side;

				if (x >= reach && y >= reach && z >= reach && x < reach + 16 && y < reach + 16 && z < reach + 16) {
					section.draughty.add(HeatKernel.index(x - reach, y - reach, z - reach));
					section.draught.add(stays);
				}

				for (int i = 0; i < 6; i++) {
					int toX = x + SIDE_X[i];
					int toY = y + SIDE_Y[i];
					int toZ = z + SIDE_Z[i];
					int to = (toY * side + toZ) * side + toX;

					if (toX < 0 || toY < 0 || toZ < 0 || toX >= side || toY >= side || toZ >= side || seen.get(to)) {
						continue;
					}

					seen.set(to);
					BlockState state = this.stateAt(cursor.set((section.x << 4) + toX - reach, (section.y << 4) + toY - reach, (section.z << 4) + toZ - reach));

					if (state != null && HeatMaterial.isAir(BlockHeat.material(BlockHeat.code(state)))) {
						next.add(to);
					}
				}
			}

			now.clear();
			now.addAll(next);
		}
	}

	/** Finds the hot springs and the pools in the water of a section. The water of lakes and seas stays as it is. */
	private void lookAtWater(HeatSection section, byte[] materials, IntArrayList water, IntArrayList columns) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int cell : columns) {
			if (this.magmaBelow(cursor.set((section.x << 4) + cellX(cell), (section.y << 4) + cellY(cell), (section.z << 4) + cellZ(cell)))) {
				materials[cell] = HeatMaterial.SPRING;
			}
		}

		LongOpenHashSet lake = new LongOpenHashSet();
		LongOpenHashSet pool = new LongOpenHashSet();

		for (int cell : water) {
			if (materials[cell] == HeatMaterial.WATER) {
				for (int neighbour : HeatKernel.NEIGHBOURS) {
					if (materials[cell + neighbour] == HeatMaterial.MAGMA) {
						materials[cell] = HeatMaterial.SPRING;
						break;
					}
				}
			}

			if (materials[cell] == HeatMaterial.SPRING) {
				section.sources.add(cell);
				section.strong = true;
			} else if (this.inPool(BlockPos.asLong((section.x << 4) + cellX(cell), (section.y << 4) + cellY(cell), (section.z << 4) + cellZ(cell)), pool, lake)) {
				materials[cell] = HeatMaterial.POOL;
				section.pools.add(cell);
			}
		}
	}

	private boolean magmaBelow(BlockPos.MutableBlockPos pos) {
		for (int down = 0; down < this.config.springDepth; down++) {
			BlockState state = this.stateAt(pos.move(0, -1, 0));

			if (state == null || !BlockHeat.magmaColumn(BlockHeat.code(state))) {
				return state != null && BlockHeat.material(BlockHeat.code(state)) == HeatMaterial.MAGMA;
			}
		}

		return false;
	}

	/** Follows the water until it ends or is too much for a pool. Both sets remember what is known already. */
	private boolean inPool(long start, LongOpenHashSet pool, LongOpenHashSet lake) {
		if (pool.contains(start) || lake.contains(start)) {
			return pool.contains(start);
		}

		LongOpenHashSet found = new LongOpenHashSet();
		LongArrayFIFOQueue next = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		found.add(start);
		next.enqueue(start);

		while (!next.isEmpty()) {
			long at = next.dequeueLong();

			for (int side = 0; side < 6; side++) {
				long other = BlockPos.offset(at, SIDE_X[side], SIDE_Y[side], SIDE_Z[side]);

				if (found.contains(other)) {
					continue;
				}

				BlockState state = this.stateAt(cursor.set(other));

				// Water that goes on where nobody can look may be of any size.
				if (state != null && BlockHeat.material(BlockHeat.code(state)) != HeatMaterial.WATER) {
					continue;
				}

				if (state == null || lake.contains(other) || found.size() >= this.config.poolBlocks) {
					lake.addAll(found);
					return false;
				}

				found.add(other);
				next.enqueue(other);
			}
		}

		pool.addAll(found);
		return true;
	}

	private @Nullable BlockState stateAt(BlockPos pos) {
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		return chunk == null ? null : chunk.getBlockState(pos);
	}

	private boolean litAround(HeatSection section) {
		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					HeatSection other = this.sections.get(SectionPos.asLong(section.x + x, section.y + y, section.z + z));

					if (other != null && (!other.torches.isEmpty() || !other.fires.isEmpty())) {
						return true;
					}
				}
			}
		}

		return false;
	}

	private boolean shinesInto(HeatSection section, int x, int y, int z) {
		for (IntArrayList flames : List.of(section.torches, section.fires)) {
			for (int cell : flames) {
				if (reaches(cellX(cell), x) && reaches(cellY(cell), y) && reaches(cellZ(cell), z)) {
					return true;
				}
			}
		}

		return false;
	}

	private boolean reaches(int at, int side) {
		return side == 0 || (side < 0 ? at < this.lightReach : at > 15 - this.lightReach);
	}

	private void lookAround(HeatSection section, byte[] materials) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		section.unseen = 0;

		for (int side = 0; side < 6; side++) {
			LevelChunk chunk = this.level.getChunkSource().getChunkNow(section.x + SIDE_X[side], section.z + SIDE_Z[side]);
			boolean exists = this.blocks(section.x + SIDE_X[side], section.y + SIDE_Y[side], section.z + SIDE_Z[side]) != null;
			section.unseen |= chunk == null ? 1 << side : 0;

			for (int a = 0; a < 16; a++) {
				for (int b = 0; b < 16; b++) {
					int cell = FACE_OUTSIDE[side] + a * FACE_A[side] + b * FACE_B[side];

					if (!exists) {
						materials[cell] = section.y >= this.level.getMaxSectionY() && side == 1 ? HeatMaterial.OPEN_AIR : HeatMaterial.EARTH;
						continue;
					}

					cursor.set((section.x << 4) + cellX(cell), (section.y << 4) + cellY(cell), (section.z << 4) + cellZ(cell));
					byte material = BlockHeat.material(BlockHeat.code(chunk.getBlockState(cursor)));
					boolean open = material == HeatMaterial.AIR
						&& cursor.getY() > this.sky.below(chunk, cursor.getX(), cursor.getZ());
					materials[cell] = open ? HeatMaterial.OPEN_AIR : material;
				}
			}
		}
	}

	private void setSources(HeatSection section) {
		if (section.now == null || section.materials == null) {
			return;
		}

		for (int cell : section.sources) {
			double target = this.targets[section.materials[cell]];
			double offset = target - this.ambient(section, cell);
			section.now[cell] = (float) (target > 0 ? Math.max(0, offset) : Math.min(0, offset));
		}
	}

	private double ambient(HeatSection section, int cell) {
		int x = cellX(cell);
		int y = cellY(cell);
		int z = cellZ(cell);
		int block = (y >> 2) << 4 | (z >> 2) << 2 | x >> 2;

		if (Float.isNaN(section.ambient[block])) {
			section.ambient[block] = (float) this.climate.applyAsDouble(new BlockPos((section.x << 4) + x, (section.y << 4) + y, (section.z << 4) + z));
		}

		return section.ambient[block];
	}

	// ---- Light of flames

	/** What torches and fires do to the air they see, from this section and the ones around it. */
	private void shine(HeatSection section) {
		section.lightChanged = false;
		section.lightTick = this.tick;
		section.torchlight = null;
		section.firelight = null;

		for (int x = -1; x <= 1; x++) {
			for (int y = -1; y <= 1; y++) {
				for (int z = -1; z <= 1; z++) {
					HeatSection other = this.sections.get(SectionPos.asLong(section.x + x, section.y + y, section.z + z));

					if (other == null) {
						continue;
					}

					for (int i = 0; i < other.torches.size(); i++) {
						int cell = other.torches.getInt(i);
						int candles = other.candles.getInt(i);
						section.torchlight = this.shine(section, section.torchlight, x * 16 + cellX(cell), y * 16 + cellY(cell), z * 16 + cellZ(cell),
							candles == 0 ? this.config.torchlight : this.config.candlelight, candles == 0 ? 1 : (1 + candles) / 2.0);
					}

					for (int cell : other.fires) {
						section.firelight = this.shine(section, section.firelight, x * 16 + cellX(cell), y * 16 + cellY(cell), z * 16 + cellZ(cell), this.config.firelight, 1);
					}
				}
			}
		}
	}

	/** Coordinates are relative to the section that is lit. */
	private float @Nullable [] shine(HeatSection section, float @Nullable [] light, int fromX, int fromY, int fromZ, List<double[]> strength, double times) {
		int reach = (int) Math.ceil(strength.getLast()[0]);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int y = Math.max(0, fromY - reach); y <= Math.min(15, fromY + reach); y++) {
			for (int z = Math.max(0, fromZ - reach); z <= Math.min(15, fromZ + reach); z++) {
				for (int x = Math.max(0, fromX - reach); x <= Math.min(15, fromX + reach); x++) {
					double distance = Math.sqrt((x - fromX) * (x - fromX) + (y - fromY) * (y - fromY) + (z - fromZ) * (z - fromZ));

					if (distance >= strength.getLast()[0]) {
						continue;
					}

					float value = (float) (ClimateModel.interpolate(strength, distance) * times);
					int cell = HeatKernel.index(x, y, z);

					if (light != null && light[cell] >= value || !this.airAt(section, cursor, x, y, z) && distance > 0
						|| !this.sees(section, cursor, fromX, fromY, fromZ, x, y, z, distance)) {
						continue;
					}

					if (light == null) {
						light = new float[HeatKernel.SIZE];
					}

					light[cell] = value;
				}
			}
		}

		return light;
	}

	private boolean sees(HeatSection section, BlockPos.MutableBlockPos cursor, int fromX, int fromY, int fromZ, int x, int y, int z, double distance) {
		int points = (int) Math.ceil(distance * 2);

		for (int i = 1; i < points; i++) {
			double share = (double) i / points;
			int atX = (int) Math.floor(fromX + 0.5 + (x - fromX) * share);
			int atY = (int) Math.floor(fromY + 0.5 + (y - fromY) * share);
			int atZ = (int) Math.floor(fromZ + 0.5 + (z - fromZ) * share);
			boolean end = atX == fromX && atY == fromY && atZ == fromZ || atX == x && atY == y && atZ == z;

			if (!end && !this.airAt(section, cursor, atX, atY, atZ)) {
				return false;
			}
		}

		return true;
	}

	private boolean airAt(HeatSection section, BlockPos.MutableBlockPos cursor, int x, int y, int z) {
		cursor.set((section.x << 4) + x, (section.y << 4) + y, (section.z << 4) + z);
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(cursor.getX() >> 4, cursor.getZ() >> 4);

		if (chunk == null) {
			return false;
		}

		int code = BlockHeat.code(chunk.getBlockState(cursor));
		return HeatMaterial.isAir(BlockHeat.material(code)) || BlockHeat.flame(code);
	}

	// ---- Sand

	/** Sand that touches lava slowly turns to glass. Called once a second. */
	private void makeGlass() {
		if (this.config.sandToGlassSeconds <= 0) {
			return;
		}

		List<BlockPos> ready = new ArrayList<>();

		for (HeatSection section : this.sections.values()) {
			for (int cell : section.sandAtLava) {
				if (this.level.getRandom().nextDouble() < 1 / this.config.sandToGlassSeconds) {
					ready.add(new BlockPos((section.x << 4) + cellX(cell), (section.y << 4) + cellY(cell), (section.z << 4) + cellZ(cell)));
				}
			}
		}

		for (BlockPos pos : ready) {
			if (BlockHeat.smelts(BlockHeat.code(this.level.getBlockState(pos)))) {
				this.level.setBlock(pos, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
			}
		}
	}

	// ---- Cells and faces. Sides go in pairs: down, up, north, south, west, east.

	private static final int[] SIDE_X = {0, 0, 0, 0, -1, 1};
	private static final int[] SIDE_Y = {-1, 1, 0, 0, 0, 0};
	private static final int[] SIDE_Z = {0, 0, -1, 1, 0, 0};
	private static final int[] FACE_A = {HeatKernel.X, HeatKernel.X, HeatKernel.X, HeatKernel.X, HeatKernel.Z, HeatKernel.Z};
	private static final int[] FACE_B = {HeatKernel.Z, HeatKernel.Z, HeatKernel.Y, HeatKernel.Y, HeatKernel.Y, HeatKernel.Y};
	private static final int[] FACE_INSIDE = {
		HeatKernel.index(0, 0, 0), HeatKernel.index(0, 15, 0), HeatKernel.index(0, 0, 0), HeatKernel.index(0, 0, 15), HeatKernel.index(0, 0, 0), HeatKernel.index(15, 0, 0)};
	private static final int[] FACE_OUTSIDE = {
		HeatKernel.index(0, -1, 0), HeatKernel.index(0, 16, 0), HeatKernel.index(0, 0, -1), HeatKernel.index(0, 0, 16), HeatKernel.index(-1, 0, 0), HeatKernel.index(16, 0, 0)};

	private static int cellX(int cell) {
		return cell % HeatKernel.SIDE - 1;
	}

	private static int cellY(int cell) {
		return cell / HeatKernel.Y - 1;
	}

	private static int cellZ(int cell) {
		return cell / HeatKernel.SIDE % HeatKernel.SIDE - 1;
	}
}
