package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Thingamabobs {
	private Thingamabobs() {}

	static final Piece[] PIECES = {new Piece("Orrery", Thingamabobs::orrery), new Piece("Hourglass", Thingamabobs::hourglass),
		new Piece("Floating Crystal", Thingamabobs::crystal), new Piece("Music Box", Thingamabobs::musicBox),
		new Piece("Telescope", Thingamabobs::telescope), new Piece("Potion Shelf", Thingamabobs::potions)};


	private static void orrery(Cells cells, Random random) {
		BlockState wood = state(random, WOODS);
		cells.box(2, 0, 2, 5, 0, 5, wood);
		cells.box(3, 1, 3, 4, 2, 4, b(Blocks.GOLD_BLOCK));
		cells.box(3, 3, 3, 4, 4, 4, state(random, new Block[] {Blocks.GLOWSTONE, Blocks.SHROOMLIGHT, Blocks.OCHRE_FROGLIGHT}));
		BlockState chainX = b(Blocks.IRON_CHAIN).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
		BlockState chainZ = b(Blocks.IRON_CHAIN).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
		for (int x = 1; x <= 2; x++) cells.set(x, 4, 3, chainX);
		for (int x = 5; x <= 6; x++) cells.set(x, 3, 4, chainX);
		for (int z = 1; z <= 2; z++) cells.set(4, 3, z, chainZ);
		for (int z = 5; z <= 6; z++) cells.set(3, 4, z, chainZ);
		cells.set(0, 4, 3, b(Blocks.LAPIS_BLOCK));
		cells.set(7, 3, 4, b(Blocks.EMERALD_BLOCK));
		cells.set(4, 3, 0, b(COPPER));
		cells.set(3, 4, 7, b(Blocks.AMETHYST_BLOCK));
		cells.set(3, 5, 7, b(Blocks.END_ROD));
	}

	private static void hourglass(Cells cells, Random random) {
		BlockState wood = state(random, WOODS), sand = state(random, new Block[] {Blocks.SAND, Blocks.RED_SAND, Blocks.SOUL_SAND});
		BlockState glass = b(Blocks.GLASS);
		cells.box(1, 0, 1, 6, 0, 6, wood);
		cells.box(1, 7, 1, 6, 7, 6, wood);
		for (int x : new int[] {1, 6}) for (int z : new int[] {1, 6}) for (int y = 1; y <= 6; y++) cells.set(x, y, z, b(pick(random, POSTS)));
		for (int y = 1; y <= 6; y++) {
			int lo = y == 3 || y == 4 ? 3 : 2, hi = y == 3 || y == 4 ? 4 : 5;
			for (int z = lo; z <= hi; z++) for (int x = lo; x <= hi; x++) {
				boolean shell = x == lo || x == hi || z == lo || z == hi;
				boolean filled = y == 1 || (y == 2 && !shell) || y == 6 && !shell;
				cells.set(x, y, z, filled ? sand : shell ? glass : null);
			}
		}
		cells.set(3, 3, 3, sand);
		cells.set(3, 4, 3, sand);
	}

	private static void crystal(Cells cells, Random random) {
		Block[][] sets = {{Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST}, {Blocks.PRISMARINE_BRICKS, Blocks.SEA_LANTERN},
			{Blocks.EMERALD_BLOCK, Blocks.VERDANT_FROGLIGHT}, {Blocks.DIAMOND_BLOCK, Blocks.PEARLESCENT_FROGLIGHT}};
		Block[] set = sets[random.nextInt(sets.length)];
		BlockState stand = state(random, new Block[] {Blocks.CALCITE, Blocks.POLISHED_DEEPSLATE, Blocks.QUARTZ_BLOCK});
		cells.box(2, 0, 2, 5, 0, 5, stand);
		cells.box(3, 1, 3, 4, 1, 4, stand);
		// Floating: nothing between the stand and the crystal.
		for (int y = 3; y <= 7; y++) {
			int half = y == 3 || y == 7 ? 0 : y == 5 ? 2 : 1;
			for (int z = 3 - half; z <= 4 + half; z++) for (int x = 3 - half; x <= 4 + half; x++) {
				boolean corner = half == 2 && (x == 1 || x == 6) && (z == 1 || z == 6);
				if (!corner) cells.set(x, y, z, b(set[0]));
			}
		}
		cells.box(3, 4, 3, 4, 6, 4, b(set[1]));
		if (set[0] == Blocks.AMETHYST_BLOCK) cells.set(3, 2, 3, b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.UP));
	}

	private static void musicBox(Cells cells, Random random) {
		BlockState wood = state(random, WOODS);
		cells.box(1, 0, 2, 6, 1, 5, wood);
		cells.set(3, 1, 5, b(Blocks.GOLD_BLOCK));
		cells.box(1, 2, 2, 6, 5, 2, wood);
		cells.set(2, 2, 3, b(Blocks.NOTE_BLOCK));
		cells.set(5, 2, 3, b(Blocks.NOTE_BLOCK));
		cells.set(3, 2, 4, b(Blocks.END_ROD));
		cells.set(3, 3, 4, b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.UP));
		cells.set(7, 1, 3, b(Blocks.END_ROD).setValue(EndRodBlock.FACING, Direction.EAST));
		cells.set(4, 2, 4, b(Blocks.JUKEBOX));
	}

	private static void telescope(Cells cells, Random random) {
		BlockState tube = state(random, new Block[] {COPPER, Blocks.GOLD_BLOCK, Blocks.IRON_BLOCK}), post = b(pick(random, POSTS));
		cells.set(2, 0, 3, post);
		cells.set(5, 0, 3, post);
		cells.set(3, 0, 5, post);
		for (int y = 1; y <= 3; y++) cells.set(3, y, 4, post);
		int[][] path = {{1, 3}, {2, 4}, {3, 4}, {4, 5}, {5, 5}, {6, 6}};
		for (int[] step : path) cells.set(step[0], step[1], 4, tube);
		cells.set(7, 6, 4, b(Blocks.GLASS));
		cells.set(0, 3, 4, b(Blocks.BLACKSTONE));
	}

	private static void potions(Cells cells, Random random) {
		BlockState wood = state(random, WOODS);
		for (int y : new int[] {0, 3, 6}) cells.box(1, y, 4, 6, y, 5, wood);
		for (int y = 0; y <= 6; y++) {
			cells.set(1, y, 4, wood);
			cells.set(6, y, 4, wood);
			cells.set(1, y, 5, wood);
			cells.set(6, y, 5, wood);
		}
		cells.box(2, 1, 4, 5, 5, 4, wood);
		BlockState brewing = b(Blocks.BREWING_STAND);
		for (BooleanProperty bottle : BrewingStandBlock.HAS_BOTTLE) brewing = brewing.setValue(bottle, true);
		BlockState[] things = {brewing, b(Blocks.SOUL_LANTERN), b(Blocks.CANDLE).setValue(CandleBlock.CANDLES, 3).setValue(CandleBlock.LIT, true),
			b(Blocks.FLOWER_POT), b(Blocks.AMETHYST_CLUSTER).setValue(AmethystClusterBlock.FACING, Direction.UP),
			b(Blocks.SEA_PICKLE).setValue(SeaPickleBlock.PICKLES, 3), b(Blocks.CAULDRON)};
		for (int y : new int[] {1, 4}) for (int x = 2; x <= 5; x++) if (random.nextInt(4) > 0) cells.set(x, y, 5, pick(random, things));
		cells.set(3, 1, 5, brewing);
	}
}
