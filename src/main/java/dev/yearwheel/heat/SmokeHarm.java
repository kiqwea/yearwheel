package dev.yearwheel.heat;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;

/** A head in thick smoke loses health after a while. Only players: villagers and animals do not mind. */
public final class SmokeHarm {
	public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "smoke"));
	private static final int CHECK_TICKS = 10;
	private static final Map<UUID, Integer> BREATHED = new HashMap<>();

	private SmokeHarm() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BREATHED.clear());
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> BREATHED.remove(handler.player.getUUID()));
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			HeatLevel heat = HeatField.of(level);

			if (level.getGameTime() % CHECK_TICKS != 0) {
				return;
			}

			for (ServerPlayer player : level.players()) {
				breathe(level, heat, player);
			}
		});
	}

	private static void breathe(ServerLevel level, HeatLevel heat, ServerPlayer player) {
		YearwheelConfig.Smoke smoke = Yearwheel.config().heat.smoke;
		boolean thick = heat != null && smoke.damage > 0 && player.isAlive() && !player.isCreative() && !player.isSpectator()
			&& heat.smoke(BlockPos.containing(player.getEyePosition())) >= smoke.thickAt;

		if (!thick) {
			BREATHED.remove(player.getUUID());
			return;
		}

		int ticks = BREATHED.merge(player.getUUID(), CHECK_TICKS, Integer::sum);
		int after = ticks - (int) (smoke.harmSeconds * 20);
		int every = (int) (smoke.hurtSeconds * 20) / CHECK_TICKS * CHECK_TICKS;

		if (after >= 0 && after % every == 0) {
			player.hurtServer(level, level.damageSources().source(DAMAGE), (float) smoke.damage);
		}
	}
}
