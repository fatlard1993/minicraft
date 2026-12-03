package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Dreamlike {
	private Dreamlike() {}

	static final Piece[] PIECES = {new Piece("Moon", Dreamlike::moon), new Piece("Raincloud", Dreamlike::raincloud),
		new Piece("Endless Stair", Dreamlike::stair), new Piece("Upside-down House", Dreamlike::upsideDown),
		new Piece("Lone Door", Dreamlike::door)};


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

	private static void raincloud(Cells cells, Random random) {
		BlockState cloud = state(random, new Block[] {Blocks.SNOW_BLOCK, Blocks.SNOW_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.TUFF});
		double[][] puffs = {{2.5, 5.5, 3.5, 1.8}, {4.8, 5.8, 3.2, 2.0}, {3.6, 6.4, 4.4, 1.6}};
		for (int y = 4; y < DESIGN; y++) for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			for (double[] puff : puffs) {
				if (Math.hypot(Math.hypot(x - puff[0], z - puff[2]), (y - puff[1]) * 1.3) <= puff[3]) cells.set(x, y, z, cloud);
			}
		}
		BlockState drop = b(Blocks.BLUE_ICE);
		for (int i = 0; i < 6; i++) {
			int x = 1 + random.nextInt(6), z = 2 + random.nextInt(4), y = 1 + random.nextInt(2);
			cells.set(x, y, z, drop);
		}
		cells.disc(0, 2.4, b(Blocks.PACKED_ICE));
	}

	private static void stair(Cells cells, Random random) {
		BlockState step = state(random, new Block[] {Blocks.QUARTZ_BLOCK, Blocks.PURPUR_BLOCK, Blocks.PRISMARINE_BRICKS, Blocks.STONE_BRICKS, Blocks.CALCITE});
		// Round the edge of the block, a step higher every two cells, until the steps stop in the air.
		java.util.List<int[]> ring = new java.util.ArrayList<>();
		for (int x = 1; x <= 6; x++) ring.add(new int[] {x, 6});
		for (int z = 5; z >= 1; z--) ring.add(new int[] {6, z});
		for (int x = 5; x >= 1; x--) ring.add(new int[] {x, 1});
		for (int k = 0; k < 2 * DESIGN; k++) cells.set(ring.get(k)[0], k / 2, ring.get(k)[1], step);
		cells.set(3, 7, 2, b(Blocks.END_ROD));
	}

	private static void upsideDown(Cells cells, Random random) {
		BlockState wall = state(random, WALLS), roof = state(random, ROOFS);
		for (int k = 0; k <= 3; k++) cells.box(k, 4 + k, k, 7 - k, 4 + k, 7 - k, roof);
		cells.box(1, 0, 1, 6, 0, 6, state(random, FLOORS));
		for (int y = 1; y <= 3; y++) for (int i = 1; i <= 6; i++) {
			cells.set(i, y, 1, wall);
			cells.set(i, y, 6, wall);
			cells.set(1, y, i, wall);
			cells.set(6, y, i, wall);
		}
		cells.clear(3, 1, 6);
		cells.clear(3, 2, 6);
		cells.set(5, 2, 6, b(Blocks.GLASS));
		cells.set(1, 2, 3, b(Blocks.GLASS));
		cells.set(3, 1, 3, b(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
		// Built the right way up, then turned over onto its roof's point.
		cells.flip();
	}

	private static void door(Cells cells, Random random) {
		BlockState frame = state(random, new Block[] {Blocks.STONE_BRICKS, Blocks.QUARTZ_BLOCK, Blocks.MOSSY_STONE_BRICKS, Blocks.DARK_OAK_PLANKS});
		BlockState leaf = state(random, WOODS);
		cells.disc(0, 3.6, b(Blocks.GRASS_BLOCK));
		for (int y = 1; y <= 5; y++) {
			cells.set(2, y, 3, frame);
			cells.set(5, y, 3, frame);
		}
		cells.box(2, 6, 3, 5, 6, 3, frame);
		cells.box(4, 1, 3, 4, 5, 3, leaf);
		cells.box(3, 1, 2, 3, 5, 2, leaf);
		cells.box(3, 1, 3, 3, 5, 3, b(Blocks.LAPIS_BLOCK));
		cells.set(3, 4, 3, b(Blocks.GLOWSTONE));
		cells.set(4, 3, 4, b(Blocks.POLISHED_BLACKSTONE_BUTTON).setValue(ButtonBlock.FACING, Direction.SOUTH));
		cells.set(1, 1, 5, state(random, FLOWERS));
		cells.set(6, 1, 1, state(random, FLOWERS));
	}
}
