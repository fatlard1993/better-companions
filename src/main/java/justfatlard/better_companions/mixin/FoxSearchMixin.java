package justfatlard.better_companions.mixin;

import justfatlard.better_companions.talent.Fetching;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Predicate;

/** What a companion fox would not take, it does not go and stand over either. */
@Mixin(targets = "net.minecraft.world.entity.animal.fox.Fox$FoxSearchForItemsGoal")
abstract class FoxSearchMixin {
	@Shadow @Final Fox this$0;

	@ModifyArg(method = {"canUse", "start", "tick"}, index = 2, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
	private Predicate<ItemEntity> betterCompanions$onlyWhatItMay(Predicate<ItemEntity> wants) {
		return item -> wants.test(item) && Fetching.mayKeep(this.this$0, item);
	}
}
