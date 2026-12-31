package dev.yearwheel.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.yearwheel.client.season.FallingLeaves;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FallingParticlesLeavesBlock;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FallingParticlesLeavesBlock.class)
abstract class FallingParticlesLeavesBlockMixin {
	@ModifyExpressionValue(method = "makeFallingLeavesParticles", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/world/level/block/FallingParticlesLeavesBlock;leafParticleChance:F"))
	private float yearwheel$seasonalChance(float chance, Level level, BlockPos pos, RandomSource random) {
		return level instanceof ClientLevel client ? FallingLeaves.chance(chance, client, pos) : chance;
	}
}
