package justfatlard.better_companions.gametest;

import justfatlard.better_companions.Companions;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.bee.Bee;

/** A companion bee stings and lives to sting again; a wild one still gives its life for it. */
public final class BeesKeepTheirSting implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = world.getConnection().getServerPlayer();
				BlockPos at = player.blockPosition().offset(6, 2, 0);
				check(stings(level, at, null), "a wild bee kept its sting");
				check(!stings(level, at.east(4), player), "a companion bee lost its sting, and dies of it");
			});
		}
		System.out.println("[better-companions test] PASSED BeesKeepTheirSting");
	}

	/** Whether a bee has lost its sting after using it. */
	private static boolean stings(ServerLevel level, BlockPos at, ServerPlayer owner) {
		Bee bee = (Bee) spawn(level, EntityTypes.BEE.create(level, EntitySpawnReason.COMMAND), at);
		if (owner != null) Companions.tame(bee, owner);
		Mob cow = spawn(level, EntityTypes.COW.create(level, EntitySpawnReason.COMMAND), at.south());
		check(bee.doHurtTarget(level, cow), "the bee did not sting");
		boolean stung = bee.hasStung();
		bee.discard();
		cow.discard();
		return stung;
	}

	private static Mob spawn(ServerLevel level, Mob mob, BlockPos at) {
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		level.addFreshEntity(mob);
		return mob;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
