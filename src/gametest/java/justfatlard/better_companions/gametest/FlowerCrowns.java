package justfatlard.better_companions.gametest;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Crown;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.HeadRingStore;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * No mob wears a flower crown until a player says so, and any mob will: the one looked at, by the command, or a companion, by
 * its button in the menu. Somebody else's animal is left alone. It is kept by what an animal turns into, and put away with it.
 */
public final class FlowerCrowns implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			BlockPos start = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			server.runOnServer(s -> {
				for (BlockPos at : BlockPos.betweenClosed(start.offset(-12, 0, -12), start.offset(12, 8, 12))) s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				for (BlockPos at : BlockPos.betweenClosed(start.offset(-12, -1, -12), start.offset(12, -1, 12))) s.overworld().setBlockAndUpdate(at, Blocks.GRASS_BLOCK.defaultBlockState());
			});

			// Anybody's to dress: an animal, a mob the menu never lists, and one that would rather eat you.
			for (EntityType<? extends Mob> type : List.of(EntityTypes.COW, EntityTypes.VILLAGER, EntityTypes.CREEPER)) {
				int id = facing(server, connection, start, type, null);
				check(!worn(context, id), type + " came with a crown on");
				crown(context, server);
				check(worn(context, id), "looked at, " + type + " was given no crown");
				crown(context, server);
				check(!worn(context, id), "asked again, " + type + " kept its crown");
				server.runOnServer(s -> s.overworld().getEntity(id).discard());
			}
			UUID stranger = UUID.fromString("00000000-0000-0000-0000-0000000000aa");
			for (EntityType<? extends Mob> type : List.of(EntityTypes.WOLF, EntityTypes.HORSE)) {
				int theirs = facing(server, connection, start, type, stranger);
				crown(context, server);
				check(!worn(context, theirs), "somebody else's " + type + " was dressed");
				server.runOnServer(s -> s.overworld().getEntity(theirs).discard());
			}

			// Your own, from the menu; and what it turns into, in armour, keeps it.
			int rex = facing(server, connection, start, EntityTypes.WOLF, server.computeOnServer(s -> connection.getServerPlayer().getUUID()));
			context.waitTicks(5);
			server.runCommand("execute as @p run companions list");
			context.waitFor(client -> client.gui.screen() != null && client.gui.screen().getClass().getName().equals("justfatlard.pandorical.client.screen.PandoricalScreen"));
			context.waitTicks(10);
			press(context);
			check(worn(context, rex), "the crown beside a companion in the menu gave it none");
			System.out.println("[better-companions test] picture " + context.takeScreenshot("crown-in-the-menu"));
			press(context);
			check(!worn(context, rex), "pressed again, the companion kept its crown");
			press(context);
			context.setScreen(() -> null);
			int grown = server.computeOnServer(s -> {
				Mob wolf = (Mob) s.overworld().getEntity(rex);
				Mob after = wolf.convertTo(EntityTypes.COW, ConversionParams.single(wolf, true, false), one -> Companions.tame(one, connection.getServerPlayer()));
				check(Crown.wears(after), "what a crowned animal turned into lost its crown");
				return after.getId();
			});
			context.waitTicks(5);
			check(worn(context, grown), "what a crowned animal turned into is drawn without its crown");

			// Written away and read back, as its chunk does with it.
			int back = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				Entity before = level.getEntity(grown);
				TagValueOutput kept = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
				check(before.save(kept), "the cow would not be saved");
				before.discard();
				Entity after = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), kept.buildResult()),
					level, EntitySpawnReason.LOAD, one -> one);
				after.setUUID(UUID.randomUUID());
				check(level.addFreshEntity(after), "the cow would not be put back");
				return after.getId();
			});
			context.waitFor(client -> client.level.getEntity(back) != null);
			context.waitTicks(5);
			check(worn(context, back), "a crowned animal that was put away came back without its crown");
			server.runOnServer(s -> s.overworld().getEntity(back).discard());

			if (Pictures.wanted()) everybody(context, server, connection, start);
		}
		System.out.println("[better-companions test] PASSED FlowerCrowns");
	}

	private static int facing(TestServerContext server, TestServerConnection connection, BlockPos start, EntityType<? extends Mob> type, UUID owner) {
		return server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.teleportTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5);
			Mob mob = place(s.overworld(), type, start.getX() + 3.5, start.getY(), start.getZ() + 0.5, 90F);
			if (mob instanceof Wolf wolf && owner != null) {
				wolf.setTame(true, true);
				wolf.setOwnerReference(EntityReference.of(owner));
			}
			if (mob instanceof AbstractHorse horse && owner != null) {
				// The game only sets a horse's owner from somebody who is there; a stranger is not.
				horse.setTamed(true);
				s.getCommands().performPrefixedCommand(s.createCommandSourceStack().withSuppressedOutput(),
					"data merge entity " + horse.getStringUUID() + " {Owner:" + Arrays.toString(UUIDUtil.uuidToIntArray(owner)).replace("[", "[I;") + "}");
				check(horse.getOwnerReference() != null && horse.getOwnerReference().getUUID().equals(owner), "the horse has no owner, so this shows nothing");
			}
			player.lookAt(EntityAnchorArgument.Anchor.EYES, mob.getBoundingBox().getCenter());
			return mob.getId();
		});
	}

	private static Mob place(ServerLevel level, EntityType<? extends Mob> type, double x, double y, double z, float turned) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		mob.snapTo(x, y, z, turned, 0F);
		mob.setYHeadRot(turned);
		mob.setYBodyRot(turned);
		mob.setNoAi(true);
		mob.setPersistenceRequired();
		level.addFreshEntity(mob);
		return mob;
	}

	private static void crown(ClientGameTestContext context, TestServerContext server) {
		context.waitTicks(3);
		server.runCommand("execute as @p run companions crown");
		context.waitTicks(3);
	}

	private static void press(ClientGameTestContext context) {
		double[] at = context.computeOnClient(client -> {
			int left = (client.getWindow().getGuiScaledWidth() - 308) / 2, top = (client.getWindow().getGuiScaledHeight() - 234) / 2;
			double scale = client.getWindow().getGuiScale();
			return new double[] {(left + 8 + 168) * scale, (top + 44 + 13) * scale};
		});
		context.getInput().setCursorPos(at[0], at[1]);
		context.waitTicks(2);
		context.getInput().pressMouse(0);
		context.waitTicks(5);
	}

	private static boolean worn(ClientGameTestContext context, int id) {
		return Crown.TEXTURE.equals(context.computeOnClient(client -> HeadRingStore.get(id)));
	}

	private static void everybody(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos start) {
		Pictures.stage(context, server, 6000);
		List<List<EntityType<? extends Mob>>> rows = new java.util.ArrayList<>(List.of(
			List.of(EntityTypes.COW, EntityTypes.SHEEP, EntityTypes.PIG, EntityTypes.CHICKEN, EntityTypes.HORSE, EntityTypes.GOAT),
			List.of(EntityTypes.WOLF, EntityTypes.CAT, EntityTypes.FOX, EntityTypes.RABBIT, EntityTypes.PARROT, EntityTypes.BEE, EntityTypes.FROG, EntityTypes.TADPOLE),
			List.of(EntityTypes.PANDA, EntityTypes.POLAR_BEAR, EntityTypes.LLAMA, EntityTypes.CAMEL, EntityTypes.TURTLE, EntityTypes.ARMADILLO),
			List.of(EntityTypes.VILLAGER, EntityTypes.CREEPER, EntityTypes.SNOW_GOLEM, EntityTypes.IRON_GOLEM, EntityTypes.SLIME, EntityTypes.STRIDER),
			List.of(EntityTypes.AXOLOTL, EntityTypes.DOLPHIN, EntityTypes.SNIFFER, EntityTypes.SPIDER, EntityTypes.HOGLIN, EntityTypes.SKELETON)));
		// A mod's own animal in its own shape, where one was loaded for the pictures.
		List<EntityType<? extends Mob>> dragons = new java.util.ArrayList<>();
		for (String stage : List.of("baby", "young", "adolescent", "young_adult")) dragon(stage).ifPresent(dragons::add);
		if (!dragons.isEmpty()) rows.add(dragons);
		for (int row = 0; row < rows.size(); row++) for (boolean young : new boolean[] {false, true}) {
			List<EntityType<? extends Mob>> kinds = rows.get(row);
			double step = 14.0 / kinds.size();
			List<UUID> stood = server.computeOnServer(s -> {
				List<UUID> all = new java.util.ArrayList<>();
				for (int i = 0; i < kinds.size(); i++) {
					Mob mob = place(s.overworld(), kinds.get(i), start.getX() + 0.5 + (i - (kinds.size() - 1) / 2.0) * step, start.getY(), start.getZ() - 1.5, 20F);
					mob.setNoGravity(true);
					mob.setBaby(young);
					if (mob instanceof net.minecraft.world.entity.monster.cubemob.Slime slime) slime.setSize(young ? 1 : 3, true);
					if (!young && kinds.get(i) == EntityTypes.HORSE) mob.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.DIAMOND_HORSE_ARMOR));
					crown(mob);
					all.add(mob.getUUID());
				}
				return all;
			});
			Pictures.look(server, new Vec3(start.getX() + 0.5, start.getY() + (young ? 0.2 : 1.2), start.getZ() + (young ? 4.5 : 7)), new Vec3(start.getX() + 0.5, start.getY() + (young ? 0.6 : 1), start.getZ() - 1.5));
			System.out.println("[better-companions test] picture " + Pictures.frame(context, connection, "crowns-" + row + (young ? "-young" : "")));
			server.runOnServer(s -> stood.forEach(one -> s.overworld().getEntity(one).discard()));
			context.waitTicks(3);
		}
	}

	@SuppressWarnings("unchecked")
	private static java.util.Optional<EntityType<? extends Mob>> dragon(String stage) {
		return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("baby-ender-dragon-justfatlard", stage))
			.map(type -> (EntityType<? extends Mob>) type);
	}

	private static void crown(Mob mob) {
		PandoricalApi.headRings().set(mob, Crown.TEXTURE);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
