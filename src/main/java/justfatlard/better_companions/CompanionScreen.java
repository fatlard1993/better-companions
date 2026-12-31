package justfatlard.better_companions;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenApi;
import justfatlard.pandorical.api.ScreenBuilder;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.ComponentUpdate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.SpawnEggItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Everyone who follows you, where they are and how they are, a flower crown and a whistle for each, and which one is your forever companion. */
public final class CompanionScreen {
	private CompanionScreen() {}

	public static final String TYPE = Main.MOD_ID + ":companions";

	private static final int WIDTH = 308;
	private static final int PAD = 8;
	private static final int INNER = WIDTH - PAD * 2;
	private static final int LIST_Y = 44;
	private static final int ROW = 26;
	private static final int ROWS = 6;
	private static final int BUTTON_W = 58;
	private static final int WHISTLE_W = 48;
	private static final int CROWN_W = 20;
	private static final int BAR = 8;
	private static final int HEIGHT = LIST_Y + ROWS * ROW + 6 + 20 + PAD;
	private static final String INK = "#FF404040";
	private static final String DIM = "#FF707070";

	/** The screen each player has open, and who is on it, in order. */
	private record Open(String screenId, List<UUID> listed) {}

	private static final Map<UUID, Open> OPEN = new ConcurrentHashMap<>();

	static void register() {
		ScreenApi screens = PandoricalApi.screens();
		screens.onAction(TYPE, "done", (player, data) -> close(player));
		screens.onActionFallback(TYPE, (player, data) -> {
			String pressed = data.get(ScreenApi.FALLBACK_COMPONENT_ID_KEY);
			if (pressed == null) return;
			if (pressed.startsWith("choose:")) choose(player, pressed.substring("choose:".length()));
			if (pressed.startsWith("crown:")) crown(player, pressed.substring("crown:".length()));
			if (pressed.startsWith("whistle:")) whistle(player, pressed.substring("whistle:".length()));
		});
		screens.onClose(TYPE, player -> OPEN.remove(player.getUUID()));
	}

	private static void close(ServerPlayer player) {
		Open open = OPEN.remove(player.getUUID());
		if (open != null) PandoricalApi.screens().close(player, open.screenId());
	}

