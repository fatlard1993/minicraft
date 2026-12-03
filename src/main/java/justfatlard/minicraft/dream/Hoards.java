package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Hoards {
	private Hoards() {}

	static final String[] NAMES = {"Hoard", "Treasure", "Spoils", "Fortune"};

	static void build(Cells cells, Random random) {
		Block[] wealth = {Blocks.GOLD_BLOCK, Blocks.GOLD_BLOCK, Blocks.GOLD_BLOCK, Blocks.RAW_GOLD_BLOCK, Blocks.GOLD_BLOCK};
		Block[] gems = {Blocks.EMERALD_BLOCK, Blocks.DIAMOND_BLOCK, Blocks.AMETHYST_BLOCK, Blocks.LAPIS_BLOCK, Blocks.REDSTONE_BLOCK};
		double cx = 2.5 + random.nextDouble() * 2, cz = 2.5 + random.nextDouble() * 2;
		BlockState coin = b(Blocks.HEAVY_WEIGHTED_PRESSURE_PLATE);
		for (int z = 0; z < DESIGN; z++) {
			for (int x = 0; x < DESIGN; x++) {
				double height = 3.6 - Math.hypot(x - cx, z - cz) * 1.1 + random.nextDouble() * 0.8;
				int top = (int) Math.floor(height);
				for (int y = 0; y < top; y++) cells.set(x, y, z, random.nextInt(9) == 0 ? state(random, gems) : state(random, wealth));
				if (top >= 0 && random.nextInt(3) == 0) cells.set(x, Math.max(top, 0), z, random.nextInt(4) == 0
					? b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.UP) : coin);
			}
		}
		int side = random.nextBoolean() ? 0 : 5;
		BlockState wood = state(random, new Block[] {Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.MANGROVE_PLANKS});
		// Behind the mound, so the gold is in front.
		cells.box(side, 0, 0, side + 2, 1, 2, wood);
		cells.box(side, 2, 0, side + 2, 3, 0, wood);
		cells.set(side + 1, 1, 1, state(random, gems));
		cells.set(side, 1, 1, b(Blocks.GOLD_BLOCK));
		cells.set(side + 2, 1, 1, b(Blocks.GOLD_BLOCK));
		cells.set(side + 1, 2, 1, coin);
		cells.set(side + 1, 1, 2, b(Blocks.IRON_BLOCK));
	}
}
