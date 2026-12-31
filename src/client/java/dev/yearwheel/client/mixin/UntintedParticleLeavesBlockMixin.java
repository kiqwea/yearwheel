package dev.yearwheel.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.yearwheel.client.season.FallingLeaves;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.UntintedParticleLeavesBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(UntintedParticleLeavesBlock.class)
abstract class UntintedParticleLeavesBlockMixin {
	@ModifyExpressionValue(method = "spawnFallingLeavesParticle", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/world/level/block/UntintedParticleLeavesBlock;leafParticle:Lnet/minecraft/core/particles/ParticleOptions;"))
	private ParticleOptions yearwheel$seasonalLeaf(ParticleOptions leaf, Level level, BlockPos pos, RandomSource random) {
		return level instanceof ClientLevel client ? FallingLeaves.particle(leaf, client, pos) : leaf;
	}
}
