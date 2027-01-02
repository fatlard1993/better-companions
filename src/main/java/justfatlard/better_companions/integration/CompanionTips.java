package justfatlard.better_companions.integration;

import justfatlard.better_companions.CompanionSpecies;
import justfatlard.better_companions.Companions;
import justfatlard.better_companions.talent.Talents;
import justfatlard.block_tip.api.BlockTipApi;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;

/**
 * Telling you what an animal wants, when you are looking at one.
 *
 * <p>Sixteen animals with sixteen different offerings is exactly the sort of thing nobody should
 * have to memorise or alt-tab for, and block-tip is already the place this server answers "what do
 * I do with this". So a wild one says what would win it over, a tamed one says whose it is, and a
 * hurt one names the same item again, which is when it is least likely to be remembered.
 *
 * <p>Compiled against block-tip's API and guarded at the call site by a mod-loaded check, so a
 * server without it never loads this class.
 */
public final class CompanionTips {
	private CompanionTips() {}

	public static void register() {
		BlockTipApi.describeEntity((entity, player) -> describe(entity, player));
		BlockTipApi.describeEntity((entity, player) -> Companions.hasOwner(entity) ? Talents.wordsFor(entity.getType()) : null);
	}

	private static String describe(Entity entity, net.minecraft.server.level.ServerPlayer player) {
		if (!(entity instanceof Mob mob)) return null;

		Item offering = CompanionSpecies.offeringFor(mob.getType());

		if (Companions.hasOwner(mob)) {
			String whose = Companions.isOwnedBy(mob, player)
				? (justfatlard.better_companions.Forever.get(player.level().getServer()).isChosen(mob) ? "Your forever companion, " : "")
					+ (Companions.isSitting(mob) ? "waiting for you" : "following you")
				: "Someone else's companion";

			whose = Character.toUpperCase(whose.charAt(0)) + whose.substring(1);

			// The offering mends a hurt companion, and a hurt one is exactly when nobody remembers
			// which item that was.
			if (offering != null && mob.getHealth() < mob.getMaxHealth()) {
				return whose + ", hurt: " + name(offering) + " mends it";
			}
			return whose;
		}

		if (offering == null) return null;

		// Naming the crouch, because the item alone is also what you feed it with: without the
		// gesture the tip would read as an instruction to do the thing that breeds it instead.
		return "Sneak + " + name(offering) + " to befriend";
	}

	private static String name(Item offering) {
		return new net.minecraft.world.item.ItemStack(offering).getHoverName().getString();
	}
}
