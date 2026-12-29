package justfatlard.better_companions.gametest;

import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Forever;
import justfatlard.better_companions.Roster;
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
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * The companions menu lists who follows you, and a press there makes one your forever companion. Killed, that one goes to its
 * owner's spawn point, whole and waiting, from another dimension too; any other companion still dies. Growing into another
 * animal keeps the choice, and choosing another ends it.
 */
public final class ForeverCompanion implements FabricClientGameTest {
	private static boolean lent;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			BlockPos start = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos home = start.east(24);
			UUID[] pets = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = s.overworld();
				floor(level, start);
				floor(level, home);
				player.setRespawnPosition(new ServerPlayer.RespawnConfig(LevelData.RespawnData.of(Level.OVERWORLD, home, 0, 0), true), false);
				Mob rex = tamed(level, EntityTypes.WOLF, start.east(1), player);
				rex.setCustomName(Component.literal("Rex"));
				Mob cow = tamed(level, EntityTypes.COW, start.east(4), player);
				return new UUID[] {rex.getUUID(), cow.getUUID()};
			});
			context.waitTicks(5);

			server.runCommand("execute as @p run companions list");
			context.waitFor(client -> client.gui.screen() != null
				&& client.gui.screen().getClass().getName().equals("justfatlard.pandorical.client.screen.PandoricalScreen"));
			context.waitTicks(10);
			System.out.println("[better-companions test] picture " + context.takeScreenshot("companions-menu"));
			// Rex is nearest, so his is the first row's button.
			double[] at = context.computeOnClient(client -> {
				int left = (client.getWindow().getGuiScaledWidth() - 256) / 2, top = (client.getWindow().getGuiScaledHeight() - 234) / 2;
				double scale = client.getWindow().getGuiScale();
				return new double[] {(left + 8 + 240 - 29) * scale, (top + 44 + 13) * scale};
			});
			context.getInput().setCursorPos(at[0], at[1]);
			context.waitTicks(2);
			context.getInput().pressMouse(0);
			context.waitTicks(5);
			System.out.println("[better-companions test] picture " + context.takeScreenshot("companions-menu-chosen"));
			server.runOnServer(s -> check(pets[0].equals(Forever.get(s).of(connection.getServerPlayer().getUUID())),
				"pressing Choose beside Rex did not choose Rex: " + Forever.get(s).of(connection.getServerPlayer().getUUID())));
			context.setScreen(() -> null);

			server.runOnServer(s -> {
				kill(s.overworld(), pets[0]);
				kill(s.overworld(), pets[1]);
				check(s.overworld().getEntity(pets[1]) instanceof Mob cow && cow.isDeadOrDying(), "a companion nobody chose did not die");
			});
			context.waitTicks(5);
			server.runOnServer(s -> isHome(s.overworld(), pets[0], home, "killed near its owner"));

			// From another dimension, by the void's own damage, while told to come along.
			server.runOnServer(s -> {
				ServerLevel nether = s.getLevel(Level.NETHER);
				Mob rex = (Mob) s.overworld().getEntity(pets[0]);
				Companions.toggleSitting(rex);
				Mob there = (Mob) rex.teleport(new TeleportTransition(nether, new Vec3(0.5, 70, 0.5), Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
				there.hurtServer(nether, nether.damageSources().fellOutOfWorld(), 1000F);
			});
			context.waitTicks(5);
			server.runOnServer(s -> isHome(s.overworld(), pets[0], home, "lost to the void in the nether"));

			// A mooshroom shorn is a new cow, as a hatchling grown is a new dragon.
			UUID[] turned = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				Mob before = tamed(s.overworld(), EntityTypes.WOLF, start.south(2), player);
				Forever.get(s).choose(player, before.getUUID());
				kill(s.overworld(), pets[0]);
				check(s.overworld().getEntity(pets[0]) instanceof Mob rex && rex.isDeadOrDying(), "Rex is still forever after another was chosen");
				Mob after = before.convertTo(EntityTypes.WOLF, ConversionParams.single(before, true, false), grown -> Companions.tame(grown, player));
				check(after.getUUID().equals(Forever.get(s).of(player.getUUID())), "growing into another animal lost the choice");
				return new UUID[] {before.getUUID(), after.getUUID()};
			});
			// Won inside an arena that lends its players everything, it dies there like anything else.
			server.runOnServer(s -> {
				PandoricalApi.loans().register(player -> lent ? Component.literal("playing in an arena") : null);
				ServerPlayer player = connection.getServerPlayer();
				Mob won = tamed(s.overworld(), EntityTypes.WOLF, start.south(4), player);
				Forever.get(s).choose(player, won.getUUID());
				lent = true;
				kill(s.overworld(), won.getUUID());
				lent = false;
				check(won.isDeadOrDying(), "a pet won in an arena went home, with whatever it wore");
				Forever.get(s).choose(player, turned[1]);
			});
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(Companions.release(player, (Mob) s.overworld().getEntity(turned[1])), "it could not be released");
				check(Forever.get(s).of(player.getUUID()) == null, "a companion let go is still forever");
			});
		}
		System.out.println("[better-companions test] PASSED ForeverCompanion");
	}

	private static void isHome(ServerLevel level, UUID who, BlockPos home, String how) {
		Entity found = level.getEntity(who);
		check(found instanceof Mob mob && mob.isAlive(), how + ", the forever companion is gone: " + found);
		Mob mob = (Mob) found;
		check(mob.position().distanceTo(Vec3.atBottomCenterOf(home)) < 6, how + ", it is at " + mob.position() + ", not by " + home);
		check(mob.getHealth() == mob.getMaxHealth(), how + ", it came home hurt: " + mob.getHealth());
		check(Companions.isSitting(mob), how + ", it is not waiting there");
		check(level.noCollision(mob), how + ", it was put in a wall at " + mob.position());
		check(home.closerThan(Roster.get(level.getServer()).find(who).where(), 8), how + ", the list still has it elsewhere");
	}

	private static void kill(ServerLevel level, UUID who) {
		Mob mob = (Mob) level.getEntity(who);
		mob.hurtServer(level, level.damageSources().generic(), 1000F);
	}

	private static void floor(ServerLevel level, BlockPos at) {
		for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
			level.setBlockAndUpdate(at.offset(x, -1, z), Blocks.STONE.defaultBlockState());
			for (int y = 0; y <= 3; y++) level.setBlockAndUpdate(at.offset(x, y, z), Blocks.AIR.defaultBlockState());
		}
	}

	private static Mob tamed(ServerLevel level, EntityType<? extends Mob> type, BlockPos at, ServerPlayer player) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		level.addFreshEntity(mob);
		Companions.tame(mob, player);
		return mob;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
