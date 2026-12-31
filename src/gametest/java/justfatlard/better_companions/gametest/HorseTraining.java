package justfatlard.better_companions.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import justfatlard.better_companions.Petting;
import justfatlard.better_companions.Training;
import justfatlard.better_companions.Training.Skill;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.TypedEntityData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PoweredRailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A horse trained by being ridden, with the rider's own keys: what each kind of riding teaches and
 * what it does not, where it stops, and what the horse keeps through a foal, a save, an egg and a
 * portal. Every check is reported, not only the first to fail.
 */
public final class HorseTraining implements FabricClientGameTest {
	private static final double SPEED_CAP = 0.3375F;
	private static final double JUMP_CAP = 1.0F;
	private static final double HEALTH_CAP = 30;
	private static final double ONE_FENCE = 0.6 / 1000;
	/** What a stride of eight blocks is worth in health. */
	private static final double ONE_STRIDE = 15.0 * 8 / 120_000;

	private final List<String> failures = new ArrayList<>();

	private ClientGameTestContext context;
	private TestServerContext server;
	private TestServerConnection connection;
	private BlockPos origin;
	private UUID lastRidden;

	private record Learned(double speed, double jump, double health) {
		Learned since(Learned before) {
			return new Learned(speed - before.speed, jump - before.jump, health - before.health);
		}

		boolean nothing() {
			return speed == 0 && jump == 0 && health == 0;
		}
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		this.context = context;
		failures.clear();
		TestWorldSave save;
		UUID kept;
		double[] before;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			enter(world);
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamemode survival @a");
			server.runCommand("time set day");
			origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());

			Learned galloped = section("gallop", this::gallop);
			section("distance", () -> distance(galloped));
			section("jump", this::jump);
			section("rail", this::rail);
			section("bank", this::bank);
			section("on the spot", this::onTheSpot);
			section("tight circle", this::tightCircle);
			section("pen", this::pen);
			section("water", this::water);
			section("minecart", this::minecart);
			section("unridden", this::unridden);
			section("cap", this::cap);
			section("above the cap", this::aboveTheCap);
			section("foal", this::foal);
			section("words", this::words);

