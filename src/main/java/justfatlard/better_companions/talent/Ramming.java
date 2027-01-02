package justfatlard.better_companions.talent;

import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Friends;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;

/**
 * Rams what is after you. The charge, its blow and its horns are the game's own; the run-up is not,
 * because the game's starts over whenever what it is aimed at takes a step, and what is after you
 * never stands still.
 */
public final class Ramming extends TalentGoal {
	private static final double SEES = 12.0;
	/** Nearer than this there is no run at it, so it backs off first. */
	private static final double LEAST_RUN = 3.5;
	private static final int LOWERED_TICKS = 15;
	/** Long enough to back off, lower its head and charge. */
	private static final int MOST_TICKS = 200;
	private static final int REST = 20 * 15;
	/** It went by: whatever it was aimed at had moved on. */
	private static final int REST_AFTER_A_MISS = 40;
	private static final double BACKING_SPEED = 1.5;
	/** Blocks a tick, measured. */
	private static final double CHARGING_SPEED = 0.6;
	private static final double MOST_LEAD = 4.0;

	private final Goat goat;
	private Mob target;
	private int lowered;
	private boolean charged;
	private Vec3 whenLowered;

	Ramming(Goat goat) {
		super(goat, MOST_TICKS);
		this.goat = goat;
	}

	/** Whether the game may have this goat ram this. A wild one pleases itself. */
	public static boolean mayRam(Goat goat, LivingEntity target) {
		if (!Companions.hasOwner(goat)) return true;
		ServerPlayer owner = Talents.outWith(goat);
		if (owner == null || !(target instanceof Enemy) || Friends.isFriendly(target, owner) || Companions.hasOwner(target)) return false;
		return target instanceof Mob mob && (mob.getTarget() == owner || mob.getTarget() == goat)
			|| goat.getTarget() == target || owner.getLastHurtMob() == target;
	}

	/** Its blow fell, whether or not anything still watches over the charge. */
	public static void landed(Goat goat) {
		ServerPlayer owner = Talents.outWith(goat);
		if (owner != null) Talents.rest(owner, EntityTypes.GOAT, REST);
	}

	@Override
	boolean begin(ServerLevel level, ServerPlayer owner) {
		// A charge runs on by itself when this is called away from it.
		if (goat.isInWater() || goat.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET)) return false;
		target = level.getEntitiesOfClass(Mob.class, goat.getBoundingBox().inflate(SEES),
				mob -> mob.isAlive() && mayRam(goat, mob) && goat.hasLineOfSight(mob))
			.stream().min(Comparator.comparingDouble(goat::distanceToSqr)).orElse(null);
		lowered = 0;
		charged = false;
		return target != null;
	}

	@Override
	boolean work(ServerLevel level, int ticks) {
		if (charged) return goat.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET);
		// Another of theirs has just landed one.
		if (!Talents.isRested(owner, EntityTypes.GOAT)) return false;
		if (!target.isAlive() || !goat.closerThan(target, SEES * 1.5)) return false;
		// The game's own run-up waits its turn.
		goat.getBrain().setMemory(MemoryModuleType.RAM_COOLDOWN_TICKS, LOWERED_TICKS);
		goat.getLookControl().setLookAt(target, 30F, 30F);

		if (lowered == 0) {
			if (goat.distanceTo(target) < LEAST_RUN) {
				if (goat.getNavigation().isDone()) backOff();
				return true;
			}
			if (!goat.onGround() || !canRunAt(target)) return true;
			goat.getNavigation().stop();
			level.broadcastEntityEvent(goat, EntityEvent.START_RAM);
			whenLowered = target.position();
		}
		if (++lowered < LOWERED_TICKS) return true;
		charged = true;
		Talents.rest(owner, EntityTypes.GOAT, REST_AFTER_A_MISS);
		goat.getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS);
		goat.getBrain().setMemory(MemoryModuleType.RAM_TARGET, whereItWillBe());
		goat.playSound(goat.isScreamingGoat() ? SoundEvents.GOAT_SCREAMING_PREPARE_RAM : SoundEvents.GOAT_PREPARE_RAM, 1F, goat.getVoicePitch());
		return true;
	}

	@Override
	void finish(ServerLevel level) {
		if (lowered > 0) level.broadcastEntityEvent(goat, EntityEvent.END_RAM);
		target = null;
	}

	/** A charge does not turn either, so it is at where the target will have walked to by the time the goat is there. */
	private Vec3 whereItWillBe() {
		Vec3 lead = target.position().subtract(whenLowered).scale(goat.distanceTo(target) / CHARGING_SPEED / LOWERED_TICKS).horizontal();
		if (lead.length() > MOST_LEAD) lead = lead.normalize().scale(MOST_LEAD);
		return target.position().add(lead);
	}

	private void backOff() {
		Vec3 back = DefaultRandomPos.getPosAway(goat, 7, 3, target.position());
		if (back != null) goat.getNavigation().moveTo(back.x, back.y, back.z, BACKING_SPEED);
	}

	/** Whether the way there is as good as straight: a charge does not turn for a wall or a drop. */
	private boolean canRunAt(Mob target) {
		Path way = goat.getNavigation().createPath(target, 0);
		return way != null && way.canReach() && way.getNodeCount() <= goat.distanceTo(target) + 3;
	}
}
