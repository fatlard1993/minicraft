package justfatlard.minicraft;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;

/**
 * The bench, as it stands in the workshop beside the box: everything a builder needs while
 * building, so nothing in the pack is kept for it. Step out; mark the handle, which the next
 * right-click on a lever, button or door in the box makes the handle; the choices that wait for
 * finishing (redstone, texture, the name); and whether the figure beside the box wears the build.
 * What waits for everyone to be out (finishing, another size, loading and taking out) stays on the
 * bench itself.
 */
public final class ConsoleScreen {
	private ConsoleScreen() {}

	private static final String ID = Main.MOD_ID + ":console";
	private static final int WIDTH = 220;
	private static final int PAD = 8;
	private static final int ROW = 22;
	private static final String DARK = "#404040";
	private static final String GREY = "#707070";

	public static void register() {
		ScreenApi screens = PandoricalApi.screens();
		screens.onAction(ID, "leave", (player, data) -> {
			PandoricalApi.screens().close(player, ID);
			Visits.leave(player);
		});
		screens.onAction(ID, "handle", (player, data) -> act(player, (ledger, plot, project) -> {
			if (project.handle() != null) {
				ledger.setHandle(plot, null);
				Bench.say(player, "minicraft-justfatlard.handle.cleared", "No handle.");
			} else if (!project.function().isEmpty()) {
				Bench.say(player, "minicraft-justfatlard.handle.has_function", Bench.FUNCTION_FIRST);
			} else {
				Visits.startMarking(player);
			}
		}, true));
		screens.onAction(ID, "redstone", (player, data) -> act(player, (ledger, plot, project) -> ledger.setRedstone(plot, !project.redstone()), false));
		screens.onAction(ID, "texture", (player, data) -> act(player, (ledger, plot, project) -> ledger.setWholeTexture(plot, !project.wholeTexture()), false));
		screens.onAction(ID, "worn", (player, data) -> act(player, (ledger, plot, project) -> ledger.setShowWorn(plot, !project.showWornChosen()), false));
		screens.onAction(ID, "view", (player, data) -> act(player, (ledger, plot, project) -> ledger.setView(plot, HatView.step(project.view(), 1)), false));
		screens.onAction(ID, "view_back", (player, data) -> act(player, (ledger, plot, project) -> ledger.setView(plot, HatView.step(project.view(), -1)), false));
		// Typed into as it changes; the screen stays open.
		screens.onAction(ID, "name", (player, data) -> {
			Session session = Session.of(player);
			if (session == null) return;
			Ledger.get(player.level().getServer()).setName(session.plot(), Bench.cleanName(data.getOrDefault("text", "")));
		});
	}

	private interface Change {
		void make(Ledger ledger, int plot, Ledger.Project project);
	}

	/** A change to the project, from a builder in its box and not while a build is tried out; the screen opened again to show it, unless it closes. */
	private static void act(ServerPlayer player, Change change, boolean closes) {
		Session session = Session.of(player);
		if (session == null) return;
		Ledger ledger = Ledger.get(player.level().getServer());
		Ledger.Project project = ledger.project(session.plot());
		if (project == null) return;
		if (project.capturing()) {
			player.sendOverlayMessage(Bench.busyMessage(project));
			return;
		}
		change.make(ledger, session.plot(), project);
		if (closes) PandoricalApi.screens().close(player, ID);
		else open(player);
	}

