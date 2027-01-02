package justfatlard.better_companions.gametest;

import com.mojang.authlib.GameProfile;
import justfatlard.better_companions.CompanionGoals;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.talent.Rooting;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * What each of the five kinds does by itself, in a walled yard of its own: a pig turns something up
 * once, however many pigs, and none that waits; a fox brings what its owner hunted and leaves alone
 * what is anybody else's; a goat rams what is after its owner, and no villager, cow or owner; a frog
 * goes after a slime too far off for a frog to see; a parrot calls one creeper once.
 */
public final class TalentsAtWork implements FabricClientGameTest {
	private static final int HALF = 15;

	private record Blow(UUID by, EntityType<?> on) {}

	private static final List<Blow> RAMS = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hurt, source, dealt, taken, blocked) -> {
			if (source.is(DamageTypes.MOB_ATTACK_NO_AGGRO) && source.getEntity() != null) RAMS.add(new Blow(source.getEntity().getUUID(), hurt.getType()));
		});
		Smoke.run(context, "better-companions-justfatlard", session -> {
			session.onServer(server -> {
				server.setDifficulty(Difficulty.NORMAL, true);
				session.player().setGameMode(GameType.SURVIVAL);
			});
			BlockPos near = ask(session, server -> session.player().blockPosition());
			pig(session, near.offset(0, 30, 0));
			fox(session, near.offset(40, 30, 0));
			goat(session, near.offset(0, 30, 40));
			frog(session, near.offset(40, 30, 40));
			parrot(context, session, near.offset(-40, 30, 0));
		});
		System.out.println("[better-companions test] PASSED TalentsAtWork");
	}

	private static void pig(Smoke.Session session, BlockPos yard) {
		Mob[] pigs = new Mob[2];
		yard(session, yard, Blocks.DIRT);
		session.onServer(server -> {
			Rooting.useScent(true);
			for (int i = 0; i < 2; i++) {
				pigs[i] = companion(session, server.overworld(), EntityTypes.PIG, yard.offset(4 + 3 * i, 0, 0));
				Companions.toggleSitting(pigs[i]);
			}
		});
		session.waitTicks(120);
		check(ask(session, server -> lying(server, yard).isEmpty()), "a pig told to wait sniffed something out");
		session.onServer(server -> {
			for (Mob pig : pigs) Companions.toggleSitting(pig);
		});
		int took = until(session, 400, server -> !lying(server, yard).isEmpty());
		check(took >= 0, "two pigs on fresh dirt sniffed out nothing");
		session.waitTicks(200);
		int finds = ask(session, server -> finds(session, server, yard));
		check(finds == 1, "two pigs on one patch of ground sniffed out " + finds + " things");

		// Rested, on the same ground: nothing. Rested, with the ground new to them: one more.
		session.onServer(server -> later(server, 20 * 60 * 9));
		session.waitTicks(150);
		finds = ask(session, server -> finds(session, server, yard));
		check(finds == 1, "a pig went over the same ground twice: " + finds + " finds");
		BlockPos fresh = yard.offset(0, 0, -70);
		yard(session, fresh, Blocks.GRASS_BLOCK);
		session.onServer(server -> {
			for (int i = 0; i < 2; i++) pigs[i].snapTo(fresh.getX() + 4.5 + 3 * i, fresh.getY(), fresh.getZ() + 0.5);
		});
		took = until(session, 400, server -> !lying(server, fresh).isEmpty());
		check(took >= 0, "rested and on new ground, a pig sniffed out nothing");

		// New ground again, and neither rested.
		BlockPos soon = yard.offset(0, 0, -140);
		yard(session, soon, Blocks.GRASS_BLOCK);
		session.onServer(server -> {
			for (int i = 0; i < 2; i++) pigs[i].snapTo(soon.getX() + 4.5 + 3 * i, soon.getY(), soon.getZ() + 0.5);
		});
		session.waitTicks(200);
		check(ask(session, server -> lying(server, soon).isEmpty()), "a pig that had just found something found more without a rest");
		session.onServer(server -> {
			for (int x = -HALF; x <= HALF; x++) for (int z = -HALF; z <= HALF; z++) {
				check(server.overworld().getBlockState(yard.offset(x, -1, z)).is(Blocks.DIRT), "the pigs changed the ground at " + x + " " + z);
			}
			Rooting.useScent(false);
			for (Mob pig : pigs) pig.discard();
		});
		System.out.println("[better-companions test] a pig found " + ask(session, server -> lying(server, fresh).getFirst().getItem().toString()));
	}

	private static void fox(Smoke.Session session, BlockPos yard) {
		Mob[] fox = new Mob[1];
		ItemEntity[] others = new ItemEntity[4];
		yard(session, yard, Blocks.STONE);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			fox[0] = companion(session, level, EntityTypes.FOX, yard.offset(3, 0, 0));
			// Beside the way it will go: a thing that is nobody's. Later a dead player's, what a hopper is waiting for, and somebody else's throw, landing where and when a sheep falls.
			others[1] = lay(level, yard.offset(9, 0, -2), Items.BRICK);
		});
		session.waitTicks(60);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			FakePlayer fallen = FakePlayer.get(level, new GameProfile(UUID.randomUUID(), "Fallen"));
			BlockPos grave = yard.offset(9, 0, 11);
			fallen.snapTo(grave.getX() + 0.5, grave.getY(), grave.getZ() + 0.5);
			kill(session, level, EntityTypes.COW, grave.east(2));
			ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(fallen, level.damageSources().generic());
			others[2] = lay(level, grave, Items.DIAMOND);
			level.setBlockAndUpdate(yard.offset(11, 0, -11), Blocks.HOPPER.defaultBlockState());
			kill(session, level, EntityTypes.RABBIT, yard.offset(9, 0, -11));
			others[3] = lay(level, yard.offset(9, 0, -11), Items.FLINT);
			others[0] = lay(level, yard.offset(12, 0, 2), Items.EMERALD);
			others[0].setThrower(companion(null, level, EntityTypes.COW, yard.offset(-12, 0, -12)));
			kill(session, level, EntityTypes.SHEEP, yard.offset(12, 0, 0));
			// It lay there first, on land that stood still, so by its own age it fell with the sheep.
			rejuvenate(others[1]);
		});
		int took = until(session, 900, server -> wool(session) == 1 && held(session, Items.MUTTON) >= 1);
		check(took >= 0, "the fox did not bring a sheep's wool and mutton: " + ask(session, server -> wool(session) + " and "
			+ held(session, Items.MUTTON) + ", its mouth " + fox[0].getItemBySlot(EquipmentSlot.MAINHAND) + ", lying " + lying(server, yard)));
		session.waitTicks(300);
		session.onServer(server -> {
			String[] whose = {"somebody else threw", "was nobody's", "a dead player dropped", "lay beside a hopper"};
			for (int i = 0; i < others.length; i++) {
				check(others[i].isAlive() && held(session, others[i].getItem().getItem()) == 0, "the fox took what " + whose[i]);
			}
			check(fox[0].getItemBySlot(EquipmentSlot.MAINHAND).isEmpty(), "the fox holds " + fox[0].getItemBySlot(EquipmentSlot.MAINHAND));
			ItemEntity gift = lay(server.overworld(), fox[0].blockPosition(), Items.STICK);
			gift.setThrower(session.player());
		});
		took = until(session, 1200, server -> fox[0].getItemBySlot(EquipmentSlot.MAINHAND).is(Items.STICK));
		check(took >= 0, "a fox would not take what its owner threw it");
		session.waitTicks(100);
		session.onServer(server -> {
			check(fox[0].getItemBySlot(EquipmentSlot.MAINHAND).is(Items.STICK), "the fox gave back what it was thrown to keep");
			fox[0].discard();
		});
	}

	private static void goat(Smoke.Session session, BlockPos yard) {
		Mob[] mobs = new Mob[3];
		yard(session, yard, Blocks.STONE);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			mobs[0] = companion(session, level, EntityTypes.GOAT, yard.offset(5, 0, 0));
			spawn(level, EntityTypes.VILLAGER, yard.offset(5, 0, 6));
			spawn(level, EntityTypes.COW, yard.offset(-2, 0, 2));
			spawn(level, EntityTypes.COW, yard.offset(5, 0, -6));
			RAMS.clear();
		});
		// Spoiling for it the whole time, and with nothing it may ram.
		for (int i = 0; i < 20; i++) {
			session.onServer(server -> ((Goat) mobs[0]).getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS));
			session.waitTicks(20);
		}
		check(ask(session, server -> RAMS.isEmpty()), "a companion goat rammed " + RAMS);
		session.onServer(server -> {
			mobs[1] = spawn(server.overworld(), EntityTypes.GOAT, yard.offset(5, 0, 0));
		});
		boolean wild = false;
		for (int i = 0; i < 60 && !wild; i++) {
			session.onServer(server -> ((Goat) mobs[1]).getBrain().eraseMemory(MemoryModuleType.RAM_COOLDOWN_TICKS));
			session.waitTicks(20);
			wild = ask(session, server -> RAMS.stream().anyMatch(blow -> blow.by.equals(mobs[1].getUUID())));
		}
		check(wild, "a wild goat in the same yard rammed nothing either, so that tells nothing");
		session.onServer(server -> {
			mobs[1].discard();
			RAMS.clear();
			mobs[2] = spawn(server.overworld(), EntityTypes.ZOMBIE, yard.offset(-10, 0, -8));
			mobs[2].setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			mobs[2].getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
			mobs[2].setHealth(400);
			session.player().setHealth(20);
			mobs[2].setTarget(session.player());
		});
		double ahead = aimsAhead(session, mobs, yard);
		check(ahead > 0.25, "the goat charged at where a walking zombie was, " + ahead + " blocks ahead of it");
		int took = until(session, 900, server -> {
			stillStanding(session, mobs);
			// Called away a step short of it, as anything more pressing may: the charge runs on, and its blow has to count all the same.
			if (((Goat) mobs[0]).getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET) && mobs[0].distanceTo(mobs[2]) < 2.5)
				for (var goal : mobs[0].getGoalSelector().getAvailableGoals())
					if (goal.isRunning() && goal.getGoal() instanceof justfatlard.better_companions.talent.Ramming) goal.stop();
			return RAMS.contains(new Blow(mobs[0].getUUID(), EntityTypes.ZOMBIE));
		});
		check(took >= 0, "a zombie came for its owner, and the goat never rammed it");
		int landed = ask(session, server -> {
			RAMS.clear();
			return server.getTickCount();
		});
		int again = until(session, 1200, server -> {
			stillStanding(session, mobs);
			return !RAMS.isEmpty();
		});
		int apart = ask(session, server -> server.getTickCount()) - landed;
		check(again >= 0, "the goat rammed the zombie once and never again");
		check(apart >= 280, "the goat rammed the zombie again " + apart + " ticks after a ram that landed");
		check(triesAgain(session, mobs, yard), "the goat missed, and was not at it again within ten seconds");
		session.onServer(server -> {
			check(RAMS.stream().allMatch(blow -> blow.on == EntityTypes.ZOMBIE), "the goat hit others on its way: " + RAMS);
			clear(server, yard);
		});
	}

	/** How far before a walking zombie, the way it is going, the goat's charge at it is aimed. It is sent back to walk up again until there is one to judge by. */
	private static double aimsAhead(Smoke.Session session, Mob[] mobs, BlockPos yard) {
		java.util.ArrayDeque<net.minecraft.world.phys.Vec3> walked = new java.util.ArrayDeque<>();
		net.minecraft.world.phys.Vec3[] was = {null};
		List<String> charges = new ArrayList<>();
		for (int i = 0; i < 1200; i++) {
			Double ahead = ask(session, server -> {
				stillStanding(session, mobs);
				var now = mobs[2].position();
				// As long as the goat has its head down, watching it walk.
				walked.addLast(now);
				if (walked.size() > 15) walked.removeFirst();
				var way = now.subtract(walked.getFirst()).horizontal();
				var aim = ((Goat) mobs[0]).getBrain().getMemory(MemoryModuleType.RAM_TARGET).orElse(null);
				boolean fresh = aim != null && was[0] == null;
				boolean over = aim == null && was[0] != null;
				was[0] = aim;
				if (fresh) {
					double off = aim.subtract(now).dot(way.normalize());
					charges.add(String.format(java.util.Locale.ROOT, "%.2f ahead, %.1f off, after a walk of %.2f", off, mobs[0].distanceTo(mobs[2]), way.length()));
					// One that stands there, or was thrown or sent back while the goat had its head down, is no test of this.
					if (walked.size() == 15 && way.length() > 1.2 && way.length() < 4 && mobs[0].distanceTo(mobs[2]) > 4) {
						// What the charges before this one hit is not this one's doing.
						RAMS.clear();
						return off;
					}
				}
				if (over || aim == null && mobs[2].distanceTo(session.player()) < 3) {
					mobs[2].teleportTo(yard.getX() - 9.5, yard.getY(), yard.getZ() - 7.5);
					walked.clear();
					later(server, 400);
				}
				return null;
			});
			if (ahead != null) {
				System.out.println("[better-companions test] the goat's charges: " + charges);
				return ahead;
			}
			session.waitTicks(1);
		}
		throw new AssertionError("no charge of the goat's at a zombie walking up tells where it aims: " + charges);
	}

	/** A charge at where the zombie no longer is. Whether the goat is soon setting about another. */
	private static boolean triesAgain(Smoke.Session session, Mob[] mobs, BlockPos yard) {
		Goat goat = (Goat) mobs[0];
		for (int go = 0; go < 6; go++) {
			session.onServer(server -> {
				later(server, 400);
				RAMS.clear();
			});
			boolean charging = false;
			for (int i = 0; i < 600 && !charging; i++) {
				charging = ask(session, server -> {
					stillStanding(session, mobs);
					if (!goat.getBrain().hasMemoryValue(MemoryModuleType.RAM_TARGET)) return false;
					int side = goat.getX() > yard.getX() ? -12 : 12;
					mobs[2].teleportTo(yard.getX() + side + 0.5, yard.getY(), yard.getZ() + (goat.getZ() > yard.getZ() ? -6 : 6) + 0.5);
					return true;
				});
				if (!charging) session.waitTicks(1);
			}
			check(charging, "the goat never charged again, so it had nothing to miss");
			session.waitTicks(20);
			// While it is at it the goat holds the game's own run-up off, a few ticks at a time.
			int at = until(session, 200, server -> {
				stillStanding(session, mobs);
				return goat.getBrain().getMemory(MemoryModuleType.RAM_COOLDOWN_TICKS).orElse(1000) <= 15;
			});
			if (ask(session, server -> RAMS.isEmpty()) || at < 0) return at >= 0;
		}
		throw new AssertionError("the goat hit the zombie every time, moved away or not");
	}

	/** A zombie made to last would be the death of its owner, and of the goat, which are not. */
	private static void stillStanding(Smoke.Session session, Mob[] mobs) {
		session.player().setHealth(20);
		mobs[0].setHealth(mobs[0].getMaxHealth());
		if (mobs[2].getTarget() == null) mobs[2].setTarget(session.player());
	}

	private static void frog(Smoke.Session session, BlockPos yard) {
		Mob[] slimes = new Mob[2];
		yard(session, yard, Blocks.STONE);
		session.onServer(server -> {
			ServerLevel level = server.overworld();
			companion(session, level, EntityTypes.FROG, yard.offset(1, 0, 0));
			for (int i = 0; i < 2; i++) {
				Slime slime = EntityTypes.SLIME.create(level, EntitySpawnReason.COMMAND);
				slime.setSize(1, true);
				slime.setNoAi(true);
				put(level, slime, yard.offset(i == 0 ? 13 : 1, 0, i == 0 ? 0 : 12));
				slimes[i] = slime;
			}
			slimes[1].setCustomName(Component.literal("Gloop"));
		});
		int took = until(session, 600, server -> !slimes[0].isAlive());
		check(took >= 0, "a companion frog left a small slime twelve blocks off alone");
		session.waitTicks(20);
		session.onServer(server -> {
			check(lying(server, yard).stream().anyMatch(item -> item.getItem().is(Items.SLIME_BALL)), "the frog left no slimeball");
			check(slimes[1].isAlive(), "the frog went for somebody's named slime");
			clear(server, yard);
		});
	}

	private static void parrot(ClientGameTestContext context, Smoke.Session session, BlockPos yard) {
		Mob[] bird = new Mob[1];
		yard(session, yard, Blocks.STONE);
		session.onServer(server -> {
			bird[0] = companion(session, server.overworld(), EntityTypes.PARROT, yard.offset(2, 0, 2));
			Companions.toggleSitting(bird[0]);
			creeper(session, server.overworld(), yard.offset(0, 0, -10));
		});
		session.waitTicks(40);
		String said = overlay(context);
		check(!said.contains("creeper"), "a parrot told to wait called: " + said);
		session.onServer(server -> Companions.toggleSitting(bird[0]));
		session.waitTicks(30);
		said = overlay(context);
		check(said.contains("creeper behind you"), "with a creeper behind its owner the parrot said: " + said);

		// Called once; another, to the left, is called too, once the bird has its breath back.
		session.waitTicks(70);
		for (int i = 0; i < 5; i++) {
			said = overlay(context);
			check(!said.contains("creeper"), "the same creeper was called twice: " + said);
			session.waitTicks(20);
		}
		session.onServer(server -> {
			bird[0].discard();
			session.player().setShoulderParrotLeft(Optional.of(Parrot.Variant.BLUE));
			creeper(session, server.overworld(), yard.offset(10, 0, 0));
		});
		session.waitTicks(30);
		said = overlay(context);
		check(said.contains("creeper on your left"), "with a creeper to the left, the parrot on a shoulder said: " + said);
		session.onServer(server -> {
			session.player().setShoulderParrotLeft(Optional.empty());
			clear(server, yard);
		});
	}

	private static void creeper(Smoke.Session session, ServerLevel level, BlockPos at) {
		Creeper creeper = EntityTypes.CREEPER.create(level, EntitySpawnReason.COMMAND);
		creeper.setNoAi(true);
		put(level, creeper, at);
		creeper.setTarget(session.player());
	}

	/** Lays a yard, puts the player in it and waits for its land to run: what is set on land still coming is put away and loaded again, and is another entity after. */
	private static void yard(Smoke.Session session, BlockPos centre, Block floor) {
		session.onServer(server -> yard(session, server, centre, floor));
		int ran = until(session, 400, server -> BlockPos.betweenClosedStream(centre.offset(-HALF - 1, 0, -HALF - 1), centre.offset(HALF + 1, 0, HALF + 1))
			.allMatch(server.overworld()::isPositionEntityTicking));
		check(ran >= 0, "the land under the yard at " + centre + " never ran");
	}

	/** A floor walled four high in the sky, its owner in the middle looking south. */
	private static void yard(Smoke.Session session, MinecraftServer server, BlockPos centre, Block floor) {
		ServerLevel level = server.overworld();
		for (int x = -HALF - 1; x <= HALF + 1; x++) for (int z = -HALF - 1; z <= HALF + 1; z++) {
			boolean edge = Math.abs(x) > HALF || Math.abs(z) > HALF;
			level.setBlock(centre.offset(x, -2, z), Blocks.STONE.defaultBlockState(), 2);
			level.setBlock(centre.offset(x, -1, z), floor.defaultBlockState(), 2);
			for (int y = 0; y < 5; y++) level.setBlock(centre.offset(x, y, z), (edge ? Blocks.GLASS : Blocks.AIR).defaultBlockState(), 2);
		}
		session.player().teleportTo(level, centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5, java.util.Set.of(), 0F, 0F, true);
		session.player().getInventory().clearContent();
	}

	private static void later(MinecraftServer server, long ticks) {
		var clock = (net.minecraft.world.level.storage.ServerLevelData) server.overworld().getLevelData();
		clock.setGameTime(server.overworld().getGameTime() + ticks);
	}

	private static Mob companion(Smoke.Session session, ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = spawn(level, type, at);
		if (session == null) return mob;
		Companions.tame(mob, session.player());
		if (CompanionGoals.shouldInstall(mob)) CompanionGoals.install(mob);
		return mob;
	}

	private static Mob spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = type.create(level, EntitySpawnReason.COMMAND);
		put(level, mob, at);
		return mob;
	}

	private static void put(ServerLevel level, Entity entity, BlockPos at) {
		entity.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0F, 0F);
		level.addFreshEntity(entity);
	}

	private static void kill(Smoke.Session session, ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
		Mob mob = spawn(level, type, at);
		mob.hurtServer(level, level.damageSources().playerAttack(session.player()), 1000);
		check(!mob.isAlive(), "a " + type + " survived");
	}

	private static ItemEntity lay(ServerLevel level, BlockPos at, Item item) {
		ItemEntity laid = new ItemEntity(level, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, new ItemStack(item), 0, 0, 0);
		level.addFreshEntity(laid);
		return laid;
	}

	private static void rejuvenate(ItemEntity item) {
		try {
			var age = ItemEntity.class.getDeclaredField("age");
			age.setAccessible(true);
			age.setInt(item, 0);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static List<ItemEntity> lying(MinecraftServer server, BlockPos yard) {
		return server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(yard).inflate(HALF + 1, 4, HALF + 1));
	}

	private static int finds(Smoke.Session session, MinecraftServer server, BlockPos yard) {
		int found = lying(server, yard).stream().mapToInt(item -> item.getItem().getCount()).sum();
		for (ItemStack stack : session.player().getInventory()) found += stack.getCount();
		return found;
	}

	private static void clear(MinecraftServer server, BlockPos yard) {
		for (Entity there : server.overworld().getEntitiesOfClass(Entity.class, new AABB(yard).inflate(HALF + 1, 5, HALF + 1))) {
			if (!(there instanceof ServerPlayer)) there.discard();
		}
	}

	private static int held(Smoke.Session session, Item item) {
		return session.player().getInventory().countItem(item);
	}

	private static int wool(Smoke.Session session) {
		int count = 0;
		for (ItemStack stack : session.player().getInventory()) if (stack.is(net.minecraft.tags.ItemTags.WOOL)) count += stack.getCount();
		return count;
	}

	private static String overlay(ClientGameTestContext context) {
		return context.computeOnClient(client -> {
			try {
				var hud = client.gui.hud;
				var left = hud.getClass().getDeclaredField("overlayMessageTime");
				var words = hud.getClass().getDeclaredField("overlayMessageString");
				left.setAccessible(true);
				words.setAccessible(true);
				return left.getInt(hud) > 0 && words.get(hud) instanceof Component said ? said.getString() : "";
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static <T> T ask(Smoke.Session session, Function<MinecraftServer, T> question) {
		AtomicReference<T> answer = new AtomicReference<>();
		session.onServer(server -> answer.set(question.apply(server)));
		return answer.get();
	}

	private static int until(Smoke.Session session, int most, Function<MinecraftServer, Boolean> done) {
		for (int waited = 0; waited <= most; waited += 10) {
			if (ask(session, done)) return waited;
			session.waitTicks(10);
		}
		return -1;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
