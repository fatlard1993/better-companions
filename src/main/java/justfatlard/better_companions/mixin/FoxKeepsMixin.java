package justfatlard.better_companions.mixin;

import justfatlard.better_companions.talent.Fetching;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A fox takes whatever it treads on. A companion takes only what its owner threw it. */
@Mixin(Fox.class)
abstract class FoxKeepsMixin {
	@Inject(method = "pickUpItem", at = @At("HEAD"), cancellable = true)
	private void betterCompanions$isNoThief(ServerLevel level, ItemEntity item, CallbackInfo ci) {
		if (!Fetching.mayKeep((Fox) (Object) this, item)) ci.cancel();
	}
}
