package justfatlard.minicraft.dream;

import justfatlard.minicraft.Miniature;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static justfatlard.minicraft.dream.Reveries.DESIGN;

/**
 * A build in progress, set down in design cells and kept in finer ones: each design cell is
 * one cell of a miniature cut {@code n} to a side, the piece centred across and standing on
 * the floor.
 *
 * <p>The front of every piece faces +z: doors, faces and shelves open that way.
 *
 * <p>Coordinates run 0 to {@link DreamMiniatures#DESIGN} - 1 on each axis; a cell set outside
 * them is ignored.
 */
public final class Cells {
	private final int n;
	private final int offset;
	private final BlockState[] states;

	Cells(int n) {
		this.n = n;
		this.offset = (n - DESIGN) / 2;
		this.states = new BlockState[n * n * n];
	}

	public void set(int x, int y, int z, BlockState state) {
		if (x >= 0 && y >= 0 && z >= 0 && x < DESIGN && y < DESIGN && z < DESIGN) states[index(x, y, z)] = state;
	}

	/** Every cell from one corner to the other, both included. */
	public void box(int x0, int y0, int z0, int x1, int y1, int z1, BlockState state) {
		for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) for (int x = x0; x <= x1; x++) set(x, y, z, state);
	}

	/** Cells within {@code r} of the design's centre column, on one layer. */
	public void disc(int y, double r, BlockState state) {
		for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) if (Math.hypot(x - 3.5, z - 3.5) <= r) set(x, y, z, state);
	}

	/** Upside down, as if the whole piece were turned over in its block. */
	public void flip() {
		for (int y = 0; y < DESIGN / 2; y++) for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			BlockState low = at(x, y, z);
			set(x, y, z, at(x, DESIGN - 1 - y, z));
			set(x, DESIGN - 1 - y, z, low);
		}
	}

	public void clear(int x, int y, int z) {
		set(x, y, z, null);
	}

	public BlockState at(int x, int y, int z) {
		return x < 0 || y < 0 || z < 0 || x >= DESIGN || y >= DESIGN || z >= DESIGN ? null : states[index(x, y, z)];
	}

	public boolean isAir(int x, int y, int z) {
		return at(x, y, z) == null;
	}

	private int index(int x, int y, int z) {
		return (y * n + z + offset) * n + x + offset;
	}

	Miniature miniature() {
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> indices = new HashMap<>();
		byte[] cells = new byte[states.length];
		for (int i = 0; i < states.length; i++) {
			BlockState state = states[i];
			if (state == null) continue;
			cells[i] = (byte) (int) indices.computeIfAbsent(state, s -> {
				palette.add(s);
				return palette.size();
			});
		}
		return new Miniature(n, List.copyOf(palette), cells);
	}
}