	public static void open(ServerPlayer player) {
		Session session = Session.of(player);
		if (session == null) return;
		if (!PandoricalApi.hasCapability(player, "screens")) {
			Bench.say(player, "minicraft-justfatlard.needs_pandorical", "The bench needs the Pandorical mod on your client.");
			return;
		}
		Ledger.Project project = Ledger.get(player.level().getServer()).project(session.plot());
		if (project == null) return;
		int inner = WIDTH - 2 * PAD;
		int top = PAD + 26;
		// One meant to be worn has a row more: what its wearer sees through it.
		boolean hat = project.showWorn();
		int height = top + (hat ? 7 : 6) * ROW + 16 + PAD;
		ScreenBuilder screen = new ScreenBuilder(ID).size(WIDTH, height).title("Miniature bench");
		screen.panel("frame", 0, 0, WIDTH, height, Map.of());
		screen.text("heading", PAD, PAD, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.heading", "Cut %s to a side", project.n()),
			ComponentType.PROP_COLOR, DARK));
		screen.text("inside", PAD, PAD + 12, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.console.inside", "Building: %s", Bench.whoInside(project)),
			ComponentType.PROP_COLOR, GREY,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(inner),
			ComponentType.PROP_MAX_LINES, "1"));

		screen.text("name_label", PAD, top + 5, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.name", "Name:"),
			ComponentType.PROP_COLOR, DARK));
		screen.component(new ComponentBuilder("name", ComponentType.TEXT_INPUT)
			.bounds(PAD + 34, top, inner - 34, 18)
			.prop(ComponentType.PROP_VALUE, project.name())
			.prop(ComponentType.PROP_MAX_LENGTH, String.valueOf(Bench.MAX_NAME))
			.prop(ComponentType.PROP_PLACEHOLDER, text("minicraft-justfatlard.bench.name_hint", "None (optional)")));

		int y = top + ROW;
		screen.button("redstone", PAD, y, inner, 18, Map.of(ComponentType.PROP_LABEL, project.redstone()
			? text("minicraft-justfatlard.bench.redstone_on", "Responds to redstone: yes")
			: text("minicraft-justfatlard.bench.redstone_off", "Responds to redstone: no")));
		y += ROW;
		screen.button("texture", PAD, y, inner, 18, Map.of(ComponentType.PROP_LABEL, project.wholeTexture()
			? text("minicraft-justfatlard.bench.texture_whole", "Texture: full scale")
			: text("minicraft-justfatlard.bench.texture_tiny", "Texture: tiny blocks")));
		y += ROW;
		boolean forced = Worn.fits(project.function()) || project.wielded();
		screen.button("worn", PAD, y, inner, 18, Map.of(
			ComponentType.PROP_LABEL, project.wielded()
				? text("minicraft-justfatlard.console.held", "Shown held")
				: project.showWorn()
				? text("minicraft-justfatlard.console.worn_on", "Shown worn: yes")
				: text("minicraft-justfatlard.console.worn_off", "Shown worn: no"),
			ComponentType.PROP_TOOLTIP, project.wielded()
				? text("minicraft-justfatlard.console.held_tip", "A figure beside the box holds the build, while a sword or spear is in the bench's functional slot. Build over the outline in the box's middle slice to hold it as the weapon is held.")
				: forced
				? text("minicraft-justfatlard.console.worn_forced", "Always, while something worn on the head is in the bench's functional slot.")
				: text("minicraft-justfatlard.console.worn_tip", "A figure beside the box wears the build on its head."),
			ComponentType.PROP_ENABLED, String.valueOf(!forced)));
		y += ROW;
		if (hat) {
			String through = text("minicraft-justfatlard.console.view_tip",
				"What its wearer sees through it. Only the view: worn as a carved pumpkin, it still keeps endermen calm.");
			screen.button("view_back", PAD, y, 20, 18, Map.of(ComponentType.PROP_LABEL, "<", ComponentType.PROP_TOOLTIP, through));
			screen.button("view", PAD + 22, y, inner - 22, 18, Map.of(
				ComponentType.PROP_LABEL, text("minicraft-justfatlard.console.view", "View through: %s", HatView.label(project.view()).getString()),
				ComponentType.PROP_TOOLTIP, through));
			y += ROW;
		}
		screen.button("handle", PAD, y, inner, 18, Map.of(
			ComponentType.PROP_LABEL, project.handle() != null
				? text("minicraft-justfatlard.console.handle_clear", "Clear the handle")
				: text("minicraft-justfatlard.console.handle_mark", "Mark the handle (optional)"),
			ComponentType.PROP_TOOLTIP, text("minicraft-justfatlard.marker.lore",
				"Right-click a lever, button or door in the box to make it the miniature's handle. Placed, a right-click works it: a redstone signal while it is on, like a lever. Instead of a block in the functional slot.")));
		y += ROW + 4;
		screen.button("leave", PAD, y, inner, 20, Map.of(ComponentType.PROP_LABEL, text("minicraft-justfatlard.leave", "Back to the bench")));
		y += ROW + 2;
		screen.text("chests", PAD, y, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.console.chests", "The chests beside me hold what the bench holds."),
			ComponentType.PROP_COLOR, GREY,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(inner),
			ComponentType.PROP_MAX_LINES, "1"));
		PandoricalApi.screens().open(player, screen.build());
	}

	private static String text(String key, String fallback, Object... args) {
		return Component.translatableWithFallback(key, fallback, args).getString();
	}
}
