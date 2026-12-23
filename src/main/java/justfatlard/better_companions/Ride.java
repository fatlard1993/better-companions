package justfatlard.better_companions;

import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a horse did under its rider, measured by where it went.
 *
 * <p>Ground is counted by marks. One goes down wherever the horse is a stride clear of every mark
 * still remembered, and only that earns, so a pen soon has no fresh ground in it while a long ride,
 * or a lap of a decent track, is fresh all the way round. Jumps are the same with fences for marks.
 */
final class Ride {
	/** Blocks between marks, and so what each is worth. */
	private static final double STRIDE = 8;
	/** Marks remembered: a lap much under two hundred blocks round never gets past them. */
	private static final int GROUND_REMEMBERED = 24;
	/** Blocks between two marks the horse may be moved by something else before they are not its own. */
	private static final double CARRIED = 2;

	/** Blocks a tick at full pace, for each point of movement speed, on ordinary ground. */
	private static final double PACE = 2.158;
	/** How much of its full pace is a gallop: room for hills and bends. */
	private static final double GALLOP = 0.7;
	/** Strides at a gallop before it is a long one. */
	private static final int RUN_UP = 8;

	/** Lower than this and there was nothing to jump. */
	private static final double RAIL = 0.5;
	private static final double FENCE = 1.5;
	/** Also what anything is worth when the horse touches down on top of it, as the weakest have to. */
	private static final double RAIL_WORTH = 0.5;
	/** Blocks from takeoff within which touching down on top is still the same jump. */
	private static final double TOUCHING = 8;
	private static final double ROUNDING = 0.01;
	/** Fences remembered, so a course of eight counts lap after lap. */
	private static final int FENCES_REMEMBERED = 7;
	/** Any nearer another than this and it is the same fence. */
	private static final double FENCE_APART = 4;

	private final Deque<Vec3> marks = new ArrayDeque<>();
	private final Deque<Vec3> fences = new ArrayDeque<>();

	private int lastTick = Integer.MIN_VALUE;
	private Vec3 at = Vec3.ZERO;
	private int markedAt;
	private double carried;
	private int gallopStrides;

	/** Where the horse last had its feet down, or null when it left the ground some other way. */
	private Vec3 takeoff;
	private Vec3 over;
	private double overTop;
	private boolean airborne;
	private boolean touched;

	void tick(Horse horse, ServerPlayer rider, int now) {
		Vec3 to = horse.position();
		boolean mounted = lastTick != now - 1;
		lastTick = now;
		if (mounted) {
			at = to;
			carried = 0;
			gallopStrides = 0;
			markedAt = now;
			takeoff = null;
			over = null;
			airborne = false;
			touched = false;
			if (fresh(marks, to, STRIDE)) remember(marks, to, GROUND_REMEMBERED);
		}

		boolean afloatOrAboard = horse.isInLiquid() || horse.isPassenger();
		if (afloatOrAboard || !asked(rider)) carried += to.subtract(at).horizontalDistance();

		jump(horse, rider, to, afloatOrAboard);
		at = to;
		ground(horse, rider, to, now);
	}

	private static boolean asked(ServerPlayer rider) {
		Input input = rider.getLastClientInput();
		return input.forward() || input.backward() || input.left() || input.right();
	}

	private void ground(Horse horse, ServerPlayer rider, Vec3 to, int now) {
		if (!fresh(marks, to, STRIDE)) return;
		remember(marks, to, GROUND_REMEMBERED);

		double pace = STRIDE / (now - markedAt);
		markedAt = now;
		boolean ownLegs = carried <= CARRIED;
		carried = 0;
		if (!ownLegs) {
			gallopStrides = 0;
			return;
		}

		Training.learn(horse, rider, Training.Skill.HEALTH, STRIDE);
		boolean galloped = pace >= GALLOP * PACE * horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
		gallopStrides = galloped ? gallopStrides + 1 : 0;
		if (gallopStrides > RUN_UP) Training.learn(horse, rider, Training.Skill.SPEED, STRIDE);
	}

	private void jump(Horse horse, ServerPlayer rider, Vec3 to, boolean afloatOrAboard) {
		if (afloatOrAboard) {
			takeoff = null;
			return;
		}
		if (!horse.onGround()) {
			if (takeoff == null) return;
			airborne = true;
			lookBelow(horse.level(), to);
			return;
		}
		if (takeoff != null && airborne) {
			boolean onTop = to.y - takeoff.y >= RAIL - ROUNDING;
			if (onTop && to.subtract(takeoff).horizontalDistance() < TOUCHING) {
				touched = true;
				lookBelow(horse.level(), to);
				return;
			}
			if (over != null) landed(horse, rider, to);
		}
		takeoff = to;
		over = null;
		airborne = false;
		touched = false;
	}

	/** The highest thing passed over since the last tick, if it stands above where the jump began. */
	private void lookBelow(Level level, Vec3 to) {
		int steps = Mth.ceil(to.subtract(at).horizontalDistance() / 0.25);
		if (steps > 64) {
			takeoff = null;
			return;
		}
		int ground = Mth.floor(takeoff.y);
		for (int step = 1; step <= steps; step++) {
			Vec3 point = at.lerp(to, (double) step / steps);
			for (int y = Mth.floor(point.y); y >= ground; y--) {
				BlockPos pos = BlockPos.containing(point.x, y, point.z);
				if (!level.hasChunkAt(pos)) return;
				VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
				if (shape.isEmpty()) continue;
				double top = y + shape.max(net.minecraft.core.Direction.Axis.Y);
				if (over == null || top > overTop) {
					over = Vec3.atBottomCenterOf(pos);
					overTop = top;
				}
				break;
			}
		}
	}

	/** Cleared only if it stood above the ground on both sides: a bank climbed is not a fence. */
	private void landed(Horse horse, ServerPlayer rider, Vec3 to) {
		if (overTop - Math.max(takeoff.y, to.y) < RAIL - ROUNDING) return;
		if (!fresh(fences, over, FENCE_APART)) return;
		remember(fences, over, FENCES_REMEMBERED);
		Training.learn(horse, rider, Training.Skill.JUMP,
			!touched && overTop - takeoff.y >= FENCE - ROUNDING ? 1 : RAIL_WORTH);
	}

	private static boolean fresh(Deque<Vec3> known, Vec3 where, double apart) {
		for (Vec3 one : known) {
			if (one.subtract(where).horizontalDistanceSqr() < apart * apart) return false;
		}
		return true;
	}

	private static void remember(Deque<Vec3> known, Vec3 where, int most) {
		known.addLast(where);
		if (known.size() > most) known.removeFirst();
	}
}
