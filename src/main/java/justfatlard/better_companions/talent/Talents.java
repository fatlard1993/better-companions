package justfatlard.better_companions.talent;

import justfatlard.better_companions.Companions;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The one thing each kind of companion does that no other does, by itself, while it follows you.
 *
 * <p>The rest between two uses is the owner's and the kind's, not the animal's: a second pig finds
 * the first has just been, so a herd is worth no more than one.
 */
public final class Talents {
	private Talents() {}

	/** Further from its owner than this, a companion is catching up and has no time for anything else. */
	static final double NEAR = 16.0;

	private static final Map<EntityType<?>, String> WORDS = Map.of(
		EntityTypes.PIG, "Sniffs things out of the ground",
		EntityTypes.FOX, "Fetches what you hunt and mine",
		EntityTypes.PARROT, "Warns you of creepers",
		EntityTypes.GOAT, "Rams whatever is after you",
		EntityTypes.FROG, "Snaps up small slimes");

	private record Turn(UUID owner, EntityType<?> kind) {}

	/** When each owner's each kind may next, by the world's clock. */
	private static final Map<Turn, Long> RESTING = new HashMap<>();

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RESTING.clear());
		Spoils.register();
		Lookout.register();
		Rooting.register();
		Fetching.register();
	}

	/** What an animal of this kind is good at, in a few words; null for one with no talent. */
	public static String wordsFor(EntityType<?> kind) {
		return WORDS.get(kind);
	}

	/** Gives a companion the goal its talent runs on, above following and fighting and below waiting. */
	public static void install(Mob mob, int priority) {
		TalentGoal goal = switch (mob) {
			case Pig pig -> new Rooting(pig);
			case Fox fox -> new Fetching(fox);
			case Goat goat -> new Ramming(goat);
			case Frog frog -> new Snapping(frog);
			default -> null;
		};
		if (goal != null) mob.getGoalSelector().addGoal(priority, goal);
	}

	static boolean isRested(Player owner, EntityType<?> kind) {
		return owner.level().getGameTime() >= RESTING.getOrDefault(new Turn(owner.getUUID(), kind), 0L);
	}

	static void rest(Player owner, EntityType<?> kind, int ticks) {
		RESTING.put(new Turn(owner.getUUID(), kind), owner.level().getGameTime() + ticks);
	}

	/** The owner this companion is out with, or null while it waits, is carried or held, or they are lent to a game or a bench. */
	static ServerPlayer outWith(Mob mob) {
		if (!mob.isAlive() || Companions.isSitting(mob) || mob.isPassenger() || mob.isVehicle() || mob.isLeashed()) return null;
		if (!(Companions.findOwner(mob) instanceof ServerPlayer owner) || !canBeHelped(owner)) return null;
		return owner;
	}

	static boolean canBeHelped(ServerPlayer owner) {
		return owner.isAlive() && !owner.isSpectator() && PandoricalApi.loans().onLoan(owner) == null;
	}

	static String nameOf(Entity companion) {
		return companion.getDisplayName().getString();
	}
}
