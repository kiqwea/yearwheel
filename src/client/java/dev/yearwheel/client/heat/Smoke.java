package dev.yearwheel.client.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.network.SmokePayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;

/** Smoke as the player sees it: puffs where it hangs in a room, and a grey veil with the head in it. */
public final class Smoke {
	private static final double PUFFS_PER_POINT = 0.06;
	private static final int MOST_PUFFS = 6;
	/** Thinner smoke at the head does not cloud the view; at {@link #BLINDING} the veil is at its heaviest. */
	private static final float CLEAR = 0.2F;
	private static final float BLINDING = 0.8F;
	private static final float HEAVIEST = 0.7F;

	private static SmokePayload smoke = SmokePayload.none();
	/** The veil comes and goes slowly. */
	private static float veil;

	private Smoke() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SmokePayload.TYPE, (payload, context) -> smoke = payload);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> forget());
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> forget());
		ClientTickEvents.END_LEVEL_TICK.register(Smoke::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "smoke"), graphics -> {
			if (veil > 0.01F) {
				graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.colorFromFloat(veil * HEAVIEST, 0.2F, 0.19F, 0.18F));
			}
		});
	}

	private static void forget() {
		smoke = SmokePayload.none();
		veil = 0;
	}

	/** For tests. */
	public static int points() {
		return smoke.points().length;
	}

	/** For tests: how heavy the veil is, from 0 to 1. */
	public static float veil() {
		return veil;
	}

	private static void tick(ClientLevel level) {
		if (Minecraft.getInstance().isPaused()) {
			return;
		}

		float wanted = Math.clamp((smoke.head() / (float) SmokePayload.FULL - CLEAR) / (BLINDING - CLEAR), 0, 1);
		veil += Math.clamp(wanted - veil, -0.02F, 0.02F);

		long[] points = smoke.points();
		RandomSource random = level.getRandom();
		double expected = points.length * PUFFS_PER_POINT;

		for (int i = Math.min(MOST_PUFFS, (int) expected + (random.nextDouble() < expected % 1 ? 1 : 0)); i > 0; i--) {
			int point = random.nextInt(points.length);

			// Thick smoke puffs more often than thin.
			if (random.nextInt(SmokePayload.FULL) >= smoke.thickness()[point]) {
				continue;
			}

			BlockPos pos = BlockPos.of(points[point]);
			level.addParticle(ParticleTypes.LARGE_SMOKE, pos.getX() + random.nextDouble(), pos.getY() + random.nextDouble() * 0.8, pos.getZ() + random.nextDouble(),
				(random.nextDouble() - 0.5) * 0.01, 0.005, (random.nextDouble() - 0.5) * 0.01);
		}
	}
}
