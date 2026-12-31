package dev.yearwheel.client.body;

import java.util.Random;

/**
 * Draws the rime at the edges of the screen, one pixel of the interface at a time, so it is never stretched. A pixel
 * belongs to one of {@link #LAYERS} layers: the first ones hug the edges, the last ones reach furthest in. Showing the
 * layers one after the other lets the frost grow. As many layers of blue shade follow: white frost would be lost on
 * snow by day, so the shade goes under it then.
 */
public final class FrostPattern {
	public static final int LAYERS = 8;

	private final int width;
	private final int height;
	private final float[] alpha;
	/** When a pixel appears, 0 to 1. */
	private final float[] arrival;
	private final float[] shade;

	private FrostPattern(int width, int height) {
		this.width = width;
		this.height = height;
		this.alpha = new float[width * height];
		this.arrival = new float[width * height];
		this.shade = new float[width * height];
	}

	/**
	 * All layers below each other in one picture, ARGB. The thermometer is at {@code quietX, quietY} and gets a thinner
	 * frost around it, as do the bars at the bottom.
	 *
	 * @param pixel pixels of the interface to a side of one of the picture; the quiet places are given in those of the interface
	 */
	public static int[] draw(int width, int height, int pixel, int quietX, int quietY, int quietWidth, int quietHeight) {
		FrostPattern pattern = new FrostPattern(width, height);
		pattern.rime();
		int[] pixels = new int[width * height * LAYERS * 2];

		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int i = x + y * width;
				float quiet = Math.min(outside(x * pixel, y * pixel, quietX, quietY, quietWidth, quietHeight, 34),
					outside(x * pixel, y * pixel, width * pixel / 2 - 92, height * pixel - 52, 184, 52, 34));
				quiet = 0.35F + 0.65F * quiet;
				float value = Math.clamp(pattern.alpha[i], 0, 0.85F) * quiet;
				int a = Math.round(value * 255);

				if (a > 4) {
					int layer = Math.clamp((int) (pattern.arrival[i] * LAYERS), 0, LAYERS - 1);
					// Thin frost is bluer, thick frost is white.
					int red = Math.round(116 + 126 * Math.min(1, value * 1.3F));
					int green = Math.round(172 + 78 * Math.min(1, value * 1.3F));
					pixels[i + layer * width * height] = a << 24 | red << 16 | green << 8 | 255;
					pixels[i + (layer + LAYERS) * width * height] = Math.round(pattern.shade[i] * quiet * 255) << 24 | 0x4C8CE0;
				}
			}
		}

		return pixels;
	}

	/** 0 inside a rectangle, 1 from {@code fade} pixels away. */
	private static float outside(int x, int y, int left, int top, int width, int height, float fade) {
		float dx = Math.max(0, Math.max(left - x, x - left - width));
		float dy = Math.max(0, Math.max(top - y, y - top - height));
		return smooth((float) Math.sqrt(dx * dx + dy * dy) / fade);
	}

	/** 0 in the middle of the screen, 1 at an edge, up to 1.4 in a corner. */
	private float closeness(float x, float y, float reach) {
		float depth = reach * this.height;
		float a = Math.max(0, 1 - Math.min(x, this.width - 1 - x) / depth);
		float b = Math.max(0, 1 - Math.min(y, this.height - 1 - y) / (depth * 0.8F));
		return (float) Math.sqrt(a * a + b * b);
	}

	private void rime() {
		float reach = 0.4F;
		float strength = 0.62F;

		for (int y = 0; y < this.height; y++) {
			for (int x = 0; x < this.width; x++) {
				float near = closeness(x, y, reach) + 0.35F * (noise(x, y, 23, 1) - 0.5F) + 0.18F * (noise(x, y, 7, 2) - 0.5F);
				float cover = smooth((near - 0.25F) / 1.0F);
				float grain = 0.5F * hash(x, y, 3) + 0.5F * hash(x / 2, y / 2, 5);
				float fleck = noise(x, y, 3, 4);
				put(x, y, cover * strength * (0.4F + 0.5F * fleck + 0.22F * grain), 1 - near / 1.2F + 0.1F * (grain - 0.5F));
				// Deepest between the flecks, so the grain keeps its contrast.
				this.shade[x + y * this.width] = cover * (0.38F - 0.22F * fleck);
			}
		}

		// Short needles stand out of the grain and break it up.
		Random random = new Random(26);
		int needles = this.width * this.height / 45;

		for (int i = 0; i < needles; i++) {
			float x = random.nextFloat() * this.width;
			float y = random.nextFloat() * this.height;
			float near = closeness(x, y, reach);

			if (random.nextFloat() > near * near * 0.9F) {
				continue;
			}

			double angle = random.nextInt(6) * Math.PI / 3 + 0.3;
			int length = 2 + random.nextInt(3);

			for (int step = 0; step < length; step++) {
				put((int) (x + Math.cos(angle) * step), (int) (y + Math.sin(angle) * step), strength * Math.min(1, near) * (0.95F - 0.15F * step),
					1 - near / 1.2F);
			}
		}
	}

	private void put(int x, int y, float alpha, float arrival) {
		if (x < 0 || y < 0 || x >= this.width || y >= this.height) {
			return;
		}

		int i = x + y * this.width;

		if (alpha > this.alpha[i]) {
			this.alpha[i] = alpha;
			this.arrival[i] = arrival;
		}
	}

	private float noise(int x, int y, int size, int salt) {
		int cx = x / size;
		int cy = y / size;
		float fx = smooth((float) (x % size) / size);
		float fy = smooth((float) (y % size) / size);
		float top = hash(cx, cy, salt) * (1 - fx) + hash(cx + 1, cy, salt) * fx;
		float bottom = hash(cx, cy + 1, salt) * (1 - fx) + hash(cx + 1, cy + 1, salt) * fx;
		return top * (1 - fy) + bottom * fy;
	}

	private static float smooth(float value) {
		float t = Math.clamp(value, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static float hash(int x, int y, int salt) {
		int h = x * 374761393 + y * 668265263 + salt * 1442695041;
		h = (h ^ h >>> 13) * 1274126177;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}
}
