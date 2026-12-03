package justfatlard.minicraft.dream;

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Furnishings {
	private Furnishings() {}

	private static final Block[] CHINA = {Blocks.QUARTZ_BLOCK, Blocks.CALCITE, Blocks.SMOOTH_QUARTZ, Blocks.QUARTZ_BRICKS};

	static final Piece[] FURNITURE = {new Piece("Chair", Furnishings::chair), new Piece("Table", Furnishings::table), new Piece("Bed", Furnishings::bed),
		new Piece("Bookcase", Furnishings::bookcase), new Piece("Dresser", Furnishings::dresser)};
	static final Piece[] DISHES = {new Piece("Supper", Furnishings::supper), new Piece("Bowl", Furnishings::bowl), new Piece("Teacup", Furnishings::teacup)};

	/** Planks and the fence of the same wood, for a piece whose legs should match it. */
	private record Wood(BlockState planks, BlockState post) {
		static Wood matched(Random random) {
			int w = random.nextInt(WOODS.length);
			return new Wood(WOODS[w].defaultBlockState(), POSTS[w].defaultBlockState());
		}
	}

	private static void chair(Cells cells, Random random) {
		Wood wood = Wood.matched(random);
		for (int x : new int[] {2, 5}) for (int z : new int[] {2, 5}) for (int y = 0; y <= 1; y++) cells.set(x, y, z, wood.post());
		for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) cells.set(x, 2, z, wood.planks());
		for (int y = 3; y <= 6; y++) for (int x = 2; x <= 5; x++) if (y != 5 || x == 2 || x == 5) cells.set(x, y, 5, wood.planks());
		if (random.nextBoolean()) cells.set(3, 3, 3, Blocks.SNOW_BLOCK.defaultBlockState());
	}

	private static void table(Cells cells, Random random) {
		Wood wood = Wood.matched(random);
		for (int x : new int[] {1, 6}) for (int z : new int[] {1, 6}) for (int y = 0; y <= 2; y++) cells.set(x, y, z, wood.post());
		for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) cells.set(x, 3, z, wood.planks());
		cells.set(3, 4, 3, Blocks.FLOWER_POT.defaultBlockState());
		cells.set(4, 4, 4, random.nextBoolean() ? Blocks.CAKE.defaultBlockState() : Blocks.CANDLE.defaultBlockState());
		cells.set(2, 4, 5, Blocks.CALCITE.defaultBlockState());
	}

	private static void bed(Cells cells, Random random) {
		Wood wood = Wood.matched(random);
		BlockState blanket = state(random, new Block[] {Blocks.MOSS_BLOCK, Blocks.PURPUR_BLOCK, Blocks.PRISMARINE_BRICKS, Blocks.HONEYCOMB_BLOCK});
		for (int z = 0; z < DESIGN; z++) for (int x = 2; x <= 5; x++) cells.set(x, 1, z, wood.planks());
		for (int x : new int[] {2, 5}) for (int z : new int[] {0, 7}) cells.set(x, 0, z, wood.planks());
		for (int y = 1; y <= 4; y++) for (int x = 2; x <= 5; x++) cells.set(x, y, 0, wood.planks());
		for (int z = 1; z < DESIGN; z++) for (int x = 2; x <= 5; x++) cells.set(x, 2, z, z <= 2 ? Blocks.SNOW_BLOCK.defaultBlockState() : blanket);
		for (int x = 3; x <= 4; x++) cells.set(x, 3, 1, Blocks.SNOW_BLOCK.defaultBlockState());
		for (int y = 1; y <= 2; y++) for (int x = 2; x <= 5; x++) cells.set(x, y, 7, wood.planks());
	}

	private static void bookcase(Cells cells, Random random) {
		Wood wood = Wood.matched(random);
		for (int y = 0; y <= 6; y++) for (int z = 3; z <= 4; z++) for (int x = 1; x <= 6; x++) {
			boolean frame = x == 1 || x == 6 || y == 0 || y == 6 || z == 3;
			cells.set(x, y, z, frame ? wood.planks() : Blocks.BOOKSHELF.defaultBlockState());
		}
		if (random.nextBoolean()) cells.set(2, 7, 3, Blocks.LANTERN.defaultBlockState());
	}

	private static void dresser(Cells cells, Random random) {
		Wood wood = Wood.matched(random);
		BlockState drawer = state(random, new Block[] {Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_BIRCH_LOG, Blocks.STRIPPED_CHERRY_LOG});
		for (int y = 0; y <= 4; y++) for (int z = 2; z <= 5; z++) for (int x = 1; x <= 6; x++) {
			boolean front = z == 5 && x >= 2 && x <= 5 && y >= 1 && y <= 3;
			cells.set(x, y, z, front ? drawer : wood.planks());
		}
		for (int x = 2; x <= 5; x++) cells.clear(x, 0, 5);
		for (int x : new int[] {1, 6}) cells.set(x, 0, 5, wood.planks());
		cells.set(2, 5, 3, Blocks.FLOWER_POT.defaultBlockState());
		cells.set(5, 5, 3, state(random, LIGHTS));
	}

	private static void supper(Cells cells, Random random) {
		BlockState china = state(random, CHINA);
		for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			double r = Math.hypot(x - 3.5, z - 3.5);
			if (r <= 3.6) cells.set(x, 0, z, china);
			if (r <= 3.6 && r >= 3.0) cells.set(x, 1, z, china);
		}
		Block[] food = {Blocks.MELON, Blocks.PUMPKIN, Blocks.HAY_BLOCK, Blocks.BROWN_MUSHROOM_BLOCK, Blocks.HONEY_BLOCK};
		cells.set(3, 1, 3, state(random, food));
		cells.set(4, 1, 3, state(random, food));
		cells.set(3, 1, 4, state(random, food));
		cells.set(4, 1, 4, Blocks.CAKE.defaultBlockState());
		if (random.nextBoolean()) cells.set(3, 2, 3, state(random, food));
	}

	private static void bowl(Cells cells, Random random) {
		BlockState china = state(random, CHINA);
		BlockState filling = state(random, new Block[] {Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK, Blocks.HONEY_BLOCK,
			Blocks.MELON, Blocks.BEETROOTS, Blocks.SWEET_BERRY_BUSH});
		for (int y = 0; y <= 3; y++) for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			double r = Math.hypot(Math.hypot(x - 3.5, z - 3.5), (y - 4.0) * 0.9);
			if (r <= 3.8 && (r >= 2.9 || y == 0)) cells.set(x, y, z, china);
			else if (r < 2.9 && y == 3) cells.set(x, y, z, filling.getBlock() instanceof net.minecraft.world.level.block.BushBlock ? null : filling);
		}
		if (filling.getBlock() instanceof net.minecraft.world.level.block.BushBlock) {
			for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) {
				cells.set(x, 2, z, Blocks.MOSS_BLOCK.defaultBlockState());
				cells.set(x, 3, z, filling);
			}
		}
	}

	private static void teacup(Cells cells, Random random) {
		BlockState china = state(random, CHINA);
		for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) if (Math.hypot(x - 3.5, z - 3.5) <= 3.6) cells.set(x, 0, z, china);
		for (int y = 1; y <= 4; y++) for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) {
			double r = Math.hypot(x - 3.5, z - 3.5);
			if (r <= 2.6 && (r >= 1.6 || y == 1)) cells.set(x, y, z, china);
			else if (r < 1.6 && y == 3) cells.set(x, y, z, Blocks.DARK_OAK_PLANKS.defaultBlockState());
		}
		cells.set(7, 2, 3, china);
		cells.set(7, 3, 3, china);
		cells.set(7, 2, 4, china);
		cells.set(7, 3, 4, china);
		if (random.nextBoolean()) cells.set(3, 5, 4, Blocks.COBWEB.defaultBlockState());
	}
}
