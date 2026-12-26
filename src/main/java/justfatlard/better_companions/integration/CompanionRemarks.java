package justfatlard.better_companions.integration;

import java.util.ArrayList;
import java.util.List;
import justfatlard.better_companions.Companions;
import justfatlard.village_quests.api.DialogueRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import java.util.concurrent.ThreadLocalRandom;

/**
 * What a village makes of an animal that has decided it belongs to somebody.
 *
 * <p>Registered with Village Quests when that mod is present. The whole remark
 * rests on one fact this mod created and nothing in the game will comment on:
 * a cow that follows a person. Every villager here works with animals for a
 * living and every one of them knows that animals do not do that, so the thing
 * at your heel is a small daily impossibility standing in their square.
 *
 * <p>Dogs are exempt on purpose. Wolves, cats and parrots were tameable before
 * this mod and a villager would not look twice, so the gate skips anything the
 * game already tames and fires only for the sixteen this mod added. The lines
 * name the animal actually following you, because "a cow" is the joke and
 * "an animal" is not.
 *
 * <p>This class must only be touched behind a mod-loaded check. It refers to
 * Village Quests types directly, so loading it without that mod present throws.
 */
public final class CompanionRemarks {
	private CompanionRemarks() {}

	/** Close enough that the villager is looking at it while they talk to you. */
	private static final double SIGHT = 16.0;

	/** Sometimes. A village that comments on your dog every single time is a village of one joke. */
	private static final double REMARK_CHANCE = 0.3;

	/** What is at your heel right now, or null. */
	private record Retinue(String animal, int count) {}

	private static Retinue retinue(Villager villager, ServerPlayer player) {
		if (!(villager.level() instanceof ServerLevel world)) return null;

		List<Animal> owned = world.getEntities(EntityTypeTest.forClass(Animal.class),
			new AABB(villager.blockPosition()).inflate(SIGHT),
			animal -> !(animal instanceof TamableAnimal) && Companions.isOwnedBy(animal, player));
		if (owned.isEmpty()) return null;

		Entity nearest = owned.get(0);
		double best = Double.MAX_VALUE;
		for (Animal animal : owned) {
			double distance = animal.distanceToSqr(villager);
			if (distance < best) {
				best = distance;
				nearest = animal;
			}
		}

		return new Retinue(nearest.getType().getDescription().getString().toLowerCase(), owned.size());
	}

	private record Node(String text, String walkAway, List<Branch> branches) {}

	private record Branch(String label, Node node) {}

	/** A line the villager opens with, built from whatever is actually following you. */
	private interface Opening {
		Node build(String animal, int count);
	}

	private record Topic(String id, int minReputation, String question, Opening opening) {}

	private static Node close(String text, String walkAway) {
		return new Node(text, walkAway, List.of());
	}

	private static Node node(String text, String walkAway, Branch... branches) {
		return new Node(text, walkAway, List.of(branches));
	}

	private static Branch then(String label, Node node) {
		return new Branch(label, node);
	}

	/** "the cow", or "the three of them" once it stops being one animal and starts being a following. */
	private static String them(String animal, int count) {
		return count > 2 ? "those animals" : "that " + animal;
	}

	public static void register() {
		topics("shepherd", List.of(
			new Topic("bc_follows", 0, "What are you looking at?", (animal, count) ->
				node("There's a " + animal + " following you! I'm a shepherd, and mine only follow me while I'm "
					+ "holding wheat.",
					"It likes me.",
					then("How do you get yours to move?",
						close("I hold out some wheat, or I put a lead on one and pull it along. Yours comes with you anyway. "
							+ "That must save a lot of time.",
							"It does.")),
					then("Would you like to have it?",
						close("No, thank you. It's yours, and it would only want to go back to you.",
							"Fair enough.")))),

			new Topic("bc_wait", 25, "What do you think of my animals?", (animal, count) ->
				node("I'm impressed that they wait for you. I've seen " + them(animal, count) + " stay in one spot because you said so. "
					+ "My sheep wander off as soon as I put the wheat away.",
					"They're very good.",
					then("Would you like one like that?",
						close("I would! I could leave it in a field and find it there when I came back. I need a fence to do "
							+ "that with mine.",
							"Fences work too."))))));

		topics("farmer", List.of(
			new Topic("bc_pen", 0, "Is something wrong?", (animal, count) ->
				node("I built a fence to keep animals out of my crops, and you've just walked a " + animal
						+ " through the village without even a lead on it!",
					"Sorry about that.",
					then("It won't hurt your crops.",
						close("I hope not! It's jumping on farmland that ruins it. Please keep to the paths, both of you.",
							"We will.")),
					then("Would you like one of your own?",
						close("I don't think so. I like " + them(animal, count) + ", but I've got a whole field to look after already.",
							"That makes sense."))))));

		topics("butcher", List.of(
			new Topic("bc_stock", 20, "You've gone quiet.", (animal, count) ->
				node("I'm a butcher, and you've brought your pet " + animal + " into my shop. I don't know what to say to it.",
					"It's not for sale.",
					then("Does it bother you?",
						close("A little. I won't touch it, I promise. I only buy meat from people who come here to sell it.",
							"Thank you.")),
					then("It's only visiting.",
						close("Then it's welcome. I'll keep my knife put away until you've both gone.",
							"Thank you."))))));

		justfatlard.better_companions.Main.LOGGER.info("Registered companion remarks with Village Quests");

		topics("cartographer", List.of(
			new Topic("bc_whistle", 30, "Is something on your mind?", (animal, count) ->
				node("I've been wondering how you travel with " + them(animal, count) + ". Do you have to wait for slow ones to "
					+ "catch up?",
					"They keep up with me.",
					then("They always find me.",
						close("That's useful! When I go a long way to draw a map, I have to leave my animals at home in a pen.",
							"Mine come along."))))));
	}

	/**
	 * One profession's remarks, offered only while something is actually
	 * following the player, and only sometimes even then.
	 */
	private static void topics(String profession, List<Topic> topics) {
		for (Topic topic : topics) {
			DialogueRegistry.registerRichDialogueHandler(topic.id(), (villager, player, id) -> {
				Retinue seen = retinue(villager, player);
				// Gone between the screen opening and the click. They can hardly
				// talk about a thing that has wandered off.
				if (seen == null) {
					return DialogueRegistry.Reply.of("Oh, your animal has wandered off. Never mind.")
						.walkAway("Never mind.");
				}
				return reply(topic.opening().build(seen.animal(), seen.count()));
			});
		}

		DialogueRegistry.registerProfessionDialogue(profession, (villager, player, reputation) -> {
			ThreadLocalRandom rng = ThreadLocalRandom.current();
			if (rng.nextDouble() >= REMARK_CHANCE) return List.of();
			if (retinue(villager, player) == null) return List.of();

			List<Topic> fitting = new ArrayList<>();
			for (Topic topic : topics) {
				if (reputation >= topic.minReputation()) fitting.add(topic);
			}
			if (fitting.isEmpty()) return List.of();

			Topic picked = fitting.get(rng.nextInt(fitting.size()));
			return List.of(new DialogueRegistry.DialogueOption(picked.id(),
				Component.literal(picked.question()), picked.minReputation(), Integer.MAX_VALUE));
		});
	}

	private static DialogueRegistry.Reply reply(Node node) {
		DialogueRegistry.Reply reply = DialogueRegistry.Reply.of(node.text());
		if (node.walkAway() != null) reply.walkAway(node.walkAway());
		for (Branch branch : node.branches()) {
			reply.option(branch.label(), (villager, player, id) -> reply(branch.node()));
		}
		return reply;
	}
}
