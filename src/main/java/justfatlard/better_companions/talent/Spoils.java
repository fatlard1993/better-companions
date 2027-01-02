package justfatlard.better_companions.talent;

import justfatlard.better_companions.mixin.ItemEntityAccessor;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * Whose doing a thing on the ground is. A player's spoils are what fell where and when they killed
 * something or broke a block; everything else is somebody's or nobody's, and not for a fox to take.
 */
final class Spoils {
	private Spoils() {}

	/** How long a fox will still go back for something. */
	private static final int KEPT = 1200;
	/** A drop appears in the tick of the kill, or in the one after. */
	private static final int AT_ONCE = 2;
	private static final double ROLLS = 6.0;
	/** Near enough to a hopper that the thing is on its way into it. */
	private static final int HOPPER_ACROSS = 2, HOPPER_BELOW = 3;

	/** @param whose null where a player died: what lies there is theirs to come back for */
	private record Mark(ResourceKey<Level> where, Vec3 at, long when, UUID whose) {}

	private static final Deque<Mark> MARKS = new ArrayDeque<>();

	static void register() {
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (!(dead.level() instanceof ServerLevel level)) return;
			if (dead instanceof Player) mark(level, dead.position(), null);
			else if (source.getEntity() instanceof Player killer) mark(level, dead.position(), killer.getUUID());
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server) mark(server, Vec3.atCenterOf(pos), player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MARKS.clear());
	}

	private static void mark(ServerLevel level, Vec3 at, UUID whose) {
		long now = level.getGameTime();
		while (!MARKS.isEmpty() && now - MARKS.peekFirst().when > KEPT) MARKS.removeFirst();
		MARKS.addLast(new Mark(level.dimension(), at, now, whose));
	}

	/** Whether this fell by this player's own doing, and nobody and nothing else has a claim on it. */
	static boolean areFor(Player player, ItemEntity item) {
		ItemEntityAccessor claims = (ItemEntityAccessor) item;
		if (claims.betterCompanions$thrower() != null || claims.betterCompanions$target() != null) return false;
		if (!item.isAlive() || item.hasPickUpDelay() || !item.onGround() || item.isInWater() || item.isPassenger() || item.getAge() < 0) return false;

		long born = ((Dropped) item).betterCompanions$droppedAt();
		boolean theirs = false;
		for (Mark mark : MARKS) {
			if (mark.where != item.level().dimension() || Math.abs(born - mark.when) > AT_ONCE || !item.position().closerThan(mark.at, ROLLS)) continue;
			if (mark.whose == null || !mark.whose.equals(player.getUUID())) return false;
			theirs = true;
		}
		return theirs && !onItsWayToAHopper(item);
	}

	static boolean anyFor(Player player) {
		for (Mark mark : MARKS) if (player.getUUID().equals(mark.whose)) return true;
		return false;
	}

	private static boolean onItsWayToAHopper(ItemEntity item) {
		BlockPos at = item.blockPosition();
		for (BlockPos near : BlockPos.betweenClosed(at.offset(-HOPPER_ACROSS, -HOPPER_BELOW, -HOPPER_ACROSS), at.offset(HOPPER_ACROSS, 0, HOPPER_ACROSS))) {
			if (item.level().getBlockState(near).getBlock() instanceof HopperBlock) return true;
		}
		return !item.level().getEntitiesOfClass(net.minecraft.world.entity.vehicle.minecart.MinecartHopper.class,
			item.getBoundingBox().inflate(HOPPER_ACROSS, HOPPER_BELOW, HOPPER_ACROSS)).isEmpty();
	}
}
