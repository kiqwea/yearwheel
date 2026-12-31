package dev.yearwheel.mixin;

import dev.yearwheel.calendar.SeasonService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.ServerClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What is written to disk must do without the mod at any moment: a game that crashes does not stop in an orderly way. */
@Mixin(ServerClockManager.class)
abstract class ServerClockManagerMixin {
	@Shadow
	private MinecraftServer server;

	@Inject(method = "packState", at = @At("RETURN"), cancellable = true)
	private void yearwheel$normalSpeed(CallbackInfoReturnable<PackedClockStates> info) {
		if (this.server != null) {
			info.setReturnValue(SeasonService.withNormalSpeed(this.server, info.getReturnValue()));
		}
	}
}
