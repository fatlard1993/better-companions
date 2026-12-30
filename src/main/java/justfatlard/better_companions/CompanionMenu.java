package justfatlard.better_companions;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Every companion you have, on one page, with a button to let each one go.
 *
 * <p>The thing a keeper of twenty animals cannot do is see them. They are scattered across three
 * dimensions and most of them are asleep, so the world itself cannot be asked; the roster can, and
 * this is the roster read out loud. Each line says what the animal is and where it is, because the
 * question being answered here is nearly always "which one did I lose".
 *
 * <p>Letting one go has to work on an animal that is not there, which is the whole point of the
 * page. So the button wakes the chunk it is sleeping in, and the animal is released once it is back.
 * Its line leaves the page on the press; if its chunk will not wake, the line returns and says so.
 */
public final class CompanionMenu {
	private CompanionMenu() {}

	/** Far enough that a number is more use than a direction. */
	private static final int NEARBY = 16;

	public static Map<String, String> of(ServerPlayer player) {
		Map<String, String> listed = new LinkedHashMap<>();
		for (Roster.Whereabouts one : nearestFirst(player)) {
			if (isGoing(one.companion())) continue;
			listed.put(one.companion().toString(), named(one) + ", " + where(player, one));
		}
		return listed;
	}

	static List<Roster.Whereabouts> nearestFirst(ServerPlayer player) {
		List<Roster.Whereabouts> mine = Roster.get(player.level().getServer()).of(player.getUUID());

		// Nearest first, and this dimension before anywhere else: the one you are looking for is
		// usually the one you last had.
		mine.sort(java.util.Comparator
			.comparing((Roster.Whereabouts one) -> one.dimension() != player.level().dimension())
			.thenComparingDouble(one -> one.where().distSqr(player.blockPosition())));

		return mine;
	}

	/** Where a dimension is, by its id's path: vanilla's own say "the" already, as the_nether does. */
	static String where(ServerPlayer player, Roster.Whereabouts one) {
		if (one.dimension() != player.level().dimension()) {
			return "in " + justfatlard.pandorical.api.WorldNames.plain(one.dimension());
		}

		long away = Math.round(Math.sqrt(one.where().distSqr(player.blockPosition())));
		return away <= NEARBY ? "nearby" : away + " blocks away";
	}

	static String named(Roster.Whereabouts one) {
		return one.name().isBlank() ? "Companion" : one.name();
	}

	/**
	 * Let one go by the name it is listed under.
	 *
	 * <p>What arrives here is whatever the screen sent, so the line is found on this player's own
	 * page before anything is done with it. An identifier alone is no claim on an animal: taken at
	 * face value it would let anyone who knows one strike a companion off somebody else's list.
	 *
	 * <p>A line on the right page with no animal behind it is worth losing either way. Whatever
	 * became of the thing, the page should stop offering it.
	 */
	public static void dismiss(ServerPlayer player, String id) {
		UUID companion;
		try {
			companion = UUID.fromString(id);
		} catch (IllegalArgumentException malformed) {
			return;
		}

		MinecraftServer server = player.level().getServer();
		Roster roster = Roster.get(server);
		Roster.Whereabouts one = roster.find(companion);
		if (one == null || !one.owner().equals(player.getUUID())) return;

		if (isGoing(companion)) return;

		if (player.level().getEntityInAnyDimension(companion) instanceof Mob awake) {
			letGo(player, companion, awake);
			return;
		}
		ServerLevel level = server.getLevel(one.dimension());
		if (level == null) {
			letGo(player, companion, null);
			return;
		}
		Waking.hold(level, one.where());
		going.add(new Going(player.getUUID(), one, server.getTickCount() + Waking.TICKS + Waking.GRACE));
	}

	/** Pressed for, and waiting on the chunk it sleeps in until this tick. */
	private record Going(UUID owner, Roster.Whereabouts one, int until) {}

	private static final List<Going> going = new ArrayList<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> going.removeIf(gone -> settled(server, gone)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> going.clear());
	}

	private static boolean isGoing(UUID companion) {
		return going.stream().anyMatch(gone -> gone.one().companion().equals(companion));
	}

	private static boolean settled(MinecraftServer server, Going gone) {
		// Its armour goes back to whoever let it go, so with nobody there to take it, it stays theirs.
		ServerPlayer player = server.getPlayerList().getPlayer(gone.owner());
		if (player == null) return true;

		UUID companion = gone.one().companion();
		Entity awake = player.level().getEntityInAnyDimension(companion);
		ServerLevel level = server.getLevel(gone.one().dimension());
		if (awake instanceof Mob || level == null || Waking.unpacked(level, gone.one().where())) {
			letGo(player, companion, awake instanceof Mob mob ? mob : null);
			return true;
		}
		if (server.getTickCount() < gone.until()) return false;

		player.sendSystemMessage(Component.translatable(
			"command.better-companions-justfatlard.release.unreached", named(gone.one())));
		return true;
	}

	private static void letGo(ServerPlayer player, UUID companion, Mob found) {
		if (found != null && Companions.isOwnedBy(found, player) && !CompanionArmor.worn(found).isEmpty()
			&& CompanionCommands.armourWouldBeLost(player)) return;
		MinecraftServer server = player.level().getServer();
		if (found == null || !Companions.release(player, found)) {
			Roster.get(server).drop(companion);
			Forever.get(server).forget(companion);
			return;
		}

		player.sendSystemMessage(Component.translatable(
			"command.better-companions-justfatlard.release", found.getDisplayName()));
	}
}
