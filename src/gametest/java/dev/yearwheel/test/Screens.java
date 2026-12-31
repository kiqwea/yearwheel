package dev.yearwheel.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;

/** Screenshots of the client tests. */
final class Screens {
	static final String BACKEND = System.getProperty("yearwheel.test.backend", "vulkan");
	static final String COMPAT = System.getProperty("yearwheel.test.compat", "vanilla");

	private static final String SCENE = System.getProperty("yearwheel.test.scene", "");

	private Screens() {
	}

	/** Whether this part of the tests should run. */
	static boolean scene(String name) {
		return SCENE.isEmpty() || SCENE.equals(name);
	}

	static BufferedImage shot(ClientGameTestContext context, String name) {
		return shot(context, name, 1280, 720);
	}

	static BufferedImage shot(ClientGameTestContext context, String name, int width, int height) {
		Path path = context.takeScreenshot(TestScreenshotOptions.of("%s-%s-%s".formatted(BACKEND, COMPAT, name)).disableCounterPrefix().withSize(width, height));

		if (Boolean.getBoolean("yearwheel.test.show")) {
			context.waitTicks(120);
		}

		try {
			return ImageIO.read(path.toFile());
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Share of pixels that differ noticeably. */
	static double difference(BufferedImage a, BufferedImage b) {
		int differing = 0;

		for (int y = 0; y < a.getHeight(); y++) {
			for (int x = 0; x < a.getWidth(); x++) {
				int p = a.getRGB(x, y);
				int q = b.getRGB(x, y);
				int delta = Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));

				if (delta > 40) {
					differing++;
				}
			}
		}

		return (double) differing / (a.getWidth() * a.getHeight());
	}

	static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError("[" + BACKEND + ", " + COMPAT + "] " + message);
		}
	}
}