			kept = trainedHorse(lane(15));
			before = server.computeOnServer(s -> values(horse(s, kept)));
			section("egg", () -> egg(kept));
			save = world.getWorldSave();
		}
		context.waitTicks(20);
		try (TestSingleplayerContext world = save.open()) {
			enter(world);
			section("save and load", () -> {
				server.waitFor(s -> horse(s, kept) != null);
				same("a save and load", before, server.computeOnServer(s -> values(horse(s, kept))));
				return null;
			});
			section("portal", () -> portal(kept, before));
		}
		context.waitTicks(10);
		if (!failures.isEmpty()) {
			throw new AssertionError("horse training: " + String.join("; ", failures));
		}
		System.out.println("[better-companions test] PASSED HorseTraining");
	}

	private void enter(TestSingleplayerContext world) {
		server = world.getServer();
		connection = world.getConnection();
		connection.waitForChunksRender();
		server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
		context.waitTicks(20);
	}

	private interface Section<T> {
		T run();
	}

	private <T> T section(String name, Section<T> body) {
		try {
			return body.run();
		} catch (RuntimeException | AssertionError broken) {
			broken.printStackTrace();
			failures.add(name + ": " + broken);
			return null;
		} finally {
			letGo();
		}
	}

	private void check(boolean holds, String otherwise) {
		if (holds) return;
		System.out.println("[better-companions test] FAILED " + otherwise);
		failures.add(otherwise);
	}

	// What teaches.

	private Learned gallop() {
		UUID id = saddleUp(lane(0), 0.225, 0.7, 20);
		int took = rideTo(id, lane(0), 160, 2000);
		Learned learned = learned(id);
		System.out.printf("[better-companions test] 160 blocks at a gallop in %d ticks: %s%n", took, learned);
		check(learned.speed > 0, "a long gallop did not make the horse faster");
		check(learned.jump == 0, "a gallop raised the jump");
		return learned;
	}

	/** The same ground in short dashes: as many miles, and never a long gallop. */
	private Learned distance(Learned galloped) {
		BlockPos start = lane(1);
		UUID id = saddleUp(start, 0.225, 0.7, 20);
		for (int dash = 0; dash < 60 && gone(id, start) < 160; dash++) {
			context.getInput().holdKeyFor(options -> options.keyUp, 30);
			context.waitTicks(25);
		}
		check(gone(id, start) >= 160, "the dashes never got there");
		Learned learned = learned(id);
		System.out.println("[better-companions test] 160 blocks in dashes: " + learned);
		check(learned.health > 0, "miles did not make the horse hardier");
		check(learned.speed == 0, "miles without a long gallop made the horse faster");
		check(learned.jump == 0, "miles raised the jump");
		check(galloped != null && Math.abs(galloped.health - learned.health) < 2.5 * ONE_STRIDE,
			"a gallop is worth something to health beyond its miles: " + galloped + " against " + learned);
		return learned;
	}

	/** Over ground already ridden, so the fence is the only thing new. */
	private Learned jump() {
		Learned learned = overObstacle(lane(2), 0.225, 0.7, 6.5, at -> fenceAcross(at, Blocks.OAK_FENCE));
		check(Math.abs(learned.jump - ONE_FENCE) < 1e-9, "clearing a fence was not worth one fence: " + learned);
		check(learned.speed == 0, "clearing a fence made the horse faster");
		check(learned.health == 0, "clearing a fence made the horse hardier");
		Learned again = leap(lastRidden, lane(2), 6.5);
		check(again.nothing(), "the same fence taught twice: " + again);
		return learned;
	}

	/** The poorest horse there is: it cannot clear even a slab without touching down on it. */
	private Learned rail() {
		Learned learned = overObstacle(lane(3), 0.1125, 0.4, 7.8, at -> fenceAcross(at, Blocks.STONE_SLAB));
		check(Math.abs(learned.jump - ONE_FENCE / 2) < 1e-9, "the poorest horse getting over a slab was not worth half a fence: " + learned);
		return learned;
	}

	/** Up on to it with a jump, along the top, and off the far end. */
	private Learned bank() {
		BlockPos start = lane(4);
		overObstacle(start, 0.225, 0.7, 6.5, at -> fill(at, 0, 0, -8, 14, 0, 8, Blocks.DIRT));
		rideTo(lastRidden, start, 32, 300);
		Learned learned = learned(lastRidden);
		check(learned.jump == 0, "climbing a bank counted as a fence");
		return learned;
	}

	private Learned overObstacle(BlockPos start, double speed, double jump, double leapFrom, Consumer<BlockPos> build) {
		UUID id = saddleUp(start, speed, jump, 20);
		rideTo(id, start, 34, 600);
		server.runOnServer(s -> build.accept(start.east(10)));
		return leap(id, start, leapFrom);
	}

	private Learned leap(UUID id, BlockPos start, double leapFrom) {
		putBack(id, start);
		Learned before = learned(id);

		// Ten ticks' charge is a full jump, and any longer is a weaker one.
		context.getInput().holdKey(options -> options.keyUp);
		waitFor(id, horse -> horse.getX() > start.getX() + leapFrom
			- 9 * 2.158 * horse.getAttributeValue(Attributes.MOVEMENT_SPEED), 100);
		context.getInput().holdKey(options -> options.keyJump);
		waitFor(id, horse -> horse.getX() > start.getX() + leapFrom, 100);
		context.getInput().releaseKey(options -> options.keyJump);
		waitFor(id, horse -> horse.getX() > start.getX() + 13 && horse.onGround(), 100);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(10);
		check(gone(id, start) > 13, "the horse never got past " + start.east(10));
		return learned(id).since(before);
	}

	// What does not.

	private Learned onTheSpot() {
		BlockPos start = lane(5);
		UUID id = saddleUp(start, 0.225, 0.7, 20);
		double highest = 0;
		for (int hop = 0; hop < 5; hop++) {
			context.getInput().holdKeyFor(options -> options.keyJump, 12);
			for (int tick = 0; tick < 28; tick++) {
				context.waitTick();
				highest = Math.max(highest, server.computeOnServer(s -> horse(s, id).getY() - start.getY()));
			}
		}
		check(highest > 1.5, "the horse never jumped on the spot");
		check(learned(id).nothing(), "jumping on the spot taught something: " + learned(id));
		return null;
	}

	private Learned tightCircle() {
		UUID id = saddleUp(lane(6), 0.225, 0.7, 20);
		context.getInput().holdKey(options -> options.keyUp);
		context.getInput().holdKey(options -> options.keyLeft);
		context.waitTicks(200);
		check(learned(id).nothing(), "circling on the spot taught something: " + learned(id));
		return null;
	}

	/** Round and round a pen some twenty blocks across: the first laps are ground, the rest are not. */
	private Learned pen() {
		UUID id = saddleUp(lane(7), 0.225, 0.7, 20);
		context.getInput().holdKey(options -> options.keyUp);
		laps(200);
		Learned first = learned(id);
		laps(320);
		Learned rest = learned(id).since(first);
		check(rest.nothing(), "circling in a pen went on teaching: " + rest + " after " + first);
		return null;
	}

	private void laps(int ticks) {
		for (int tick = 0; tick < ticks; tick += 4) {
			context.getInput().holdKeyFor(options -> options.keyLeft, 1);
			context.waitTicks(3);
		}
	}

	/** A stream running downhill, with the rider's hands off the reins. */
	private Learned water() {
		BlockPos start = lane(8).above(8);
		server.runOnServer(s -> {
			for (int step = 0; step < 6; step++) {
				BlockPos from = start.offset(step * 7, -step, 0);
				fill(from, 0, -1, -3, 6, -1, 3, Blocks.STONE);
				fill(from, 0, 0, -3, 6, 3, -3, Blocks.STONE);
				fill(from, 0, 0, 3, 6, 3, 3, Blocks.STONE);
			}
			fill(start, -1, 0, -3, -1, 3, 3, Blocks.STONE);
			fill(start, 0, 0, -2, 0, 0, 2, Blocks.WATER);
		});
		context.waitTicks(260);
		UUID id = saddleUp(start.east(1), 0.225, 0.7, 20);
		waitFor(id, horse -> horse.getX() > start.getX() + 30, 900);
		check(gone(id, start) > 25, "the water never moved the horse: " + gone(id, start));
		check(learned(id).nothing(), "being pushed by water taught something: " + learned(id));
		return null;
	}

	/** Carried in a minecart, with the rider holding forward all the way. */
	private Learned minecart() {
		BlockPos start = lane(9);
		UUID id = saddleUp(start, 0.225, 0.7, 20);
		server.runOnServer(s -> {
			for (int x = 0; x < 80; x++) {
				s.overworld().setBlockAndUpdate(start.offset(x, -1, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
				s.overworld().setBlockAndUpdate(start.offset(x, 0, 0), Blocks.POWERED_RAIL.defaultBlockState()
					.setValue(PoweredRailBlock.SHAPE, RailShape.EAST_WEST).setValue(PoweredRailBlock.POWERED, true));
			}
			AbstractMinecart cart = EntityTypes.MINECART.create(s.overworld(), EntitySpawnReason.COMMAND);
			cart.snapTo(start.getX() + 0.5, start.getY() + 0.1, start.getZ() + 0.5);
			s.overworld().addFreshEntity(cart);
			horse(s, id).startRiding(cart, true, true);
			cart.setDeltaMovement(0.4, 0, 0);
		});
		context.getInput().holdKey(options -> options.keyUp);
		waitFor(id, horse -> horse.getX() > start.getX() + 60, 600);
		check(server.computeOnServer(s -> horse(s, id).isPassenger()
			&& connection.getServerPlayer().getVehicle() == horse(s, id)), "horse and rider did not stay in the minecart");
		check(gone(id, start) > 40, "the minecart never went anywhere: " + gone(id, start));
		check(learned(id).nothing(), "riding in a minecart taught something: " + learned(id));
		return null;
	}

	/** Loose and running, with its owner walking about beside it. */
	private Learned unridden() {
		BlockPos start = lane(10);
		UUID id = saddleUp(start, 0.225, 0.7, 20);
		server.runOnServer(s -> connection.getServerPlayer().stopRiding());
		for (int tick = 0; tick < 1500 && gone(id, start) < 40; tick += 10) {
			server.runOnServer(s -> {
				Horse horse = horse(s, id);
				horse.getNavigation().moveTo(horse.getX() + 12, start.getY(), start.getZ() + 0.5, 1.5);
				connection.getServerPlayer().teleportTo(horse.getX(), start.getY(), start.getZ() + 3.5);
			});
			context.waitTicks(10);
		}
		check(gone(id, start) >= 40, "the loose horse never ran: " + gone(id, start));
		check(learned(id).nothing(), "a horse nobody rode learned something: " + learned(id));
		return null;
	}

	// Where it stops.

	private Learned cap() {
		BlockPos start = lane(11);
		UUID id = saddleUp(start, SPEED_CAP - 1e-5, JUMP_CAP - 1e-5, HEALTH_CAP - 1e-3);
		server.runOnServer(s -> fenceAcross(start.east(20), Blocks.OAK_FENCE));
		leapThenRide(id, start, 20, 130);
		double[] values = server.computeOnServer(s -> values(horse(s, id)));
		check(Math.abs(values[0] - SPEED_CAP) < 1e-9, "speed did not stop at the game's best: " + values[0]);
		check(Math.abs(values[1] - JUMP_CAP) < 1e-9, "jump did not stop at the game's best: " + values[1]);
		check(Math.abs(values[2] - HEALTH_CAP) < 1e-9, "health did not stop at the game's best: " + values[2]);
		return null;
	}

	private Learned aboveTheCap() {
		BlockPos start = lane(12);
		UUID id = saddleUp(start, 0.4, 1.1, 40);
		server.runOnServer(s -> fenceAcross(start.east(20), Blocks.OAK_FENCE));
		leapThenRide(id, start, 20, 130);
		double[] values = server.computeOnServer(s -> values(horse(s, id)));
		check(values[0] == 0.4 && values[1] == 1.1 && values[2] == 40,
			"a horse better than the game's best was changed: " + java.util.Arrays.toString(values));
		check(learned(id).nothing(), "a horse better than the game's best was given training: " + learned(id));
		return null;
	}

	private void leapThenRide(UUID id, BlockPos start, int fence, int blocks) {
		context.getInput().holdKey(options -> options.keyUp);
		waitFor(id, horse -> horse.getX() > start.getX() + fence - 14, 200);
		context.getInput().holdKey(options -> options.keyJump);
		waitFor(id, horse -> horse.getX() > start.getX() + fence - 5, 100);
		context.getInput().releaseKey(options -> options.keyJump);
		waitFor(id, horse -> horse.getX() > start.getX() + blocks, 2000);
		check(gone(id, start) >= blocks, "the horse never got over the fence and away");
	}

	// What it keeps.

	/** The same two parents and the same dice, trained and not. */
	private Learned foal() {
		server.runOnServer(s -> {
			double[] plain = values(foalOf(s, false));
			Horse foal = foalOf(s, true);
			double[] trained = values(foal);
			check(java.util.Arrays.equals(plain, trained), "training passed on to a foal: "
				+ java.util.Arrays.toString(plain) + " against " + java.util.Arrays.toString(trained));
			for (Skill skill : Skill.values()) {
				check(Training.trained(foal, skill) == 0, "a foal was born with " + skill + " training");
			}
		});
		return null;
	}

	private Horse foalOf(MinecraftServer s, boolean trained) {
		Horse one = make(s, lane(13), 0.2, 0.6, 18);
		Horse other = make(s, lane(13), 0.22, 0.65, 20);
		if (trained) {
			for (Horse parent : List.of(one, other)) teach(parent);
			check(one.getAttributeValue(Attributes.MOVEMENT_SPEED) > 0.21, "the parent was never trained");
		}
		one.getRandom().setSeed(7);
		return (Horse) one.getBreedOffspring(s.overworld(), other);
	}

	private void teach(Horse horse) {
		ServerPlayer rider = connection.getServerPlayer();
		Training.learn(horse, rider, Skill.SPEED, 20_000);
		Training.learn(horse, rider, Skill.JUMP, 200);
		Training.learn(horse, rider, Skill.HEALTH, 40_000);
	}

	private UUID trainedHorse(BlockPos at) {
		server.runOnServer(s -> {
			connection.getServerPlayer().stopRiding();
			connection.getServerPlayer().teleportTo(at.getX() + 3.5, at.getY(), at.getZ() + 0.5);
		});
		context.waitTicks(20);
		return server.computeOnServer(s -> {
			Horse horse = make(s, at, 0.2, 0.6, 18);
			horse.setPersistenceRequired();
			teach(horse);
			horse.setHealth(horse.getMaxHealth());
			s.overworld().addFreshEntity(horse);
			return horse.getUUID();
		});
	}

	/** As Magic Egg's ender egg does it: the animal's own save in a spawn egg, and out again. */
	private Learned egg(UUID kept) {
		server.runOnServer(s -> {
			Horse horse = horse(s, kept);
			TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, s.registryAccess());
			horse.saveWithoutId(output);
			CompoundTag tag = output.buildResult();
			for (String key : List.of("UUID", "Pos", "Motion", "Rotation")) tag.remove(key);
			ItemStack egg = new ItemStack(Items.HORSE_SPAWN_EGG);
			egg.set(DataComponents.ENTITY_DATA, TypedEntityData.of(horse.getType(), tag));
			Horse hatched = EntityTypes.HORSE.spawn(s.overworld(), egg, null, horse.blockPosition().north(3),
				EntitySpawnReason.SPAWN_ITEM_USE, false, false);
			same("an ender egg", values(horse), values(hatched));
			hatched.discard();
		});
		return null;
	}

	private Learned portal(UUID kept, double[] before) {
		server.runOnServer(s -> {
			ServerLevel nether = s.getLevel(Level.NETHER);
			for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
				nether.setBlockAndUpdate(new BlockPos(x, 69, z), Blocks.OBSIDIAN.defaultBlockState());
				for (int y = 70; y <= 72; y++) nether.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
			}
			Horse there = (Horse) horse(s, kept).teleport(new TeleportTransition(nether, new Vec3(0.5, 70, 0.5),
				Vec3.ZERO, 0, 0, TeleportTransition.DO_NOTHING));
			same("a portal", before, values(there));
		});
		return null;
	}

	private void same(String through, double[] before, double[] after) {
		check(java.util.Arrays.equals(before, after), "training did not survive " + through + ": "
			+ java.util.Arrays.toString(before) + " became " + java.util.Arrays.toString(after));
	}

	// What it says.

	private Learned words() {
		UUID id = saddleUp(lane(14), 0.225, 0.7, 20);
		server.runOnServer(s -> {
			Horse horse = horse(s, id);
			horse.setCustomName(Component.literal("Biscuit"));
			Training.learn(horse, connection.getServerPlayer(), Skill.JUMP, 49);
		});
		context.waitTicks(3);
		check(!overlay().contains("Biscuit"), "too little to notice was announced: " + overlay());
		server.runOnServer(s -> Training.learn(horse(s, id), connection.getServerPlayer(), Skill.JUMP, 2));
		says("Biscuit clears a little more than before");
		context.takeScreenshot("horse-training-better");
		server.runOnServer(s -> Training.learn(horse(s, id), connection.getServerPlayer(), Skill.SPEED, 80_000));
		says("Biscuit is as fast as a horse can be");
		// From the saddle, with the Pet button's own command.
		server.runOnServer(s -> check(Petting.pet(connection.getServerPlayer()) == 1, "the rider could not pet the horse"));
		says("Biscuit, beside the best: speed 100%, jump 73%, health 66%");
		context.takeScreenshot("horse-training-petted");
		return null;
	}

	private void says(String expected) {
		context.waitTicks(3);
		check(overlay().equals(expected), "the rider was told \"" + overlay() + "\", not \"" + expected + "\"");
	}

	private String overlay() {
		return context.computeOnClient(client -> {
			try {
				var field = net.minecraft.client.gui.Hud.class.getDeclaredField("overlayMessageString");
				field.setAccessible(true);
				Component shown = (Component) field.get(client.gui.hud);
				return shown == null ? "" : shown.getString();
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	// The stable yard.

	private BlockPos lane(int number) {
		return origin.offset(0, 0, 40 + number * 24);
	}

	private Horse make(MinecraftServer s, BlockPos at, double speed, double jump, double health) {
		Horse horse = EntityTypes.HORSE.create(s.overworld(), EntitySpawnReason.COMMAND);
		horse.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, -90, 0);
		horse.setTamed(true);
		horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
		horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(speed);
		horse.getAttribute(Attributes.JUMP_STRENGTH).setBaseValue(jump);
		horse.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
		horse.setHealth((float) health);
		return horse;
	}

	private UUID saddleUp(BlockPos at, double speed, double jump, double health) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.stopRiding();
			player.teleportTo(s.overworld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), -90, 0, true);
		});
		context.waitTicks(20);
		connection.waitForChunksRender();
		UUID id = server.computeOnServer(s -> {
			Horse horse = make(s, at, speed, jump, health);
			horse.setNoAi(true);
			s.overworld().addFreshEntity(horse);
			return horse.getUUID();
		});
		context.waitTicks(5);
		mount(id);
		check(server.computeOnServer(s -> connection.getServerPlayer().getVehicle() == horse(s, id)), "nobody got on");
		lastRidden = id;
		return id;
	}

	private void putBack(UUID id, BlockPos at) {
		server.runOnServer(s -> {
			connection.getServerPlayer().stopRiding();
			// Left to itself for even a moment, it looks about and sets off the way it is looking.
			horse(s, id).setNoAi(true);
			horse(s, id).snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, -90, 0);
			horse(s, id).setDeltaMovement(Vec3.ZERO);
			connection.getServerPlayer().teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		});
		context.waitTicks(10);
		mount(id);
	}

	private void mount(UUID id) {
		server.runOnServer(s -> {
			horse(s, id).setNoAi(false);
			connection.getServerPlayer().startRiding(horse(s, id), true, true);
		});
		context.waitTicks(10);
	}

	private int rideTo(UUID id, BlockPos start, int blocks, int most) {
		context.getInput().holdKey(options -> options.keyUp);
		int took = waitFor(id, horse -> horse.getX() > start.getX() + blocks, most);
		context.getInput().releaseKey(options -> options.keyUp);
		context.waitTicks(15);
		check(gone(id, start) >= blocks, "the horse never got " + blocks + " blocks from " + start + ": " + gone(id, start));
		return took;
	}

	/** A long ride is looked at every few ticks, since a wait of more than one can be hurried; a leap has to be timed to the tick. */
	private int waitFor(UUID id, Predicate<Horse> until, int most) {
		int apart = most >= 600 ? 5 : 1;
		for (int tick = 0; tick < most; tick += apart) {
			if (server.computeOnServer(s -> until.test(horse(s, id)))) return tick;
			context.waitTicks(apart);
		}
		return most;
	}

	private void letGo() {
		context.getInput().releaseKey(options -> options.keyUp);
		context.getInput().releaseKey(options -> options.keyLeft);
		context.getInput().releaseKey(options -> options.keyJump);
		context.waitTicks(5);
	}

	private double gone(UUID id, BlockPos start) {
		return server.computeOnServer(s -> horse(s, id).getX() - start.getX());
	}

	private Learned learned(UUID id) {
		return server.computeOnServer(s -> {
			Horse horse = horse(s, id);
			return new Learned(Training.trained(horse, Skill.SPEED), Training.trained(horse, Skill.JUMP),
				Training.trained(horse, Skill.HEALTH));
		});
	}

	private static Horse horse(MinecraftServer s, UUID id) {
		return (Horse) s.overworld().getEntity(id);
	}

	/** Speed, jump, most health, and health now. */
	private static double[] values(Horse horse) {
		Map<Holder<Attribute>, Double> all = new HashMap<>();
		for (var one : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.MAX_HEALTH)) {
			all.put(one, horse.getAttributeValue(one));
		}
		return new double[] {all.get(Attributes.MOVEMENT_SPEED), all.get(Attributes.JUMP_STRENGTH),
			all.get(Attributes.MAX_HEALTH), horse.getHealth()};
	}

	private void fenceAcross(BlockPos at, Block block) {
		fill(at, 0, 0, -8, 0, 0, 8, block);
	}

	private void fill(BlockPos from, int x1, int y1, int z1, int x2, int y2, int z2, Block block) {
		ServerLevel level = (ServerLevel) connection.getServerPlayer().level();
		for (int x = x1; x <= x2; x++) for (int y = y1; y <= y2; y++) for (int z = z1; z <= z2; z++) {
			level.setBlockAndUpdate(from.offset(x, y, z), block.defaultBlockState());
		}
	}
}
