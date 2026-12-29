package justfatlard.better_companions.mixin;

import justfatlard.better_companions.Companions;
import net.minecraft.world.entity.animal.bee.Bee;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A companion bee keeps its sting. Any other loses it at the first, and is dead within the minute. */
@Mixin(Bee.class)
abstract class BeeStingMixin {
	@Inject(method = "setHasStung", at = @At("HEAD"), cancellable = true)
	private void betterCompanions$keepsItsSting(boolean hasStung, CallbackInfo ci) {
		if (hasStung && Companions.hasOwner((Bee) (Object) this)) ci.cancel();
	}
}
