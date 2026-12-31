package dev.yearwheel.heat;

import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/** The heat of 16x16x16 blocks. Cells are numbered by {@link HeatKernel#index}. */
final class HeatSection {
	final int x;
	final int y;
	final int z;
	final long key;

	/** Null until the blocks have been looked at. */
	byte @Nullable [] materials;
	/** Degrees above the background; null where only torches are. */
	float @Nullable [] now;
	float @Nullable [] next;
	/** Warmth of torches and open fires in the cells they shine on, before the limit of how warm they can make air. */
	float @Nullable [] torchlight;
	float @Nullable [] firelight;

	final IntArrayList sources = new IntArrayList();
	/** Air next to a source: cell and source material in turn. */
	final IntArrayList heated = new IntArrayList();
	/** Torches and candles, and with each how many candles it is, 0 for a torch. */
	final IntArrayList torches = new IntArrayList();
	final IntArrayList candles = new IntArrayList();
	final IntArrayList fires = new IntArrayList();
	final IntArrayList sandAtLava = new IntArrayList();

	final IntArrayList pools = new IntArrayList();
	final IntArrayList windows = new IntArrayList();

	/** Thickness of the smoke from 0 to 1; null where there is none. */
	float @Nullable [] smoke;
	float @Nullable [] smokeNext;
	/** How many times smoke has been computed here since it first came in. */
	int smokeSteps;
	/** Where chimneys draw, see {@link Draught}; null until it is looked for. */
	byte @Nullable [] draughts;
	/** Air a fire sends its smoke into, and how much in a step. */
	final IntArrayList smokers = new IntArrayList();
	final FloatArrayList smokeAmounts = new FloatArrayList();
	/** Share of that amount a stove adds at the moment. */
	final FloatArrayList smokeShares = new FloatArrayList();
	/** Air with a wall on all four sides: with smoke in it, a chimney. */
	final IntArrayList flues = new IntArrayList();

	/** Air under a roof right next to the open sky: doorways, windows without glass, the edges of a roof. */
	final IntArrayList openings = new IntArrayList();
	/** Air a draught reaches, and the share of its warmth that stays in a step. */
	final IntArrayList draughty = new IntArrayList();
	final FloatArrayList draught = new FloatArrayList();

	/** Background temperature of blocks of 4x4x4, filled when asked for. */
	final float[] ambient = new float[64];
	int ambientStep;

	boolean blocksChanged = true;
	/** Sides whose chunk was not loaded when the blocks were read, a bit each: they were taken for earth. */
	int unseen;
	boolean lightChanged;
	boolean draughtChanged;
	long lightTick = Long.MIN_VALUE / 2;
	/** Has a source of its own, not counting plain ice. */
	boolean strong;
	boolean computed;
	/** Which pairs of cells trade rising air and smoke in this step. */
	boolean odd;
	/** What the last step computed: a neighbour may warm or fill the section after that. */
	boolean computedHeat;
	boolean computedSmoke;
	float change = 1;
	boolean glowing;
	/** Distance to the nearest player in chunks. */
	int distance;

	HeatSection(int x, int y, int z, long key) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.key = key;
		Arrays.fill(this.ambient, Float.NaN);
	}

	void warm() {
		if (this.now == null) {
			this.now = new float[HeatKernel.SIZE];
			this.next = new float[HeatKernel.SIZE];
			this.draughtChanged = true;
			this.change = 1;
		}
	}

	void fill() {
		if (this.smoke == null) {
			this.smoke = new float[HeatKernel.SIZE];
			this.smokeNext = new float[HeatKernel.SIZE];
			this.smokeSteps = 0;
			this.computedSmoke = false;
			this.change = 1;
		}
	}

	boolean needed() {
		return this.now != null || this.smoke != null || !this.smokers.isEmpty() || this.torchlight != null || this.firelight != null || !this.torches.isEmpty() || !this.fires.isEmpty()
			|| this.blocksChanged || this.lightChanged;
	}
}
