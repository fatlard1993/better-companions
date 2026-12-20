package justfatlard.better_companions.goal;

import java.util.EnumSet;
import justfatlard.better_companions.CompanionPoses;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Cushions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.Cushion;

/**
 * Taking the cushion: a settled companion that finds an empty one in its yard goes and sits or lies
 * on it for a while, rather than on the bare ground beside it.
 *
 * <p>Runs beside {@link LieDownGoal} and the pottering, a turn among theirs, so a companion with a
 * cushion to hand still gets up and wanders now and then and gives the cushion back when it does.
 */
public class CushionGoal extends Goal {

	/** Kept to the same yard as {@link SettledWanderGoal}, so a cushion is never a reason to leave it. */
	private static final int LEASH = 6;

	private static final int CUSHION_CHANCE = 60;
	private static final int MIN_TICKS = 20 * 20;
	private static final int MAX_TICKS = 20 * 60;

	private final PathfinderMob mob;
	private final double speed;
	private Cushion cushion;
	private int remaining;

	public CushionGoal(PathfinderMob mob, double speed) {
		this.mob = mob;
		this.speed = speed;
		setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		boolean settled = StayGoal.hasSettled(mob) && mob.getTarget() == null && !mob.isLeashed();
		// Brought back in still sitting on it, after the chunk slept: carry on rather than climb off.
		if (Cushions.isOn(mob)) {
			if (settled) {
				cushion = (Cushion) mob.getVehicle();
				return true;
			}
			Cushions.getOff(mob);
			return false;
		}
		if (!settled || mob.isPassenger()) return false;
		if (mob.getRandom().nextInt(CUSHION_CHANCE) != 0) return false;

		BlockPos post = Companions.stateOf(mob).post().orElse(mob.blockPosition());
		cushion = Cushions.freeNear(mob, post, LEASH).orElse(null);
		return cushion != null;
	}

	@Override
	public boolean canContinueToUse() {
		if (!StayGoal.hasSettled(mob) || mob.getTarget() != null || mob.isLeashed()) return false;
		if (Cushions.isOn(mob)) return remaining > 0;

		return cushion != null && (!mob.getNavigation().isDone() || Cushions.canClimbOn(mob, cushion))
			&& cushion.isAlive() && !cushion.isVehicle();
	}

	@Override
	public void start() {
		remaining = MIN_TICKS + mob.getRandom().nextInt(MAX_TICKS - MIN_TICKS);
		if (Cushions.isOn(mob)) settle();
		else if (!mob.getNavigation().moveTo(cushion, speed)) cushion = null;
	}

	@Override
	public void tick() {
		if (Cushions.isOn(mob)) {
			remaining--;
			return;
		}
		if (cushion != null && Cushions.canClimbOn(mob, cushion) && Cushions.climbOn(mob, cushion)) settle();
	}

	@Override
	public void stop() {
		Cushions.getOff(mob);
		cushion = null;
		CompanionPoses.set(mob, CompanionPoses.Pose.STANDING);
	}

	/** Sitting up on it or stretched out across it, by turns. */
	private void settle() {
		CompanionPoses.set(mob, mob.getRandom().nextBoolean()
			? CompanionPoses.Pose.SITTING
			: CompanionPoses.Pose.RESTING);
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}
}
