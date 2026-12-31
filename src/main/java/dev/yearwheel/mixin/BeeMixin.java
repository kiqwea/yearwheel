package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.yearwheel.mobs.Bees;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Bee.class)
abstract class BeeMixin {
	@ModifyExpressionValue(method = "wantsToEnterHive",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;"))
	private Object yearwheel$goHomeInTheCold(Object stay) {
		Bee bee = (Bee) (Object) this;
		return (Boolean) stay || Bees.tooCold(bee.level(), bee.blockPosition());
	}
}
