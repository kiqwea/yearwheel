package dev.yearwheel.client.mixin;

import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.CampfireSmokeParticle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The smoke of a campfire leans with the wind as soon as it is under the open sky. */
@Mixin(CampfireSmokeParticle.class)
abstract class CampfireSmokeParticleMixin extends SingleQuadParticle {
	/** Blocks per tick in a storm, and how fast the smoke gets there. */
	private static final double yearwheel$SPEED = 0.16;
	private static final double yearwheel$GLIDE = 0.04;

	private CampfireSmokeParticleMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
	}

	@Inject(method = "tick", at = @At("HEAD"))
	private void yearwheel$lean(CallbackInfo info) {
		BlockPos pos = BlockPos.containing(this.x, this.y, this.z);

		if (this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) > pos.getY()) {
			return;
		}

		Wind wind = Winds.at(this.level, pos);

		if (wind.strength() > 0) {
			this.xd += (wind.x() * wind.strength() * yearwheel$SPEED - this.xd) * yearwheel$GLIDE;
			this.zd += (wind.z() * wind.strength() * yearwheel$SPEED - this.zd) * yearwheel$GLIDE;
		}
	}
}
