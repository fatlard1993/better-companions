package justfatlard.better_companions.talent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/** A talent at work. It looks about once a second, and holds the animal's legs while it is busy. */
abstract class TalentGoal extends Goal {
	private static final int LOOK_EVERY = 20;

	private final Mob mob;
	private final int mostTicks;
	private int nextLook;
	private int ticks;
	protected ServerPlayer owner;

	TalentGoal(Mob mob, int mostTicks) {
		this.mob = mob;
		this.mostTicks = mostTicks;
		setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
	}

	/** Whether there is something to do, and it now sets about it. */
	abstract boolean begin(ServerLevel level, ServerPlayer owner);

	/** One tick of doing it. Whether there is more to do. */
	abstract boolean work(ServerLevel level, int ticks);

	/** Done, given up or called away. */
	void finish(ServerLevel level) {}

	/** Whether it may start: its owner is near, and no other of its kind has just been. */
	boolean mayStart(ServerPlayer owner) {
		return Talents.isRested(owner, mob.getType()) && mob.closerThan(owner, Talents.NEAR);
	}

	@Override
	public final boolean canUse() {
		if (mob.tickCount < nextLook) return false;
		nextLook = mob.tickCount + LOOK_EVERY;
		ServerPlayer found = Talents.outWith(mob);
		if (found == null || !mayStart(found) || !begin((ServerLevel) mob.level(), found)) return false;
		owner = found;
		return true;
	}

	@Override
	public final void start() {
		ticks = 0;
		mob.getNavigation().stop();
	}

	@Override
	public final boolean canContinueToUse() {
		return ticks >= 0 && ticks < mostTicks && Talents.outWith(mob) == owner;
	}

	@Override
	public final void tick() {
		if (!work((ServerLevel) mob.level(), ++ticks)) ticks = -1;
	}

	@Override
	public final void stop() {
		finish((ServerLevel) mob.level());
		mob.getNavigation().stop();
		owner = null;
	}

	@Override
	public final boolean requiresUpdateEveryTick() {
		return true;
	}
}
