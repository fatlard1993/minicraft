package justfatlard.minicraft;

import justfatlard.pandorical.api.ComponentBuilder;
import justfatlard.pandorical.api.ComponentType;
import justfatlard.pandorical.api.ComponentUpdateBuilder;
import justfatlard.pandorical.protocol.ComponentDef;
import justfatlard.pandorical.protocol.ComponentUpdate;
import justfatlard.pandorical.screen.PandoricalMenu;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.ScreenApi;
import justfatlard.pandorical.api.ScreenBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The bench, opened: a size and a format (block or slab) to choose while it has none, and after
 * that what it holds, the functional slot, a name for the miniature, and what to do with it.
 * Drawn by Pandorical, which every player of this mod has.
 *
 * <p>The functional slot is a real slot, and the ledger is what it holds: whatever is put in is
 * the project's, wherever the bench's chunk is, until it is spent on a miniature or taken out.
 *
 * <p>Two tabs, swapped in place without reopening: <b>Build</b>, everything above, and
 * <b>Copy</b>, a slot for a miniature and a slot its copy shows in while the bench can pay for it
 * ({@link Copying}), with the functional slot beside them. Both are real server slots: the
 * miniature put in is the viewer's own, given back when the screen closes, and the copy is made
 * and paid for at the moment it is taken, checked again then.
 */
public final class BenchScreen {
	private static final Logger LOGGER = LoggerFactory.getLogger(Main.MOD_ID);
	private BenchScreen() {}

	private static final String SIZE = Main.MOD_ID + ":size";
	private static final String MAIN = Main.MOD_ID + ":bench";
	private static final double REACH = 8.0;

	private static final int PAD = 8;
	private static final int WIDTH = 420;
	/** The Build tab's left column: what the bench holds and the choices for the miniature. */
	private static final int LEFT = 220;
	private static final int COLUMN_GAP = 12;
	private static final int ROW = 18;
	private static final int BUTTON = 36;
	private static final int GAP = 4;
	private static final int COLUMNS = 5;
	private static final int SHOWN_MATERIALS = 3;
	/** How tall the bench is with room to spare. A lower window has a row less of materials, and it fits the lowest there is, 240. */
	private static final int ROOMY = 262;
	/** The width of the buttons that scroll the materials list. */
	private static final int ARROW = 16;
	private static final int SHOWN_COST = 6;
	private static final int TAB = 44;
	/** Where a grid not on the tab shown is put, slots and all, so they can be neither seen nor clicked. */
	private static final int AWAY = -10000;
	/** A chip's faces, in the order their buttons stand. */
	private static final Direction[] FACES = {Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN};

	private static final String DARK = "#404040";
	private static final String GREY = "#707070";
	private static final String RED = "#A02020";
	private static final String GREEN = "#2E7D32";
	/** The most lines a notice runs to: the longest the bench says, at the narrowest it is shown. */
	private static final int NOTICE_LINES = 6;
	private static final int NOTICE_HEIGHT = NOTICE_LINES * 10;

	private record Pending(ServerLevel level, BlockPos bench, String screenId) {}

	private static final Map<UUID, Pending> pending = new HashMap<>();
	/** The slots each viewer of a bench has open, for the tabs and for keeping the copy's lines current. */
	private static final Map<UUID, BenchSlots> viewing = new HashMap<>();
	/**
	 * What the bench said to someone while acting on what they pressed, shown on the screen it
	 * reopens: said over the hotbar alone, it would be hidden under that screen.
	 */
	private static final Map<UUID, Notice> notices = new HashMap<>();
	private static final Set<UUID> acting = new java.util.HashSet<>();

	private record Notice(String text, boolean refused) {}

	public static void register() {
		ScreenApi screens = PandoricalApi.screens();
		for (int n = Miniature.MIN_SIZE; n <= Miniature.MAX_SIZE; n++) {
			int size = n;
			screens.onAction(SIZE, "n" + n, (player, data) -> act(player, (level, bench) -> {
				if (Bench.changeSize(player, level, bench, size)) open(player, level, bench);
				else {
					refused(player);
					openSizes(player, level, bench);
				}
			}));
		}
		screens.onAction(SIZE, "back", (player, data) -> act(player, (level, bench) -> open(player, level, bench)));
		// Typed into as it changes; the screen stays open.
		screens.onAction(MAIN, "name", (player, data) -> {
			Pending asked = pending.get(player.getUUID());
			if (asked == null || player.level() != asked.level() || player.distanceToSqr(Vec3.atCenterOf(asked.bench())) > REACH * REACH) return;
			if (asked.level().getBlockEntity(asked.bench()) instanceof BenchBlockEntity) Bench.name(asked.level(), asked.bench(), data.getOrDefault("text", ""));
		});
		screens.onAction(MAIN, "enter", (player, data) -> act(player, (level, bench) -> Visits.enter(player, Bench.plotOf(level, bench))));
		screens.onAction(MAIN, "finish", (player, data) -> act(player, (level, bench) -> {
			if (!Bench.finish(player, level, bench)) refused(player);
			open(player, level, bench);
		}));
		screens.onAction(MAIN, "withdraw", (player, data) -> act(player, (level, bench) -> {
			Bench.withdraw(player, level, bench);
			open(player, level, bench);
		}));
		screens.onAction(MAIN, "redstone", (player, data) -> act(player, (level, bench) -> {
			Ledger ledger = Ledger.get(level.getServer());
			int plot = Bench.plotOf(level, bench);
			Ledger.Project project = ledger.project(plot);
			// A choice for finishing, like the name: fine with builders in the box, not while a capture runs.
			if (project != null && !project.capturing()) ledger.setRedstone(plot, !project.redstone());
			open(player, level, bench);
		}));
		for (Direction face : FACES) {
			screens.onAction(MAIN, "face_" + face.getSerializedName(), (player, data) -> act(player, (level, bench) -> {
				Ledger ledger = Ledger.get(level.getServer());
				int plot = Bench.plotOf(level, bench);
				Ledger.Project project = ledger.project(plot);
				if (project != null && !project.capturing()) {
					Ledger.Pin next = project.pin(face).next();
					// Past the most inputs a chip can try, a face goes from nothing straight to out.
					if (!ledger.setPin(plot, face, next)) ledger.setPin(plot, face, next.next());
				}
				open(player, level, bench);
			}));
		}
		screens.onAction(MAIN, "texture", (player, data) -> act(player, (level, bench) -> {
			Ledger ledger = Ledger.get(level.getServer());
			int plot = Bench.plotOf(level, bench);
			Ledger.Project project = ledger.project(plot);
			if (project != null && !project.capturing()) ledger.setWholeTexture(plot, !project.wholeTexture());
			open(player, level, bench);
		}));
		screens.onAction(MAIN, "resize", (player, data) -> act(player, (level, bench) -> {
			if (Bench.resize(player, level, bench)) openSizes(player, level, bench);
			else {
				refused(player);
				open(player, level, bench);
			}
		}));
		// The materials list scrolled by its own wheel or bar, and by the buttons beside it, which a
		// pad's pointer can land on where rows of icons and words give it nothing.
		screens.onAction(MAIN, "materials", (player, data) -> {
			BenchSlots open = viewing.get(player.getUUID());
			if (open == null) return;
			try {
				scrollMaterials(open, Integer.parseInt(data.getOrDefault(ComponentType.PROP_SCROLL_OFFSET, "0")), false);
			} catch (NumberFormatException ignored) {
				// Not an offset; nothing to follow.
			}
		});
		screens.onAction(MAIN, "materials_up", (player, data) -> {
			BenchSlots open = viewing.get(player.getUUID());
			if (open != null) scrollMaterials(open, open.layout.materialsOffset - 1, true);
		});
		screens.onAction(MAIN, "materials_down", (player, data) -> {
			BenchSlots open = viewing.get(player.getUUID());
			if (open != null) scrollMaterials(open, open.layout.materialsOffset + 1, true);
		});
		screens.onAction(MAIN, "tab_build", (player, data) -> showTab(player, false));
		screens.onAction(MAIN, "tab_copy", (player, data) -> showTab(player, true));
		// After every click on a slot: the copy's lines as they now are.
		screens.onSlotChange(MAIN, (player, slot, stack) -> {
			BenchSlots open = viewing.get(player.getUUID());
			if (open != null && slot == BenchSlots.SIZE - 1) refresh(open);
		});
		screens.onClose(SIZE, player -> pending.remove(player.getUUID()));
		screens.onClose(MAIN, player -> pending.remove(player.getUUID()));
		screens.onContainerRemoved(MAIN, player -> pending.remove(player.getUUID()));
	}

