package justfatlard.better_companions.mixin;

import justfatlard.better_companions.talent.Dropped;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** When an item fell, by the world's clock. Its own age will not do: it stands still while the land it lies on does. */
@Mixin(ItemEntity.class)
public abstract class ItemBornMixin implements Dropped {
	@Unique
	private long betterCompanions$at;

	@Inject(method = "<init>(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;)V", at = @At("TAIL"))
	private void betterCompanions$fell(EntityType<? extends ItemEntity> type, Level level, CallbackInfo ci) {
		betterCompanions$at = level.getGameTime();
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void betterCompanions$lainHereBefore(ValueInput input, CallbackInfo ci) {
		betterCompanions$at = LONG_AGO;
	}

	@Override
	public long betterCompanions$droppedAt() {
		return betterCompanions$at;
	}
}