	public static int open(ServerPlayer player) {
		if (!PandoricalApi.isAvailable(player)) {
			player.sendSystemMessage(Component.translatable("message.better-companions-justfatlard.list.needs"));
			return 0;
		}
		// Whoever is awake says where they are now, and one tamed by a way this mod never saw joins the list.
		for (ServerLevel level : player.level().getServer().getAllLevels()) {
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof Mob mob && mob.isAlive() && Companions.isOwnedBy(mob, player)) Roster.note(mob);
			}
		}

		UUID forever = Forever.get(player.level().getServer()).of(player.getUUID());
		List<Roster.Whereabouts> mine = new ArrayList<>(CompanionMenu.nearestFirst(player));
		mine.sort(java.util.Comparator.comparing(one -> !one.companion().equals(forever)));

		ScreenBuilder screen = new ScreenBuilder(TYPE).title("Companions").pauseGame(false).size(WIDTH, HEIGHT);
		screen.panel("frame", 0, 0, WIDTH, HEIGHT, Map.of(ComponentType.PROP_BORDER, "beveled"));
		screen.component(text("title", PAD, 7, INNER, INK, "Your companions"));
		screen.component(text("about", PAD, 19, INNER, DIM, mine.isEmpty()
			? "Nobody yet. Sneak and offer an animal the food it likes, and it will follow you."
			: "Choose one forever companion. If it would die, it goes to your spawn point instead.")
			.prop(ComponentType.PROP_WRAP_WIDTH, INNER));

		boolean scrolls = mine.size() > ROWS;
		int right = INNER - (scrolls ? BAR : 0);
		List<ComponentDef> rows = new ArrayList<>();
		for (int i = 0; i < mine.size(); i++) row(rows, player, mine.get(i), i * ROW, right, forever);
		screen.scrollPanel("list", PAD, LIST_Y, INNER, ROWS * ROW, Map.of(
			ComponentType.PROP_ITEM_HEIGHT, String.valueOf(ROW),
			ComponentType.PROP_VISIBLE_ITEMS, String.valueOf(ROWS),
			ComponentType.PROP_TOTAL_ITEMS, String.valueOf(mine.size()),
			ComponentType.PROP_SCROLL_OFFSET, "0",
			ComponentType.PROP_SHOW_SCROLLBAR, String.valueOf(scrolls)), rows);
		screen.button("done", WIDTH / 2 - 40, HEIGHT - PAD - 20, 80, 20, Map.of(ComponentType.PROP_LABEL, "Done"));

		PandoricalApi.screens().open(player, screen.build());
		OPEN.put(player.getUUID(), new Open(screen.screenId(), mine.stream().map(Roster.Whereabouts::companion).toList()));
		return Math.max(1, mine.size());
	}

	private static void row(List<ComponentDef> rows, ServerPlayer player, Roster.Whereabouts one, int y, int right, UUID forever) {
		String id = one.companion().toString();
		String egg = one.kind().flatMap(SpawnEggItem::byId)
			.map(item -> BuiltInRegistries.ITEM.getKey(item.value()).toString()).orElse("minecraft:name_tag");
		rows.add(new ComponentBuilder("icon:" + id, ComponentType.ITEM_ICON).bounds(2, y + 4, 16, 16)
			.prop(ComponentType.PROP_ITEM_ID, egg).build());

		int words = right - 24 - CROWN_W - WHISTLE_W - BUTTON_W - 12;
		rows.add(text("name:" + id, 24, y + 4, words, INK, clip(CompanionMenu.named(one), words)).build());
		rows.add(text("where:" + id, 24, y + 14, words, DIM, clip(about(player, one), words)).build());
		rows.add(new ComponentBuilder("crown:" + id, ComponentType.BUTTON).bounds(right - BUTTON_W - 4 - WHISTLE_W - 4 - CROWN_W, y + 3, CROWN_W, 20)
			.props(crownButton(awake(player, one.companion()))).build());
		rows.add(new ComponentBuilder("whistle:" + id, ComponentType.BUTTON).bounds(right - BUTTON_W - 4 - WHISTLE_W, y + 3, WHISTLE_W, 20)
			.prop(ComponentType.PROP_LABEL, "Whistle").prop(ComponentType.PROP_TOOLTIP, "Call only this one to you").build());
		rows.add(new ComponentBuilder("choose:" + id, ComponentType.BUTTON).bounds(right - BUTTON_W, y + 3, BUTTON_W, 20)
			.props(button(one.companion().equals(forever))).build());
	}

	private static Map<String, String> button(boolean chosen) {
		return Map.of(ComponentType.PROP_LABEL, chosen ? "Forever" : "Choose",
			ComponentType.PROP_STYLE, chosen ? "pressed" : "default",
			ComponentType.PROP_TOOLTIP, chosen ? "Goes to your spawn point instead of dying. Press to end that; it stays your companion" : "Make this one your forever companion");
	}

	private static Mob awake(ServerPlayer player, UUID companion) {
		return player.level().getEntityInAnyDimension(companion) instanceof Mob mob && mob.isAlive() ? mob : null;
	}

	/** Held in while it wears one. One asleep in a far chunk is not there to be dressed. */
	private static Map<String, String> crownButton(Mob mob) {
		boolean on = mob != null && Crown.wears(mob);
		return Map.of(ComponentType.PROP_ICON, Main.MOD_ID + ":flower_crown",
			ComponentType.PROP_ENABLED, String.valueOf(mob != null),
			ComponentType.PROP_STYLE, on ? "pressed" : "default",
			ComponentType.PROP_TOOLTIP, mob == null ? "Whistle for it first, to give it a flower crown" : on ? "Take off its flower crown" : "Put a flower crown on it");
	}

	/** Its kind when a name hides it, its health when it is awake to have any, and where it is. */
	private static String about(ServerPlayer player, Roster.Whereabouts one) {
		List<String> parts = new ArrayList<>();
		one.kind().map(kind -> kind.getDescription().getString())
			.filter(kind -> !kind.equals(one.name())).ifPresent(parts::add);
		if (player.level().getEntityInAnyDimension(one.companion()) instanceof Mob mob && mob.getHealth() < mob.getMaxHealth()) {
			parts.add("hurt");
		}
		parts.add(CompanionMenu.where(player, one));
		String all = String.join(", ", parts);
		return Character.toUpperCase(all.charAt(0)) + all.substring(1);
	}

	/** What arrives is whatever a client sent, so it counts only if it is on this player's own list. */
	private static Roster.Whereabouts listed(ServerPlayer player, String id) {
		Open open = OPEN.get(player.getUUID());
		UUID companion;
		try {
			companion = UUID.fromString(id);
		} catch (IllegalArgumentException malformed) {
			return null;
		}
		Roster.Whereabouts one = Roster.get(player.level().getServer()).find(companion);
		return open != null && open.listed().contains(companion) && one != null && one.owner().equals(player.getUUID()) ? one : null;
	}

	private static void crown(ServerPlayer player, String id) {
		Roster.Whereabouts one = listed(player, id);
		if (one == null) return;
		Mob mob = awake(player, one.companion());
		if (mob != null && Companions.isOwnedBy(mob, player)) Crown.set(mob, !Crown.wears(mob));
		justfatlard.pandorical.api.ComponentUpdateBuilder update = new justfatlard.pandorical.api.ComponentUpdateBuilder("crown:" + one.companion());
		crownButton(mob).forEach(update::prop);
		PandoricalApi.screens().update(player, OPEN.get(player.getUUID()).screenId(), List.of(update.build()));
	}

	private static void whistle(ServerPlayer player, String id) {
		Roster.Whereabouts one = listed(player, id);
		if (one != null) Whistle.blowFor(player, one);
	}

	/** The menu covers the words over the hotbar, so the companion's own line says what became of it. */
	static void answered(ServerPlayer player, UUID companion, Whistle.Answer answer) {
		Open open = OPEN.get(player.getUUID());
		if (open == null || !open.listed().contains(companion)) return;
		PandoricalApi.screens().update(player, open.screenId(), List.of(
			new justfatlard.pandorical.api.ComponentUpdateBuilder("where:" + companion).prop(ComponentType.PROP_TEXT, answer.words).build()));
	}

	private static void choose(ServerPlayer player, String id) {
		Roster.Whereabouts one = listed(player, id);
		if (one == null) return;
		Open open = OPEN.get(player.getUUID());
		UUID companion = one.companion();

		Component lent = PandoricalApi.loans().onLoan(player);
		if (lent != null) {
			player.sendSystemMessage(Component.translatable("message.better-companions-justfatlard.forever.on_loan", lent));
			return;
		}
		Forever forever = Forever.get(player.level().getServer());
		if (companion.equals(forever.of(player.getUUID()))) forever.dismiss(player);
		else forever.choose(player, companion);
		List<ComponentUpdate> updates = new ArrayList<>();
		for (UUID listed : open.listed()) {
			justfatlard.pandorical.api.ComponentUpdateBuilder update =
				new justfatlard.pandorical.api.ComponentUpdateBuilder("choose:" + listed);
			button(listed.equals(forever.of(player.getUUID()))).forEach(update::prop);
			updates.add(update.build());
		}
		PandoricalApi.screens().update(player, open.screenId(), updates);
	}

	private static ComponentBuilder text(String id, int x, int y, int width, String colour, String words) {
		return new ComponentBuilder(id, ComponentType.TEXT).bounds(x, y, width, 10)
			.prop(ComponentType.PROP_COLOR, colour).prop(ComponentType.PROP_TEXT, words);
	}

	/** The server has no font to measure with; six pixels a letter is the widest most of them are. */
	private static String clip(String words, int width) {
		int most = width / 6;
		return words.length() <= most ? words : words.substring(0, most - 3) + "...";
	}
}
