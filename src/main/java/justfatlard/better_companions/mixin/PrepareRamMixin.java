package justfatlard.better_companions.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.talent.Ramming;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.PrepareRamNearestTarget;
import net.minecraft.world.entity.animal.goat.Goat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game's own run-up, aimed at where something stands and blind to a rest, is for goats that are nobody's: a companion's is {@link Ramming}. */
@Mixin(PrepareRamNearestTarget.class)
abstract class PrepareRamMixin {
	@ModifyExpressionValue(method = "lambda$start$1", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;test(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z"))
	private boolean betterCompanions$leavesItToTheTalent(boolean picks, ServerLevel level, PathfinderMob body, LivingEntity target) {
		return picks && !(body instanceof Goat goat && Companions.hasOwner(goat));
	}
}
