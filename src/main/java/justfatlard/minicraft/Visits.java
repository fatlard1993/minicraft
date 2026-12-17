package justfatlard.minicraft;

import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.Pack;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Going into the workshop and coming out, and what holds while a builder is there.
 *
 * <p>In there a builder is in survival, not creative: creative's inventory is endless, and the
 * whole point is building with what was loaded. They fly, blocks come away at a touch, they reach
 * a little further, and their pack holds their materials: one stack per material, each a window
 * onto that material's budget, topped up from it as it is spent. The budget is the record, never
 * the pack; the pack is emptied on the way out and what they came in with is put back.
 *
 * <p>Any number may build in one box at once. Each has their own pack put aside on their own
 * player, as one would; all of them build from the bench's one budget. Their windows are views of
 * it and nothing more: every place and break is checked against the ledger and changes it on the
 * server thread, one at a time, and everyone's windows are laid out again from it after each. An
 * item in a window is never material: nothing in the workshop counts it, it cannot leave, and it is
 * gone when its builder steps out.
 */
public final class Visits {
	private Visits() {}

	/** The pack's main slots: hotbar and the three rows above it. */
	private static final int PACK = Inventory.INVENTORY_SIZE;

	private static final Identifier FAST_HANDS = Identifier.fromNamespaceAndPath(Main.MOD_ID, "fast_hands");
	private static final Identifier LONG_ARMS = Identifier.fromNamespaceAndPath(Main.MOD_ID, "long_arms");

	// --- In and out ---

	/** Take this player into the plot's box. Says why not and returns false if they cannot go. */
	public static boolean enter(ServerPlayer player, int plot) {
		MinecraftServer server = player.level().getServer();
		Ledger ledger = Ledger.get(server);
		Ledger.Project project = ledger.project(plot);
		ServerLevel workshop = Workshop.level(server);
		if (project == null || workshop == null || player.isSpectator()) return false;
		if (project.n() == 0) return tell(player, "minicraft-justfatlard.enter.no_size", "Choose a size first.");
		if (Session.of(player) != null) return tell(player, "minicraft-justfatlard.enter.already", "You are already in a workshop.");
		if (PandoricalApi.dreams().dreaming(player)) return tell(player, "minicraft-justfatlard.enter.dreaming", "Not from a dream.");
		// A world whose mod holds the player's own things the way the workshop does (an arena, the
		// classroom): stepping in from one puts that mod's pack aside here, so it may only be done
		// where that mod lets it as a side trip, waiting for them rather than handing their real
		// pack back in the workshop, and calling them back before it ends. A PvP Dimensions demo
		// lets it; anywhere else there, the bench takes nobody in.
		RealmApi.Realm here = PandoricalApi.realms().of(player.level().dimension());
		if (here != null && here.has(RealmApi.Trait.HOLDS_PACK) && !here.id().equals(Workshop.REALM)
				&& !PandoricalApi.sideTrips().mayStepAside(player)) {
			return tell(player, "minicraft-justfatlard.enter.held", "Not from here: leave this world first.");
		}
		if (project.capturing()) {
			return tell(player, "minicraft-justfatlard.enter.trying", "A build is being tried out at this bench.");
		}

		player.stopRiding();
		Home home = Home.of(player);
		Session.set(player, new Session(plot, home, Pack.take(player, Session.PARTS)));
		ledger.arrive(plot, player.getUUID(), player.getName().getString());

		if (player.gameMode() != GameType.SURVIVAL) player.setGameMode(GameType.SURVIVAL);

		Workshop.prepare(workshop, plot, project.n());
		Stations.keep(workshop, plot, project);
		Vec3 arrival = Workshop.arrival(plot, project.n());
		PandoricalApi.visits().throughDoor(() ->
			player.teleportTo(workshop, arrival.x, arrival.y, arrival.z, Set.<Relative>of(), 180F, 20F, true));
		equip(player);
		player.getAbilities().flying = true;
		player.onUpdateAbilities();
		refreshPack(player, true);
		explainHandle(player);
		workshop.playSound(null, arrival.x, arrival.y, arrival.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.2F);
		return true;
	}

