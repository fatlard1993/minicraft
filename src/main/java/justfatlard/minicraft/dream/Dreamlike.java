package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Dreamlike {
	private Dreamlike() {}

	static final Piece[] PIECES = {new Piece("Moon", Dreamlike::moon)};


	private static void moon(Cells cells, Random random) {
		BlockState face = state(random, new Block[] {Blocks.END_STONE, Blocks.CALCITE, Blocks.PEARLESCENT_FROGLIGHT, Blocks.OCHRE_FROGLIGHT});
		BlockState stand = state(random, new Block[] {Blocks.OBSIDIAN, Blocks.POLISHED_BLACKSTONE, Blocks.DARK_OAK_PLANKS});
		cells.box(2, 0, 2, 5, 0, 5, stand);

		for (int y = 1; y < DESIGN; y++) for (int x = 0; x < DESIGN; x++) {
			boolean in = Math.hypot(x - 3.0, y - 4.0) <= 3.1, bitten = Math.hypot(x - 4.7, y - 4.0) <= 2.7;
			if (in && !bitten) cells.box(x, y, 3, x, y, 4, face);
		}
		cells.set(6, 2, 3, b(Blocks.END_ROD));
		cells.set(7, 6, 4, b(Blocks.END_ROD));
	}
}
