package justfatlard.better_companions;

import justfatlard.better_companions.mixin.HorseRangeAccessor;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;

/**
 * A horse gets better by being ridden, up to the best horse the game could have rolled.
 *
 * <p>What it has learned is a permanent modifier on the attribute itself, and that is the only
 * record of it. The game works a foal out from its parents' base values, so a modifier stays with
 * the horse that earned it; and it is part of the horse's own save, so it goes wherever the horse
 * does.
 *
 * <p>Whoever is in the saddle: as with mending and petting, it does the horse no harm.
 */
public final class Training {
	private Training() {}

	public enum Skill {
		/** Eighty thousand blocks at a gallop, from the slowest horse there is to the fastest. */
		SPEED("speed", Attributes.MOVEMENT_SPEED, 80_000,
			HorseRangeAccessor.betterCompanions$minSpeed(), HorseRangeAccessor.betterCompanions$maxSpeed()),
		/** A thousand fences. */
		JUMP("jump", Attributes.JUMP_STRENGTH, 1_000,
			HorseRangeAccessor.betterCompanions$minJump(), HorseRangeAccessor.betterCompanions$maxJump()),
		/** A hundred and twenty thousand blocks at any pace: half a heart every eight thousand. */
		HEALTH("health", Attributes.MAX_HEALTH, 120_000,
			HorseRangeAccessor.betterCompanions$minHealth(), HorseRangeAccessor.betterCompanions$maxHealth());

		final String key;
		final Holder<Attribute> attribute;
		final double best;
		final double perUnit;
		final double noticeable;

		Skill(String key, Holder<Attribute> attribute, double worstToBest, double worst, double best) {
			this.key = key;
			this.attribute = attribute;
			this.best = best;
			this.perUnit = (best - worst) / worstToBest;
			this.noticeable = (best - worst) / 20;
		}
	}

	/** Left on the attributes by this mod, and never on a base value. */
	public static final Identifier TRAINED = Identifier.fromNamespaceAndPath(Main.MOD_ID, "trained");

	/** Kept on the horse and not saved: which ground is fresh matters for a sitting, not for good. */
	private static final AttachmentType<Ride> RIDE =
		AttachmentRegistry.create(Identifier.fromNamespaceAndPath(Main.MOD_ID, "ride"));

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.getControlledVehicle() instanceof Horse horse && horse.isAlive()) {
					horse.getAttachedOrCreate(RIDE, Ride::new).tick(horse, player, server.getTickCount());
				}
			}
		});
	}

	/** What training has added to this horse, in the attribute's own units. */
	public static double trained(Horse horse, Skill skill) {
		AttributeModifier modifier = horse.getAttribute(skill.attribute).getModifier(TRAINED);
		return modifier == null ? 0 : modifier.amount();
	}

	/** @param units blocks ridden, or fences cleared */
	public static void learn(Horse horse, ServerPlayer rider, Skill skill, double units) {
		AttributeInstance attribute = horse.getAttribute(skill.attribute);
		double had = trained(horse, skill);
		double room = skill.best - attribute.getBaseValue();
		double has = Math.min(had + units * skill.perUnit, room);
		// Never downwards: a horse some command or other mod made better than any the game rolls has
		// no room, and keeps all it has.
		if (has <= had) return;
		attribute.addOrReplacePermanentModifier(
			new AttributeModifier(TRAINED, has, AttributeModifier.Operation.ADD_VALUE));

		if (has == room) {
			tell(horse, rider, skill.key + ".best");
		} else if ((int) (has / skill.noticeable) > (int) (had / skill.noticeable)) {
			tell(horse, rider, skill.key);
		}
	}

	private static void tell(Horse horse, ServerPlayer rider, String what) {
		rider.sendOverlayMessage(Component.translatable(
			"message.better-companions-justfatlard.training." + what, horse.getDisplayName()));
	}

	/** How a horse is doing, for whoever pets it; nothing to say of any other animal, or a wild one. */
	static void report(ServerPlayer player, Mob mob) {
		if (mob instanceof Horse horse && horse.isTamed()) player.sendOverlayMessage(describe(horse));
	}

	public static Component describe(Horse horse) {
		return Component.translatable("message.better-companions-justfatlard.training.report",
			horse.getDisplayName(), percentOfBest(horse, Skill.SPEED), percentOfBest(horse, Skill.JUMP),
			percentOfBest(horse, Skill.HEALTH));
	}

	/** Rounded down, so a hundred means the top; the nudge is for a top reached by adding doubles. */
	private static int percentOfBest(Horse horse, Skill skill) {
		double own = horse.getAttribute(skill.attribute).getBaseValue() + trained(horse, skill);
		return (int) (100 * own / skill.best + 1.0E-6);
	}
}
