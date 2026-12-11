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
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The build as its miniature, beside the box while anyone is building in it: one block, standing
 * off the box's front left corner and facing the way the box does, drawn as the finished miniature
 * will be, in the texture chosen on the bench. It follows the box as blocks are placed and broken,
 * by the cells that changed, and goes when the last builder leaves.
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
		for (int plot : building) show(workshop, plot, ledger.project(plot));
	}

	/** Where the model stands: a block off the box's front left corner, at a builder's chest. */
	static BlockPos spot(int plot, int n) {
		return Workshop.origin(plot).offset(-2, 1, n + 1);
	}

	/** The structure a box's model is drawn as, while it has one: for a test to find it. */
	public static Optional<String> structureOf(int plot) {
		return Optional.ofNullable(live.get(plot)).map(Live::id);
	}

	private static void show(ServerLevel workshop, int plot, Ledger.Project project) {
		int n = project.n(), height = project.height();
		Optional<Miniature> read = Miniature.capture(workshop, Workshop.origin(plot), n, height);
		// More kinds of block than a miniature holds: the model waits as it was until the box can be read.
		if (read.isEmpty()) return;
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
		Live gone = live.remove(plot);
		if (gone == null) return;
		PandoricalApi.structures().despawn(gone.id());
		gone.anchor().discard();
	}

	/** The server stopped: Pandorical forgets its structures, and the anchors go with their world. */
	static void forgetAll() {
		live.clear();
	}
}
