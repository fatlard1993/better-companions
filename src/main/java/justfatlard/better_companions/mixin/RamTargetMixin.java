package justfatlard.better_companions.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.better_companions.talent.Ramming;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.RamTarget;
import net.minecraft.world.entity.animal.goat.Goat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

/** And what it hits on the way there: not its owner, stepping into the run. */
@Mixin(RamTarget.class)
abstract class RamTargetMixin {
	@ModifyExpressionValue(method = "tick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/animal/goat/Goat;J)V", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/server/level/ServerLevel;getNearbyEntities(Ljava/lang/Class;Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
	private List<LivingEntity> betterCompanions$hitsOnlyWhatItMay(List<LivingEntity> hit, ServerLevel level, Goat goat, long time) {
		List<LivingEntity> may = hit.stream().filter(one -> Ramming.mayRam(goat, one)).toList();
		if (!may.isEmpty()) Ramming.landed(goat);
		return may;
	}
}