	private static String faceLabel(Direction face, Ledger.Pin pin) {
		String letter = face.getSerializedName().substring(0, 1).toUpperCase(java.util.Locale.ROOT);
		return switch (pin) {
			case NONE -> letter + " -";
			case IN -> text("minicraft-justfatlard.bench.face_in", "%s in", letter);
			case OUT -> text("minicraft-justfatlard.bench.face_out", "%s out", letter);
		};
	}

	private static String faceTooltip(Direction face, Ledger.Pin pin) {
		String side = text("minicraft-justfatlard.face." + face.getSerializedName(), switch (face) {
			case NORTH -> "North (back)"; case SOUTH -> "South (front)"; case EAST -> "East (right)"; case WEST -> "West (left)"; case UP -> "Top"; case DOWN -> "Bottom";
		});
		return switch (pin) {
			case NONE -> text("minicraft-justfatlard.bench.face_none_tip", "%s side: not part of a chip. Click to make it an input.", side);
			case IN -> text("minicraft-justfatlard.bench.face_in_tip", "%s side: an input. Power against it turns the circuit on that side.", side);
			case OUT -> text("minicraft-justfatlard.bench.face_out_tip", "%s side: an output. The circuit's signal comes out here.", side);
		};
	}

	public static void forget(UUID player) {
		pending.remove(player);
		notices.remove(player);
		viewing.remove(player);
	}

	private interface Act {
		void at(ServerLevel level, BlockPos bench);
	}

	private static void act(ServerPlayer player, Act act) {
		Pending asked = pending.remove(player.getUUID());
		if (asked == null) return;
		PandoricalApi.screens().close(player, asked.screenId());
		if (player.level() != asked.level() || player.distanceToSqr(Vec3.atCenterOf(asked.bench())) > REACH * REACH) return;
		if (!(asked.level().getBlockEntity(asked.bench()) instanceof BenchBlockEntity)) return;
		acting.add(player.getUUID());
		try {
			act.at(asked.level(), asked.bench());
		} finally {
			acting.remove(player.getUUID());
			notices.remove(player.getUUID());
		}
	}

	/** Something the bench told this player: kept for the screen only while it answers a press on it. */
	static void heard(ServerPlayer player, Component message) {
		if (acting.contains(player.getUUID())) notices.put(player.getUUID(), new Notice(message.getString(), false));
	}

	/** What was last said answers a press that was turned down. */
	private static void refused(ServerPlayer player) {
		notices.computeIfPresent(player.getUUID(), (id, notice) -> new Notice(notice.text(), true));
	}

