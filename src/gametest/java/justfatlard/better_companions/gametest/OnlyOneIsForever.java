package justfatlard.better_companions.gametest;

import java.util.UUID;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Forever;
import justfatlard.better_companions.Roster;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;

/** Somebody's only companion is their forever one with nothing pressed; a second does not take its place or unseat it; with the first let go, the one left is. Pressing Forever ends it, for good unless pressed again. */
public final class OnlyOneIsForever implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			UUID first = tame(context, server, connection, EntityTypes.WOLF);
			is(server, connection, first, "somebody's only companion");
			UUID second = tame(context, server, connection, EntityTypes.COW);
			is(server, connection, first, "the first of two, when the second was tamed");

			UUID grown = server.computeOnServer(s -> {
				Mob before = (Mob) s.overworld().getEntity(first);
				return before.convertTo(EntityTypes.WOLF, ConversionParams.single(before, true, false), after -> Companions.tame(after, connection.getServerPlayer())).getUUID();
			});
			context.waitTicks(3);
			is(server, connection, grown, "the first of two, grown into another animal");

			server.runOnServer(s -> check(Companions.release(connection.getServerPlayer(), (Mob) s.overworld().getEntity(grown)), "it could not be let go"));
			context.waitTicks(3);
			is(server, connection, second, "the only one left when the other was let go");

			server.runOnServer(s -> check(!killed(s.overworld(), second), "it was chosen but died all the same"));
			context.waitTicks(3);

			press(context, server);
			is(server, connection, null, "one whose Forever was pressed");
			server.runOnServer(s -> check(Companions.isOwnedBy(s.overworld().getEntity(second), connection.getServerPlayer()), "ending the choice let the animal go"));
			server.runOnServer(s -> Roster.note(s.overworld().getEntity(second)));
			context.waitTicks(3);
			is(server, connection, null, "one its owner had said no to");
			press(context, server);
			is(server, connection, second, "one chosen again after all");
			press(context, server);
			server.runOnServer(s -> check(killed(s.overworld(), second), "it was dismissed but would not die"));

			// Two at once, and nobody has said which.
			server.runOnServer(s -> {
				put(s.overworld(), connection, EntityTypes.PIG);
				put(s.overworld(), connection, EntityTypes.SHEEP);
			});
			context.waitTicks(30);
			is(server, connection, null, "one of two tamed together");
		}
		System.out.println("[better-companions test] PASSED OnlyOneIsForever");
	}

	/** The first row's button at the right, on a menu opened for it. */
	private static void press(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("execute as @p run companions list");
		context.waitFor(client -> client.gui.screen() != null
			&& client.gui.screen().getClass().getName().equals("justfatlard.pandorical.client.screen.PandoricalScreen"));
		context.waitTicks(10);
		double[] at = context.computeOnClient(client -> {
			int left = (client.getWindow().getGuiScaledWidth() - 308) / 2, top = (client.getWindow().getGuiScaledHeight() - 234) / 2;
			double scale = client.getWindow().getGuiScale();
			return new double[] {(left + 8 + 292 - 29) * scale, (top + 44 + 13) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		System.out.println("[better-companions test] picture " + context.takeScreenshot("forever-button"));
		context.getInput().pressMouse(0);
		context.waitTicks(5);
		context.setScreen(() -> null);
		context.waitTicks(2);
	}

	private static boolean killed(ServerLevel level, UUID who) {
		Mob mob = (Mob) level.getEntity(who);
		mob.hurtServer(level, level.damageSources().generic(), 1000F);
		return mob.isDeadOrDying();
	}

	private static UUID tame(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, EntityType<? extends Mob> type) {
		UUID tamed = server.computeOnServer(s -> put(s.overworld(), connection, type));
		context.waitTicks(3);
		return tamed;
	}

	private static UUID put(ServerLevel level, TestServerConnection connection, EntityType<? extends Mob> type) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(connection.getServerPlayer().position());
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		Companions.tame(mob, connection.getServerPlayer());
		return mob.getUUID();
	}

	private static void is(TestServerContext server, TestServerConnection connection, UUID expected, String who) {
		UUID now = server.computeOnServer(s -> Forever.get(s).of(connection.getServerPlayer().getUUID()));
		check(java.util.Objects.equals(expected, now), who + (expected == null ? " was made" : " is not") + " their forever companion: " + now);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
