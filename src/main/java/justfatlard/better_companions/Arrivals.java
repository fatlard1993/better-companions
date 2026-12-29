package justfatlard.better_companions;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Where a companion is put down when it turns up beside you.
 *
 * <p>Both ways an animal arrives - at your heels through a portal or a teleport, or called in by a whistle - want
 * the same thing: a patch of floor near you with room to stand on it. Asked of the level being
 * arrived in rather than the one being left, so it answers the same way across a dimension.
 */
public final class Arrivals {
	private Arrivals() {}

	private static final int ATTEMPTS = 10;
	private static final int NEAR = 8;
	private static final int UP_AND_DOWN = 4;

	/**
	 * A spot beside the player with ground under it and room above it, or failing that the player's
	 * own feet. Arriving in a crowd beats not arriving.
	 */
	public static Vec3 beside(ServerLevel level, ServerPlayer player, Mob mob, int spread) {
		BlockPos base = player.blockPosition();
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			BlockPos spot = base.offset(mob.getRandom().nextInt(spread * 2 + 1) - spread, 0,
				mob.getRandom().nextInt(spread * 2 + 1) - spread);
			Vec3 there = Vec3.atBottomCenterOf(spot);
			if (level.noCollision(mob, mob.getBoundingBox().move(there.subtract(mob.position())))
					&& !level.getBlockState(spot.below()).getCollisionShape(level, spot.below()).isEmpty()) {
				return there;
			}
		}
		return player.position();
	}

	/**
	 * The nearest place to a spot with a dry floor and room for this animal, however big: indoors beside a bed when it fits,
	 * else out under the sky, else the spot itself.
	 */
	public static Vec3 near(ServerLevel level, Vec3 spot, Mob mob) {
		BlockPos base = BlockPos.containing(spot);
		Vec3 best = null;
		for (BlockPos pos : BlockPos.betweenClosed(base.offset(-NEAR, -UP_AND_DOWN, -NEAR), base.offset(NEAR, UP_AND_DOWN, NEAR))) {
			Vec3 there = Vec3.atBottomCenterOf(pos);
			if (best != null && there.distanceToSqr(spot) >= best.distanceToSqr(spot)) continue;
			if (fits(level, pos, there, mob)) best = there;
		}
		if (best != null) return best;
		if (level.dimensionType().hasCeiling()) return spot;
		for (int out = 0; out <= NEAR * 3; out += 2) {
			for (int x = -out; x <= out; x += 2) for (int z = -out; z <= out; z += 2) {
				if (Math.max(Math.abs(x), Math.abs(z)) != out) continue;
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.offset(x, 0, z));
				if (fits(level, top, Vec3.atBottomCenterOf(top), mob)) return Vec3.atBottomCenterOf(top);
			}
		}
		return spot;
	}

	private static boolean fits(ServerLevel level, BlockPos pos, Vec3 there, Mob mob) {
		BlockPos floor = pos.below();
		if (level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) return false;
		var body = mob.getDimensions(mob.getPose()).makeBoundingBox(there);
		return level.noCollision(mob, body) && !level.containsAnyLiquid(body)
			&& level.getBlockStates(body).noneMatch(state -> state.is(net.minecraft.tags.BlockTags.FIRE));
	}
}
