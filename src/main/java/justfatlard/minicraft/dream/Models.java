package justfatlard.minicraft.dream;

import justfatlard.minicraft.Miniature;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A structure's model of itself made a miniature: scaled down to fit a block where it is bigger,
 * and set in a bottle or on a plinth if asked.
 */
final class Models {
	private Models() {}

	private static final int SIDE = Miniature.MAX_SIZE;

	/** The miniature of {@code model} in {@code style}, or null if the model holds nothing. */
	static Miniature fit(BlockState[][][] model, String style) {
		boolean bottle = "bottle".equals(style), plinth = "plinth".equals(style);
		// Room left inside the bottle's glass, or above the plinth's base.
		int room = bottle ? SIDE - 4 : plinth ? SIDE - 1 : SIDE;
		BlockState[][][] scaled = scale(model, room, plinth ? SIDE - 1 : room);
		if (scaled == null) return null;
		int sx = scaled.length, sy = scaled[0].length, sz = scaled[0][0].length;
		BlockState[][][] out = new BlockState[SIDE][SIDE][SIDE];
		int ox = (SIDE - sx) / 2, oz = (SIDE - sz) / 2, oy = bottle ? 3 : plinth ? 1 : 0;
		if (bottle) {
			// A glass bottle lying along the longer side, its cork at one end, on a wooden stand.
			boolean alongX = sx >= sz;
			int length = Math.min(SIDE, (alongX ? sx : sz) + 2), across = (alongX ? sz : sx) + 2, height = sy + 2;
			int l0 = (SIDE - length) / 2, a0 = (SIDE - across) / 2;
			for (int l = l0; l < l0 + length; l++) for (int a = a0; a < a0 + across; a++) for (int y = 2; y < Math.min(SIDE, 2 + height); y++) {
				boolean shell = l == l0 || l == l0 + length - 1 || a == a0 || a == a0 + across - 1 || y == 2 || y == 1 + height;
				if (!shell) continue;
				BlockState glass = l == l0 + length - 1 && a > a0 && a < a0 + across - 1 && y > 2 && y < 1 + height
					? Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState() : Blocks.GLASS.defaultBlockState();
				put(out, alongX ? l : a, y, alongX ? a : l, glass);
			}
			for (int l : new int[] {l0 + 1, l0 + length - 2}) for (int a = a0; a < a0 + across; a++) {
				put(out, alongX ? l : a, 0, alongX ? a : l, Blocks.DARK_OAK_PLANKS.defaultBlockState());
				put(out, alongX ? l : a, 1, alongX ? a : l, Blocks.DARK_OAK_FENCE.defaultBlockState());
			}
		}
		if (plinth) for (int x = 0; x < SIDE; x++) for (int z = 0; z < SIDE; z++) out[x][0][z] = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
		for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
			if (scaled[x][y][z] != null) put(out, x + ox, y + oy, z + oz, scaled[x][y][z]);
		}
		return miniature(out);
	}

	/**
	 * Trimmed to what it holds and shrunk by the least whole factor that fits {@code across} on the
	 * flat and {@code up} in height: each cell of the result is the commonest block of the ones it
	 * stands for, where they are filled as much as a wall would fill them. A share of the cell's
	 * volume would drop walls and floors, which are planes, from any large model.
	 */
	private static BlockState[][][] scale(BlockState[][][] model, int across, int up) {
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = -1, maxY = -1, maxZ = -1;
		for (int x = 0; x < model.length; x++) for (int y = 0; y < model[x].length; y++) for (int z = 0; z < model[x][y].length; z++) {
			BlockState state = model[x][y][z];
			if (state == null || state.isAir()) continue;
			minX = Math.min(minX, x); minY = Math.min(minY, y); minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x); maxY = Math.max(maxY, y); maxZ = Math.max(maxZ, z);
		}
		if (maxX < 0) return null;
		int wx = maxX - minX + 1, wy = maxY - minY + 1, wz = maxZ - minZ + 1;
		int k = Math.max(1, Math.max(ceil(Math.max(wx, wz), across), ceil(wy, up)));
		int sx = ceil(wx, k), sy = ceil(wy, k), sz = ceil(wz, k);
		BlockState[][][] out = new BlockState[sx][sy][sz];
		for (int x = 0; x < sx; x++) for (int y = 0; y < sy; y++) for (int z = 0; z < sz; z++) {
			Map<BlockState, Integer> counts = new HashMap<>();
			int filled = 0;
			for (int dx = 0; dx < k; dx++) for (int dy = 0; dy < k; dy++) for (int dz = 0; dz < k; dz++) {
				int mx = minX + x * k + dx, my = minY + y * k + dy, mz = minZ + z * k + dz;
				if (mx >= model.length || my >= model[mx].length || mz >= model[mx][my].length) continue;
				BlockState state = model[mx][my][mz];
				if (state == null || state.isAir()) continue;
				filled++;
				counts.merge(state, 1, Integer::sum);
			}
			if (filled * 2 >= k * k || (k == 1 && filled == 1)) {
				out[x][y][z] = counts.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
			}
		}
		return out;
	}

	private static int ceil(int value, int by) {
		return (value + by - 1) / by;
	}

	private static void put(BlockState[][][] cells, int x, int y, int z, BlockState state) {
		if (x >= 0 && y >= 0 && z >= 0 && x < SIDE && y < SIDE && z < SIDE) cells[x][y][z] = state;
	}

	private static Miniature miniature(BlockState[][][] cells) {
		List<BlockState> palette = new ArrayList<>();
		Map<BlockState, Integer> indices = new HashMap<>();
		byte[] packed = new byte[SIDE * SIDE * SIDE];
		for (int x = 0; x < SIDE; x++) for (int y = 0; y < SIDE; y++) for (int z = 0; z < SIDE; z++) {
			BlockState state = cells[x][y][z];
			if (state == null) continue;
			Integer at = indices.get(state);
			if (at == null) {
				if (palette.size() >= Miniature.MAX_STATES) continue;
				palette.add(state);
				at = palette.size();
				indices.put(state, at);
			}
			packed[(y * SIDE + z) * SIDE + x] = (byte) (int) at;
		}
		return palette.isEmpty() ? null : new Miniature(SIDE, List.copyOf(palette), packed);
	}
}
