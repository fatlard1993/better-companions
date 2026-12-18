package justfatlard.better_companions.gametest;

import justfatlard.better_companions.Companions;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * The picture for the readme: a player out walking with a band of befriended farm and wild animals
 * at their back.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261218L;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);

			BlockPos lawn = server.computeOnServer(s -> {
				BlockPos spawn = connection.getServerPlayer().blockPosition();
				BlockPos flat = Pictures.flattest(s.overworld(), spawn, "minecraft:plains", 600, 16);
				return flat == null ? spawn : flat;
			});
			Pictures.look(server, Vec3.atBottomCenterOf(lawn).add(0, 4, 8), Vec3.atBottomCenterOf(lawn));
			Pictures.settle(context, connection);

			BlockPos stand = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos ground = Pictures.ground(level, lawn.getX(), lawn.getZ());
				Pictures.clearAround(level, ground, 10, 6);
				return ground;
			});
			// The player stands facing south, the camera turned round in front of them.
			server.runCommand("gamemode survival @a");
			server.runCommand("tp @a %.2f %d %.2f 0 18".formatted(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5));
			context.waitTicks(10);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer player = connection.getServerPlayer();
				Vec3 at = Vec3.atBottomCenterOf(stand);
				band(level, player, EntityTypes.COW, at.add(-1.8, 0, -1.6), 10F);
				band(level, player, EntityTypes.PIG, at.add(1.6, 0, -1.3), -15F);
				band(level, player, EntityTypes.FOX, at.add(0.6, 0, -2.6), 5F);
				band(level, player, EntityTypes.SHEEP, at.add(-3.4, 0, -3.6), 20F);
				band(level, player, EntityTypes.GOAT, at.add(3.3, 0, -3.4), -25F);
				band(level, player, EntityTypes.PANDA, at.add(-0.6, 0, -5.2), 0F);
				band(level, player, EntityTypes.CHICKEN, at.add(-1.0, 0, -0.9), 30F);
			});
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(20);
			Pictures.shoot(context, connection, "companions");
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}

	/** Befriended by {@code player}, standing still where it was put, turned to {@code yaw}. */
	private static void band(ServerLevel level, ServerPlayer player, EntityType<? extends Mob> type, Vec3 at, float yaw) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		BlockPos feet = Pictures.ground(level, (int) Math.floor(at.x), (int) Math.floor(at.z));
		mob.snapTo(at.x, feet.getY(), at.z, yaw, 0F);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
		level.addFreshEntity(mob);
		Companions.tame(mob, player);
		mob.setNoAi(true);
	}
}
