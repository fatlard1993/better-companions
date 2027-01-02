package justfatlard.better_companions.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.UUID;

/** Who threw a thing and who it is kept for, which the game tells only of somebody who is here. */
@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {
	@Accessor("thrower")
	EntityReference<Entity> betterCompanions$thrower();

	@Accessor("target")
	UUID betterCompanions$target();
}