	/** Back to exactly where they stood, with exactly what they carried. */
	public static void leave(ServerPlayer player) {
		Session session = Session.of(player);
		if (session == null) return;
		MinecraftServer server = player.level().getServer();
		Home home = session.home();
		ServerLevel there = server.getLevel(home.dimension());
		if (there != null) {
			PandoricalApi.visits().throughDoor(() ->
				player.teleportTo(there, home.x(), home.y(), home.z(), Set.<Relative>of(), home.yaw(), home.pitch(), true));
		} else {
			// The world they came from is gone. Spawn always exists, and beats a sealed workshop.
			toSpawn(player);
		}
		// Crossing out of the workshop finishes the visit as it happens (see Main); finished once only.
		if (Session.of(player) != null) finish(player, session);
	}

	/** Everything about being in the workshop undone, wherever the player now is. */
	static void finish(ServerPlayer player, Session session) {
		Ledger ledger = Ledger.get(player.level().getServer());
		ledger.depart(session.plot(), player.getUUID());

		// Windows held anywhere but the pack go too: on the cursor, in the little crafting grid, in
		// another mod's added slot, or in a crafting table, stonecutter or anvil built in the box,
		// any of which the game would otherwise hand back to the restored pack as its screen closed.
		// Their own effects come back with the rest.
		session.pack().restore(player, true);
		marking.remove(player.getUUID());
		ranOut.remove(player.getUUID());
		seen.remove(player.getUUID());
		unequip(player);
		Session.set(player, null);
		player.containerMenu.broadcastChanges();
	}

	// --- While there ---

