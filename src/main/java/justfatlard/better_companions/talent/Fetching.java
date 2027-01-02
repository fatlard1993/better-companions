package justfatlard.better_companions.talent;

import justfatlard.better_companions.Companions;
import justfatlard.better_companions.Main;
import justfatlard.better_companions.mixin.ItemEntityAccessor;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.List;

/** A fox trots off for something you left lying and brings it to your feet. */
public final class Fetching extends TalentGoal {
	/** What is in its mouth is on its way to its owner, not its own. Kept with the fox: it may be put away halfway. */
	static final AttachmentType<Boolean> CARRYING = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "carrying"), Codec.BOOL);

	private static final double REACH = 24.0;
	/** Nearer its owner than this, they are about to walk over it themselves. */
	private static final double UNDERFOOT = 5.0;
	private static final double SPEED = 1.3;
	private static final double AT_IT = 1.8, AT_FEET = 2.5;
	private static final int MOST_TICKS = 400;
	private static final int REST = 60;

	private final Fox fox;
	private ItemEntity goingFor;

	Fetching(Fox fox) {
		super(fox, MOST_TICKS);
		this.fox = fox;
	}

	/** Named at startup, so a fox loaded before any has gone fetching keeps its note. */
	static void register() {
		java.util.Objects.requireNonNull(CARRYING);
	}

	@Override
	boolean mayStart(ServerPlayer owner) {
		return isCarrying() || super.mayStart(owner);
	}

	/** Whether the game may have this fox pick this up of its own accord: a companion keeps only what its owner threw it. */
	public static boolean mayKeep(Fox fox, ItemEntity item) {
		var owner = Companions.ownerOf(fox);
		if (owner == null) return true;
		var thrower = ((ItemEntityAccessor) item).betterCompanions$thrower();
		return thrower != null && owner.equals(thrower.getUUID());
	}

	private boolean isCarrying() {
		return fox.hasAttached(CARRYING) && !fox.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
	}

	@Override
	boolean begin(ServerLevel level, ServerPlayer owner) {
		if (isCarrying()) return true;
		if (fox.getTarget() != null || !fox.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty() || !Spoils.anyFor(owner)) return false;
		List<ItemEntity> lying = level.getEntitiesOfClass(ItemEntity.class, owner.getBoundingBox().inflate(REACH, REACH / 2, REACH),
			item -> !item.closerThan(owner, UNDERFOOT) && Spoils.areFor(owner, item));
		goingFor = lying.stream().min(Comparator.comparingDouble(fox::distanceToSqr)).orElse(null);
		if (goingFor == null) return false;
		Talents.rest(owner, EntityTypes.FOX, REST);
		return true;
	}

	@Override
	boolean work(ServerLevel level, int ticks) {
		if (isCarrying()) {
			if (fox.closerThan(owner, AT_FEET)) return false;
			if (ticks % 10 == 1) fox.getNavigation().moveTo(owner, SPEED);
			return true;
		}
		if (goingFor == null || !Spoils.areFor(owner, goingFor)) return false;
		if (!fox.closerThan(goingFor, AT_IT)) {
			if (ticks % 10 == 1) fox.getNavigation().moveTo(goingFor, SPEED);
			return true;
		}
		ItemStack stack = goingFor.getItem().copy();
		fox.take(goingFor, stack.getCount());
		goingFor.discard();
		goingFor = null;
		fox.setItemSlot(EquipmentSlot.MAINHAND, stack);
		fox.setGuaranteedDrop(EquipmentSlot.MAINHAND);
		fox.setAttached(CARRYING, true);
		fox.getNavigation().moveTo(owner, SPEED);
		return true;
	}

	/** Put down wherever it has got to: a fox that cannot reach you does not keep it. */
	@Override
	void finish(ServerLevel level) {
		if (isCarrying() && fox.isAlive()) {
			ItemStack stack = fox.getItemBySlot(EquipmentSlot.MAINHAND);
			fox.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
			var at = owner != null && fox.closerThan(owner, AT_FEET + 1) ? owner.position() : fox.position();
			ItemEntity put = new ItemEntity(level, at.x, at.y + 0.2, at.z, stack, 0, 0, 0);
			put.setNoPickUpDelay();
			level.addFreshEntity(put);
			fox.playSound(SoundEvents.FOX_SPIT, 1.0F, 1.0F);
		}
		fox.removeAttached(CARRYING);
		goingFor = null;
	}
}
