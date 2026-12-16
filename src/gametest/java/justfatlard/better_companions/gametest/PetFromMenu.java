package justfatlard.better_companions.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * A saddled horse cannot be petted with a click, which rides it, and the pet key comes unbound: the
 * Companions menu's Pet button is the way to it, and pressing it pets the horse without mounting it.
 */
public final class PetFromMenu implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			context.waitTicks(10);

			// What the server offers, as the menu sends it: each of a menu's buttons named "Menu: Label".
			String command = justfatlard.pandorical.actions.ActionMenuRegistry.INSTANCE.commandButtons().stream()
				.filter(button -> button.label().equals("Companions: Pet")).map(button -> button.command()).findFirst()
				.orElseThrow(() -> new AssertionError("the Companions menu has no Pet button: "
					+ justfatlard.pandorical.actions.ActionMenuRegistry.INSTANCE.commandButtons().stream().map(button -> button.label()).toList()));

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				BlockPos here = player.blockPosition();
				player.snapTo(here.getX() + 0.5, here.getY(), here.getZ() + 0.5, -90, 0);
				Horse horse = EntityTypes.HORSE.create(s.overworld(), EntitySpawnReason.COMMAND);
				horse.snapTo(here.getX() + 2.5, here.getY(), here.getZ() + 0.5, 90, 0);
				horse.setNoAi(true);
				horse.setTamed(true);
				horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
				s.overworld().addFreshEntity(horse);
			});
			context.waitTicks(5);

			int petted = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				AtomicInteger result = new AtomicInteger();
				s.getCommands().performPrefixedCommand(player.createCommandSourceStack()
					.withCallback((success, value) -> result.set(success ? value : 0)), command);
				if (player.isPassenger()) throw new AssertionError("the Pet button put the player on the horse");
				return result.get();
			});
			if (petted != 1) throw new AssertionError("the Pet button's command (" + command + ") petted nothing beside a saddled horse");
		}
		System.out.println("[better-companions test] PASSED PetFromMenu");
	}
}
