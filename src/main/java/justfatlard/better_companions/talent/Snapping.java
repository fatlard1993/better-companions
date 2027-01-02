package justfatlard.better_companions.talent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.monster.cubemob.Slime;

import java.util.Comparator;

/**
 * The game's own tongue, sent after small slimes about you from further off than a frog would see
 * them. This goal walks it there, since a frog gives up on a meal it has not reached in five
 * seconds. What it leaves is what any frog's does.
 */
final class Snapping extends TalentGoal {
	private static final int MOST_TICKS = 300;
	private static final int REST = 60;
	/** Near enough for the game's frog to do the rest at once. */
	private static final double WITHIN = 3.0;
	private static final double SPEED = 1.5;

	private final Frog frog;
	private LivingEntity morsel;
	private boolean snapping;

	Snapping(Frog frog) {
		super(frog, MOST_TICKS);
		this.frog = frog;
	}

	@Override
	boolean begin(ServerLevel level, ServerPlayer owner) {
		if (frog.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) return false;
		// Somebody's own slime, named or kept, is no snack.
		morsel = level.getEntitiesOfClass(Slime.class, owner.getBoundingBox().inflate(Talents.NEAR), slime -> slime.isAlive() && Frog.canEat(slime)
				&& !slime.hasCustomName() && !slime.isPersistenceRequired() && frog.hasLineOfSight(slime)).stream()
			.min(Comparator.comparingDouble(frog::distanceToSqr)).orElse(null);
		if (morsel == null) return false;
		Talents.rest(owner, EntityTypes.FROG, REST);
		snapping = false;
		return true;
	}

	@Override
	boolean work(ServerLevel level, int ticks) {
		if (!morsel.isAlive()) return false;
		if (snapping) return frog.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET);
		// Where it was pottering off to, which the tongue waits for the end of.
		frog.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		if (frog.closerThan(morsel, WITHIN)) {
			frog.getNavigation().stop();
			frog.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, morsel);
			snapping = true;
			return true;
		}
		return ticks % 10 != 1 || frog.getNavigation().moveTo(morsel, SPEED);
	}

	@Override
	void finish(ServerLevel level) {
		morsel = null;
	}
}
