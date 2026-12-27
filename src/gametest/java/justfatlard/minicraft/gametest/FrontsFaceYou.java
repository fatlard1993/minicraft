package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.dream.Reveries;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import java.util.List;
import java.util.Random;

/** A chair's back and a canvas's backing board are behind them: the front of every piece faces +z. */
public final class FrontsFaceYou implements FabricClientGameTest {
	private static final List<String> CANVASES = List.of(" Canvas", " Landscape", " View");
	private static final int BOARD = 24;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!"full".equals(System.getProperty("pandorical.test.level", "smoke"))) return;
		try (var world = context.worldBuilder().create()) {
			int[] seen = world.getServer().computeOnServer(server -> {
				int chairs = 0, canvases = 0;
				for (int seed = 0; seed < 4000; seed++) {
					var stack = Reveries.made(new Random(seed));
					String name = stack.getHoverName().getString();
					Miniature piece = Miniature.of(stack).orElseThrow();
					if (name.endsWith(" Chair")) {
						chairs++;
						if (layer(piece, 6) >= middle(piece)) throw new AssertionError("seed " + seed + ", " + name + ": its back is at its front");
					} else if (CANVASES.stream().anyMatch(name::endsWith)) {
						canvases++;
						if (filled(piece, furthestBack(piece)) < BOARD) throw new AssertionError("seed " + seed + ", " + name + ": its board is not behind the picture");
					}
				}
				return new int[] {chairs, canvases};
			});
			if (seen[0] == 0 || seen[1] == 0) throw new AssertionError("made " + seen[0] + " chairs and " + seen[1] + " canvases, so nothing was checked");
			System.out.println("[minicraft-test] PASSED FrontsFaceYou, " + seen[0] + " chairs and " + seen[1] + " canvases");
		}
	}

	/** The first filled z on a layer, from behind. */
	private static int layer(Miniature piece, int y) {
		for (int z = 0; z < piece.n(); z++) for (int x = 0; x < piece.n(); x++) if (filled(piece, x, y, z)) return z;
		throw new AssertionError("nothing at " + y + " up");
	}

	private static double middle(Miniature piece) {
		return (piece.n() - 1) / 2.0;
	}

	private static int furthestBack(Miniature piece) {
		for (int z = 0; z < piece.n(); z++) if (filled(piece, z) > 0) return z;
		throw new AssertionError("an empty piece");
	}

	private static int filled(Miniature piece, int z) {
		int count = 0;
		for (int y = 0; y < piece.n(); y++) for (int x = 0; x < piece.n(); x++) if (filled(piece, x, y, z)) count++;
		return count;
	}

	private static boolean filled(Miniature piece, int x, int y, int z) {
		var state = piece.at(x, y, z);
		return state != null && !state.isAir();
	}
}
