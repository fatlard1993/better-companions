package justfatlard.better_companions.talent;

import justfatlard.better_companions.Main;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** A pig snuffles at the ground now and then, and turns something up. The ground is none the worse. */
public final class Rooting extends TalentGoal {
	static final ResourceKey<LootTable> FINDS = table("talent/pig");
	private static final ResourceKey<LootTable> MINIATURE = table("talent/pig_miniature");

	private static final int DIGS_FOR = 50;
	private static final int REST = 20 * 60 * 8;
	/** Asked once a second, so the pig is a minute or so past rested before it catches a scent. */
	private static final int ONE_IN = 60;
	private static int oneIn = ONE_IN;
	/** One patch of ground holds one thing: standing still with a pig turns up nothing more. */
	private static final double NEW_GROUND = 48.0;

	private static final Map<UUID, GlobalPos> LAST = new HashMap<>();

	private final Pig pig;

	Rooting(Pig pig) {
		super(pig, DIGS_FOR + 1);
		this.pig = pig;
	}

	/** For the tests: how long a pig takes to catch a scent. */
	public static void useScent(boolean keen) {
		oneIn = keen ? 1 : ONE_IN;
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
		if (!FabricLoader.getInstance().isModLoaded("minicraft-justfatlard")) return;
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			if (key.equals(FINDS) && source.isBuiltin()) {
				table.withPool(LootPool.lootPool().add(NestedLootTable.lootTableReference(
					registries.lookupOrThrow(Registries.LOOT_TABLE).getOrThrow(MINIATURE))));
			}
		});
	}

	private static ResourceKey<LootTable> table(String path) {
		return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(Main.MOD_ID, path));
	}

	@Override
	boolean begin(ServerLevel level, ServerPlayer owner) {
		if (!pig.onGround() || pig.getTarget() != null || !ground(level).is(BlockTags.SNIFFER_DIGGABLE_BLOCK)) return false;
		GlobalPos last = LAST.get(owner.getUUID());
		if (last != null && last.dimension() == level.dimension() && last.pos().closerThan(pig.blockPosition(), NEW_GROUND)) return false;
		if (pig.getRandom().nextInt(oneIn) != 0) return false;
		// Claimed on setting about it, or a second pig starts on the same find.
		Talents.rest(owner, EntityTypes.PIG, REST);
		LAST.put(owner.getUUID(), GlobalPos.of(level.dimension(), pig.blockPosition()));
		return true;
	}

	private BlockState ground(ServerLevel level) {
		return level.getBlockState(pig.getOnPos());
	}

	@Override
	boolean work(ServerLevel level, int ticks) {
		BlockPos below = pig.getOnPos();
		pig.getLookControl().setLookAt(pig.getX() + pig.getForward().x, below.getY(), pig.getZ() + pig.getForward().z);
		if (ticks % 5 == 0) {
			BlockState ground = ground(level);
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
				pig.getX() + pig.getForward().x * 0.6, pig.getY() + 0.1, pig.getZ() + pig.getForward().z * 0.6, 6, 0.15, 0.05, 0.15, 0.05);
			pig.playSound(ticks % 20 == 0 ? SoundEvents.FOX_SNIFF : SoundEvents.BRUSH_GRAVEL, 0.5F, 0.8F);
		}
		if (ticks < DIGS_FOR) return true;

		pig.dropFromGiftLootTable(level, FINDS, (in, stack) -> {
			owner.sendOverlayMessage(Component.translatable("message.better-companions-justfatlard.talent.pig",
				Talents.nameOf(pig), stack.getHoverName()));
			pig.spawnAtLocation(in, stack);
		});
		return false;
	}
}
