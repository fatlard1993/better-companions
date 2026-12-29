package justfatlard.better_companions.gametest;

import justfatlard.better_companions.CompanionArmor;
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
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

/**
 * A companion's armour is left behind when it dies, whatever killed it, and that goes for armour
 * put on by an earlier build too, which had it drop only for a player's own kill.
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
