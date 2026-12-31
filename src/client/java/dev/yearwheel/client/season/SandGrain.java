package dev.yearwheel.client.season;

import dev.yearwheel.ModBlocks;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;

/** Sand that flies past in a storm, red in the badlands. */
final class SandGrain extends SingleQuadParticle {
	private SandGrain(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites) {
		super(level, x, y, z, sprites.first());
		this.setSprite(sprites.get(this.random));
		this.xd = xd;
		this.yd = yd;
		this.zd = zd;
		this.friction = 1;
		this.gravity = 0;
		this.quadSize = 0.07F + this.random.nextFloat() * 0.13F;
		this.lifetime = 25 + this.random.nextInt(20);
		this.alpha = 0.9F;
		float shade = 0.85F + this.random.nextFloat() * 0.15F;
		boolean red = level.getBiome(BlockPos.containing(x, y, z)).is(BiomeTags.IS_BADLANDS);
		this.setColor((red ? 0.78F : 0.88F) * shade, (red ? 0.43F : 0.72F) * shade, (red ? 0.2F : 0.45F) * shade);
	}

	static void register() {
		ParticleProviderRegistry.getInstance().register(ModBlocks.SAND_GRAIN, sprites -> (options, level, x, y, z, xd, yd, zd, random) ->
			new SandGrain(level, x, y, z, xd, yd, zd, sprites));
	}

	@Override
	public void tick() {
		super.tick();

		// Against a wall it is over.
		if (this.xd == 0 && this.zd == 0) {
			this.remove();
		}
	}

	@Override
	protected Layer getLayer() {
		return Layer.TRANSLUCENT;
	}
}
