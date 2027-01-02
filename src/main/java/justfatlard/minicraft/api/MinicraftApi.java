package justfatlard.minicraft.api;

import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.Miniature;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.Optional;

/**
 * What another mod may read of a placed miniature: its cells, as they stand in the world. Read
 * only, server side only (a client's miniature knows nothing of its build), and in vanilla types
 * alone, so it can be called by reflection with no build dependency on Minicraft, behind
 * {@code FabricLoader.getInstance().isModLoaded("minicraft-justfatlard")}.
 */
public final class MinicraftApi {
	private MinicraftApi() {}

	private static final java.util.List<java.util.function.ToIntBiFunction<Level, BlockPos>> COMPARATOR_READERS = new java.util.concurrent.CopyOnWriteArrayList<>();

	/**
	 * Gives what a comparator reads from a miniature with no function of its own, as a mod reads
	 * what is built inside: a capacitor's charge. Each reader gives 0 to 15, or -1 for nothing of
	 * its own here; the comparator reads the strongest, 0 if none gives anything. A reader whose
	 * value changes calls {@link #comparatorChanged}.
	 */
	public static void readComparator(java.util.function.ToIntBiFunction<Level, BlockPos> reader) {
		COMPARATOR_READERS.add(reader);
	}

	/** What the readers give the miniature at this spot, -1 if none gives anything. */
	public static int comparatorReading(Level level, BlockPos pos) {
		int best = -1;
		for (java.util.function.ToIntBiFunction<Level, BlockPos> reader : COMPARATOR_READERS) best = Math.max(best, reader.applyAsInt(level, pos));
		return Math.min(best, 15);
	}

	/** Tells the comparators beside a miniature that what they read from it may have changed. */
	public static void comparatorChanged(Level level, BlockPos pos) {
		level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
	}

	/**
	 * A miniature's cells in the world's frame: x east, y up, z south, each cell a 1/size cube of
	 * the block, every turn already applied (the Construct dialog's, and the block's facing) and
	 * each block state turned with it. A slab's cells fill {@code height} of the {@code size} rows,
	 * starting at row {@code lift}: 0 for a bottom slab, {@code size - height} for a top one.
	 *
	 * @param chip a chip's cells are the look of the state its circuit is in now, and what it gives
	 *     out comes from its circuit, not from them
	 * @param version changes whenever the cells may have; see {@link MiniatureBlockEntity#version}
	 */
	public record Cells(int size, int height, int lift, boolean slab, boolean chip, long version, BlockState[] cells) {
		/** The cell at x, y, z of the {@code size} grid; air outside the build. */
		public BlockState at(int x, int y, int z) {
			int row = y - lift;
			if (x < 0 || z < 0 || x >= size || z >= size || row < 0 || row >= height) return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
			return cells[(row * size + z) * size + x];
		}
	}

	/**
	 * Clears to air every cell of the miniature at this spot that this picks out, in every look it
	 * has, and draws it again, its version changing: what another mod does to the build inside, a
	 * fuse cell blown. A chip is left alone. How many cells went; 0 if no miniature stands here.
	 */
	public static int removeCells(ServerLevel level, BlockPos pos, java.util.function.Predicate<BlockState> which) {
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature ? miniature.removeCells(level, which) : 0;
	}

	/**
	 * Clears the one cell at x, y, z of {@link #cells}' world frame, if this picks it out, from every
	 * look that holds it: an iron cell eaten away. Whether it went; false for a chip or no miniature.
	 */
	public static boolean removeCell(ServerLevel level, BlockPos pos, int x, int y, int z, java.util.function.Predicate<BlockState> which) {
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return false;
		Miniature look = miniature.miniature();
		if (look == null) return false;
		BlockState block = miniature.getBlockState();
		int size = look.n(), turns = turns(block);
		boolean top = look.isSlab() && block.getValue(MiniatureBlock.TYPE) == SlabType.TOP;
		int row = y - (top ? size - look.height() : 0), bx = x, bz = z;
		// Turned back the way cells() turned it: anticlockwise, a quarter at a time.
		for (int i = 0; i < turns; i++) {
			int was = bx;
			bx = bz;
			bz = size - 1 - was;
		}
		return miniature.removeCell(level, bx, row, bz, which);
	}

	private static int turns(BlockState block) {
		return switch (block.getValue(MiniatureBlock.FACING)) {
			case WEST -> 1;
			case NORTH -> 2;
			case EAST -> 3;
			default -> 0;
		};
	}

	/** Whether the miniature at this spot is a seat: one with a cushion in its functional slot. */
	public static boolean isSeat(Level level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.isSeat();
	}

	/**
	 * Sits a mob or a player down on the seat at this spot, as a right-click does: they ride it until
	 * they {@code stopRiding}, or until it is broken. False when it is no seat, or somebody sits there.
	 */
	public static boolean sit(ServerLevel level, BlockPos pos, LivingEntity who) {
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.sit(who, level);
	}

	/** The cells of the miniature at this spot, if one stands there with a build to read. */
	public static Optional<Cells> cells(Level level, BlockPos pos) {
		if (level.isClientSide() || !(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return Optional.empty();
		Miniature look = miniature.miniature();
		if (look == null) return Optional.empty();
		BlockState block = miniature.getBlockState();
		int size = look.n(), height = look.height();
		int turns = turns(block);
		BlockState[] cells = new BlockState[size * height * size];
		for (int y = 0; y < height; y++) for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
			int tx = x, tz = z;
			BlockState state = look.at(x, y, z);
			// Turned as it is drawn: clockwise, a quarter at a time.
			for (int i = 0; i < turns; i++) {
				int was = tx;
				tx = size - 1 - tz;
				tz = was;
				state = state.rotate(Rotation.CLOCKWISE_90);
			}
			cells[(y * size + tz) * size + tx] = state;
		}
		boolean top = look.isSlab() && block.getValue(MiniatureBlock.TYPE) == SlabType.TOP;
		return Optional.of(new Cells(size, height, top ? size - height : 0, look.isSlab(), miniature.looks().map(l -> l.isChip()).orElse(false),
			miniature.version(), cells));
	}
}
