package justfatlard.minicraft.debris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where a spot lies from whatever sheds things on it, which decides how much gathers there and how
 * big. Rock sorts itself as it falls: the largest stops against the wall and the small rolls on. A
 * tree has toadstools at its trunk and drops its wood under its leaves. Open ground has nothing
 * above it to shed, and keeps next to nothing.
 */
enum Band {
	/** Against a cliff. */
	WALL(0.9F, 2),
	/** Against a bank, too low to have dropped anything tall. */
	BANK(0.5F, 4),
	/** Further out from either. */
	SCREE(0.45F, 9),
	TRUNK(0.4F, 0),
	CANOPY(0.35F, 5),
	/** At the water's edge, all of it washed small. */
	SHORE(0.35F, 0),
	/** Rock with no soil over it. */
	BARE(0.2F, 12),
	OPEN(0.03F, 5);

	/** Of tries at such a spot, the part that leave something, before the district has its say. */
	final float share;
	/** How many of those there are to each large one; 0 for none. */
	final int largeOneIn;

	Band(float share, int largeOneIn) {
		this.share = share;
		this.largeOneIn = largeOneIn;
	}

	private static final int AGAINST = 2, SCREE_REACH = 6, SHORE_REACH = 2, TRUNK_REACH = 2;
	/** Less of a rise than the first is only the lie of the land. */
	private static final int LOW = 3, TALL = 6;

	static Band of(WorldGenLevel level, BlockPos at, boolean underTree) {
		int beside = rise(level, at, AGAINST);
		if (beside >= LOW) return beside >= TALL ? WALL : BANK;
		if (underTree && trunk(level, at)) return TRUNK;
		if (rise(level, at, SCREE_REACH / 2 + 1) >= LOW || rise(level, at, SCREE_REACH) >= LOW) return SCREE;
		if (underTree) return CANOPY;
		if (shore(level, at)) return SHORE;
		BlockState ground = level.getBlockState(at.below());
		return Rock.of(ground) != null && !ground.is(BlockTags.SAND) ? BARE : OPEN;
	}

	/** How far natural ground this many blocks off stands over the spot. A trunk, a house or a hedge is no slope. */
	private static int rise(WorldGenLevel level, BlockPos at, int reach) {
		int most = 0;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos off = at.relative(side, reach);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, off.getX(), off.getZ());
			if (top - at.getY() > most && level.getBlockState(off.atY(top - 1)).is(DebrisFeature.GROUND)) most = top - at.getY();
		}
		return most;
	}

	private static boolean trunk(WorldGenLevel level, BlockPos at) {
		for (BlockPos near : BlockPos.betweenClosed(at.offset(-TRUNK_REACH, 0, -TRUNK_REACH), at.offset(TRUNK_REACH, 1, TRUNK_REACH))) {
			if (level.getBlockState(near).is(BlockTags.LOGS)) return true;
		}
		return false;
	}

	private static boolean shore(WorldGenLevel level, BlockPos at) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (int reach = 1; reach <= SHORE_REACH; reach++) {
				if (level.getFluidState(at.relative(side, reach).below()).is(FluidTags.WATER)) return true;
			}
		}
		return false;
	}
}
