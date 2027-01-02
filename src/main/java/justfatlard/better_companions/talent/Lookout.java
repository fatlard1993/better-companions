package justfatlard.better_companions.talent;

import justfatlard.better_companions.Companions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.monster.Creeper;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A parrot hisses like the creeper that is coming for you, and you are told where from. On your shoulder it is no animal at all, so this is no goal. */
public final class Lookout {
	private Lookout() {}

	private static final int LOOK_EVERY = 10;
	private static final double SEES = 16.0;
	private static final int REST = 20 * 5;
	/** One creeper is called once, unless it is still about after this long. */
	private static final int SAME_ONE = 20 * 30;

	private static final Map<UUID, Long> CALLED = new HashMap<>();

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % LOOK_EVERY != 0) return;
			long now = server.overworld().getGameTime();
			CALLED.values().removeIf(until -> until <= now);
			for (ServerPlayer player : server.getPlayerList().getPlayers()) watch(player, now);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CALLED.clear());
	}

	private static void watch(ServerPlayer player, long now) {
		if (!Talents.canBeHelped(player) || !Talents.isRested(player, EntityTypes.PARROT)) return;
		ServerLevel level = player.level();
		List<Creeper> coming = level.getEntitiesOfClass(Creeper.class, player.getBoundingBox().inflate(SEES),
			creeper -> creeper.isAlive() && creeper.getTarget() == player && !CALLED.containsKey(creeper.getUUID()));
		if (coming.isEmpty()) return;

		boolean aboard = player.getShoulderParrotLeft().isPresent() || player.getShoulderParrotRight().isPresent();
		Parrot parrot = aboard ? null : level.getEntitiesOfClass(Parrot.class, player.getBoundingBox().inflate(SEES),
				bird -> Companions.isOwnedBy(bird, player) && Talents.outWith(bird) == player).stream()
			.min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
		if (!aboard && parrot == null) return;

		Creeper nearest = coming.stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElseThrow();
		for (Creeper one : coming) CALLED.put(one.getUUID(), now + SAME_ONE);
		Talents.rest(player, EntityTypes.PARROT, REST);
		if (parrot == null) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PARROT_IMITATE_CREEPER, SoundSource.NEUTRAL, 1.0F, 1.4F);
		} else {
			parrot.playSound(SoundEvents.PARROT_IMITATE_CREEPER, 1.0F, 1.4F);
			parrot.getLookControl().setLookAt(nearest);
			level.sendParticles(ParticleTypes.ANGRY_VILLAGER, parrot.getX(), parrot.getY() + 1, parrot.getZ(), 1, 0, 0, 0, 0);
		}
		String who = parrot == null ? EntityTypes.PARROT.getDescription().getString() : Talents.nameOf(parrot);
		player.sendOverlayMessage(Component.translatable("message.better-companions-justfatlard.talent.parrot." + side(player, nearest), who));
	}

	/** Which way to look for it: ahead, right, behind or left. */
	public static String side(ServerPlayer player, Creeper creeper) {
		double bearing = Mth.wrapDegrees(Math.toDegrees(Math.atan2(creeper.getZ() - player.getZ(), creeper.getX() - player.getX())) - 90 - player.getYHeadRot());
		if (Math.abs(bearing) <= 45) return "ahead";
		if (Math.abs(bearing) >= 135) return "behind";
		return bearing > 0 ? "right" : "left";
	}
}
