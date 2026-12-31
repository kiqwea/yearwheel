package dev.yearwheel.client.body;

import dev.yearwheel.body.Breath;
import dev.yearwheel.network.BreathPayload;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.Vec3;

/** Puffs of breath at the mouths the server names. They follow the head for the moment it takes to breathe out. */
public final class BreathPuffs {
	/** Ticks one breath lasts. */
	private static final int BREATH_TICKS = 8;

	/** Entity to ticks left, times 8, plus thickness. */
	private static final Int2IntOpenHashMap BREATHING = new Int2IntOpenHashMap();
	private static int puffs;

	private BreathPuffs() {
	}

	/** Puffs since the start of the game, for tests. */
	public static int puffs() {
		return puffs;
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(Breath.PARTICLE, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new Puff(level, x, y, z, xd, yd, zd, sprites));
		ClientPlayNetworking.registerGlobalReceiver(BreathPayload.TYPE, (payload, context) -> {
			for (int i = 0; i < payload.entities().length; i++) {
				BREATHING.put(payload.entities()[i], BREATH_TICKS * 8 + payload.thickness()[i]);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BREATHING.clear());
		ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register((client, level) -> BREATHING.clear());
		ClientTickEvents.END_LEVEL_TICK.register(BreathPuffs::tick);
	}

	private static void tick(ClientLevel level) {
		if (BREATHING.isEmpty() || Minecraft.getInstance().isPaused()) {
			return;
		}

		RandomSource random = level.getRandom();
		var iterator = BREATHING.int2IntEntrySet().fastIterator();

		while (iterator.hasNext()) {
			var entry = iterator.next();
			int thickness = entry.getIntValue() & 7;

			if (level.getEntity(entry.getIntKey()) instanceof LivingEntity entity && random.nextInt(BreathPayload.THICKEST + 1) <= thickness) {
				puff(level, entity, random);
			}

			if (entry.getIntValue() < 16) {
				iterator.remove();
			} else {
				entry.setValue(entry.getIntValue() - 8);
			}
		}
	}

	private static void puff(ClientLevel level, LivingEntity entity, RandomSource random) {
		Minecraft minecraft = Minecraft.getInstance();
		boolean own = entity == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
		Vec3 look = Vec3.directionFromRotation(entity.getXRot(), entity.getYHeadRot());
		// The head of an animal is in front of its body, that of a human above it.
		double ahead = own ? 0.5 : entity instanceof Animal ? entity.getBbWidth() * 0.95 : entity.getBbWidth() * 0.5 + 0.05;
		double down = own ? 0.28 : entity.getBbHeight() * 0.07;
		Vec3 mouth = entity.getEyePosition().add(look.scale(ahead)).subtract(0, down, 0);
		Vec3 speed = entity.getDeltaMovement().scale(0.8).add(look.scale(0.03 + random.nextDouble() * 0.02));
		level.addParticle(Breath.PARTICLE, mouth.x + (random.nextDouble() - 0.5) * 0.06, mouth.y + (random.nextDouble() - 0.5) * 0.04,
			mouth.z + (random.nextDouble() - 0.5) * 0.06, speed.x, speed.y * 0.5 + 0.004, speed.z);
		puffs++;
	}

	/** Small, pale and gone within a second: it grows while it fades. */
	private static final class Puff extends SingleQuadParticle {
		private static final float DENSEST = 0.6F;
		private final SpriteSet sprites;

		private Puff(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
			super(level, x, y, z, sprites.first());
			this.sprites = sprites;
			this.xd = xd;
			this.yd = yd;
			this.zd = zd;
			this.friction = 0.86F;
			this.gravity = -0.01F;
			this.hasPhysics = false;
			this.quadSize = 0.06F + this.random.nextFloat() * 0.03F;
			this.lifetime = 16 + this.random.nextInt(10);
			this.alpha = DENSEST;
			this.setColor(0.95F, 0.97F, 1);
			this.setSprite(sprites.first());
		}

		@Override
		public void tick() {
			super.tick();
			float age = (float) this.age / this.lifetime;
			this.alpha = DENSEST * (1 - age);

			if (!this.removed) {
				this.setSprite(this.sprites.get((int) (this.lifetime * age * 0.6F), this.lifetime));
			}
		}

		@Override
		public float getQuadSize(float partialTick) {
			return this.quadSize * (1 + 1.8F * (this.age + partialTick) / this.lifetime);
		}

		@Override
		protected Layer getLayer() {
			return Layer.TRANSLUCENT;
		}
	}
}