	/** Flight allowed, quick hands, long arms. Kept up once a second, so it never lapses; flying itself is the builder's to switch. */
	private static void equip(ServerPlayer player) {
		if (!player.getAbilities().mayfly) {
			player.getAbilities().mayfly = true;
			player.onUpdateAbilities();
		}
		modify(player.getAttribute(Attributes.BLOCK_BREAK_SPEED), FAST_HANDS, 1023);
		modify(player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE), LONG_ARMS, 4);
	}

	private static void unequip(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.BLOCK_BREAK_SPEED);
		if (speed != null) speed.removeModifier(FAST_HANDS);
		AttributeInstance range = player.getAttribute(Attributes.BLOCK_INTERACTION_RANGE);
		if (range != null) range.removeModifier(LONG_ARMS);
	}

	private static void modify(AttributeInstance attribute, Identifier id, double amount) {
		if (attribute != null && !attribute.hasModifier(id)) {
			attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/**
	 * What each builder's pack had in a slot when the bench ran out of it: back in that slot when
	 * there is some again, unless they have put something else there. Not kept past a restart, when
	 * it is simply gone from the pack until it is taken from a chest again.
	 */
	private static final Map<java.util.UUID, Map<Integer, Item>> ranOut = new HashMap<>();
	/**
	 * What each builder's pack had in each slot when it was last kept true: a slot found empty is
	 * told from it whether the material ran out there, the last of it placed from that very stack,
	 * or was taken out by the builder while there was more.
	 */
	private static final Map<java.util.UUID, Map<Integer, Item>> seen = new HashMap<>();

	/**
	 * Keep the pack true to the budget: each material in it as full as the budget allows, one
	 * stack of each, in the slot the builder put it in, and anything that is not a material gone.
	 * Which materials it carries is the builder's, taken from the chests beside the box; stepping
	 * in, it is filled with as many as there is room for.
	 */
	public static void refreshPack(ServerPlayer player) {
		refreshPack(player, false);
	}

	private static void refreshPack(ServerPlayer player, boolean fill) {
		Session session = Session.of(player);
		if (session == null) return;
		Ledger.Project project = Ledger.get(player.level().getServer()).project(session.plot());
		if (project == null) return;
		Inventory inventory = player.getInventory();
		List<Item> materials = project.materials();
		Set<Item> shown = new HashSet<>();
		Map<Integer, Item> out = ranOut.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		Map<Integer, Item> before = seen.computeIfAbsent(player.getUUID(), id -> new HashMap<>());
		// Stepping in: a pack of its own, nothing of a visit before.
		if (fill) {
			out.clear();
			before.clear();
		}

		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.isEmpty()) {
				Item was = before.get(slot);
				if (was != null && !out.containsKey(slot) && project.cells(was) == 0 && project.palette().contains(was)) out.put(slot, was);
				Item gone = out.get(slot);
				if (gone != null && slot < PACK && project.cells(gone) > 0 && shown.add(gone)) {
					inventory.setItem(slot, new ItemStack(gone, (int) Math.min(project.cells(gone), gone.getDefaultMaxStackSize())));
					out.remove(slot);
				}
				continue;
			}
			out.remove(slot);
			Item item = stack.getItem();
			if (slot < PACK && project.palette().contains(item) && shown.add(item)) {
				int want = (int) Math.min(project.cells(item), stack.getMaxStackSize());
				if (want == 0) {
					inventory.setItem(slot, ItemStack.EMPTY);
					out.put(slot, item);
				} else if (stack.getCount() != want || !stack.getComponentsPatch().isEmpty()) {
					inventory.setItem(slot, new ItemStack(item, want));
				}
			} else {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		if (fill) {
			for (Item item : materials) {
				if (shown.contains(item)) continue;
				for (int slot = 0; slot < PACK; slot++) {
					if (!inventory.getItem(slot).isEmpty()) continue;
					ItemStack stack = new ItemStack(item);
					stack.setCount((int) Math.min(project.cells(item), stack.getMaxStackSize()));
					inventory.setItem(slot, stack);
					break;
				}
			}
		}
		before.clear();
		for (int slot = 0; slot < PACK; slot++) {
			ItemStack now = inventory.getItem(slot);
			if (!now.isEmpty()) before.put(slot, now.getItem());
		}
		player.containerMenu.broadcastChanges();
	}

	/** Who is about to mark the handle: their next right-click on a block in the box makes it the handle. */
	private static final Set<java.util.UUID> marking = new HashSet<>();

	/** Asked for on the console: the next right-click on a block in the box marks it. */
	public static void startMarking(ServerPlayer player) {
		marking.add(player.getUUID());
		player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.handle.next",
			"Right-click a lever, button or door in the box to make it the handle."));
	}

	public static boolean marking(ServerPlayer player) {
		return marking.contains(player.getUUID());
	}

	/** The handle explained in chat on stepping in, the first few times, and never again once one has been marked. */
	static final int HANDLE_HINTS = 3;

	private static void explainHandle(ServerPlayer player) {
		int told = player.getAttachedOrElse(Session.HANDLE_HINTS, 0);
		if (told >= HANDLE_HINTS) return;
		player.setAttached(Session.HANDLE_HINTS, told + 1);
		net.minecraft.ChatFormatting grey = net.minecraft.ChatFormatting.GRAY;
		player.sendSystemMessage(Component.translatableWithFallback("minicraft-justfatlard.hint.handle1",
			"Optional, a handle: the bench beside the box marks one lever, button or door in the box as the miniature's handle.").withStyle(net.minecraft.ChatFormatting.YELLOW));
		player.sendSystemMessage(Component.translatableWithFallback("minicraft-justfatlard.hint.handle2",
			"Right-click the placed miniature to work it, and while it is on it gives off a redstone signal, like a lever: a tiny door that opens, a tiny lever that runs a real circuit.").withStyle(grey));
		player.sendSystemMessage(Component.translatableWithFallback("minicraft-justfatlard.hint.handle3",
			"It is instead of a block in the bench's functional slot: a miniature has one or the other.").withStyle(grey));
	}

	/**
	 * A block in the box clicked after asking the console to mark the handle: that block is the
	 * handle, worked when the miniature is right-clicked. On the handle again, there is no handle.
	 */
	public static void markHandle(ServerPlayer player, BlockPos pos) {
		marking.remove(player.getUUID());
		Session session = Session.of(player);
		if (session == null) return;
		Ledger ledger = Ledger.get(player.level().getServer());
		Ledger.Project project = ledger.project(session.plot());
		if (project == null || !Workshop.inBox(pos, session.plot(), project.n(), project.height()) || player.level().getBlockState(pos).isAir()) return;
		BlockPos cell = pos.subtract(Workshop.origin(session.plot()));
		if (!cell.equals(project.handle()) && !project.function().isEmpty()) {
			player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.handle.has_function", Bench.FUNCTION_FIRST));
			return;
		}
		if (cell.equals(project.handle())) {
			ledger.setHandle(session.plot(), null);
			player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.handle.cleared", "No handle."));
		} else {
			ledger.setHandle(session.plot(), cell);
			player.setAttached(Session.HANDLE_HINTS, HANDLE_HINTS);
			player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.handle.set",
				"The %s is the handle.", player.level().getBlockState(pos).getBlock().getName()));
		}
	}

	/** How many of its item a block stands for when it is broken: two slabs in a double slab, four candles in a cluster. */
	static int blocksIn(BlockState state) {
		if (state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.DOUBLE) return 2;
		for (IntegerProperty counted : List.of(BlockStateProperties.LAYERS, BlockStateProperties.CANDLES,
				BlockStateProperties.PICKLES, BlockStateProperties.EGGS, BlockStateProperties.FLOWER_AMOUNT,
				BlockStateProperties.SEGMENT_AMOUNT)) {
			if (state.hasProperty(counted)) return state.getValue(counted);
		}
		return 1;
	}

	/**
	 * The material a block in the box stands for: the item it is made from, and what placing it
	 * took off the budget. A potted plant is its pot and a cake with a candle its cake, as the
	 * plant and the candle went in from the pack with a click, not placed. Air for a block no
	 * material stands for (a piston's head, fire). Copying a miniature charges by this too
	 * ({@link Copying}), so a copy costs what breaking the build in the box would give back.
	 */
	static Item materialOf(BlockState state) {
		net.minecraft.world.level.block.Block block = state.getBlock();
		if (block instanceof net.minecraft.world.level.block.FlowerPotBlock && block != net.minecraft.world.level.block.Blocks.FLOWER_POT) return Items.FLOWER_POT;
		if (block instanceof net.minecraft.world.level.block.CandleCakeBlock) return Items.CAKE;
		return block.asItem();
	}

	/** A block broken in the box goes back into the budget as the item it is made from. */
	public static void broke(ServerPlayer player, BlockPos pos, BlockState state) {
		Session session = Session.of(player);
		if (session == null) return;
		Ledger ledger = Ledger.get(player.level().getServer());
		Ledger.Project project = ledger.project(session.plot());
		if (project == null || !Workshop.inBox(pos, session.plot(), project.n(), project.height())) return;
		Item item = materialOf(state);
		if (item == Items.AIR) return;
		ledger.change(session.plot(), item, blocksIn(state));
		refreshBuilders(player.level().getServer(), session.plot());
	}

	/** A block placed in the box comes out of the budget. */
	public static void placed(ServerPlayer player, Item item) {
		Session session = Session.of(player);
		if (session == null) return;
		Ledger.get(player.level().getServer()).change(session.plot(), item, -1);
		refreshBuilders(player.level().getServer(), session.plot());
	}

	/**
	 * Every builder in this plot's box who is here, their windows laid out again from the budget:
	 * after any change to it, whoever made it, so one placing the last of something empties it for
	 * all and one breaking it gives it back to all.
	 */
	public static void refreshBuilders(MinecraftServer server, int plot) {
		Ledger.Project project = Ledger.get(server).project(plot);
		if (project == null) return;
		for (java.util.UUID id : List.copyOf(project.occupants().keySet())) {
			ServerPlayer builder = server.getPlayerList().getPlayer(id);
			Session session = builder == null ? null : Session.of(builder);
			if (session != null && session.plot() == plot) refreshPack(builder);
		}
	}

	/**
	 * Whether this player may put a block of this item at this spot: in their box, with some of it
	 * left in the budget, whatever their window shows. Asked at the start of every placing and
	 * spent at its end, on the server thread, so two builders after the last cell of something get
	 * it one at a time: the first has it, and the second is refused.
	 */
	public static boolean mayPlace(ServerPlayer player, BlockPos pos, Item item) {
		Session session = Session.of(player);
		if (session == null) return player.isCreative();
		Ledger.Project project = Ledger.get(player.level().getServer()).project(session.plot());
		return project != null && Workshop.inBox(pos, session.plot(), project.n(), project.height()) && project.cells(item) > 0;
	}

	/**
	 * Twice a second for everyone in the workshop: back inside the bounds if they have strayed,
	 * home if they have no business there, and once a second the pack set straight, flight kept
	 * on, and the box's edges drawn for them.
	 */
	public static void watch(MinecraftServer server) {
		ServerLevel workshop = Workshop.level(server);
		if (workshop == null || server.getTickCount() % 10 != 0) return;
		boolean everySecond = server.getTickCount() % 20 == 0;
		Ledger ledger = Ledger.get(server);
		if (everySecond) reconcile(server, ledger);
		for (ServerPlayer player : List.copyOf(workshop.players())) {
			Session session = Session.of(player);
			if (session == null) {
				if (!player.isCreative() && !player.isSpectator()) toSpawn(player);
				continue;
			}
			Ledger.Project project = ledger.project(session.plot());
			if (project == null || project.n() == 0) {
				leave(player);
				continue;
			}
			// Inside by the ledger too, should a stop between the two saves have left them out of it,
			// and by the name they have now (a world from before had no names kept).
			ledger.arrive(session.plot(), player.getUUID(), player.getName().getString());
			AABB bounds = Workshop.bounds(session.plot(), project.n());
			if (!bounds.contains(player.position())) {
				Vec3 arrival = Workshop.arrival(session.plot(), project.n());
				player.teleportTo(workshop, arrival.x, arrival.y, arrival.z, Set.<Relative>of(), player.getYRot(), player.getXRot(), false);
			}
			if (!everySecond) continue;
			if (player.gameMode() != GameType.SURVIVAL) player.setGameMode(GameType.SURVIVAL);
			equip(player);
			refreshPack(player);
			Stations.keep(workshop, session.plot(), project);
			outline(workshop, player, session.plot(), project.n(), project.height());
		}
	}

	/**
	 * Nobody counted inside a box who is here and is not in it: their visit is kept on them, saved
	 * with their pack, so it is the word on where they are. One away is still inside, as their visit
	 * is, and comes back to the box when they return.
	 */
	private static void reconcile(MinecraftServer server, Ledger ledger) {
		for (int plot : ledger.occupiedPlots()) {
			for (java.util.UUID id : List.copyOf(ledger.project(plot).occupants().keySet())) {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) continue;
				Session session = Session.of(player);
				if (session == null || session.plot() != plot) ledger.depart(plot, id);
			}
		}
	}

	/** The box's twelve edges, a mote a block, for this builder alone, sent together as one bundle. */
	private static void outline(ServerLevel level, ServerPlayer player, int plot, int n, int height) {
		BlockPos min = Workshop.origin(plot);
		BlockPos handle = Ledger.get(level.getServer()).project(plot).handle();
		BlockPos near = player.blockPosition();
		List<Packet<? super ClientGamePacketListener>> motes = new ArrayList<>();
		if (handle != null) {
			BlockPos at = min.offset(handle);
			add(motes, near, new ClientboundLevelParticlesPacket(ParticleTypes.HAPPY_VILLAGER, false, false,
				at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 0.3F, 0.3F, 0.3F, 0, 4));
		}
		for (int i = 0; i <= n; i++) {
			for (int a = 0; a <= 1; a++) for (int b = 0; b <= 1; b++) {
				mote(motes, near, min.getX() + i, min.getY() + a * height, min.getZ() + b * n);
				if (i <= height) mote(motes, near, min.getX() + a * n, min.getY() + i, min.getZ() + b * n);
				mote(motes, near, min.getX() + a * n, min.getY() + b * height, min.getZ() + i);
			}
		}
		if (!motes.isEmpty()) player.connection.send(new ClientboundBundlePacket(motes));
	}

	private static void mote(List<Packet<? super ClientGamePacketListener>> motes, BlockPos near, double x, double y, double z) {
		add(motes, near, new ClientboundLevelParticlesPacket(ParticleTypes.END_ROD, false, false, x, y, z, 0, 0, 0, 0, 1));
	}

	/** Only the motes vanilla would send them one by one: those within its particle range of the builder. */
	private static void add(List<Packet<? super ClientGamePacketListener>> motes, BlockPos near, ClientboundLevelParticlesPacket mote) {
		if (near.closerToCenterThan(new Vec3(mote.x(), mote.y(), mote.z()), 32.0)) motes.add(mote);
	}

	/** To the world's spawn, through the workshop's own door. */
	private static void toSpawn(ServerPlayer player) {
		ServerLevel overworld = player.level().getServer().overworld();
		BlockPos spawn = overworld.getRespawnData().pos();
		PandoricalApi.visits().throughDoor(() ->
			player.teleportTo(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, Set.<Relative>of(), 0F, 0F, true));
	}

	private static boolean tell(ServerPlayer player, String key, String fallback) {
		player.sendOverlayMessage(Component.translatableWithFallback(key, fallback));
		return false;
	}
}
