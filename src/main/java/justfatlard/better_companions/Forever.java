package justfatlard.better_companions;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The one companion a player has chosen not to lose, or their only one: what would have killed it sends it to its owner's spawn point instead,
 * whole, carrying what it carried, and waiting there.
 */
public final class Forever extends SavedData {
	/** @param home the owner's own spawn point as they last left, for a companion that falls while they are away */
	private record Choice(UUID owner, UUID companion, Optional<GlobalPos> home) {
		static final Codec<Choice> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Choice::owner),
			UUIDUtil.CODEC.fieldOf("companion").forGetter(Choice::companion),
			GlobalPos.CODEC.optionalFieldOf("home").forGetter(Choice::home)
		).apply(instance, Choice::new));
	}

	private static final Codec<Forever> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Choice.CODEC.listOf().optionalFieldOf("chosen", List.of()).forGetter(saved -> new ArrayList<>(saved.chosen.values())),
		UUIDUtil.CODEC.listOf().optionalFieldOf("dismissed", List.of()).forGetter(saved -> new ArrayList<>(saved.dismissed))
	).apply(instance, Forever::new));

	private static final SavedDataType<Forever> TYPE = new SavedDataType<>(
		Identifier.parse("better-companions-justfatlard:forever"), Forever::new, CODEC, DataFixTypes.LEVEL);

	private final Map<UUID, Choice> chosen = new LinkedHashMap<>();
	/** Companions whose owner said they are not to be it, so being the only one does not make them it again. */
	private final Set<UUID> dismissed = new HashSet<>();

	/** Saved from dying this tick, and what would have killed each. They go home once the blow has run its course. */
	private static final Map<Mob, Component> falling = new HashMap<>();

	/** Whose companions have come or gone this tick. Looked at once it is over: an animal growing up is two for part of it. */
	private static final Set<UUID> recounted = new HashSet<>();

	private Forever() {}

	private Forever(List<Choice> saved, List<UUID> dismissed) {
		for (Choice one : saved) chosen.put(one.owner(), one);
		this.dismissed.addAll(dismissed);
	}

	public static Forever get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (!(entity instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) return true;
			if (!get(level.getServer()).isChosen(mob)) return true;
			if (partOfALoan(mob)) return true;
			falling.putIfAbsent(mob, mob.getCombatTracker().getDeathMessage());
			mob.setHealth(mob.getMaxHealth());
			return false;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!recounted.isEmpty()) {
				Set<UUID> owners = Set.copyOf(recounted);
				recounted.clear();
				owners.forEach(owner -> chooseTheOnlyOne(server, owner));
			}
			if (falling.isEmpty()) return;
			Map<Mob, Component> now = Map.copyOf(falling);
			falling.clear();
			now.forEach((mob, how) -> {
				if (!mob.isRemoved()) sendHome(server, mob, how);
			});
		});
		// A hatchling growing up, or a mooshroom shorn into a cow, is a new animal in the old one's place.
		ServerLivingEntityEvents.MOB_CONVERSION.register((before, after, how) -> {
			if (!(after.level() instanceof ServerLevel level)) return;
			Companions.carryOver(before, after);
			CompanionArmor.carryOver(level, before, after);
			get(level.getServer()).becomes(before.getUUID(), after);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> get(server).rememberHome(handler.getPlayer()));
		// The spawn point it goes to is the player's own, which only they being here can tell.
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> recount(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			falling.clear();
			recounted.clear();
		});
	}

	static void recount(UUID owner) {
		recounted.add(owner);
	}

	/** With only one there is nothing to choose between. It stays chosen when a second comes along, until its owner says otherwise. */
	private static void chooseTheOnlyOne(MinecraftServer server, UUID ownerId) {
		ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
		if (owner == null || PandoricalApi.loans().onLoan(owner) != null) return;
		Roster roster = Roster.get(server);
		UUID now = get(server).of(ownerId);
		if (now != null && roster.find(now) != null) return;
		List<Roster.Whereabouts> mine = roster.of(ownerId);
		if (mine.size() != 1 || get(server).dismissed.contains(mine.getFirst().companion())) return;
		get(server).choose(owner, mine.getFirst().companion());
		owner.sendSystemMessage(Component.translatable("message.better-companions-justfatlard.forever.only", mine.getFirst().name()));
	}

	/** Won and dressed inside an arena that lends its players everything: going home would carry the arena's things out. */
	private static boolean partOfALoan(Mob mob) {
		return Companions.findOwner(mob) instanceof ServerPlayer owner && PandoricalApi.loans().onLoan(owner) != null;
	}

	/** The companion this player chose, or null. */
	public UUID of(UUID owner) {
		Choice choice = chosen.get(owner);
		return choice == null ? null : choice.companion();
	}

	public boolean isChosen(Mob mob) {
		UUID owner = Companions.ownerOf(mob);
		return owner != null && mob.getUUID().equals(of(owner));
	}

	/** One each: choosing another lets the last one go back to being mortal. */
	public void choose(ServerPlayer owner, UUID companion) {
		chosen.put(owner.getUUID(), new Choice(owner.getUUID(), companion, home(owner)));
		dismissed.remove(companion);
		setDirty();
	}

	/** Still theirs, but mortal again, and nobody in its place. */
	public void dismiss(ServerPlayer owner) {
		Choice was = chosen.remove(owner.getUUID());
		if (was == null) return;
		dismissed.add(was.companion());
		setDirty();
	}

	public void forget(UUID companion) {
		if (dismissed.remove(companion)) setDirty();
		if (chosen.values().removeIf(choice -> choice.companion().equals(companion))) setDirty();
	}

	private void becomes(UUID before, Mob after) {
		if (dismissed.remove(before)) {
			dismissed.add(after.getUUID());
			setDirty();
		}
		for (Choice choice : List.copyOf(chosen.values())) {
			if (!choice.companion().equals(before)) continue;
			chosen.put(choice.owner(), new Choice(choice.owner(), after.getUUID(), choice.home()));
			setDirty();
		}
	}

	private void rememberHome(ServerPlayer owner) {
		Choice choice = chosen.get(owner.getUUID());
		if (choice == null) return;
		chosen.put(owner.getUUID(), new Choice(choice.owner(), choice.companion(), home(owner)));
		setDirty();
	}

	private static Optional<GlobalPos> home(ServerPlayer owner) {
		return Optional.ofNullable(owner.getRespawnConfig()).map(config -> config.respawnData().globalPos());
	}

	private static void sendHome(MinecraftServer server, Mob mob, Component how) {
		UUID ownerId = Companions.ownerOf(mob);
		ServerPlayer owner = ownerId == null ? null : server.getPlayerList().getPlayer(ownerId);

		ServerLevel level;
		Vec3 at;
		if (owner != null) {
			// Asked without spending a respawn anchor's charge: that is for its owner.
			TeleportTransition spawn = owner.findRespawnPositionAndUseSpawnBlock(false, TeleportTransition.DO_NOTHING);
			level = spawn.newLevel();
			at = spawn.position();
		} else {
			Choice choice = ownerId == null ? null : get(server).chosen.get(ownerId);
			GlobalPos home = choice == null ? null : choice.home().orElse(null);
			if (home == null || server.getLevel(home.dimension()) == null) home = server.getRespawnData().globalPos();
			level = server.getLevel(home.dimension());
			at = Vec3.atBottomCenterOf(home.pos());
		}

		mob.ejectPassengers();
		mob.stopRiding();
		mob.dropLeash();
		mob.setTarget(null);
		mob.clearFire();
		mob.setTicksFrozen(0);
		mob.setAirSupply(mob.getMaxAirSupply());
		mob.removeAllEffects();
		mob.resetFallDistance();
		mob.setHealth(mob.getMaxHealth());

		Vec3 landing = Arrivals.near(level, at, mob);
		if (!(mob.teleport(new TeleportTransition(level, landing, Vec3.ZERO, mob.getYRot(), 0F, TeleportTransition.DO_NOTHING))
				instanceof Mob home)) return;
		if (!Companions.isSitting(home)) Companions.toggleSitting(home);
		else if (!(home instanceof net.minecraft.world.entity.TamableAnimal)) {
			Companions.setState(home, Companions.stateOf(home).sittingAt(level.getGameTime(), home.blockPosition()));
		}
		Roster.note(home);
		if (owner != null) {
			owner.sendSystemMessage(Component.translatable("message.better-companions-justfatlard.forever.home", how, home.getDisplayName()));
		}
	}
}
