package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Places {
	private Places() {}

	static final Piece[] PIECES = {new Piece("Lighthouse", Places::lighthouse), new Piece("Well", Places::well),
		new Piece("Market Stall", Places::stall), new Piece("Bridge", Places::bridge), new Piece("Campfire", Places::campfire),
		new Piece("Greenhouse", Places::greenhouse)};


	private static void lighthouse(Cells cells, Random random) {
		cells.disc(0, 3.6, b(Blocks.STONE));
		for (int i = 0; i < 6; i++) cells.clear(random.nextInt(DESIGN), 0, random.nextBoolean() ? 0 : 7);
		cells.disc(1, 2.6, b(Blocks.MOSSY_COBBLESTONE));
		Block[][] stripes = {{Blocks.QUARTZ_BLOCK, Blocks.RED_NETHER_BRICKS}, {Blocks.SNOW_BLOCK, Blocks.PRISMARINE_BRICKS}, {Blocks.CALCITE, Blocks.BRICKS}};
		Block[] stripe = stripes[random.nextInt(stripes.length)];
		for (int y = 2; y <= 5; y++) cells.disc(y, 1.6, b(stripe[y % 2]));
		cells.disc(6, 1.6, b(Blocks.GLASS));
		cells.box(3, 6, 3, 4, 6, 4, state(random, new Block[] {Blocks.SEA_LANTERN, Blocks.GLOWSTONE}));
		cells.box(3, 7, 3, 4, 7, 4, b(stripe[1]));
	}

	private static void well(Cells cells, Random random) {
		BlockState stone = state(random, new Block[] {Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.SANDSTONE});
		BlockState wood = state(random, WOODS), post = b(pick(random, POSTS)), roof = state(random, ROOFS);
		for (int y = 0; y <= 1; y++) for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) {
			if (x == 1 || x == 6 || z == 1 || z == 6) cells.set(x, y, z, stone);
		}
		cells.box(2, 0, 2, 5, 0, 5, b(Blocks.WATER));
		for (int y = 2; y <= 4; y++) {
			cells.set(1, y, 3, post);
			cells.set(6, y, 3, post);
		}
		for (int x = 2; x <= 5; x++) cells.set(x, 4, 3, b(Blocks.SPRUCE_LOG).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
		cells.set(3, 3, 3, b(Blocks.IRON_CHAIN));
		cells.set(3, 2, 3, b(Blocks.CAULDRON));
		cells.box(0, 5, 1, 7, 5, 5, roof);
		cells.box(0, 6, 2, 7, 6, 4, roof);
		cells.box(1, 5, 2, 6, 5, 4, wood);
	}

	private static void stall(Cells cells, Random random) {
		BlockState wood = state(random, WOODS), post = b(pick(random, POSTS));
		Block[][] awnings = {{Blocks.SNOW_BLOCK, Blocks.RED_NETHER_BRICKS}, {Blocks.SNOW_BLOCK, Blocks.PRISMARINE}, {Blocks.HONEYCOMB_BLOCK, Blocks.SNOW_BLOCK},
			{Blocks.PURPUR_BLOCK, Blocks.SNOW_BLOCK}};
		Block[] awning = awnings[random.nextInt(awnings.length)];
		cells.box(1, 0, 4, 6, 1, 5, wood);
		for (int x : new int[] {1, 6}) for (int z : new int[] {1, 5}) for (int y = 0; y <= 4; y++) if (cells.isAir(x, y, z)) cells.set(x, y, z, post);
		for (int z = 0; z <= 6; z++) for (int x = 0; x < DESIGN; x++) cells.set(x, z >= 5 ? 4 : 5, z, b(awning[x % 2]));
		Block[] goods = {Blocks.MELON, Blocks.PUMPKIN, Blocks.HAY_BLOCK, Blocks.CAKE, Blocks.FLOWER_POT, Blocks.BEE_NEST, Blocks.BROWN_MUSHROOM_BLOCK};
		for (int x = 2; x <= 5; x++) if (random.nextInt(4) > 0) cells.set(x, 2, 5, state(random, goods));
		cells.set(2, 0, 1, b(Blocks.BARREL));
		cells.set(5, 0, 2, b(Blocks.BARREL));
		cells.set(2, 1, 1, state(random, goods));
	}

	private static void bridge(Cells cells, Random random) {
		BlockState stone = state(random, new Block[] {Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.BRICKS, Blocks.DEEPSLATE_BRICKS});
		BlockState post = b(pick(random, POSTS));
		for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			if (x <= 1 || x >= 6) cells.set(x, 0, z, b(Blocks.GRASS_BLOCK));
			else cells.set(x, 0, z, b(Blocks.WATER));
		}
		for (int z = 2; z <= 5; z++) {
			for (int y = 1; y <= 2; y++) {
				cells.set(1, y, z, stone);
				cells.set(6, y, z, stone);
			}
			cells.set(2, 2, z, stone);
			cells.set(5, 2, z, stone);
			for (int x = 0; x < DESIGN; x++) cells.set(x, 3, z, stone);
		}
		for (int x = 0; x < DESIGN; x++) {
			cells.set(x, 4, 2, post);
			cells.set(x, 4, 5, post);
		}
		cells.set(0, 5, 2, b(Blocks.LANTERN));
	}

	private static void campfire(Cells cells, Random random) {
		BlockState ring = state(random, new Block[] {Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.STONE, Blocks.ANDESITE});
		cells.disc(0, 3.7, b(Blocks.COARSE_DIRT));
		for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			double r = Math.hypot(x - 3.5, z - 3.5);
			if (r >= 1.4 && r <= 2.2) cells.set(x, 1, z, ring);
		}
		cells.box(3, 1, 3, 4, 1, 4, b(random.nextBoolean() ? Blocks.CAMPFIRE : Blocks.SOUL_CAMPFIRE));
		Block log = pick(random, LOGS);
		for (int x = 2; x <= 5; x++) cells.set(x, 1, 7, b(log).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
		for (int z = 2; z <= 5; z++) cells.set(0, 1, z, b(log).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
		if (random.nextBoolean()) cells.set(7, 1, 1, b(Blocks.BARREL));
	}

	private static void greenhouse(Cells cells, Random random) {
		BlockState frame = state(random, new Block[] {Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_BIRCH_LOG, Blocks.IRON_BLOCK, Blocks.STRIPPED_CHERRY_LOG});
		cells.box(1, 0, 1, 6, 0, 6, b(Blocks.COARSE_DIRT));
		cells.box(2, 0, 2, 5, 0, 5, b(Blocks.FARMLAND));
		cells.box(3, 0, 2, 3, 0, 5, b(Blocks.WATER));
		Block[] crops = {Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS};
		for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) {
			if (x == 3) continue;
			BlockState crop = state(random, crops);
			if (crop.getBlock() instanceof CropBlock grown) crop = grown.getStateForAge(grown.getMaxAge());
			cells.set(x, 1, z, crop);
		}
		for (int y = 1; y <= 4; y++) for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) {
			boolean corner = (x == 1 || x == 6) && (z == 1 || z == 6);
			if (corner) cells.set(x, y, z, frame);
			else if (x == 1 || x == 6 || z == 1 || z == 6) cells.set(x, y, z, b(Blocks.GLASS));
		}
		cells.box(1, 5, 1, 6, 5, 6, b(Blocks.GLASS));
		cells.box(1, 6, 3, 6, 6, 4, b(Blocks.GLASS));
		cells.box(1, 5, 1, 6, 5, 1, frame);
		cells.box(1, 6, 3, 6, 6, 3, frame);
		cells.clear(3, 1, 6);
		cells.clear(3, 2, 6);
	}
}
