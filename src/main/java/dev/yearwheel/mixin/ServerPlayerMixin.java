package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.yearwheel.body.BodyService;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The shimmer of the heat follows from the warmth of the body. Saved, it would stay for good in a world without the mod. */
@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	@ModifyExpressionValue(method = "addAdditionalSaveData", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
		target = "Lnet/minecraft/server/level/ServerPlayer;postEffects:Ljava/util/List;"))
	private List<Identifier> yearwheel$forgetHaze(List<Identifier> effects) {
		return effects.contains(BodyService.HAZE) ? effects.stream().filter(effect -> !effect.equals(BodyService.HAZE)).toList() : effects;
	}
}
