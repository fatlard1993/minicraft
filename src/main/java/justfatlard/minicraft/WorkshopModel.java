package justfatlard.minicraft;

import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The build as its miniature, beside the box while anyone is building in it: one block, on its
 * stand off the box's front right corner ({@link Stations#stand}) and facing the way the box does,
 * drawn as the finished miniature will be, in the texture chosen on the bench. It follows the box
 * as blocks are placed and broken, by the cells that changed, and goes when the last builder leaves.
 *
 * <p>While the build is to be shown worn ({@link Ledger.Project#showWorn}), a figure beside the
 * stand wears it on its head, in the skin of whoever stepped in first: the miniature as it would
 * be finished now, put on it again whenever the build changes. While a sword or spear is in the
 * functional slot it holds the build instead, made as it will be, and the box shows the weapon's
 * outline ({@link Outlines}).
 *
 * <p>Drawn by Pandorical as a structure scaled to the box, on an anchor of its own. Nothing of it
 * is kept: Pandorical forgets the structure when the server stops, and an anchor left standing
 * with its chunk is cleared as the next model is made in its place.
 */
public final class WorkshopModel {
	private WorkshopModel() {}

	static final String ANCHOR_TAG = "minicraft_workshop_model";
	/** How often the box is read again: a twentieth of a block's worth of cells, twice a second, for each box in use. */
	private static final int EVERY = 10;
	private static final float VIEW_RANGE = 1.0F;

	/** One box's model: its anchor, what it draws, and what it was drawn from. */
	private record Live(Display.BlockDisplay anchor, String id, int n, int height, Map<RelPos, BlockState> shown) {}

	private static final Map<Integer, Live> live = new HashMap<>();

	static final String FIGURE_TAG = "minicraft_workshop_figure";

	/** One box's figure: its body, the build and texture it was last given, and what it was given as: worn, or held as this weapon. */
	private record Figure(Mannequin body, net.minecraft.world.item.component.CustomData wears, boolean whole, net.minecraft.world.item.Item heldAs) {}

	private static final Map<Integer, Figure> figures = new HashMap<>();
	/** The boxes looked over for figures a stopped server left standing, since builders last came to them. */
	private static final Set<Integer> swept = new HashSet<>();

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) return;
		ServerLevel workshop = Workshop.level(server);
		if (workshop == null) return;
		Ledger ledger = Ledger.get(server);
		Set<Integer> building = new HashSet<>();
		for (ServerPlayer player : workshop.players()) {
			int plot = Workshop.plotAt(player.blockPosition());
			Ledger.Project project = ledger.project(plot);
			if (project != null && project.n() > 0 && project.occupants().containsKey(player.getUUID())) building.add(plot);
		}
		for (Integer plot : List.copyOf(live.keySet())) {
			if (!building.contains(plot)) remove(plot);
		}
		for (Integer plot : List.copyOf(figures.keySet())) {
			Ledger.Project project = ledger.project(plot);
			if (!building.contains(plot) || project == null || !(project.showWorn() || project.wielded())) removeFigure(plot);
		}
		Outlines.keepOnly(building);
		swept.retainAll(building);
		for (int plot : building) {
			if (swept.add(plot)) {
				sweepFigures(workshop, plot);
				Outlines.sweep(workshop, plot);
			}
			Outlines.update(workshop, plot, ledger.project(plot));
			show(workshop, plot, ledger.project(plot));
		}
	}

	/** Where the model stands: on its stand, at a builder's chest. */
	static BlockPos spot(int plot, int n) {
		return Stations.stand(plot, n).above();
	}

	/** The structure a box's model is drawn as, while it has one: for a test to find it. */
	public static Optional<String> structureOf(int plot) {
		return Optional.ofNullable(live.get(plot)).map(Live::id);
	}

	private static void show(ServerLevel workshop, int plot, Ledger.Project project) {
		int n = project.n();
		// As it would be finished now: a slab once everything built stands in one half of the box.
		Optional<Miniature> read = Miniature.capture(workshop, Workshop.origin(plot), n).map(built -> Looks.plain(built).asFound().off());
		// More kinds of block than a miniature holds: the model waits as it was until the box can be read.
		if (read.isEmpty()) return;
		int height = read.get().height();
		Map<RelPos, BlockState> now = new HashMap<>();
		for (Miniature.Cell cell : read.get().showing()) now.put(new RelPos(cell.x(), cell.y(), cell.z()), cell.state());

		Live was = live.get(plot);
		if (was != null && (was.n() != n || was.height() != height || was.anchor().isRemoved())) {
			remove(plot);
			was = null;
		}
		if (was == null) {
			was = spawn(workshop, plot, n, height, now);
		} else {
			List<BlockEntry> added = new ArrayList<>();
			Map<RelPos, BlockState> changed = new HashMap<>();
			Map<RelPos, BlockState> gone = new HashMap<>(was.shown());
			now.forEach((pos, state) -> {
				BlockState before = gone.remove(pos);
				if (before == null) added.add(new BlockEntry(pos, state));
				else if (before != state) changed.put(pos, state);
			});
			if (!added.isEmpty() || !gone.isEmpty() || !changed.isEmpty()) {
				PandoricalApi.structures().updateBlocks(was.id(), added, List.copyOf(gone.keySet()), changed);
				was.shown().clear();
				was.shown().putAll(now);
			}
		}
		PandoricalApi.structures().setTextureSpan(was.id(), project.wholeTexture() ? n : 1);
		if (project.showWorn() || project.wielded()) dress(workshop, plot, project, read.get());
	}

	/** The figure wearing the build as it would be finished now: stood up if it is not there, and given it again if it changed. */
	private static void dress(ServerLevel workshop, int plot, Ledger.Project project, Miniature build) {
		Figure was = figures.get(plot);
		BlockPos at = Stations.figure(plot, project.n());
		if (was != null && (was.body().isRemoved() || !was.body().blockPosition().equals(at))) {
			removeFigure(plot);
			was = null;
		}
		if (was == null) {
			for (Mannequin old : workshop.getEntitiesOfClass(Mannequin.class, new AABB(at).inflate(Miniature.MAX_SIZE + 4),
					body -> body.entityTags().contains(FIGURE_TAG) && Workshop.plotAt(body.blockPosition()) == plot)) old.discard();
			Mannequin body = EntityTypes.MANNEQUIN.create(workshop, EntitySpawnReason.COMMAND);
			if (body == null) return;
			// Facing south, as the box's front does: what is the front of the build is the front of the hat.
			body.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0F, 0F);
			body.setYHeadRot(0F);
			body.setYBodyRot(0F);
			body.setPermanentlyInvulnerable(true);
			body.addTag(FIGURE_TAG);
			((justfatlard.pandorical.mixin.MannequinAccess) body).pandorical$setHideDescription(true);
			UUID first = project.occupants().keySet().stream().findFirst().orElse(null);
			ServerPlayer wearer = first == null ? null : workshop.getServer().getPlayerList().getPlayer(first);
			if (wearer != null) body.setComponent(DataComponents.PROFILE, ResolvableProfile.createResolved(wearer.getGameProfile()));
			workshop.addFreshEntity(body);
			was = new Figure(body, null, false, null);
		}
		net.minecraft.world.item.component.CustomData now = build.isEmpty() ? null : build.toData();
		net.minecraft.world.item.Item heldAs = project.wielded() ? project.function().getItem() : null;
		if (java.util.Objects.equals(now, was.wears()) && was.whole() == project.wholeTexture() && was.heldAs() == heldAs) {
			figures.put(plot, was);
			return;
		}
		Looks looks = Looks.plain(build).withWholeTexture(project.wholeTexture());
		// Held, made as it will be with the weapon, so it is drawn in the hand as the weapon is.
		ItemStack made = now == null ? ItemStack.EMPTY
			: heldAs != null ? Bench.made(looks, project.function().copy(), workshop.registryAccess()) : looks.toItem();
		was.body().setItemSlot(EquipmentSlot.HEAD, heldAs == null ? made : ItemStack.EMPTY);
		was.body().setItemSlot(EquipmentSlot.MAINHAND, heldAs == null ? ItemStack.EMPTY : made);
		figures.put(plot, new Figure(was.body(), now, project.wholeTexture(), heldAs));
	}

	/**
	 * Figures a stopped server left standing, as the world saves them with the chunk: gone, so one is
	 * not left wearing an old build where none is shown now. One that is still wanted is stood up again.
	 */
	private static void sweepFigures(ServerLevel workshop, int plot) {
		Figure kept = figures.get(plot);
		for (int n = Miniature.MIN_SIZE; n <= Miniature.MAX_SIZE; n++) {
			for (Mannequin old : workshop.getEntitiesOfClass(Mannequin.class, new AABB(Stations.figure(plot, n)).inflate(1),
					body -> body.entityTags().contains(FIGURE_TAG) && (kept == null || body != kept.body()))) old.discard();
		}
	}

	private static void removeFigure(int plot) {
		Figure gone = figures.remove(plot);
		if (gone != null) gone.body().discard();
	}

	/** The figure a box has now, while it has one: for a test to find it. */
	public static Optional<Mannequin> figureOf(int plot) {
		return Optional.ofNullable(figures.get(plot)).map(Figure::body);
	}

	private static Live spawn(ServerLevel workshop, int plot, int n, int height, Map<RelPos, BlockState> cells) {
		BlockPos at = spot(plot, n);
		// One a stopped server left standing.
		for (Display.BlockDisplay old : workshop.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(1),
				display -> display.entityTags().contains(ANCHOR_TAG))) old.discard();
		Display.BlockDisplay anchor = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, workshop);
		anchor.setPos(at.getX(), at.getY(), at.getZ());
		anchor.setViewRange(VIEW_RANGE);
		anchor.addTag(ANCHOR_TAG);
		workshop.addFreshEntity(anchor);
		String id = Main.MOD_ID + ":workshop_model/" + plot;
		List<BlockEntry> blocks = new ArrayList<>();
		cells.forEach((pos, state) -> blocks.add(new BlockEntry(pos, state)));
		PandoricalApi.structures().spawn(anchor, id, blocks, new StructurePose(at.getX(), at.getY(), at.getZ(), 0));
		PandoricalApi.structures().setScale(id, 1.0F / n);
		Live made = new Live(anchor, id, n, height, new HashMap<>(cells));
		live.put(plot, made);
		return made;
	}

	private static void remove(int plot) {
		removeFigure(plot);
		Live gone = live.remove(plot);
		if (gone == null) return;
		PandoricalApi.structures().despawn(gone.id());
		gone.anchor().discard();
	}

	/** The server stopped: Pandorical forgets its structures, and the anchors go with their world. */
	static void forgetAll() {
		live.clear();
		figures.clear();
		swept.clear();
		Outlines.forgetAll();
	}
}
