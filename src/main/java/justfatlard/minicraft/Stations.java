package justfatlard.minicraft;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What stands on the workshop floor beside the box, for everyone building in it: along its west
 * side, facing it, the bench's console and the chests of what the bench holds; off its front right
 * corner, facing the front, the model on its stand and, when the build is to be worn, a figure
 * wearing it ({@link WorkshopModel}).
 *
 * <p>Set out from the box's size, kept as it should be once a second while anyone is in the box,
 * and taken up whenever the box is a size no longer, a chest for each {@link #SLOTS} materials.
 * Outside the box, where nothing is placed or broken but by this.
 *
 * <p>The chests are windows on the bench, as a builder's pack is: what they show is what the
 * bench holds, one slot to a material, as much as one stack shows. Taking from one takes nothing
 * from the bench, putting a stack back puts nothing in; placing in the box spends a cell, as it
 * always has, whoever holds the window. A block cut 16 to a side is 4096 cells, which no chest
 * could hold as items.
 */
public final class Stations {
	private Stations() {}

	public static final int SLOTS = 27;
	/** The model's stand: a post, the model a block over it. */
	static final BlockState STAND = Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState();
	/** The west column, two blocks off the box: the console at its south end, the chests north of it. */
	private static final int WEST = -3;

	/** Where the console stands: at the south end of the west column, beside where a builder arrives. */
	public static BlockPos console(int plot, int n) {
		return Workshop.origin(plot).offset(WEST, 0, n + 2);
	}

	/** Where the chest for this page of materials stands: north of the console, one after another. */
	public static BlockPos chest(int plot, int n, int page) {
		return Workshop.origin(plot).offset(WEST, 0, n + 1 - page);
	}

	/** How many chests the west column has room for, from beside the console to the floor's north edge. */
	static int chestRoom(int n) {
		return n + 1 + Workshop.MARGIN + 1;
	}

	/** Where the model's stand is: off the box's front right corner. */
	public static BlockPos stand(int plot, int n) {
		return Workshop.origin(plot).offset(n + 2, 0, n + 2);
	}

	/** Where the figure wearing the build stands: beside the stand, nearer the box. */
	public static BlockPos figure(int plot, int n) {
		return Workshop.origin(plot).offset(n + 2, 0, n);
	}

	/** How many chests a project wants: one for each {@link #SLOTS} materials it has held, at least one, as many as there is room for. */
	static int chests(Ledger.Project project) {
		int pages = Math.max(1, Math.ceilDiv(project.palette().size(), SLOTS));
		return Math.min(pages, chestRoom(project.n()));
	}

	/** Which page of materials the chest here shows; -1 if it is not one of the box's chests. */
	static int pageAt(int plot, Ledger.Project project, BlockPos pos) {
		for (int page = 0; page < chests(project); page++) if (chest(plot, project.n(), page).equals(pos)) return page;
		return -1;
	}

	/** Everything standing as it should for this box: set where it is missing or wrong, taken up where it no longer belongs. */
	static void keep(ServerLevel workshop, int plot, Ledger.Project project) {
		int n = project.n();
		Map<BlockPos, BlockState> want = new HashMap<>();
		want.put(console(plot, n), Main.BENCH.defaultBlockState());
		BlockState chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.EAST);
		for (int page = 0; page < chests(project); page++) want.put(chest(plot, n, page), chest);
		want.put(stand(plot, n), STAND);
		for (BlockPos at : every(plot)) {
			BlockState should = want.get(at);
			BlockState is = workshop.getBlockState(at);
			if (should != null) {
				if (is != should) workshop.setBlock(at, should, Block.UPDATE_CLIENTS);
			} else if (Workshop.inBox(at, plot, n, project.n())) {
				// A spot of a box this size: whatever stands there was built.
			} else if (isStation(is)) {
				workshop.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
	}

	/** All of it taken up, wherever any size of box would have had it: the box emptied for another size, or the bench gone. */
	static void clear(ServerLevel workshop, int plot) {
		for (BlockPos at : every(plot)) {
			if (isStation(workshop.getBlockState(at))) workshop.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	private static boolean isStation(BlockState state) {
		return state.is(Main.BENCH) || state.is(Blocks.CHEST) || state == STAND;
	}

	/** Every spot any size of box puts any of it. */
	private static List<BlockPos> every(int plot) {
		List<BlockPos> spots = new java.util.ArrayList<>();
		for (int n = Miniature.MIN_SIZE; n <= Miniature.MAX_SIZE; n++) {
			spots.add(console(plot, n));
			for (int page = 0; page < chestRoom(n); page++) spots.add(chest(plot, n, page));
			spots.add(stand(plot, n));
		}
		return spots.stream().distinct().toList();
	}

	// --- The chests ---

	/** Open the chest at this spot as a window on the bench, if it is one of this builder's box's. Whether it was. */
	static boolean openChest(ServerPlayer player, int plot, Ledger.Project project, BlockPos pos) {
		int page = pageAt(plot, project, pos);
		if (page < 0) return false;
		int pages = chests(project);
		Component title = pages == 1
			? Component.translatableWithFallback("minicraft-justfatlard.chest.title", "What the bench holds")
			: Component.translatableWithFallback("minicraft-justfatlard.chest.title_page", "What the bench holds (%s of %s)", page + 1, pages);
		Window window = new Window(player, plot, page, pos);
		player.openMenu(new SimpleMenuProvider((id, inventory, opener) -> new WindowMenu(id, inventory, window), title));
		return true;
	}

	/** Builders who closed a chest this tick. */
	private static final Set<UUID> closed = new HashSet<>();

	/**
	 * The whole pack sent again to whoever closed a chest. A client drops what is sent for a chest it
	 * has closed already, and the server takes it as had: a stack the pack was rid of just then
	 * ({@link Visits#refreshPack}) stayed in the builder's hand on their screen, and placed nothing.
	 */
	static void tick(MinecraftServer server) {
		if (closed.isEmpty()) return;
		for (UUID id : closed) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null && player.containerMenu == player.inventoryMenu) player.inventoryMenu.sendAllDataToRemote();
		}
		closed.clear();
	}

	/**
	 * A click on a window's slot acts once. The game repeats a shift-click until the slot is empty or the
	 * pack is full, and a dropped stack until the slot is empty, and a window's slot never empties: the
	 * first held the whole server for seconds where a mod lets stacks grow without end, the second would
	 * never have ended. Nothing dropped lies in the workshop, so a drop from a window does nothing.
	 */
	private static final class WindowMenu extends ChestMenu {
		WindowMenu(int id, Inventory inventory, Window window) {
			super(MenuType.GENERIC_9x3, id, inventory, window, SLOTS / 9);
		}

		@Override
		public void removed(Player player) {
			super.removed(player);
			if (player instanceof ServerPlayer) closed.add(player.getUUID());
		}

		@Override
		public void clicked(int slot, int button, ContainerInput input, Player player) {
			if (input == ContainerInput.THROW && slot >= 0 && slot < SLOTS) return;
			super.clicked(slot, button, input, player);
		}

		@Override
		public ItemStack quickMoveStack(Player player, int slot) {
			ItemStack moved = super.quickMoveStack(player, slot);
			return slot < SLOTS ? ItemStack.EMPTY : moved;
		}
	}

	/**
	 * One chest's page of the bench's materials: each slot one material, as much of it as a stack
	 * shows, with how much the bench holds written under it. What is taken is a window, as a pack's
	 * stacks are, and what is put in goes nowhere.
	 */
	private static final class Window implements Container {
		private final ServerPlayer viewer;
		private final int plot;
		private final int page;
		private final BlockPos at;

		Window(ServerPlayer viewer, int plot, int page, BlockPos at) {
			this.viewer = viewer;
			this.plot = plot;
			this.page = page;
			this.at = at.immutable();
		}

		private Ledger.Project project() {
			return Ledger.get(viewer.level().getServer()).project(plot);
		}

		private Item material(int slot) {
			Ledger.Project project = project();
			if (project == null) return null;
			List<Item> palette = project.palette();
			int index = page * SLOTS + slot;
			return slot >= 0 && slot < SLOTS && index < palette.size() ? palette.get(index) : null;
		}

		/** As much of it as one stack shows, and no more than the bench holds. */
		private int shown(Item item) {
			Ledger.Project project = project();
			return project == null ? 0 : (int) Math.min(project.cells(item), item.getDefaultMaxStackSize());
		}

		@Override
		public int getContainerSize() {
			return SLOTS;
		}

		@Override
		public boolean isEmpty() {
			for (int slot = 0; slot < SLOTS; slot++) if (!getItem(slot).isEmpty()) return false;
			return true;
		}

		@Override
		public ItemStack getItem(int slot) {
			Item item = material(slot);
			int count = item == null ? 0 : shown(item);
			if (count == 0) return ItemStack.EMPTY;
			ItemStack stack = new ItemStack(item, count);
			Ledger.Project project = project();
			long cells = project.cells(item);
			long perBlock = project.cellsPerBlock();
			Style plain = Style.EMPTY.withItalic(false).withColor(ChatFormatting.GRAY);
			stack.set(DataComponents.LORE, new ItemLore(List.of(
				Component.translatableWithFallback("minicraft-justfatlard.chest.holds", "The bench holds %s whole and %s cells more, %s cells a block",
					cells / perBlock, cells % perBlock, perBlock).withStyle(plain))));
			return stack;
		}

		/** A window of it, plain as a pack's: the bench keeps all it had. */
		@Override
		public ItemStack removeItem(int slot, int count) {
			Item item = material(slot);
			int shown = item == null ? 0 : shown(item);
			return shown == 0 ? ItemStack.EMPTY : new ItemStack(item, Math.min(count, shown));
		}

		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			return removeItem(slot, Integer.MAX_VALUE);
		}

		/** Put back: a window goes nowhere, and the bench has what it had. */
		@Override
		public void setItem(int slot, ItemStack stack) {}

		@Override
		public void setChanged() {}

		@Override
		public boolean stillValid(Player player) {
			Session session = player instanceof ServerPlayer builder ? Session.of(builder) : null;
			return session != null && session.plot() == plot && project() != null && player.isWithinBlockInteractionRange(at, 4.0);
		}

		@Override
		public void clearContent() {}
	}
}
