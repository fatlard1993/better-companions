package justfatlard.better_companions.gametest;

import justfatlard.better_companions.CompanionArmor;
import justfatlard.better_companions.Companions;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.client.renderer.EntityOverlayStore;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.cow.MushroomCow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * A companion's armour is left behind when it dies, whatever killed it, and that goes for armour
 * put on by an earlier build too, which had it drop only for a player's own kill. One that turns into
 * another companion is still its owner's and still wears it; one that turns into anything else drops it.
 */
public final class ArmourComesBack implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = world.getConnection().getServerPlayer();

				BlockPos first = player.blockPosition().offset(8, 2, 0);
				Wolf dressed = tamed(level, player, first);
				level.addFreshEntity(dressed);
				CompanionArmor.equip(level, player, dressed, new ItemStack(Items.IRON_HORSE_ARMOR));
				check(CompanionArmor.worn(dressed).is(Items.IRON_HORSE_ARMOR), "the dog would not wear the armour");
				dies(level, dressed, first, "armour put on now");

				BlockPos second = player.blockPosition().offset(-8, 2, 0);
				Wolf saved = tamed(level, player, second);
				saved.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.IRON_HORSE_ARMOR));
				saved.setDropChance(EquipmentSlot.BODY, 1.0F);
				level.addFreshEntity(saved);
				dies(level, saved, second, "armour an earlier build put on");
			});
			world.getServer().runOnServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = world.getConnection().getServerPlayer();
				server.setDifficulty(Difficulty.NORMAL, true);
				BlockPos third = player.blockPosition().offset(0, 2, 8);
				MushroomCow shorn = EntityTypes.MOOSHROOM.create(level, EntitySpawnReason.COMMAND);
				dress(level, player, shorn, third);
				shorn.shear(level, SoundSource.PLAYERS, new ItemStack(Items.SHEARS));
				Cow cow = level.getEntitiesOfClass(Cow.class, new AABB(third).inflate(2)).getFirst();
				check(Companions.isOwnedBy(cow, player), "a mooshroom shorn into a cow forgot whose it is");
				check(CompanionArmor.worn(cow).is(Items.IRON_HORSE_ARMOR), "a mooshroom shorn into a cow lost its armour");
				check(level.getEntitiesOfClass(ItemEntity.class, new AABB(third).inflate(3), item -> item.getItem().is(Items.IRON_HORSE_ARMOR)).isEmpty(), "the shorn one's armour is on the ground as well");
				cow.discard();

				BlockPos fourth = player.blockPosition().offset(0, 2, -8);
				Pig struck = EntityTypes.PIG.create(level, EntitySpawnReason.COMMAND);
				dress(level, player, struck, fourth);
				LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.COMMAND);
				struck.thunderHit(level, bolt);
				var piglins = level.getEntitiesOfClass(ZombifiedPiglin.class, new AABB(fourth).inflate(2));
				check(piglins.size() == 1 && !Companions.hasOwner(piglins.getFirst()), "lightning made " + piglins.size() + " piglins, or one that is somebody's");
				int left = level.getEntitiesOfClass(ItemEntity.class, new AABB(fourth).inflate(3), item -> item.getItem().is(Items.IRON_HORSE_ARMOR)).size();
				check(left == 1, "a pig struck by lightning left " + left + " pieces of armour, not one");
				piglins.forEach(Mob::discard);
			});
			// One there is no paint for here is its own mod's to draw: a dragon's saddle is laid on the same way.
			Identifier own = Identifier.withDefaultNamespace("textures/entity/strider/strider.png");
			Strider strider = world.getServer().computeOnServer(server -> {
				Strider made = EntityTypes.STRIDER.create(server.overworld(), EntitySpawnReason.COMMAND);
				made.snapTo(world.getConnection().getServerPlayer().position().add(0, 2, 5));
				made.setNoAi(true);
				server.overworld().addFreshEntity(made);
				PandoricalApi.entityOverlays().set(made, own);
				return made;
			});
			context.waitFor(client -> own.equals(EntityOverlayStore.get(strider.getId())));
			world.getServer().runOnServer(server -> {
				strider.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.IRON_HORSE_ARMOR));
				CompanionArmor.show(strider);
			});
			context.waitTicks(10);
			check(context.computeOnClient(client -> own.equals(EntityOverlayStore.get(strider.getId()))), "putting armour on wiped what another mod draws on it");
		}
		System.out.println("[better-companions test] PASSED ArmourComesBack");
	}

	private static Wolf tamed(ServerLevel level, ServerPlayer player, BlockPos at) {
		Wolf wolf = EntityTypes.WOLF.create(level, EntitySpawnReason.COMMAND);
		wolf.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		wolf.tame(player);
		check(Companions.isOwnedBy(wolf, player), "the dog is not the player's");
		return wolf;
	}

	private static void dress(ServerLevel level, ServerPlayer player, Mob mob, BlockPos at) {
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		level.addFreshEntity(mob);
		Companions.tame(mob, player);
		CompanionArmor.equip(level, player, mob, new ItemStack(Items.IRON_HORSE_ARMOR));
		check(CompanionArmor.worn(mob).is(Items.IRON_HORSE_ARMOR), mob.getType() + " would not wear the armour");
	}

	/** Of nobody's doing, as in a fall. */
	private static void dies(ServerLevel level, Wolf wolf, BlockPos at, String which) {
		wolf.hurtServer(level, level.damageSources().fall(), 1000F);
		check(wolf.isDeadOrDying(), "the dog did not die");
		int left = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(3), item -> item.getItem().is(Items.IRON_HORSE_ARMOR)).size();
		check(left == 1, which + " left " + left + " pieces behind when a fall killed the dog, not one");
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
