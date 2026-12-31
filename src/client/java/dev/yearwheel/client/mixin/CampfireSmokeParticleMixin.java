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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The smoke of a campfire leans with the wind as soon as it is under the open sky, but not in a chimney or below one. */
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

		if (yearwheel$covered(pos.getX(), pos.getY(), pos.getZ()) || yearwheel$inShaft(pos)) {
			return;
		}

		Wind wind = Winds.at(this.level, pos);

		if (wind.strength() > 0) {
			this.xd += (wind.x() * wind.strength() * yearwheel$SPEED - this.xd) * yearwheel$GLIDE;
			this.zd += (wind.z() * wind.strength() * yearwheel$SPEED - this.zd) * yearwheel$GLIDE;
		}
	}

	@Unique
	private boolean yearwheel$covered(int x, int y, int z) {
		return this.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) > y;
	}

	/** Something higher on all four sides, as close as the walls of a chimney of up to 2x2. */
	@Unique
	private boolean yearwheel$inShaft(BlockPos pos) {
		int x = pos.getX();
		int y = pos.getY();
		int z = pos.getZ();
		return (yearwheel$covered(x - 1, y, z) || yearwheel$covered(x - 2, y, z)) && (yearwheel$covered(x + 1, y, z) || yearwheel$covered(x + 2, y, z))
			&& (yearwheel$covered(x, y, z - 1) || yearwheel$covered(x, y, z - 2)) && (yearwheel$covered(x, y, z + 1) || yearwheel$covered(x, y, z + 2));
	}
}
