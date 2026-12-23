package justfatlard.better_companions.mixin;

import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The worst and best horse the game can roll, read from the game so training tops out where it does. */
@Mixin(AbstractHorse.class)
public interface HorseRangeAccessor {
	@Accessor("MIN_MOVEMENT_SPEED")
	static float betterCompanions$minSpeed() {
		throw new AssertionError();
	}

	@Accessor("MAX_MOVEMENT_SPEED")
	static float betterCompanions$maxSpeed() {
		throw new AssertionError();
	}

	@Accessor("MIN_JUMP_STRENGTH")
	static float betterCompanions$minJump() {
		throw new AssertionError();
	}

	@Accessor("MAX_JUMP_STRENGTH")
	static float betterCompanions$maxJump() {
		throw new AssertionError();
	}

	@Accessor("MIN_HEALTH")
	static float betterCompanions$minHealth() {
		throw new AssertionError();
	}

	@Accessor("MAX_HEALTH")
	static float betterCompanions$maxHealth() {
		throw new AssertionError();
	}
}
