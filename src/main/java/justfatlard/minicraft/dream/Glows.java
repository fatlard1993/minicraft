package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Glows {
	private Glows() {}

	static final Piece[] PIECES = {new Piece("Lamp Post", Glows::lampPost), new Piece("Candelabra", Glows::candelabra),
		new Piece("Lantern Tree", Glows::lanternTree), new Piece("Glow Garden", Glows::glowGarden)};


	private static void lampPost(Cells cells, Random random) {
		Block[][] sets = {{Blocks.POLISHED_BLACKSTONE, Blocks.POLISHED_BLACKSTONE_WALL}, {Blocks.STONE_BRICKS, Blocks.STONE_BRICK_WALL},
			{Blocks.MOSSY_COBBLESTONE, Blocks.MOSSY_COBBLESTONE_WALL}};
		Block[] set = sets[random.nextInt(sets.length)];
		cells.box(2, 0, 2, 5, 0, 5, b(set[0]));
		cells.box(3, 1, 3, 4, 1, 4, b(set[0]));
		for (int y = 2; y <= 5; y++) cells.set(3, y, 3, b(set[1]));
		cells.box(2, 6, 2, 4, 6, 4, b(Blocks.GLASS));
		cells.set(3, 6, 3, state(random, LIGHTS));
		cells.box(2, 7, 2, 4, 7, 4, b(set[0]));
	}

	private static void candelabra(Cells cells, Random random) {
		BlockState metal = state(random, new Block[] {Blocks.GOLD_BLOCK, Blocks.IRON_BLOCK, COPPER});
		cells.box(2, 0, 2, 5, 0, 5, metal);
		cells.box(3, 1, 3, 4, 3, 4, metal);
		cells.box(0, 4, 3, 7, 4, 4, metal);
		cells.box(3, 4, 0, 4, 4, 7, metal);
		BlockState candle = b(Blocks.CANDLE).setValue(CandleBlock.LIT, true);
		int[][] tips = {{0, 3}, {7, 4}, {3, 0}, {4, 7}};
		for (int[] tip : tips) cells.set(tip[0], 5, tip[1], candle.setValue(CandleBlock.CANDLES, 1 + random.nextInt(4)));
		cells.set(3, 5, 3, b(Blocks.TORCH));
		cells.set(4, 5, 4, b(Blocks.TORCH));
	}

	private static void lanternTree(Cells cells, Random random) {
		Block log = pick(random, new Block[] {Blocks.DARK_OAK_LOG, Blocks.SPRUCE_LOG, Blocks.CHERRY_LOG, Blocks.PALE_OAK_LOG});
		cells.disc(0, 3.2, b(Blocks.MOSS_BLOCK));
		for (int y = 1; y <= 5; y++) cells.set(3, y, 3, b(log));
		BlockState alongX = b(log).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X), alongZ = b(log).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
		for (int x = 0; x <= 6; x++) cells.set(x, 5, 3, alongX);
		for (int z = 0; z <= 6; z++) if (z != 3) cells.set(3, 6, z, alongZ);
		cells.set(3, 6, 3, b(log));
		BlockState hanging = b(Blocks.LANTERN).setValue(LanternBlock.HANGING, true), soul = b(Blocks.SOUL_LANTERN).setValue(LanternBlock.HANGING, true);
		int[][] ends = {{0, 4, 3}, {6, 4, 3}, {3, 5, 0}, {3, 5, 6}, {1, 4, 3}};
		for (int[] end : ends) if (random.nextInt(5) > 0) cells.set(end[0], end[1], end[2], random.nextBoolean() ? hanging : soul);
	}

	private static void glowGarden(Cells cells, Random random) {
		cells.disc(0, 3.6, b(Blocks.MOSS_BLOCK));
		Block[] caps = {Blocks.OCHRE_FROGLIGHT, Blocks.PEARLESCENT_FROGLIGHT, Blocks.VERDANT_FROGLIGHT, Blocks.SHROOMLIGHT};
		int[][] stems = {{2, 2, 3}, {5, 3, 2}, {4, 5, 1}, {1, 5, 1}};
		for (int[] stem : stems) {
			for (int y = 1; y <= stem[2]; y++) cells.set(stem[0], y, stem[1], b(Blocks.MUSHROOM_STEM));
			cells.set(stem[0], stem[2] + 1, stem[1], state(random, caps));
		}
		cells.set(6, 1, 5, b(Blocks.SEA_PICKLE).setValue(SeaPickleBlock.PICKLES, 4));
		cells.set(3, 1, 6, b(Blocks.TORCHFLOWER));
		cells.set(6, 1, 1, b(Blocks.END_ROD));
		cells.set(1, 1, 4, state(random, FLOWERS));
	}
}
