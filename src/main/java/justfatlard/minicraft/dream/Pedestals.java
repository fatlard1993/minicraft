package justfatlard.minicraft.dream;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

/** Stands for a head the finder supplies; the top is head-sized, at the top of the block. */
final class Pedestals {
	private Pedestals() {}

	static final String[] NAMES = {"Pedestal", "Plinth", "Display Stand"};

	static void build(Cells cells, Random random) {
		Block[][] sets = {
			{Blocks.QUARTZ_BLOCK, Blocks.QUARTZ_PILLAR, Blocks.CHISELED_QUARTZ_BLOCK},
			{Blocks.POLISHED_BLACKSTONE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.GILDED_BLACKSTONE},
			{Blocks.PURPUR_BLOCK, Blocks.PURPUR_PILLAR, Blocks.PURPUR_BLOCK},
			{Blocks.MOSSY_STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS},
			{Blocks.DARK_OAK_PLANKS, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.DARK_OAK_PLANKS},
			{Blocks.SMOOTH_STONE, Blocks.POLISHED_ANDESITE, Blocks.CALCITE},
		};
		Block[] set = sets[random.nextInt(sets.length)];
		BlockState base = b(set[0]), column = b(set[1]), cap = b(set[2]);
		BlockState trim = random.nextInt(3) == 0 ? b(Blocks.GOLD_BLOCK) : cap;
		rounded(cells, 0, 0, 7, base);
		rounded(cells, 1, 1, 6, base);
		for (int y = 2; y <= 5; y++) rounded(cells, y, 2, 5, column);
		rounded(cells, 6, 1, 6, trim);
		cells.box(2, 7, 2, 5, 7, 5, cap);
	}

	/** A square from lo to hi on one layer, its corners taken off. */
	private static void rounded(Cells cells, int y, int lo, int hi, BlockState state) {
		cells.box(lo, y, lo, hi, y, hi, state);
		if (hi - lo < 3) return;
		cells.clear(lo, y, lo);
		cells.clear(lo, y, hi);
		cells.clear(hi, y, lo);
		cells.clear(hi, y, hi);
	}
}
