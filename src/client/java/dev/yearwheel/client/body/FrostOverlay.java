package dev.yearwheel.client.body;

import com.mojang.blaze3d.platform.NativeImage;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.network.BodyPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

/** Frost at the edges of the screen that grows with the cold. The picture is made once for a size of the screen. */
public final class FrostOverlay {
	private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "frost_overlay");
	/** Points of warmth before "chilled" at which the first crystals show. */
	private static final int EARLY = 8;
	/**
	 * The picture holds all layers below each other, and no graphics card takes one of more than 16384 pixels. A higher interface,
	 * the smallest one on a big screen, gets fewer and bigger crystals.
	 */
	private static final int HIGHEST = 720;

	private record Look(int width, int height, String corner) {
	}

	private static @Nullable Look look;
	private static @Nullable TextureResources texture;
	private static float amount;
	private static float before;
	/** 1 under an open sky by day, 0 at night and in caves. */
	private static float daylight;

	private FrostOverlay() {
	}

	static void reset() {
		amount = 0;
		before = 0;
		daylight = 0;
	}

	/** The server speaks in whole points and not every tick; the frost follows it smoothly. */
	static void tick(Minecraft minecraft, @Nullable BodyPayload body) {
		if (minecraft.isPaused()) {
			return;
		}

		YearwheelConfig.Body config = ClientSeason.config().body;
		double first = config.chilled - EARLY;
		float goal = body == null || minecraft.player == null || minecraft.player.isSpectator() ? 0
			: (float) Math.clamp((-body.warmth() - first) / Math.max(1, 95 - first), 0, 1);

		// Powder snow freezes in its own way; HudMixin leaves its picture to us.
		if (minecraft.player != null) {
			goal = Math.max(goal, minecraft.player.getPercentFrozen());
		}

		if (minecraft.player != null && minecraft.level != null) {
			int sky = minecraft.level.getEffectiveSkyBrightness(BlockPos.containing(minecraft.player.getEyePosition()));
			daylight += (Math.clamp((sky - 5) / 8F, 0, 1) - daylight) * 0.05F;
		}

		before = amount;
		amount += (goal - amount) * 0.08F;

		if (Math.abs(goal - amount) < 0.002F) {
			amount = goal;
		}
	}

	static void draw(GuiGraphicsExtractor graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		float shown = before + (amount - before) * graphics.deltaTracker().getGameTimeDeltaPartialTick(false);

		if (shown <= 0 || minecraft.player == null) {
			return;
		}

		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		int pixel = pixel(height);
		prepare(new Look(width, height, Yearwheel.config().hud.position));

		if (daylight > 0.02F) {
			layers(graphics, pixel, shown, daylight, FrostPattern.LAYERS);
		}

		layers(graphics, pixel, shown, 1, 0);
	}

	/** Pixels of the interface to a side of one pixel of the picture. */
	static int pixel(int height) {
		return Math.max(1, Math.ceilDiv(height, HIGHEST));
	}

	private static void layers(GuiGraphicsExtractor graphics, int pixel, float shown, float strength, int first) {
		int width = Math.ceilDiv(graphics.guiWidth(), pixel) * pixel;
		int height = Math.ceilDiv(graphics.guiHeight(), pixel) * pixel;

		for (int layer = 0; layer < FrostPattern.LAYERS; layer++) {
			float alpha = strength * Math.clamp(shown * (FrostPattern.LAYERS + 3) - layer, 0, 4) / 4;

			if (alpha > 0) {
				graphics.blit(GuiPipeline.TEXTURED, TEXTURE, 0, 0, 0, (first + layer) * height, width, height, width,
					height * FrostPattern.LAYERS * 2, ARGB.white(alpha));
			}
		}
	}

	private static void prepare(Look wanted) {
		if (wanted.equals(look)) {
			return;
		}

		int pixel = pixel(wanted.height);
		int width = Math.ceilDiv(wanted.width, pixel);
		int height = Math.ceilDiv(wanted.height, pixel);
		int quietX = wanted.corner.endsWith("right") ? wanted.width - 80 : 4;
		int quietY = wanted.corner.startsWith("bottom") ? wanted.height - 24 : 4;
		int[] pixels = FrostPattern.draw(width, height, pixel, quietX, quietY, 76, 21);
		TextureResources old = texture;

		try (NativeImage image = new NativeImage(width, height * FrostPattern.LAYERS * 2, false)) {
			for (int y = 0; y < height * FrostPattern.LAYERS * 2; y++) {
				for (int x = 0; x < width; x++) {
					image.setPixel(x, y, pixels[x + y * width]);
				}
			}

			texture = TextureResources.from2dImage(() -> "Yearwheel frost", image);
		}

		Minecraft.getInstance().getTextureManager().registerProvider(TEXTURE, new ExternalTextureProvider(texture));
		look = wanted;

		if (old != null) {
			old.close();
		}
	}
}
