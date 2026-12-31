package dev.yearwheel.body;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.network.BreathPayload;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * Breath that shows in cold air. The server decides, by the air at the head: a client does not know how warm it is inside
 * a house, and nobody's breath shows by a stove.
 */
public final class Breath {
	public static final SimpleParticleType PARTICLE = FabricParticleTypes.simple();
	public static final TagKey<EntityType<?>> BREATHES = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "breathes"));
	private static final int STEP_TICKS = 5;
	private static final int DISTANCE = 24;

	private Breath() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "breath"), PARTICLE);
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % STEP_TICKS == 0 && level.dimension() != Level.NETHER) {
				for (ServerPlayer player : level.players()) {
					if (ServerPlayNetworking.canSend(player, BreathPayload.TYPE)) {
						send(level, player);
					}
				}
			}
		});
	}

	private static void send(ServerLevel level, ServerPlayer player) {
		int turns = Math.max(1, (int) Math.round(Yearwheel.config().visuals.breathSeconds * 20 / STEP_TICKS));
		long turn = level.getGameTime() / STEP_TICKS;
		List<LivingEntity> breathing = new ArrayList<>();
		List<Byte> thickness = new ArrayList<>();

		// Everybody breathes at their own time.
		for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(DISTANCE),
			entity -> (turn + entity.getId()) % turns == 0 && entity.is(BREATHES))) {
			int thick = breathing.size() < BreathPayload.MOST ? thickness(level, entity) : 0;

			if (thick > 0) {
				breathing.add(entity);
				thickness.add((byte) thick);
			}
		}

		if (breathing.isEmpty()) {
			return;
		}

		int[] ids = new int[breathing.size()];
		byte[] thick = new byte[ids.length];

		for (int i = 0; i < ids.length; i++) {
			ids[i] = breathing.get(i).getId();
			thick[i] = thickness.get(i);
		}

		ServerPlayNetworking.send(player, new BreathPayload(ids, thick));
	}

	/** How well the breath of somebody shows, 0 if not at all. It must not give away who is invisible. */
	public static int thickness(ServerLevel level, LivingEntity entity) {
		if (!entity.isAlive() || entity.isSpectator() || entity.isInvisible() || entity.isUnderWater()) {
			return 0;
		}

		YearwheelConfig.Visuals config = Yearwheel.config().visuals;
		double missing = config.breathBelow - Temperatures.at(level, BlockPos.containing(entity.getEyePosition()));
		return missing <= 0 ? 0 : Math.clamp((int) Math.ceil(missing / 5), 1, BreathPayload.THICKEST);
	}
}
