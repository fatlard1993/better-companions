package justfatlard.better_companions.gametest;

import justfatlard.better_companions.Companions;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;

import java.util.UUID;

/**
 * Letting a companion go asks first: /companions release, which the action menu's Release button
 * runs, only offers a button, and the button lets go of that one animal.
 */
public final class ReleaseAsks implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			UUID rex = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				BlockPos at = player.blockPosition().east(2);
				Wolf wolf = EntityTypes.WOLF.create(s.overworld(), EntitySpawnReason.COMMAND);
				wolf.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
				s.overworld().addFreshEntity(wolf);
				wolf.tame(player);
				return wolf.getUUID();
			});
			context.waitTicks(5);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				s.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companions release");
				Wolf wolf = (Wolf) s.overworld().getEntity(rex);
				if (!Companions.isOwnedBy(wolf, player)) throw new AssertionError("/companions release let the wolf go without asking");
				s.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companions release " + rex);
				if (Companions.isOwnedBy(wolf, player)) throw new AssertionError("the release button did not let the wolf go");
			});
		}
		System.out.println("[better-companions test] PASSED ReleaseAsks");
	}
}
