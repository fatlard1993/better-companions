package justfatlard.better_companions.gametest;

import com.mojang.brigadier.suggestion.Suggestions;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Roster;
import justfatlard.better_companions.Waking;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommandSuggestionsProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Whistle beside one companion in the menu brings that one and leaves the others waiting where they were told to; by name it
 * reaches one asleep in another dimension; and one that is riding something stays on it.
 */
public final class WhistleForOne implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			BlockPos start = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			UUID[] pets = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = s.overworld();
				for (int x = -8; x <= 32; x++) for (int z = -8; z <= 8; z++) {
					level.setBlockAndUpdate(start.offset(x, -1, z), Blocks.STONE.defaultBlockState());
					for (int y = 0; y <= 3; y++) level.setBlockAndUpdate(start.offset(x, y, z), Blocks.AIR.defaultBlockState());
				}
				return new UUID[] {waiting(level, "Rex", start.east(20), player), waiting(level, "Fern", start.east(26), player),
					waiting(level, "Sandy", start.east(29), player)};
			});
			context.waitTicks(5);

			server.runCommand("execute as @p run companions list");
			context.waitFor(client -> client.gui.screen() != null
				&& client.gui.screen().getClass().getName().equals("justfatlard.pandorical.client.screen.PandoricalScreen"));
			context.waitTicks(10);
			// Rex is nearest, so his is the first row.
			double[] at = context.computeOnClient(client -> {
				int left = (client.getWindow().getGuiScaledWidth() - 308) / 2, top = (client.getWindow().getGuiScaledHeight() - 234) / 2;
				double scale = client.getWindow().getGuiScale();
				return new double[] {(left + 8 + 292 - 58 - 4 - 24) * scale, (top + 44 + 13) * scale};
			});
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(2);
			context.getInput().pressMouse(0);
			context.waitTicks(10);
			System.out.println("[better-companions test] picture " + context.takeScreenshot("companions-menu-whistled"));
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				Wolf rex = (Wolf) s.overworld().getEntity(pets[0]);
				check(rex.distanceTo(player) < 12, "Rex was whistled for and is " + rex.distanceTo(player) + " blocks away");
				check(!Companions.isSitting(rex), "the whistle did not cancel Rex's stay order");
				stayed(s.overworld(), pets[1], start.east(26), "Fern");
				stayed(s.overworld(), pets[2], start.east(29), "Sandy");
			});
			context.setScreen(() -> null);

			// Through a portal the land is open when she arrives; sent by a command it need not be, and then nothing says that she came.
			fromTheNether(server, connection, pets[2], new BlockPos(0, 70, 0), true);
			fromTheNether(server, connection, pets[2], new BlockPos(1600, 70, 0), false);
			server.runOnServer(s -> {
				stayed(s.overworld(), pets[1], start.east(26), "Fern");

				Entity cart = EntityTypes.MINECART.create(s.overworld(), EntitySpawnReason.COMMAND);
				cart.snapTo(start.getX() + 26.5, start.getY(), start.getZ() + 0.5);
				s.overworld().addFreshEntity(cart);
				check(s.overworld().getEntity(pets[1]).startRiding(cart), "Fern would not get in the minecart");
			});
			ServerCommandSuggestionsProvider typing = server.computeOnServer(s -> new ServerCommandSuggestionsProvider(connection.getServerPlayer()));
			CompletableFuture<Suggestions> answer = server.computeOnServer(s -> typing.request("companions whistle f"));
			server.waitFor(s -> {
				typing.tick();
				return answer.isDone();
			});
			String offered = answer.join().getList().toString();
			check(offered.contains("Fern") && !offered.contains("Rex"), "typing f offered " + offered);
			server.runCommand("execute as @p run companions whistle Fern");
			context.waitTicks(5);
			server.runOnServer(s -> check(s.overworld().getEntity(pets[1]).isPassenger(), "a whistle took Fern out of the minecart"));
		}
		System.out.println("[better-companions test] PASSED WhistleForOne");
	}

	private static void fromTheNether(TestServerContext server, TestServerConnection connection, UUID sandy, BlockPos far, boolean open) {
		// Made beforehand either way: making new land takes longer than a whistle waits.
		server.waitFor(s -> {
			Waking.hold(s.getLevel(Level.NETHER), far);
			return Waking.unpacked(s.getLevel(Level.NETHER), far);
		});
		if (!open) server.waitFor(s -> !Waking.awake(s.getLevel(Level.NETHER), far));
		server.runOnServer(s -> {
			ServerLevel nether = s.getLevel(Level.NETHER);
			check(open || !Waking.awake(nether, far), "the land she is sent to is open already");
			Entity gone = s.overworld().getEntity(sandy).teleport(new TeleportTransition(nether, Vec3.atBottomCenterOf(far), Vec3.ZERO, 0, 0,
				TeleportTransition.DO_NOTHING));
			gone.setNoGravity(true);
			check(open == (nether.getEntity(sandy) != null), "land open " + open + ", and she is there: " + nether.getEntity(sandy));
		});
		server.waitFor(s -> s.getLevel(Level.NETHER).getEntity(sandy) == null);
		String known = server.computeOnServer(s -> Roster.get(s).of(connection.getServerPlayer().getUUID()).toString());
		server.runCommand("execute as @p run companions whistle sandy");
		long asked = System.nanoTime();
		server.waitFor(s -> s.overworld().getEntity(sandy) != null || System.nanoTime() - asked > 10_000_000_000L);
		server.runOnServer(s -> {
			Entity back = s.overworld().getEntity(sandy);
			check(back != null && back.distanceTo(connection.getServerPlayer()) < 16, "whistled for by name from land that was "
				+ (open ? "open" : "closed") + " when she came, Sandy did not come out of the nether: " + back + ", known were " + known);
		});
	}

	private static void stayed(ServerLevel level, UUID who, BlockPos at, String name) {
		Wolf wolf = (Wolf) level.getEntity(who);
		check(wolf != null && Companions.isSitting(wolf) && wolf.position().distanceTo(Vec3.atBottomCenterOf(at)) < 1,
			"another was whistled for, and " + name + " did not stay: " + wolf);
	}

	private static UUID waiting(ServerLevel level, String name, BlockPos at, ServerPlayer player) {
		Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
		wolf.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		wolf.setNoAi(true);
		wolf.setCustomName(Component.literal(name));
		level.addFreshEntity(wolf);
		Companions.tame(wolf, player);
		if (!Companions.isSitting(wolf)) Companions.toggleSitting(wolf);
		return wolf.getUUID();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