	/** Whether this player can be shown the bench's screens, told so if not. What went in by hand could not be taken out without them. */
	static boolean canShow(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, "screens")
			|| Bench.say(player, "minicraft-justfatlard.needs_pandorical", "The bench needs the Pandorical mod on your client.");
	}

	public static void open(ServerPlayer player, ServerLevel level, BlockPos bench) {
		if (!canShow(player)) return;
		Ledger.Project project = Ledger.get(level.getServer()).project(Bench.plotOf(level, bench));
		if (project == null) return;
		int plot = Bench.plotOf(level, bench);
		if (project.n() == 0) {
			openSizes(player, level, bench);
			return;
		}
		Layout layout = new Layout();
		String preview = Bench.preview(level, plot, project);
		ScreenBuilder screen = mainScreen(level, plot, project, layout, notices.remove(player.getUUID()), preview, PandoricalApi.screens().viewport(player).height());
		layout.screenId = screen.screenId();
		BenchSlots slots = new BenchSlots(player, level, bench.immutable(), plot, layout);
		slots.sent.put("inside", inside(project));
		slots.sent.put("preview", preview);
		PandoricalApi.screens().openContainer(player, screen.build(), slots, Set.of());
		pending.put(player.getUUID(), new Pending(level, bench.immutable(), screen.screenId()));
		if (player.containerMenu instanceof PandoricalMenu menu && menu.getModContainer() == slots) viewing.put(player.getUUID(), slots);
	}

	/**
	 * The sizes and the format to choose from: the first time, or again later from the bench's
	 * screen, when what is loaded is cut again to the size chosen.
	 */
	public static void openSizes(ServerPlayer player, ServerLevel level, BlockPos bench) {
		if (!canShow(player)) return;
		Ledger.Project project = Ledger.get(level.getServer()).project(Bench.plotOf(level, bench));
		if (project == null) return;
		ScreenBuilder screen = sizeScreen(project, notices.remove(player.getUUID()));
		PandoricalApi.screens().open(player, screen.build());
		pending.put(player.getUUID(), new Pending(level, bench.immutable(), screen.screenId()));
	}

	private static ScreenBuilder sizeScreen(Ledger.Project project, Notice notice) {
		int rows = (Miniature.MAX_SIZE - Miniature.MIN_SIZE + COLUMNS) / COLUMNS;
		int width = PAD * 2 + COLUMNS * BUTTON + (COLUMNS - 1) * GAP;
		boolean again = project.n() != 0;
		int sizesTop = 36 + (again ? 12 : 0);
		int noticeTop = sizesTop + rows * (BUTTON + GAP) + (again ? 20 + GAP : 0);
		int height = noticeTop + (notice == null ? 0 : NOTICE_HEIGHT) + PAD;
		ScreenBuilder screen = new ScreenBuilder(SIZE).size(width, height).title("Miniature bench");
		screen.panel("frame", 0, 0, width, height, Map.of());
		screen.text("heading", PAD, PAD, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.size.heading", "Cut each block into how many to a side?"),
			ComponentType.PROP_COLOR, "#404040"));
		screen.text("note", PAD, PAD + 12, Map.of(
			ComponentType.PROP_TEXT, again
				? text("minicraft-justfatlard.size.note_again", "Now %s. What is loaded is cut again,", project.n())
				: text("minicraft-justfatlard.size.note", "Finer is more detail, and more to build."),
			ComponentType.PROP_COLOR, "#707070"));
		if (again) {
			screen.text("note2", PAD, PAD + 24, Map.of(
				ComponentType.PROP_TEXT, text("minicraft-justfatlard.size.note_again2", "nothing lost: a sliver too fine is kept aside."),
				ComponentType.PROP_COLOR, "#707070"));
			screen.button("back", PAD, sizesTop + rows * (BUTTON + GAP), width - PAD * 2, 20, Map.of(
				ComponentType.PROP_LABEL, text("minicraft-justfatlard.size.back", "Keep %s", project.n())));
		}
		if (notice != null) notice(screen, notice, PAD, noticeTop, width - PAD * 2);
		int shown = 0;
		for (int n = Miniature.MIN_SIZE; n <= Miniature.MAX_SIZE; n++) {
			int x = PAD + (shown % COLUMNS) * (BUTTON + GAP);
			int y = sizesTop + (shown / COLUMNS) * (BUTTON + GAP);
			screen.button("n" + n, x, y, BUTTON, BUTTON, n == project.n()
				? Map.of(ComponentType.PROP_LABEL, Integer.toString(n), ComponentType.PROP_ENABLED, "false")
				: Map.of(ComponentType.PROP_LABEL, Integer.toString(n)));
			shown++;
		}
		return screen;
	}

	/** Where things go on each tab, and which go with which: kept with the slots to swap the tabs in place. */
	private static final class Layout {
		String screenId;
		final List<String> build = new ArrayList<>();
		final List<String> copy = new ArrayList<>();
		int functionX, functionBuildY, functionCopyY, copyInX, copyOutX, copyY;
		/** The materials list: the first row showing, and the most it can be scrolled. */
		int materialsOffset, materialsMax;
		/** What the screen says the last press came to, if anything. */
		String notice = "";
		/** Ticks until it gives its place back to the build. */
		int noticeLeft;
		int height;

		/** Whether a part of the Build tab has its place while that tab is up: the notice and the build share one. */
		boolean shows(String id) {
			return id.equals("notice") ? !notice.isEmpty() : notice.isEmpty() || !id.startsWith("preview");
		}
	}

	/**
	 * The materials list moved to start at this row, held to its ends, and its buttons each pressable
	 * only while there is further to go. {@code send} moves the list too; a move the list made itself
	 * is already shown.
	 */
	private static void scrollMaterials(BenchSlots open, int offset, boolean send) {
		Layout layout = open.layout;
		if (layout.materialsMax <= 0) return;
		int now = Math.clamp(offset, 0, layout.materialsMax);
		if (now == layout.materialsOffset && !send) return;
		layout.materialsOffset = now;
		List<ComponentUpdate> updates = new ArrayList<>();
		if (send) updates.add(new ComponentUpdateBuilder("materials").prop(ComponentType.PROP_SCROLL_OFFSET, String.valueOf(now)).build());
		updates.add(new ComponentUpdateBuilder("materials_up").prop(ComponentType.PROP_ENABLED, String.valueOf(now > 0)).build());
		updates.add(new ComponentUpdateBuilder("materials_down").prop(ComponentType.PROP_ENABLED, String.valueOf(now < layout.materialsMax)).build());
		PandoricalApi.screens().update(open.viewer, layout.screenId, updates);
	}

	/** What the bench screen this player has open says their last press came to, blank for nothing: for tests. */
	public static String noticeShown(ServerPlayer player) {
		BenchSlots open = viewing.get(player.getUUID());
		return open == null ? "" : open.layout.notice;
	}

	/** Which row the materials list this player has open starts at: for tests. */
	public static int materialsScrolledTo(ServerPlayer player) {
		BenchSlots open = viewing.get(player.getUUID());
		return open == null ? -1 : open.layout.materialsOffset;
	}

	private static Map<String, String> props(Map<String, String> props, List<String> tab, String id, boolean shown) {
		tab.add(id);
		if (shown) return props;
		Map<String, String> hidden = new HashMap<>(props);
		hidden.put(ComponentType.PROP_VISIBLE, "false");
		return hidden;
	}

	private static ScreenBuilder mainScreen(ServerLevel level, int plot, Ledger.Project project, Layout layout, Notice notice, String preview, int window) {
		List<Item> materials = project.materials();
		boolean low = window < ROOMY;
		int shownMaterials = low ? SHOWN_MATERIALS - 1 : SHOWN_MATERIALS;
		int top = 30;
		int rightX = PAD + LEFT + COLUMN_GAP;
		int rightWidth = WIDTH - PAD - rightX;
		int optionsTop = top + shownMaterials * ROW + GAP;
		int facesTop = optionsTop + 14;
		int textureTop = facesTop + 14;
		int functionTop = textureTop + 16;
		int handleTop = functionTop + 22;
		int buttonsTop = top + 18 + GAP;
		int insideTop = buttonsTop + 3 * (20 + GAP);
		int copyCostTop = top + 66;
		int costRows = (SHOWN_COST + 2) / 2;
		int noticeTop = insideTop + 20;
		int packTop = Math.max(handleTop + 20, copyCostTop + costRows * 10) + (low ? 0 : GAP);
		int height = packTop + 3 * 18 + 4 + 18 + PAD;
		layout.height = height;
		List<String> build = layout.build;
		List<String> copy = layout.copy;
		ScreenBuilder screen = new ScreenBuilder(MAIN).size(WIDTH, height).title("Miniature bench").container(BenchSlots.SIZE, true);
		screen.panel("frame", 0, 0, WIDTH, height, Map.of());
		long n = project.n();
		screen.text("heading", PAD, PAD, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.heading", "Cut %s to a side", n),
			ComponentType.PROP_COLOR, DARK));
		screen.text("note", PAD, PAD + 12, Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.note", "A block loaded is %s cells. Right-click with blocks to load.", n * n * n),
			ComponentType.PROP_COLOR, GREY));
		int tabsLeft = WIDTH - PAD - 2 * TAB - GAP;
		screen.button("tab_build", tabsLeft, PAD - 3, TAB, 13, Map.of(
			ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.tab_build", "Build"),
			ComponentType.PROP_ENABLED, "false"));
		screen.button("tab_copy", tabsLeft + TAB + GAP, PAD - 3, TAB, 13, Map.of(
			ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.tab_copy", "Copy")));

		// --- Build, left: what it holds, then the choices for the miniature ---
		if (materials.isEmpty()) {
			screen.text("empty", PAD, top + 4, props(Map.of(
				ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.nothing", "Nothing loaded yet."),
				ComponentType.PROP_COLOR, GREY), build, "empty", true));
		} else {
			boolean scrolls = materials.size() > shownMaterials;
			// Room on the right for the scroll buttons, when there is anything to scroll.
			int listWidth = LEFT - (scrolls ? ARROW + GAP : 0);
			int textWidth = listWidth - 20 - (scrolls ? 8 : 0);
			List<ComponentDef> rows = new ArrayList<>();
			for (int i = 0; i < materials.size(); i++) {
				Item item = materials.get(i);
				long cells = project.cells(item);
				long blocks = cells / project.cellsPerBlock();
				int y = i * ROW;
				rows.add(new ComponentBuilder("icon" + i, ComponentType.ITEM_ICON).bounds(0, y, 16, 16)
					.prop(ComponentType.PROP_ITEM_ID, BuiltInRegistries.ITEM.getKey(item).toString())
					.prop(ComponentType.PROP_ITEM_COUNT, "1").build());
				rows.add(new ComponentBuilder("count" + i, ComponentType.TEXT).pos(20, y + 4)
					.prop(ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.material", "%s: %s cells (%s whole)", new ItemStack(item).getHoverName().getString(), cells, blocks))
					.prop(ComponentType.PROP_COLOR, DARK)
					.prop(ComponentType.PROP_WRAP_WIDTH, String.valueOf(textWidth))
					.prop(ComponentType.PROP_MAX_LINES, "1").build());
			}
			build.add("materials");
			screen.scrollPanel("materials", PAD, top, listWidth, shownMaterials * ROW, Map.of(
				"item_height", String.valueOf(ROW),
				"visible_items", String.valueOf(shownMaterials),
				"total_items", String.valueOf(materials.size()),
				"scroll_offset", "0",
				"show_scrollbar", String.valueOf(scrolls)), rows);
			if (scrolls) {
				layout.materialsMax = materials.size() - shownMaterials;
				int arrowX = PAD + LEFT - ARROW;
				screen.button("materials_up", arrowX, top, ARROW, 14, props(Map.of(
					ComponentType.PROP_LABEL, "^",
					ComponentType.PROP_TOOLTIP, text("minicraft-justfatlard.bench.materials_up", "Scroll up"),
					ComponentType.PROP_ENABLED, "false"), build, "materials_up", true));
				screen.button("materials_down", arrowX, top + shownMaterials * ROW - 14, ARROW, 14, props(Map.of(
					ComponentType.PROP_LABEL, "v",
					ComponentType.PROP_TOOLTIP, text("minicraft-justfatlard.bench.materials_down", "Scroll down")), build, "materials_down", true));
			}
		}

		screen.button("redstone", PAD, optionsTop, LEFT, 12, props(Map.of(ComponentType.PROP_LABEL, project.redstone()
			? text("minicraft-justfatlard.bench.redstone_on", "Responds to redstone: yes")
			: text("minicraft-justfatlard.bench.redstone_off", "Responds to redstone: no")), build, "redstone", true));
		// A chip's faces, one button each, cycled: nothing, power in, signal out.
		int faceWidth = (LEFT - GAP * (FACES.length - 1)) / FACES.length;
		for (int i = 0; i < FACES.length; i++) {
			Direction face = FACES[i];
			Ledger.Pin pin = project.pin(face);
			String id = "face_" + face.getSerializedName();
			screen.button(id, PAD + i * (faceWidth + GAP), facesTop, faceWidth, 12, props(Map.of(
				ComponentType.PROP_LABEL, faceLabel(face, pin),
				ComponentType.PROP_TOOLTIP, faceTooltip(face, pin)), build, id, true));
		}
		screen.button("texture", PAD, textureTop, LEFT, 12, props(Map.of(ComponentType.PROP_LABEL, project.wholeTexture()
			? text("minicraft-justfatlard.bench.texture_whole", "Texture: full scale")
			: text("minicraft-justfatlard.bench.texture_tiny", "Texture: tiny blocks")), build, "texture", true));
		screen.text("handle", PAD, handleTop, props(Map.of(
			ComponentType.PROP_TEXT, project.handle() != null
				? text("minicraft-justfatlard.bench.handle_on", "Handle: marked")
				: text("minicraft-justfatlard.bench.handle_off", "Handle: none (mark one on the bench beside the box)"),
			ComponentType.PROP_COLOR, DARK,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(LEFT),
			ComponentType.PROP_MAX_LINES, "2"), build, "handle", true));
		ItemStack function = project.function();
		// One grid for the functional slot, moved between the tabs: two would fight over the slot.
		layout.functionX = PAD;
		layout.functionBuildY = functionTop;
		screen.inventoryGrid("function", PAD, functionTop, 1, 1, BenchSlots.FUNCTION, Map.of(ComponentType.PROP_INTERP_TICKS, "1"));
		screen.text("function_note", PAD + 22, functionTop + (function.isEmpty() ? 0 : 5), props(Map.of(
			ComponentType.PROP_TEXT, function.isEmpty()
				? text("minicraft-justfatlard.bench.function_off", "Works as: nothing (put a crafting table, chest or cushion here)")
				: text("minicraft-justfatlard.bench.function_on", "Works as: %s", function.getHoverName().getString()),
			ComponentType.PROP_COLOR, DARK,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(LEFT - 22),
			ComponentType.PROP_MAX_LINES, "2"), build, "function_note", true));

		// --- Build, right: the name, what to do, and who is in the box ---
		screen.text("name_label", rightX, top + 5, props(Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.bench.name", "Name:"),
			ComponentType.PROP_COLOR, DARK), build, "name_label", true));
		build.add("name");
		screen.component(new ComponentBuilder("name", ComponentType.TEXT_INPUT)
			.bounds(rightX + 34, top, rightWidth - 34, 18)
			.prop(ComponentType.PROP_VALUE, project.name())
			.prop(ComponentType.PROP_MAX_LENGTH, String.valueOf(Bench.MAX_NAME))
			.prop(ComponentType.PROP_PLACEHOLDER, text("minicraft-justfatlard.bench.name_hint", "None (optional)")));
		int half = (rightWidth - GAP) / 2;
		screen.button("enter", rightX, buttonsTop, half, 20, props(Map.of(ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.enter", "Step in")), build, "enter", true));
		screen.button("finish", rightX + half + GAP, buttonsTop, rightWidth - half - GAP, 20, props(Map.of(ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.finish", "Finish")), build, "finish", true));
		screen.button("withdraw", rightX, buttonsTop + 20 + GAP, rightWidth, 20, props(Map.of(ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.withdraw", "Take out what is left")), build, "withdraw", true));
		// Always offered: pressed with somebody in the box or something built in it, it says which.
		screen.button("resize", rightX, buttonsTop + 2 * (20 + GAP), rightWidth, 20, props(Map.of(ComponentType.PROP_LABEL, text("minicraft-justfatlard.bench.resize", "Choose another size")), build, "resize", true));
		screen.text("inside", rightX, insideTop, props(Map.of(
			ComponentType.PROP_TEXT, inside(project),
			ComponentType.PROP_COLOR, GREY,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(rightWidth),
			ComponentType.PROP_MAX_LINES, "2"), build, "inside", true));

		if (notice != null) {
			layout.notice = notice.text();
			layout.noticeLeft = 100 + 2 * notice.text().length();
			notice(screen, notice, rightX, noticeTop, rightWidth);
			build.add("notice");
		}

		// --- Build, beside the pack: the build as it stands, or for a while what the last press came to.
		// One place for both, so the screen is no taller for having something to say.
		int previewLeft = rightX, previewTop = noticeTop, previewWidth = rightWidth, previewHeight = height - PAD - noticeTop;
		boolean previewing = notice == null;
		screen.panel("preview_back", previewLeft, previewTop, previewWidth, previewHeight, props(Map.of(ComponentType.PROP_BACKGROUND, "#8B8B8B"), build, "preview_back", previewing));
		build.add("preview");
		screen.component(new ComponentBuilder("preview", ComponentType.ITEM_VIEW).bounds(previewLeft, previewTop, previewWidth, previewHeight)
			.prop(ComponentType.PROP_ITEM_ID, Bench.shows(preview) ? MINIATURE_ID : "")
			.prop(ComponentType.PROP_ITEM_COMPONENTS, Bench.shows(preview) ? preview : "")
			.prop(ComponentType.PROP_VISIBLE, String.valueOf(previewing))
			.prop(ComponentType.PROP_FALLBACK, ComponentType.ITEM_ICON));
		screen.component(new ComponentBuilder("preview_note", ComponentType.TEXT).bounds(previewLeft + 4, previewTop + previewHeight / 2 - 10, previewWidth - 8, 20)
			.props(props(Map.of(
				ComponentType.PROP_TEXT, previewNote(preview),
				ComponentType.PROP_COLOR, DARK,
				ComponentType.PROP_ALIGN, "center",
				ComponentType.PROP_WRAP_WIDTH, String.valueOf(previewWidth - 8),
				ComponentType.PROP_MAX_LINES, "3"), build, "preview_note", previewing)));
		screen.component(new ComponentBuilder("preview_light", ComponentType.TEXT).bounds(previewLeft + 4, previewTop + previewHeight - 11, previewWidth - 8, 9)
			.props(props(Map.of(
				ComponentType.PROP_TEXT, previewLight(preview, level.registryAccess()),
				ComponentType.PROP_COLOR, "#FFFF55",
				ComponentType.PROP_SHADOW, "true",
				ComponentType.PROP_ALIGN, "center"), build, "preview_light", previewing)));

		// --- Copy: built hidden, its two grids away from the screen until the tab is shown ---
		layout.copyY = top;
		layout.copyInX = PAD;
		layout.copyOutX = WIDTH - PAD - 18;
		layout.functionCopyY = top + 22;
		screen.inventoryGrid("copy_in", AWAY, layout.copyY, 1, 1, BenchSlots.COPY_IN, Map.of(ComponentType.PROP_INTERP_TICKS, "1", ComponentType.PROP_VISIBLE, "false"));
		screen.inventoryGrid("copy_out", AWAY, layout.copyY, 1, 1, BenchSlots.COPY_OUT, Map.of(ComponentType.PROP_INTERP_TICKS, "1", ComponentType.PROP_VISIBLE, "false"));
		screen.text("copy_in_label", PAD + 22, top + 5, props(Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.copy.original", "Miniature"),
			ComponentType.PROP_COLOR, DARK), copy, "copy_in_label", false));
		screen.text("copy_arrow", WIDTH / 2 - 6, top + 5, props(Map.of(
			ComponentType.PROP_TEXT, "->",
			ComponentType.PROP_COLOR, DARK), copy, "copy_arrow", false));
		screen.text("copy_out_label", layout.copyOutX - 30, top + 5, props(Map.of(
			ComponentType.PROP_TEXT, text("minicraft-justfatlard.copy.copy", "Copy"),
			ComponentType.PROP_COLOR, DARK), copy, "copy_out_label", false));
		screen.text("copy_function", PAD + 22, layout.functionCopyY + 5, props(Map.of(
			ComponentType.PROP_TEXT, "", ComponentType.PROP_COLOR, DARK), copy, "copy_function", false));
		screen.text("copy_status", PAD, top + 44, props(Map.of(
			ComponentType.PROP_TEXT, "", ComponentType.PROP_COLOR, DARK), copy, "copy_status", false));
		screen.text("copy_size", PAD, top + 55, props(Map.of(
			ComponentType.PROP_TEXT, "", ComponentType.PROP_COLOR, GREY), copy, "copy_size", false));
		int costWidth = (WIDTH - PAD * 2 - COLUMN_GAP) / 2;
		for (int i = 0; i <= SHOWN_COST; i++) {
			screen.text("cost" + i, PAD + (i / costRows) * (costWidth + COLUMN_GAP), copyCostTop + (i % costRows) * 10, props(Map.of(
				ComponentType.PROP_TEXT, "", ComponentType.PROP_COLOR, DARK,
				ComponentType.PROP_WRAP_WIDTH, String.valueOf(costWidth),
				ComponentType.PROP_MAX_LINES, "1"), copy, "cost" + i, false));
		}

		int packLeft = PAD;
		screen.inventoryGrid("pack", packLeft, packTop, 3, 9, BenchSlots.SIZE);
		screen.inventoryGrid("hotbar", packLeft, packTop + 3 * 18 + 4, 1, 9, BenchSlots.SIZE + 27);
		return screen;
	}

	/**
	 * Show one tab or the other, in place: the other tab's parts hidden, the grids moved so only
	 * this tab's slots are on the screen. A miniature left in the copy slot stays there, hidden,
	 * until the Copy tab is shown again or the screen is closed.
	 */
	public static void showTab(ServerPlayer player, boolean copying) {
		BenchSlots open = viewing.get(player.getUUID());
		if (open == null || !open.stillHere()) return;
		open.copying = copying;
		Layout layout = open.layout;
		List<ComponentUpdate> updates = new ArrayList<>();
		for (String id : layout.build) {
			ComponentUpdateBuilder update = new ComponentUpdateBuilder(id).prop(ComponentType.PROP_VISIBLE, !copying && layout.shows(id));
			// The list rereads its offset with any update, so it is sent where it is now.
			if (id.equals("materials")) update.prop(ComponentType.PROP_SCROLL_OFFSET, String.valueOf(layout.materialsOffset));
			updates.add(update.build());
		}
		for (String id : layout.copy) updates.add(new ComponentUpdateBuilder(id).prop(ComponentType.PROP_VISIBLE, copying).build());
		updates.add(new ComponentUpdateBuilder("function").pos(layout.functionX, copying ? layout.functionCopyY : layout.functionBuildY).build());
		updates.add(new ComponentUpdateBuilder("copy_in").pos(copying ? layout.copyInX : AWAY, layout.copyY).prop(ComponentType.PROP_VISIBLE, copying).build());
		updates.add(new ComponentUpdateBuilder("copy_out").pos(copying ? layout.copyOutX : AWAY, layout.copyY).prop(ComponentType.PROP_VISIBLE, copying).build());
		updates.add(new ComponentUpdateBuilder("tab_build").prop(ComponentType.PROP_ENABLED, copying).build());
		updates.add(new ComponentUpdateBuilder("tab_copy").prop(ComponentType.PROP_ENABLED, !copying).build());
		PandoricalApi.screens().update(player, layout.screenId, updates);
		open.sent.keySet().removeIf(id -> !id.equals("preview"));
		refresh(open);
	}

	/** Who is building in the box now, for the Build tab; blank when nobody is. */
	private static String inside(Ledger.Project project) {
		if (project == null) return "";
		if (project.capturing()) return text("minicraft-justfatlard.bench.trying", "Trying a build out...");
		if (project.occupants().isEmpty()) return "";
		return text("minicraft-justfatlard.bench.inside", "Building here: %s", Bench.whoInside(project));
	}

	/** Who is building, as it is now, sent only when it changed: people step in and out with the screen open. */
	private static void refreshInside(BenchSlots open) {
		String now = inside(open.project());
		if (now.equals(open.sent.get("inside"))) return;
		open.sent.put("inside", now);
		PandoricalApi.screens().update(open.viewer, open.layout.screenId,
			List.of(new ComponentUpdateBuilder("inside").prop(ComponentType.PROP_TEXT, now).build()));
	}

	private static final String MINIATURE_ID = BuiltInRegistries.ITEM.getKey(Main.MINIATURE_ITEM).toString();

	/** In place of a build that cannot be shown: that there is none yet, or that there is too much in it. */
	private static String previewNote(String preview) {
		if (Bench.shows(preview)) return "";
		return preview.equals(Bench.NOTHING_BUILT) ? text("minicraft-justfatlard.bench.preview_empty", "Nothing built yet") : text("minicraft-justfatlard.bench.preview_too_many", "Too much in it to show here");
	}

	/** Only a build that gives light is shown with a block state. */
	public static boolean givesLight(String preview, net.minecraft.core.HolderLookup.Provider registries) {
		if (!Bench.shows(preview)) return false;
		return justfatlard.pandorical.api.ItemIcons.read(preview, registries).map(build -> {
			ItemStack stack = new ItemStack(Main.MINIATURE_ITEM);
			stack.applyComponents(build);
			return stack.has(net.minecraft.core.component.DataComponents.BLOCK_STATE);
		}).orElse(false);
	}

	private static String previewLight(String preview, net.minecraft.core.HolderLookup.Provider registries) {
		return givesLight(preview, registries) ? text("minicraft-justfatlard.bench.gives_light", "Gives off light") : "";
	}

	/** The build as it stands, looked at once a second while anybody is in the box, and once more after the last steps out; sent only when it changed. */
	private static void refreshPreview(BenchSlots open, int tick) {
		Ledger.Project project = open.project();
		if (project == null || project.capturing() || project.n() == 0) return;
		boolean building = project.busy(), left = open.wasBuilding && !building;
		open.wasBuilding = building;
		if (!left && !(building && tick % 20 == 0)) return;
		String now = Bench.preview(open.level, open.plot, project);
		if (now.equals(open.sent.get("preview"))) return;
		open.sent.put("preview", now);
		boolean shows = Bench.shows(now);
		PandoricalApi.screens().update(open.viewer, open.layout.screenId, List.of(
			new ComponentUpdateBuilder("preview").prop(ComponentType.PROP_ITEM_ID, shows ? MINIATURE_ID : "").prop(ComponentType.PROP_ITEM_COMPONENTS, shows ? now : "").build(),
			new ComponentUpdateBuilder("preview_note").prop(ComponentType.PROP_TEXT, previewNote(now)).build(),
			new ComponentUpdateBuilder("preview_light").prop(ComponentType.PROP_TEXT, previewLight(now, open.level.registryAccess())).build()));
	}

	/** What the last press came to, long enough on the screen to be read, gives its place back to the build. */
	private static void retireNotice(BenchSlots open, int ticks) {
		Layout layout = open.layout;
		if (layout.notice.isEmpty() || (layout.noticeLeft -= ticks) > 0) return;
		layout.notice = "";
		if (open.copying) return;
		PandoricalApi.screens().update(open.viewer, layout.screenId, java.util.stream.Stream.of("notice", "preview_back", "preview", "preview_note", "preview_light")
			.map(id -> new ComponentUpdateBuilder(id).prop(ComponentType.PROP_VISIBLE, layout.shows(id)).build()).toList());
	}

	/** How tall the bench screen this player has open is: for tests. */
	public static int heightShown(ServerPlayer player) {
		BenchSlots open = viewing.get(player.getUUID());
		return open == null ? 0 : open.layout.height;
	}

	/** What the bench this player has open last showed of the build, as {@link Bench#preview} gives it: for tests. */
	public static String previewShown(ServerPlayer player) {
		BenchSlots open = viewing.get(player.getUUID());
		return open == null ? "" : open.sent.getOrDefault("preview", "");
	}

	/** The copy's lines as they are now, sent only where they changed. */
	static void refresh(BenchSlots open) {
		if (!open.copying) return;
		Copying.Offer offer = open.offer();
		Optional<Copying.Plan> plan = open.plan();
		Map<String, String[]> lines = new LinkedHashMap<>();
		String statusColor = switch (offer.why()) {
			case READY -> GREEN;
			case EMPTY -> GREY;
			default -> RED;
		};
		Ledger.Project here = open.project();
		Component reason = offer.why() == Copying.Why.BUSY && here != null ? Bench.busyMessage(here) : Copying.reason(offer);
		lines.put("copy_status", new String[] {reason.getString(), statusColor});
		String function;
		String functionColor = DARK;
		if (plan.isEmpty()) {
			function = text("minicraft-justfatlard.copy.function", "Functional slot");
			functionColor = GREY;
		} else if (offer.needs().isPresent()) {
			boolean has = offer.function().isPresent();
			Item needed = offer.needs().get();
			function = Worn.carries(needed)
				? text("minicraft-justfatlard.copy.function_needed_worn", "Worn or held as %s: %s goes here, spent on the copy",
					needed.getDefaultInstance().getHoverName().getString(), Copying.needName(needed).getString())
				: text("minicraft-justfatlard.copy.function_needed", "Works as %s: %s goes here, spent on the copy",
					needed.getDefaultInstance().getHoverName().getString(), Copying.needName(needed).getString());
			if (!has) functionColor = RED;
		} else {
			function = text("minicraft-justfatlard.copy.function_none", "Works as nothing: no block needed");
			functionColor = GREY;
		}
		lines.put("copy_function", new String[] {function, functionColor});
		Ledger.Project project = open.project();
		String size = "";
		if (plan.isPresent() && project != null && project.n() != 0) {
			size = plan.get().n() == project.n()
				? text("minicraft-justfatlard.copy.cost", "Cost, in cells as this bench cuts them, and what it holds:")
				: text("minicraft-justfatlard.copy.cost_converted", "Cut %s to a side, this bench %s: cost converted, rounded up",
					plan.get().n(), project.n());
		}
		lines.put("copy_size", new String[] {size, GREY});
		List<Copying.Line> costs = offer.lines();
		for (int i = 0; i <= SHOWN_COST; i++) {
			String line = "";
			String color = DARK;
			if (i < SHOWN_COST && i < costs.size()) {
				Copying.Line cost = costs.get(i);
				line = text("minicraft-justfatlard.copy.line", "%s: %s needed, %s held", new ItemStack(cost.item()).getHoverName().getString(), cost.cost(), cost.held());
				if (!cost.enough()) color = RED;
			} else if (i == SHOWN_COST && costs.size() > SHOWN_COST) {
				long short_ = costs.subList(SHOWN_COST, costs.size()).stream().filter(c -> !c.enough()).count();
				line = text("minicraft-justfatlard.copy.more", "and %s more, %s of them short", costs.size() - SHOWN_COST, short_);
				if (short_ > 0) color = RED;
			}
			lines.put("cost" + i, new String[] {line, color});
		}
		List<ComponentUpdate> updates = new ArrayList<>();
		lines.forEach((id, value) -> {
			String was = open.sent.get(id);
			String now = value[0] + "|" + value[1];
			if (now.equals(was)) return;
			open.sent.put(id, now);
			updates.add(new ComponentUpdateBuilder(id).prop(ComponentType.PROP_TEXT, value[0]).prop(ComponentType.PROP_COLOR, value[1]).build());
		});
		if (!updates.isEmpty()) PandoricalApi.screens().update(open.viewer, open.layout.screenId, updates);
	}

	/**
	 * Four times a second for every open bench: closed if the bench is gone or its viewer has
	 * walked off (giving back what is in the copy slot), and the copy's lines kept current, as
	 * another player at the same bench may have changed what it holds.
	 */
	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0 || viewing.isEmpty()) return;
		for (BenchSlots open : List.copyOf(viewing.values())) {
			if (!(open.viewer.containerMenu instanceof PandoricalMenu menu) || menu.getModContainer() != open) {
				viewing.remove(open.viewer.getUUID(), open);
				continue;
			}
			if (!open.stillHere()) {
				open.viewer.closeContainer();
				continue;
			}
			refreshInside(open);
			retireNotice(open, 5);
			refreshPreview(open, server.getTickCount());
			refresh(open);
		}
	}

	/**
	 * The bench's slots, as one viewer sees them. The functional slot is a window on the ledger:
	 * one block, of a kind a miniature can work as, kept by the project, and shut while a capture
	 * runs, when what is in it is about to be spent. The copy slot is the viewer's own, given back
	 * as the screen closes. The copy shows only while the bench can pay for it, and is paid for
	 * at the moment it is taken, however it is taken: a click, a shift-click, a number key, a drop.
	 */
	static final class BenchSlots implements Container {
		static final int FUNCTION = 0;
		static final int COPY_IN = 1;
		static final int COPY_OUT = 2;
		static final int SIZE = 3;

		final ServerPlayer viewer;
		private final ServerLevel level;
		private final BlockPos bench;
		private final Ledger ledger;
		private final int plot;
		final Layout layout;
		/** Whether the Copy tab is shown; the copy slot takes a miniature only then. */
		boolean copying;
		/** What was last sent for each of the copy's lines. */
		final Map<String, String> sent = new HashMap<>();
		/** Whether anybody was in the box when its build was last looked at. */
		boolean wasBuilding;

		private ItemStack input = ItemStack.EMPTY;
		/** The original as read, for as long as it is the one in the slot. */
		private ItemStack readFrom;
		private Optional<Copying.Plan> plan = Optional.empty();
		/** The copy as shown in the slot, the same stack each time it is asked for until it is taken or changes. */
		private ItemStack shown;
		private Optional<ItemStack> shownFunction = Optional.empty();

		/** Whether the copy shown was made with this in the functional slot: a stack worn more since makes another. */
		private static boolean sameFunction(Optional<ItemStack> shown, Optional<ItemStack> now) {
			if (shown.isEmpty() || now.isEmpty()) return shown.isEmpty() == now.isEmpty();
			return ItemStack.isSameItemSameComponents(shown.get(), now.get());
		}
		/** The tick a copy was last taken in: a shift-click takes one, not as many as the bench can pay for. */
		private int takenAt = -1;

		BenchSlots(ServerPlayer viewer, ServerLevel level, BlockPos bench, int plot, Layout layout) {
			this.viewer = viewer;
			this.level = level;
			this.bench = bench;
			this.ledger = Ledger.get(level.getServer());
			this.plot = plot;
			this.layout = layout;
		}

		private Ledger.Project open() {
			Ledger.Project project = ledger.project(plot);
			return project == null || project.capturing() ? null : project;
		}

		/** The bench is where it was, still this project's, and its viewer is at it. */
		boolean stillHere() {
			return !viewer.isRemoved() && viewer.level() == level
				&& viewer.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(bench)) <= REACH * REACH
				&& level.getBlockEntity(bench) instanceof BenchBlockEntity entity && entity.plot() == plot
				&& ledger.project(plot) != null;
		}

		/** The project, or null if the bench is gone or its viewer has left it. */
		Ledger.Project project() {
			return stillHere() ? ledger.project(plot) : null;
		}

		Optional<Copying.Plan> plan() {
			if (input != readFrom) {
				readFrom = input;
				plan = input.isEmpty() ? Optional.empty() : Copying.plan(input);
				shown = null;
			}
			return plan;
		}

		Copying.Offer offer() {
			return Copying.offer(project(), plan());
		}

		@Override
		public int getContainerSize() {
			return SIZE;
		}

		@Override
		public boolean isEmpty() {
			return getItem(FUNCTION).isEmpty() && input.isEmpty();
		}

		/** The functional slot shown empty while shut, so nothing can be taken from it or moved out of it. */
		@Override
		public ItemStack getItem(int slot) {
			switch (slot) {
				case FUNCTION -> {
					Ledger.Project project = open();
					return project == null ? ItemStack.EMPTY : project.function();
				}
				case COPY_IN -> {
					return input;
				}
				case COPY_OUT -> {
					return showing();
				}
				default -> {
					return ItemStack.EMPTY;
				}
			}
		}

		/** The copy, while the Copy tab is shown and the bench can pay for it right now; otherwise nothing. */
		private ItemStack showing() {
			if (!copying || takenAt == level.getServer().getTickCount()) return ItemStack.EMPTY;
			Copying.Offer offer = offer();
			if (!offer.ready()) {
				shown = null;
				return ItemStack.EMPTY;
			}
			if (shown == null || shown.isEmpty() || !sameFunction(shownFunction, offer.function())) {
				shown = Copying.copyOf(input, plan.get(), offer.function(), level.registryAccess());
				shownFunction = offer.function();
			}
			return shown;
		}

		/**
		 * Pay for the copy now, if the bench still can, and give it: everything checked again here,
		 * on the server, at the moment of taking. Nothing is spent and nothing given if not.
		 */
		private ItemStack take() {
			if (!copying || takenAt == level.getServer().getTickCount() || !stillHere() || plan().isEmpty()) return ItemStack.EMPTY;
			Optional<Optional<ItemStack>> paid = Copying.charge(ledger, plot, plan.get());
			if (paid.isEmpty()) {
				shown = null;
				return ItemStack.EMPTY;
			}
			ItemStack made = shown != null && !shown.isEmpty() && sameFunction(shownFunction, paid.get()) ? shown : Copying.copyOf(input, plan.get(), paid.get(), level.registryAccess());
			shown = null;
			takenAt = level.getServer().getTickCount();
			level.playSound(null, bench, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1.0F, 1.4F);
			return made;
		}

		@Override
		public ItemStack removeItem(int slot, int count) {
			if (count <= 0) return ItemStack.EMPTY;
			switch (slot) {
				case FUNCTION -> {
					Ledger.Project project = open();
					if (project == null || project.function().isEmpty()) return ItemStack.EMPTY;
					ItemStack taken = project.function();
					ledger.setFunction(plot, ItemStack.EMPTY);
					return taken;
				}
				case COPY_IN -> {
					ItemStack taken = input;
					input = ItemStack.EMPTY;
					return taken;
				}
				case COPY_OUT -> {
					return take();
				}
				default -> {
					return ItemStack.EMPTY;
				}
			}
		}

		/** Never the copy: it is only ever had by being taken, and paid for. */
		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			return slot == COPY_OUT ? ItemStack.EMPTY : removeItem(slot, 1);
		}

		/**
		 * The copy slot emptied by the menu itself is the copy shown having gone into the
		 * viewer's pack (a shift-click, a number key): it is paid for here. Checked a moment
		 * before as it was shown, in the same click; should it somehow no longer be payable, the
		 * copy is taken back off the viewer rather than had for nothing.
		 */
		@Override
		public void setItem(int slot, ItemStack stack) {
			switch (slot) {
				case FUNCTION -> {
					if (open() != null) ledger.setFunction(plot, stack);
				}
				case COPY_IN -> input = stack;
				case COPY_OUT -> {
					if (!stack.isEmpty() || shown == null) return;
					ItemStack gone = shown;
					ItemStack snapshot = Copying.copyOf(input, plan.get(), shownFunction, level.registryAccess());
					if (take().isEmpty()) takeBack(gone, snapshot);
				}
				default -> {}
			}
		}

		private void takeBack(ItemStack gone, ItemStack snapshot) {
			LOGGER.warn("A copy left the bench at " + bench + " without being paid for; taking it back");
			var inventory = viewer.getInventory();
			for (int i = 0; i < inventory.getContainerSize(); i++) {
				ItemStack held = inventory.getItem(i);
				if (held == gone || !held.isEmpty() && ItemStack.isSameItemSameComponents(held, snapshot)) {
					inventory.removeItemNoUpdate(i);
					return;
				}
			}
			gone.setCount(0);
		}

		@Override
		public boolean canPlaceItem(int slot, ItemStack stack) {
			switch (slot) {
				case FUNCTION -> {
					Ledger.Project project = open();
					if (project == null || stack.is(Main.MINIATURE_ITEM)) return false;
					Component refused = Functions.refusal(stack);
					if (refused == null && project.handle() != null && project.function().isEmpty()) {
						refused = Component.translatableWithFallback("minicraft-justfatlard.function.has_handle", Bench.HANDLE_FIRST);
					}
					if (refused != null) viewer.sendOverlayMessage(refused);
					return refused == null;
				}
				case COPY_IN -> {
					return copying && Copying.plan(stack).isPresent();
				}
				default -> {
					return false;
				}
			}
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}

		@Override
		public void setChanged() {
			ledger.setDirty();
		}

		@Override
		public boolean stillValid(Player player) {
			return stillHere();
		}

		/** Closed, however it closed: the miniature in the copy slot back to its owner, as vanilla gives back a crafting grid. */
		@Override
		public void stopOpen(ContainerUser user) {
			viewing.remove(viewer.getUUID(), this);
			ItemStack back = input;
			input = ItemStack.EMPTY;
			shown = null;
			if (back.isEmpty()) return;
			boolean gone = viewer.isRemoved() && viewer.getRemovalReason() != Entity.RemovalReason.CHANGED_DIMENSION;
			if (gone || viewer.hasDisconnected()) viewer.drop(back, false, net.minecraft.util.Prediction.SERVER_ONLY);
			else viewer.getInventory().placeItemBackInInventory(back, net.minecraft.util.Prediction.SERVER_ONLY);
		}

		@Override
		public void clearContent() {}
	}

	private static void notice(ScreenBuilder screen, Notice notice, int x, int y, int width) {
		screen.text("notice", x, y, Map.of(
			ComponentType.PROP_TEXT, notice.text(),
			ComponentType.PROP_COLOR, notice.refused() ? RED : DARK,
			ComponentType.PROP_WRAP_WIDTH, String.valueOf(width),
			ComponentType.PROP_MAX_LINES, String.valueOf(NOTICE_LINES)));
	}

	private static String text(String key, String fallback, Object... args) {
		return Component.translatableWithFallback(key, fallback, args).getString();
	}
}
