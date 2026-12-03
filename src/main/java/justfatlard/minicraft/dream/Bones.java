package justfatlard.minicraft.dream;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;

import java.util.Random;

import static justfatlard.minicraft.dream.Reveries.*;

final class Bones {
	private Bones() {}

	static final Piece[] PIECES = {new Piece("Skull", Bones::skull), new Piece("Skeleton", Bones::skeleton), new Piece("Ribcage", Bones::ribcage),
		new Piece("Fossil", Bones::fossil)};


	/**
	 * A skull in bone, as square as anything in this world is: a cube of a head, the sockets deep and
	 * dark, a notch of a nose, a jaw a little narrower with its teeth gapped.
	 */
	private static void skull(Cells cells, Random random) {
		BlockState bone = Blocks.BONE_BLOCK.defaultBlockState(), dark = Blocks.BLACKSTONE.defaultBlockState();
		BlockState ground = state(random, new Block[] {Blocks.SOUL_SOIL, Blocks.MOSS_BLOCK, Blocks.COARSE_DIRT, Blocks.POLISHED_DEEPSLATE});
		for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) cells.set(x, 0, z, ground);
		for (int y = 3; y <= 7; y++) for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) cells.set(x, y, z, bone);
		for (int y = 1; y <= 2; y++) for (int z = 2; z <= 6; z++) for (int x = 2; x <= 5; x++) cells.set(x, y, z, bone);
		// Sockets two deep, black at the back so they read as holes from any light.
		for (int x : new int[] {2, 5}) for (int y = 4; y <= 5; y++) {
			cells.clear(x, y, 6);
			cells.set(x, y, 5, dark);
		}
		cells.clear(3, 3, 6);
		cells.clear(4, 3, 6);
		cells.set(3, 3, 5, dark);
		cells.set(4, 3, 5, dark);
		for (int x = 2; x <= 5; x += 2) cells.clear(x + 1, 2, 6);
		for (int i = 0; i < 2 + random.nextInt(3); i++) {
			int x = 1 + random.nextInt(6), z = 1 + random.nextInt(6);
			if (cells.at(x, 7, z) != null) cells.set(x, 7, z, Blocks.CALCITE.defaultBlockState());
		}
		if (random.nextInt(3) == 0) cells.set(1 + random.nextInt(2), 1, 1, state(random, FLOWERS));
	}

	private static BlockState bone(Direction.Axis axis) {
		return b(Blocks.BONE_BLOCK).setValue(RotatedPillarBlock.AXIS, axis);
	}

	private static void skeleton(Cells cells, Random random) {
		BlockState ground = state(random, new Block[] {Blocks.SAND, Blocks.COARSE_DIRT, Blocks.MOSS_BLOCK, Blocks.SOUL_SOIL});
		cells.box(0, 0, 0, 7, 0, 7, ground);
		BlockState up = b(Blocks.BONE_BLOCK), alongZ = bone(Direction.Axis.Z), alongX = bone(Direction.Axis.X);
		cells.box(2, 1, 5, 4, 2, 7, up);
		cells.set(2, 2, 7, b(Blocks.BLACKSTONE));
		cells.set(4, 2, 7, b(Blocks.BLACKSTONE));
		for (int z = 1; z <= 4; z++) cells.set(3, 1, z, alongZ);
		for (int z : new int[] {3, 4}) cells.box(1, 1, z, 5, 1, z, alongX);
		cells.box(2, 1, 1, 4, 1, 1, alongX);
		cells.set(2, 1, 0, alongZ);
		cells.set(4, 1, 0, alongZ);
		for (int z = 2; z <= 4; z++) {
			cells.set(0, 1, z, alongZ);
			cells.set(6, 1, z, alongZ);
		}
		for (int i = 0; i < 3; i++) {
			int x = random.nextInt(DESIGN), z = random.nextInt(DESIGN);
			if (cells.isAir(x, 1, z)) cells.set(x, 1, z, state(random, FLOWERS));
		}
	}

	private static void ribcage(Cells cells, Random random) {
		BlockState ground = state(random, new Block[] {Blocks.SAND, Blocks.RED_SAND, Blocks.COARSE_DIRT, Blocks.GRASS_BLOCK});
		cells.box(0, 0, 0, 7, 0, 7, ground);
		BlockState up = b(Blocks.BONE_BLOCK), alongX = bone(Direction.Axis.X);
		for (int z : new int[] {1, 3, 5}) {
			for (int y = 1; y <= 4; y++) {
				cells.set(0, y, z, up);
				cells.set(7, y, z, up);
			}
			cells.set(1, 5, z, alongX);
			cells.set(6, 5, z, alongX);
			cells.box(2, 6, z, 5, 6, z, alongX);
		}
		for (int z = 0; z <= 6; z++) cells.box(3, 7, z, 4, 7, z, bone(Direction.Axis.Z));
		cells.set(3, 1, 3, state(random, FLOWERS));
	}

	private static void fossil(Cells cells, Random random) {
		BlockState rock = state(random, new Block[] {Blocks.STONE, Blocks.DEEPSLATE, Blocks.TUFF, Blocks.BLACKSTONE});
		cells.box(0, 0, 1, 7, 5, 6, rock);
		cells.box(0, 6, 1, 7, 6, 6, b(Blocks.GRASS_BLOCK));
		for (int i = 0; i < 5; i++) cells.set(random.nextInt(DESIGN), random.nextInt(6), 6, state(random, new Block[] {Blocks.COAL_ORE, Blocks.DIORITE, Blocks.GRAVEL}));
		BlockState bone = b(Blocks.BONE_BLOCK), alongX = bone(Direction.Axis.X);
		cells.box(1, 3, 6, 5, 3, 6, alongX);
		for (int x : new int[] {2, 4}) {
			cells.set(x, 2, 6, bone);
			cells.set(x, 4, 6, bone);
		}
		cells.box(6, 2, 6, 6, 4, 6, bone);
		cells.set(6, 4, 6, b(Blocks.BLACKSTONE));
		cells.set(0, 2, 6, bone);
		cells.set(0, 4, 6, bone);
	}
}
