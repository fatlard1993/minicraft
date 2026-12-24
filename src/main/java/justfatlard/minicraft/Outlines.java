package justfatlard.minicraft;

import com.mojang.math.Transformation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StainedGlassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * A weapon's art in its box ({@link Wielded#outline}), while a sword or spear is in the bench's
 * functional slot: each of the sprite's cells a pane of the stained glass nearest its colour, in
 * the box's middle slice, seen from the front as the sprite is. A held miniature is drawn as its
 * sprite would be, in the middle of its block, so a build over the outline is held as the weapon
 * is. A cell built in shows the build instead.
 *
 * <p>Nothing of it is kept: panes a stopped server left standing are cleared as builders come back.
 */
public final class Outlines {
	private Outlines() {}

	static final String TAG = "minicraft_outline";
	/** A pane a little smaller than its cell, so it reads as a guide rather than a block. */
	private static final float PANE = 0.8F;

	/** One box's outline: the weapon and size it was drawn for, and its panes by where they stand. */
	private record Shown(Item weapon, int n, Map<BlockPos, Display.BlockDisplay> panes) {}

	private static final Map<Integer, Shown> shown = new HashMap<>();

	/** The outline as the box should show it now, for a box being built in. */
	static void update(ServerLevel workshop, int plot, Ledger.Project project) {
		if (!project.wielded()) {
			remove(plot);
			return;
		}
		Item weapon = project.function().getItem();
		int n = project.n();
		Shown was = shown.get(plot);
		if (was != null && (was.weapon() != weapon || was.n() != n)) {
			remove(plot);
			was = null;
		}
		int[][] art = Wielded.outline(weapon).orElse(null);
		if (art == null) return;
		if (was == null) {
			was = new Shown(weapon, n, new HashMap<>());
			shown.put(plot, was);
		}
		BlockPos origin = Workshop.origin(plot);
		int z = n / 2;
		for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
			int colour = cell(art, n, x, y);
			if (colour < 0) continue;
			BlockPos at = origin.offset(x, y, z);
			Display.BlockDisplay pane = was.panes().get(at);
			boolean open = workshop.getBlockState(at).isAir();
			if (open && (pane == null || pane.isRemoved())) was.panes().put(at, spawn(workshop, at, glass(colour)));
			else if (!open && pane != null) {
				pane.discard();
				was.panes().remove(at);
			}
		}
	}

	/**
	 * The colour of one cell of an n-sized box, from the top-left of the sprite down: the colour
	 * most of the sprite's pixels under it have, or -1 if all of them are clear.
	 */
	public static int cell(int[][] art, int n, int x, int y) {
		int row = n - 1 - y;
		Map<Integer, Integer> counts = new HashMap<>();
		for (int v = row * 16 / n; v < (row + 1) * 16 / n; v++) {
			for (int u = x * 16 / n; u < (x + 1) * 16 / n; u++) {
				if (art[v][u] >= 0) counts.merge(art[v][u], 1, Integer::sum);
			}
		}
		return counts.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(-1);
	}

	/** The stained glass nearest this colour. */
	private static BlockState glass(int colour) {
		Block best = Blocks.GLASS;
		long bestDistance = Long.MAX_VALUE;
		for (Block block : Blocks.STAINED_GLASS.asList()) {
			if (!(block instanceof StainedGlassBlock stained)) continue;
			int other = stained.getColor();
			long dr = ((colour >> 16) & 0xFF) - ((other >> 16) & 0xFF);
			long dg = ((colour >> 8) & 0xFF) - ((other >> 8) & 0xFF);
			long db = (colour & 0xFF) - (other & 0xFF);
			long distance = dr * dr + dg * dg + db * db;
			if (distance < bestDistance) {
				bestDistance = distance;
				best = block;
			}
		}
		return best.defaultBlockState();
	}

	private static Display.BlockDisplay spawn(ServerLevel workshop, BlockPos at, BlockState glass) {
		Display.BlockDisplay pane = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, workshop);
		pane.setPos(Vec3.atLowerCornerOf(at));
		pane.setBlockState(glass);
		float inset = (1 - PANE) / 2;
		pane.setTransformation(new Transformation(new Vector3f(inset), new Quaternionf(), new Vector3f(PANE), new Quaternionf()));
		pane.addTag(TAG);
		workshop.addFreshEntity(pane);
		return pane;
	}

	/** Panes a stopped server left standing in a box, as the world saves them with the chunk. */
	static void sweep(ServerLevel workshop, int plot) {
		Shown kept = shown.get(plot);
		BlockPos origin = Workshop.origin(plot);
		// A pane has no size of its own and stands on its cell's corner, so those of the box's west, north
		// and bottom cells lie on its very edge, where a search of the bare box does not look.
		AABB box = new AABB(Vec3.atLowerCornerOf(origin), Vec3.atLowerCornerOf(origin.offset(Miniature.MAX_SIZE, Miniature.MAX_SIZE, Miniature.MAX_SIZE))).inflate(0.5);
		for (Display.BlockDisplay old : workshop.getEntitiesOfClass(Display.BlockDisplay.class, box,
				pane -> pane.entityTags().contains(TAG) && (kept == null || !kept.panes().containsValue(pane)))) old.discard();
	}

	/** Outlines only in the boxes being built in. */
	static void keepOnly(java.util.Set<Integer> building) {
		for (Integer plot : java.util.List.copyOf(shown.keySet())) if (!building.contains(plot)) remove(plot);
	}

	static void remove(int plot) {
		Shown gone = shown.remove(plot);
		if (gone != null) gone.panes().values().forEach(Display.BlockDisplay::discard);
	}

	/** The panes a box has now: for a test to find them. */
	public static Map<BlockPos, Display.BlockDisplay> panesOf(int plot) {
		Shown now = shown.get(plot);
		return now == null ? Map.of() : Map.copyOf(now.panes());
	}

	static void forgetAll() {
		shown.clear();
	}
}
