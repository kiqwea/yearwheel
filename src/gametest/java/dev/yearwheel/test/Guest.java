package dev.yearwheel.test;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;

/**
 * Plays for the test of a whole year on a server: strolls around, jumps, swings and rises again after a death. Only with
 * {@code -Dyearwheel.test.guest=true}, see {@code tools/run_year.py}.
 */
public final class Guest implements ClientModInitializer {
	/** Takes a picture every so often and leaves after this many ticks, 0 to stay. */
	private static final int TICKS = Integer.getInteger("yearwheel.test.guestTicks", 0);

	private int left;
	private int played;
	private String screen = "";
	/** Lines of guest-script.txt in the game folder, played instead of the stroll: "wait 20", "/command", "shot name", "hud", "third", "inventory". */
	private java.util.List<String> script;
	private int line;
	private int pause = 100;

	@Override
	public void onInitializeClient() {
		if (Boolean.getBoolean("yearwheel.test.guest")) {
			ClientTickEvents.END_CLIENT_TICK.register(this::tick);
			// The server sends its guests home at the end.
			ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> minecraft.stop());
		}
	}

	private void tick(Minecraft minecraft) {
		if (minecraft.player == null) {
			if (minecraft.gui.screen() != null && !minecraft.gui.screen().getClass().getName().equals(screen)) {
				screen = minecraft.gui.screen().getClass().getName();
				System.out.println("[yearwheel-test] guest sees " + screen + ": " + minecraft.gui.screen().getTitle().getString());

				if (minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen welcome) {
					welcome.onClose();
				}
			}

			return;
		}

		if (!minecraft.player.isAlive()) {
			minecraft.player.respawn();
			return;
		}

		if (script == null) {
			var file = minecraft.gameDirectory.toPath().resolve("guest-script.txt");

			try {
				script = java.nio.file.Files.exists(file) ? java.nio.file.Files.readAllLines(file) : java.util.List.of();
			} catch (java.io.IOException exception) {
				throw new java.io.UncheckedIOException(exception);
			}
		}

		if (!script.isEmpty()) {
			script(minecraft);
			return;
		}

		if (TICKS > 0) {
			played++;

			if (played % 300 == 200) {
				net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, "guest-" + played + ".png", minecraft.gameRenderer.mainRenderTarget(), 1, message -> System.out.println("[yearwheel-test] " + message.getString()));
			}

			if (played > TICKS) {
				System.out.println("[yearwheel-test] guest played " + TICKS + " ticks, body " + dev.yearwheel.client.body.BodyHud.body());
				minecraft.stop();
				return;
			}
		}

		RandomSource random = minecraft.player.getRandom();

		if (--left <= 0) {
			left = 20 + random.nextInt(60);
			minecraft.player.setYRot(random.nextFloat() * 360);
			minecraft.player.setXRot(random.nextFloat() * 40 - 10);
			minecraft.options.keyUp.setDown(random.nextInt(4) != 0);
			minecraft.options.keySprint.setDown(random.nextInt(3) == 0);
		}

		minecraft.options.keyJump.setDown(minecraft.player.horizontalCollision || minecraft.player.isInWater());
	}

	private void script(Minecraft minecraft) {
		if (--pause > 0) {
			return;
		}

		if (line >= script.size()) {
			System.out.println("[yearwheel-test] guest finished the script");
			minecraft.stop();
			return;
		}

		String[] words = script.get(line++).strip().split(" ", 2);
		pause = 1;

		switch (words[0]) {
			case "wait" -> pause = Integer.parseInt(words[1]);
			case "shot" -> {
				System.out.println("[yearwheel-test] shot " + words[1] + " hot=" + dev.yearwheel.client.glow.GlowRenderer.count() + " frost=" + dev.yearwheel.client.heat.HeatSurfaces.frosted());
				net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, words[1] + ".png", minecraft.gameRenderer.mainRenderTarget(), 1, message -> System.out.println("[yearwheel-test] " + message.getString()));
			}
			case "hud" -> minecraft.gui.hud.toggle();
			case "third" -> minecraft.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
			case "first" -> minecraft.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			case "inventory" -> minecraft.gui.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
			case "close" -> minecraft.gui.setScreen(null);
			default -> {
				if (words[0].startsWith("/")) {
					minecraft.player.connection.sendCommand(String.join(" ", words).substring(1));
				}
			}
		}
	}
}
