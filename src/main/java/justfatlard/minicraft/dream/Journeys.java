package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Journeys {
	private Journeys() {}

	static final Piece[] PIECES = {new Piece("Airship", Journeys::airship), new Piece("Balloon", Journeys::balloon),
		new Piece("Rowboat", Journeys::rowboat), new Piece("Minecart", Journeys::minecart), new Piece("Windmill", Journeys::windmill)};
	private static final Block[] CLOTH = {Blocks.SNOW_BLOCK, Blocks.MUSHROOM_STEM, Blocks.PURPUR_BLOCK, Blocks.HONEYCOMB_BLOCK, Blocks.PRISMARINE};


	private static void airship(Cells cells, Random random) {
		BlockState envelope = state(random, CLOTH), wood = state(random, WOODS);
		for (int y = 4; y <= 7; y++) for (int z = 1; z <= 6; z++) for (int x = 0; x < DESIGN; x++) {
			if (Math.hypot((x - 3.5) / 4.0, Math.hypot((y - 5.6) / 1.8, (z - 3.5) / 2.6)) <= 1.0) cells.set(x, y, z, envelope);
		}
		cells.box(2, 1, 3, 5, 1, 4, wood);
		cells.box(1, 2, 3, 6, 2, 4, wood);
		cells.box(2, 2, 3, 5, 2, 4, null);
		cells.set(2, 3, 3, b(Blocks.IRON_CHAIN));
		cells.set(5, 3, 4, b(Blocks.IRON_CHAIN));
		cells.set(6, 3, 3, b(Blocks.LANTERN));
		cells.set(0, 2, 3, b(Blocks.END_ROD).setValue(EndRodBlock.FACING, Direction.WEST));
		cells.set(0, 2, 4, b(Blocks.END_ROD).setValue(EndRodBlock.FACING, Direction.WEST));
	}

	private static void balloon(Cells cells, Random random) {
		BlockState one = state(random, CLOTH), other = state(random, new Block[] {Blocks.GOLD_BLOCK, Blocks.LAPIS_BLOCK, Blocks.RED_NETHER_BRICKS, Blocks.MOSS_BLOCK});
		for (int y = 3; y < DESIGN; y++) for (int z = 0; z < DESIGN; z++) for (int x = 0; x < DESIGN; x++) {
			double r = Math.hypot(Math.hypot(x - 3.5, z - 3.5), (y - 5.0) * (y < 5 ? 1.4 : 1.0));
			if (r <= 3.3 && r >= 2.2) cells.set(x, y, z, (x + z) % 3 == 0 ? other : one);
		}
		BlockState basket = state(random, new Block[] {Blocks.BAMBOO_BLOCK, Blocks.SPRUCE_PLANKS, Blocks.STRIPPED_OAK_LOG});
		cells.box(3, 0, 3, 4, 1, 4, basket);
		cells.set(3, 2, 3, b(Blocks.IRON_CHAIN));
		cells.set(4, 2, 4, b(Blocks.IRON_CHAIN));
		cells.set(4, 2, 3, b(Blocks.IRON_CHAIN));
		cells.set(3, 2, 4, b(Blocks.IRON_CHAIN));
	}

	private static void rowboat(Cells cells, Random random) {
		BlockState wood = state(random, WOODS), post = b(pick(random, POSTS));
		cells.box(2, 0, 1, 5, 0, 6, wood);
		cells.box(3, 0, 0, 4, 1, 0, wood);
		cells.box(3, 0, 7, 4, 1, 7, wood);
		for (int z = 1; z <= 6; z++) {
			cells.set(2, 1, z, wood);
			cells.set(5, 1, z, wood);
		}
		cells.box(3, 1, 3, 4, 1, 3, wood);
		cells.set(1, 1, 3, post);
		cells.set(0, 0, 3, post);
		cells.set(6, 1, 3, post);
		cells.set(7, 0, 3, post);
		cells.set(3, 2, 7, post);
		cells.set(3, 3, 7, b(Blocks.LANTERN));
	}

	private static void minecart(Cells cells, Random random) {
		for (int z = 0; z < DESIGN; z++) {
			cells.set(3, 0, z, b(Blocks.RAIL));
			cells.set(4, 0, z, b(Blocks.RAIL));
		}
		BlockState body = state(random, new Block[] {Blocks.IRON_BLOCK, COPPER, Blocks.SPRUCE_PLANKS});
		for (int y = 1; y <= 3; y++) for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) {
			if (x == 2 || x == 5 || z == 2 || z == 5 || y == 1) cells.set(x, y, z, body);
		}
		for (int x : new int[] {2, 5}) for (int z : new int[] {2, 5}) cells.set(x, 0, z, b(Blocks.BLACKSTONE));
		Block[] cargo = {Blocks.GOLD_BLOCK, Blocks.RAW_IRON_BLOCK, Blocks.COAL_ORE, Blocks.AMETHYST_BLOCK, Blocks.RAW_COPPER_BLOCK};
		for (int z = 3; z <= 4; z++) for (int x = 3; x <= 4; x++) {
			cells.set(x, 2, z, state(random, cargo));
			if (random.nextBoolean()) cells.set(x, 3, z, state(random, cargo));
		}
	}

	private static void windmill(Cells cells, Random random) {
		BlockState wall = state(random, new Block[] {Blocks.STONE_BRICKS, Blocks.CALCITE, Blocks.MUD_BRICKS, Blocks.COBBLESTONE});
		BlockState roof = state(random, ROOFS), sail = state(random, new Block[] {Blocks.BIRCH_PLANKS, Blocks.SNOW_BLOCK, Blocks.STRIPPED_BIRCH_LOG});
		for (int y = 0; y <= 5; y++) cells.disc(y, 2.6 - y * 0.15, wall);
		cells.disc(6, 1.9, roof);
		cells.disc(7, 1.0, roof);
		cells.set(3, 0, 6, null);
		cells.set(3, 1, 6, null);
		cells.set(3, 5, 6, b(Blocks.SPRUCE_LOG).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
		cells.set(3, 5, 7, b(Blocks.DARK_OAK_LOG).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
		for (int i = 1; i <= 3; i++) {
			cells.set(3 - i, 5, 7, sail);
			cells.set(3 + i, 5, 7, sail);
			cells.set(3, 5 + Math.min(i, 2), 7, sail);
			cells.set(3, 5 - i, 7, sail);
		}
	}
}
