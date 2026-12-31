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
}
