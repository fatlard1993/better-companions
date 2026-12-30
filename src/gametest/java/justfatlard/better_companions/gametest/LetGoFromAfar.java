package justfatlard.better_companions.gametest;

import justfatlard.better_companions.CompanionMenu;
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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.UUID;

/** Letting go of one asleep in another dimension frees it and gives its armour back, and the server never stops to wait for its land. In an arena, one wearing armour is kept. */
public final class LetGoFromAfar implements FabricClientGameTest {
	private static final BlockPos FAR = new BlockPos(0, 70, 0);

	private static boolean lent;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			opened(server);
			UUID sandy = server.computeOnServer(s -> {
				ServerLevel nether = s.getLevel(Level.NETHER);
				for (int y = 0; y <= 1; y++) nether.setBlockAndUpdate(FAR.above(y), Blocks.AIR.defaultBlockState());
				Wolf wolf = EntityTypes.WOLF.create(nether, EntitySpawnReason.COMMAND);
				wolf.snapTo(FAR.getX() + 0.5, FAR.getY(), FAR.getZ() + 0.5);
				wolf.setNoAi(true);
				wolf.setNoGravity(true);
				wolf.setCustomName(Component.literal("Sandy"));
				nether.addFreshEntity(wolf);
				Companions.tame(wolf, connection.getServerPlayer());
				wolf.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.WOLF_ARMOR));
				return wolf.getUUID();
			});
			server.waitFor(s -> !Waking.awake(s.getLevel(Level.NETHER), FAR));

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(CompanionMenu.of(player).containsKey(sandy.toString()), "Sandy is not on the page: " + CompanionMenu.of(player));
				CompanionMenu.dismiss(player, sandy.toString());
				check(!Waking.awake(s.getLevel(Level.NETHER), FAR), "the server stopped until Sandy's land was open");
				check(!CompanionMenu.of(player).containsKey(sandy.toString()), "Sandy was let go and is still on the page");
				CompanionMenu.dismiss(player, sandy.toString());
			});
			long asked = System.nanoTime();
			server.waitFor(s -> Roster.get(s).find(sandy) == null || System.nanoTime() - asked > 10_000_000_000L);
			server.runOnServer(s -> {
				check(Roster.get(s).find(sandy) == null, "Sandy was never let go");
				int armour = connection.getServerPlayer().getInventory().countItem(Items.WOLF_ARMOR);
				check(armour == 1, "her armour should come back once, and there are " + armour);
			});

			opened(server);
			server.waitFor(s -> s.getLevel(Level.NETHER).getEntity(sandy) != null || System.nanoTime() - asked > 30_000_000_000L);
			server.runOnServer(s -> {
				Wolf wolf = (Wolf) s.getLevel(Level.NETHER).getEntity(sandy);
				check(wolf != null && !wolf.isTame() && Companions.ownerOf(wolf) == null, "let go, and she is still somebody's: " + wolf);
				check(wolf.getItemBySlot(EquipmentSlot.BODY).isEmpty(), "she kept a copy of her armour");
			});

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PandoricalApi.loans().register(who -> lent ? Component.literal("playing in an arena") : null);
				Wolf dressed = beside(player);
				dressed.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.WOLF_ARMOR));
				Wolf bare = beside(player);
				lent = true;
				try {
					CompanionMenu.dismiss(player, dressed.getUUID().toString());
					check(Companions.isOwnedBy(dressed, player), "in an arena, the page let go of one that was wearing armour");
					s.getCommands().performPrefixedCommand(player.createCommandSourceStack(), "companions release " + dressed.getUUID());
					check(Companions.isOwnedBy(dressed, player), "in an arena, the command let go of one that was wearing armour");
					check(dressed.getItemBySlot(EquipmentSlot.BODY).is(Items.WOLF_ARMOR), "refused, and it lost its armour");
					check(CompanionMenu.of(player).containsKey(dressed.getUUID().toString()), "refused, and it left the page");
					CompanionMenu.dismiss(player, bare.getUUID().toString());
					check(!Companions.isOwnedBy(bare, player), "in an arena, one with no armour to lose was not let go");
				} finally {
					lent = false;
				}
				CompanionMenu.dismiss(player, dressed.getUUID().toString());
				check(!Companions.isOwnedBy(dressed, player), "out of the arena, it was still not let go");
			});
		}
		System.out.println("[better-companions test] PASSED LetGoFromAfar");
	}

	private static Wolf beside(ServerPlayer player) {
		Wolf wolf = EntityTypes.WOLF.create(player.level(), EntitySpawnReason.COMMAND);
		wolf.snapTo(player.getX() + 2, player.getY(), player.getZ());
		wolf.setNoAi(true);
		player.level().addFreshEntity(wolf);
		Companions.tame(wolf, player);
		return wolf;
	}

	private static void opened(TestServerContext server) {
		server.waitFor(s -> {
			Waking.hold(s.getLevel(Level.NETHER), FAR);
			return Waking.unpacked(s.getLevel(Level.NETHER), FAR);
		});
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
