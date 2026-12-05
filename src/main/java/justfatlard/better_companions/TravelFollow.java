package justfatlard.better_companions;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Companions following you come along when you leap: through a portal, or by any teleport.
 *
 * <p>A following animal walks to you, and once you are in another dimension, or a few thousand
 * blocks off in a chunk it cannot see, there is nowhere to walk to: it stood where you left it for
 * as long as you were gone, and its chunk went to sleep with it. So the ones following, near where
 * you set off, come out beside you. One told to wait stays waiting.
 *
 * <p>Nothing announces a teleport within a dimension: {@code /tp}, a teleport mod and an ender
 * pearl all just move the player. So every player's position is kept from the tick before, and a
 * jump further than anyone can travel in one tick is taken for a teleport. The game moves a player
 * first and says so after, with the player already gone; that same kept position is where they
 * stepped through a portal.
 */
public final class TravelFollow {
	private TravelFollow() {}

	/** Close enough behind you to be coming along too. */
	private static final double BEHIND = 16.0;

	/**
	 * Further than this in one tick is a teleport. Rockets and elytra manage a few blocks a tick; a
	 * companion closer than this is still loaded and catches up by its own following.
	 */
	private static final double LEAP = 32.0;

	private static final int ARRIVAL_SPREAD = 2;

	/**
	 * The player object is kept too: dying and respawning hands the same person a new one, and a
	 * walk home from where you died is not a trip your companions were on.
	 *
	 * <p>One per player, written over every tick rather than made anew: the position is the
	 * player's own, which the game replaces whenever they move, so keeping it costs nothing.
	 */
	private static final class Seen {
		ServerPlayer player;
		ServerLevel level;
		Vec3 position;

		Seen(ServerPlayer player) {
			this.see(player);
		}

		void see(ServerPlayer player) {
			this.player = player;
			this.level = player.level();
			this.position = player.position();
		}
	}

	private static final Map<UUID, Seen> lastSeen = new ConcurrentHashMap<>();

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Seen seen = lastSeen.get(player.getUUID());
				if (seen == null) {
					lastSeen.put(player.getUUID(), new Seen(player));
					continue;
				}
				boolean leapt = seen.player == player && seen.level == player.level()
					&& seen.position.distanceToSqr(player.position()) > LEAP * LEAP;
				ServerLevel fromLevel = seen.level;
				Vec3 from = seen.position;
				seen.see(player);
				if (leapt) bring(player, fromLevel, from, player.level());
			}
		});
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
			Seen seen = lastSeen.get(player.getUUID());
			if (seen != null && seen.level == origin) bring(player, seen.level, seen.position, destination);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
			lastSeen.remove(handler.getPlayer().getUUID()));
		// The next world in this game runs on a fresh server, whose players and levels these are not.
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> lastSeen.clear());
	}

	private static void bring(ServerPlayer player, ServerLevel fromLevel, Vec3 from, ServerLevel destination) {
		if (player.isSpectator()) return;
		// Into somewhere that lends the player a pack of its own (a bench's workshop, an arena): the party waits outside.
		if (justfatlard.pandorical.api.PandoricalApi.loans().onLoan(player) != null) return;

		List<Mob> party = fromLevel.getEntitiesOfClass(Mob.class, new AABB(from, from).inflate(BEHIND),
			mob -> mob.isAlive() && Companions.isOwnedBy(mob, player) && !Companions.isSitting(mob)
				&& !mob.isPassenger() && !mob.isVehicle() && !mob.isLeashed());

		for (Mob mob : party) {
			Vec3 landing = Arrivals.beside(destination, player, mob, ARRIVAL_SPREAD);
			mob.teleport(new TeleportTransition(destination, landing, Vec3.ZERO, mob.getYRot(), mob.getXRot(),
				TeleportTransition.DO_NOTHING));
		}
	}
}
