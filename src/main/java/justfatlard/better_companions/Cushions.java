package justfatlard.better_companions;

import java.util.Comparator;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.phys.AABB;

/**
 * The cushions a settled companion may take for itself.
 *
 * <p>A cushion is the game's own seat: an entity you sit on by riding it, so an animal sits on one
 * the same way a player does, and the cushion counts as taken for as long as it does. Only an empty
 * one is ever claimed, and only within the yard the animal was told to wait in.
 */
public final class Cushions {
	private Cushions() {}

	/** How close an animal must have come before it can climb on. */
	private static final double REACH = 2.0;

	/** The nearest empty cushion within {@code leash} of the post. */
	public static Optional<Cushion> freeNear(Mob mob, BlockPos post, int leash) {
		AABB yard = new AABB(post).inflate(leash);
		return mob.level().getEntitiesOfClass(Cushion.class, yard, cushion -> cushion.isAlive() && !cushion.isVehicle())
			.stream()
			.min(Comparator.comparingDouble(mob::distanceToSqr));
	}

	/** Whether the animal has walked up to it and it is still free to sit on. */
	public static boolean canClimbOn(Mob mob, Cushion cushion) {
		return cushion.isAlive() && !cushion.isVehicle() && mob.distanceToSqr(cushion) <= REACH * REACH;
	}

	public static boolean climbOn(Mob mob, Cushion cushion) {
		mob.getNavigation().stop();
		return mob.startRiding(cushion);
	}

	public static boolean isOn(Mob mob) {
		return mob.getVehicle() instanceof Cushion;
	}

	public static void getOff(Mob mob) {
		if (isOn(mob)) mob.stopRiding();
	}
}
