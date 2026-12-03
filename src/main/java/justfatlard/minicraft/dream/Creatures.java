package justfatlard.minicraft.dream;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Creatures {
	private Creatures() {}

	static final Piece[] PIECES = {new Piece("Snail", Creatures::snail), new Piece("Dreamer", Creatures::dreamer),
		new Piece("Moth", Creatures::moth), new Piece("Curled Sleeper", Creatures::sleeper)};


	private static void snail(Cells cells, Random random) {
		BlockState body = state(random, new Block[] {Blocks.SMOOTH_SANDSTONE, Blocks.PACKED_MUD, Blocks.MUSHROOM_STEM});
		BlockState shell = state(random, new Block[] {Blocks.TERRACOTTA, Blocks.RAW_COPPER_BLOCK, Blocks.HONEYCOMB_BLOCK, Blocks.AMETHYST_BLOCK});
		BlockState swirl = state(random, new Block[] {Blocks.PACKED_MUD, Blocks.GOLD_BLOCK, Blocks.CALCITE});
		// Side on, so the swirl is on the front.
		cells.box(0, 0, 3, 7, 0, 4, body);
		cells.box(6, 1, 3, 7, 1, 4, body);
		cells.set(7, 2, 3, b(Blocks.IRON_CHAIN));
		cells.set(7, 2, 4, b(Blocks.IRON_CHAIN));
		cells.set(7, 3, 3, b(Blocks.BLACKSTONE));
		cells.set(7, 3, 4, b(Blocks.BLACKSTONE));
		for (int y = 1; y < DESIGN; y++) for (int x = 0; x <= 5; x++) for (int z = 2; z <= 5; z++) {
			if (Math.hypot(Math.hypot(x - 2.8, y - 3.6), (z - 3.5) * 1.6) <= 2.9) cells.set(x, y, z, shell);
		}
		for (int z : new int[] {2, 5}) for (int y = 1; y < DESIGN; y++) for (int x = 0; x <= 5; x++) {
			double r = Math.hypot(x - 2.8, y - 3.6);
			if (!cells.isAir(x, y, z) && (r < 0.8 || (r > 1.5 && r < 2.1))) cells.set(x, y, z, swirl);
		}
	}

	private static void dreamer(Cells cells, Random random) {
		BlockState skin = state(random, new Block[] {Blocks.PRISMARINE, VERDIGRIS, Blocks.WARPED_WART_BLOCK, Blocks.SLIME_BLOCK});
		BlockState cap = state(random, new Block[] {Blocks.LAPIS_BLOCK, Blocks.PURPUR_BLOCK, Blocks.RED_NETHER_BRICKS, Blocks.AMETHYST_BLOCK});
		for (int y = 0; y <= 4; y++) for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) {
			if (Math.hypot(Math.hypot(x - 3.5, z - 3.5), (y - 1.8) * 1.3) <= 2.8) cells.set(x, y, z, skin);
		}
		cells.set(1, 0, 6, skin);
		cells.set(6, 0, 6, skin);
		for (int x : new int[] {2, 5}) {
			cells.set(x, 4, 5, b(Blocks.SNOW_BLOCK));
			cells.set(x, 4, 6, b(Blocks.BLACKSTONE));
		}
		cells.box(2, 2, 6, 5, 2, 6, b(Blocks.PACKED_MUD));
		cells.box(2, 5, 2, 5, 5, 4, cap);
		cells.box(3, 6, 2, 4, 6, 3, cap);
		cells.set(4, 7, 2, cap);
		cells.set(5, 7, 2, b(Blocks.SNOW_BLOCK));
	}

	private static void moth(Cells cells, Random random) {
		Block[][] wings = {{Blocks.AMETHYST_BLOCK, Blocks.PURPUR_BLOCK}, {Blocks.HONEYCOMB_BLOCK, Blocks.GOLD_BLOCK}, {Blocks.PRISMARINE, Blocks.SEA_LANTERN},
			{Blocks.CALCITE, Blocks.PEARLESCENT_FROGLIGHT}, {Blocks.MUSHROOM_STEM, Blocks.SHROOMLIGHT}};
		Block[] wing = wings[random.nextInt(wings.length)];
		cells.disc(0, 2.0, b(Blocks.MOSS_BLOCK));
		cells.set(3, 1, 4, b(Blocks.TORCHFLOWER));
		cells.box(3, 2, 4, 4, 5, 4, b(Blocks.BROWN_MUSHROOM_BLOCK));
		for (int y = 2; y < DESIGN; y++) for (int x = 0; x < DESIGN; x++) {
			if (x == 3 || x == 4) continue;
			double dx = Math.abs(x - 3.5) - 0.5;
			boolean upper = y >= 4 && Math.hypot(dx - 1.6, y - 5.4) <= 1.9;
			boolean lower = y < 5 && Math.hypot(dx - 1.2, y - 3.0) <= 1.2;
			if (upper || lower) cells.set(x, y, 4, b(Math.hypot(dx - 1.7, y - 5.4) <= 0.7 ? wing[1] : wing[0]));
		}
		cells.set(3, 6, 4, b(Blocks.END_ROD));
		cells.set(4, 6, 4, b(Blocks.END_ROD));
	}

	private static void sleeper(Cells cells, Random random) {
		BlockState fur = state(random, new Block[] {Blocks.TERRACOTTA, Blocks.RAW_COPPER_BLOCK, Blocks.SNOW_BLOCK, Blocks.PACKED_MUD, Blocks.HONEYCOMB_BLOCK});
		BlockState tip = fur.getBlock() == Blocks.SNOW_BLOCK ? b(Blocks.CALCITE) : b(Blocks.SNOW_BLOCK);
		cells.disc(0, 3.0, b(Blocks.MOSS_BLOCK));
		for (int y = 1; y <= 2; y++) for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			double r = Math.hypot(x - 3.5, z - 3.5);
			if (r >= 1.0 && r <= 3.0 && (y == 1 || r <= 2.4)) cells.set(x, y, z, fur);
		}
		cells.box(1, 1, 6, 3, 1, 7, fur);
		cells.set(1, 1, 7, tip);
		cells.set(0, 1, 6, tip);
		cells.box(4, 2, 5, 5, 3, 6, fur);
		cells.set(4, 4, 5, fur);
		cells.set(5, 4, 5, fur);
		cells.set(4, 3, 7, b(Blocks.PACKED_MUD));
		cells.set(5, 3, 7, b(Blocks.PACKED_MUD));
	}
}
