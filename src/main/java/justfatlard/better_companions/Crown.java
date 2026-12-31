package justfatlard.better_companions;

import com.mojang.serialization.Codec;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A crown of golden dandelions, on whichever mob a player puts one on: for looks alone, and any mob will wear it. */
public final class Crown {
	private Crown() {}

	public static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(Main.MOD_ID, "textures/entity/flower_crown.png");
	private static final double REACH = 8;

	/** Kept by what it turns into: a hatchling grown, a mooshroom shorn. */
	private static final AttachmentType<Boolean> WORN = AttachmentRegistry.<Boolean>builder()
		.persistent(Codec.BOOL).copyOnDeath().buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "crown"));

	/** Called as the mod starts: what a mob keeps has to be known before the first one loads. */
	static void register() {}

	public static boolean wears(Entity mob) {
		return mob.getAttachedOrElse(WORN, false);
	}

	/** Pandorical forgets it when the mob unloads, so this is said again as one loads. */
	static void show(Mob mob) {
		if (wears(mob)) PandoricalApi.headRings().set(mob, TEXTURE);
	}

	static void set(Mob mob, boolean on) {
		if (on) {
			mob.setAttached(WORN, true);
			show(mob);
		} else {
			mob.removeAttached(WORN);
			PandoricalApi.headRings().clear(mob);
		}
	}

	/** An animal that is somebody's is theirs to dress; one that is nobody's is anybody's. */
	static boolean mayDress(ServerPlayer player, Mob mob) {
		UUID owner = Companions.ownerOf(mob);
		if (owner == null && mob instanceof OwnableEntity owned && owned.getOwnerReference() != null) owner = owned.getOwnerReference().getUUID();
		return owner == null || owner.equals(player.getUUID());
	}

	/** On or off the mob this player is looking at. */
	static int toggle(ServerPlayer player) {
		Mob mob = lookedAt(player);
		if (mob == null) return say(player, "none", 0);
		if (!mayDress(player, mob)) return say(player, "theirs", 0, mob.getDisplayName());
		boolean on = !wears(mob);
		set(mob, on);
		return say(player, on ? "on" : "off", 1, mob.getDisplayName());
	}

	private static int say(ServerPlayer player, String what, int answer, Object... with) {
		player.sendOverlayMessage(Component.translatable("message." + Main.MOD_ID + ".crown." + what, with));
		return answer;
	}

	private static Mob lookedAt(ServerPlayer player) {
		Vec3 eye = player.getEyePosition(), reach = player.getViewVector(1F).scale(REACH);
		HitResult wall = player.pick(REACH, 1F, false);
		double clear = wall.getType() == HitResult.Type.MISS ? REACH * REACH : wall.getLocation().distanceToSqr(eye);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, eye.add(reach), player.getBoundingBox().expandTowards(reach).inflate(1),
			entity -> entity instanceof Mob mob && mob.isAlive() && mob.isPickable() && !mob.isInvisible(), clear);
		return hit == null ? null : (Mob) hit.getEntity();
	}
}
