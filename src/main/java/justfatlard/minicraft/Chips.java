package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Finishing a chip: its build tried with every combination of its inputs, one after another,
 * each left to settle before its look and its outputs are taken.
 *
 * <p>An input face is powered as the floor is for a miniature that responds to redstone: the
 * layer just outside that face becomes redstone blocks. An output is the strongest signal the
 * build gives into the layer just outside its face, read as whatever stood there would read it.
 *
 * <p>Settled is the box unchanged for {@link #QUIET} ticks running, longer than any one
 * repeater's delay. A build that is still changing after {@link #PATIENCE} ticks is not a gate:
 * a clock, or anything that keeps going on its own, which this cannot capture, and the bench
 * says so and leaves the build as it was.
 */
public final class Chips {
	private Chips() {}

	/** Ticks the box must stay the same to count as settled: a repeater at its longest, and some. */
	static final int QUIET = 10;
	/** Ticks one combination may take to settle before the build is taken for one that never does. */
	static final int PATIENCE = 200;

	private static final class Job {
		final int plot;
		final int n;
		final int height;
		final ServerLevel benchLevel;
		final BlockPos bench;
		final UUID player;
		final String maker;
		final List<Direction> inputs;
		final List<Direction> outputs;
		final Gate.Builder table;
		int row = -1;
		int waited;
		int quiet;
		Miniature last;

		Job(int plot, Ledger.Project project, ServerLevel benchLevel, BlockPos bench, ServerPlayer player) {
			this.plot = plot;
			this.n = project.n();
			this.height = project.height();
			this.benchLevel = benchLevel;
			this.bench = bench.immutable();
			this.player = player.getUUID();
			this.maker = player.getName().getString();
			this.inputs = project.inputFaces();
			this.outputs = project.outputFaces();
			this.table = new Gate.Builder(inputs, outputs);
		}
	}

	/** Why a build could not be made a chip. */
	private enum Failure {
		TOO_MANY("minicraft-justfatlard.finish.too_many", "Too many different blocks to fit in one miniature."),
		NEVER_SETTLES("minicraft-justfatlard.chip.never_settles", "It never settles: a chip has to come to rest however it is powered.");

		final String key;
		final String fallback;

		Failure(String key, String fallback) {
			this.key = key;
			this.fallback = fallback;
		}
	}

	private static final Map<Integer, Job> jobs = new HashMap<>();

	static void start(ServerPlayer player, ServerLevel level, BlockPos bench, int plot, Ledger.Project project) {
		Job job = new Job(plot, project, level, bench, player);
		// Kept ticking with nobody there, as for any capture: see Capture.start.
		forceBox(job, true);
		Ledger.get(level.getServer()).setCapturing(plot, true);
		jobs.put(plot, job);
		next(job);
	}

	/** Every tick: each chip watches its box settle, then takes the row and powers the next. */
	public static void tick(MinecraftServer server) {
		if (jobs.isEmpty()) return;
		for (Iterator<Job> it = jobs.values().iterator(); it.hasNext(); ) {
			Job job = it.next();
			Failure failed = step(job);
			boolean done = job.row >= job.table.rowsWanted();
			if (failed == null && !done) continue;
			unpower(workshop(job), job.plot, job.n, job.height);
			forceBox(job, false);
			Ledger.get(server).setCapturing(job.plot, false);
			it.remove();
			if (failed != null) tell(job, failed);
			else hand(job);
		}
	}

	/** Watch the box one more tick; take the row once it has settled. Why it cannot be captured, or null. */
	private static Failure step(Job job) {
		ServerLevel level = workshop(job);
		Optional<Miniature> now = Miniature.capture(level, Workshop.origin(job.plot), job.n, job.height);
		if (now.isEmpty()) return Failure.TOO_MANY;
		job.waited++;
		job.quiet = job.last != null && Gate.same(job.last, now.get()) ? job.quiet + 1 : 0;
		job.last = now.get();
		if (job.quiet < QUIET) return job.waited > PATIENCE ? Failure.NEVER_SETTLES : null;
		int[] out = new int[job.outputs.size()];
		for (int i = 0; i < out.length; i++) out[i] = strength(level, job, job.outputs.get(i));
		job.table.row(now.get(), out);
		next(job);
		return null;
	}

	/** Power the inputs for the next row, if there is one, and start watching again. */
	private static void next(Job job) {
		job.row++;
		job.waited = 0;
		job.quiet = 0;
		job.last = null;
		if (job.row >= job.table.rowsWanted()) return;
		ServerLevel level = workshop(job);
		for (int i = 0; i < job.inputs.size(); i++) power(level, job.plot, job.n, job.height, job.inputs.get(i), (job.row & 1 << i) != 0);
	}

	/**
	 * The strongest signal the build gives out of this face: what a block standing against each
	 * cell of that face would be powered by, through the cell if the cell is solid.
	 */
	private static int strength(ServerLevel level, Job job, Direction face) {
		int best = 0;
		for (BlockPos cell : faceCells(job.plot, job.n, job.height, face)) {
			best = Math.max(best, level.getSignal(cell, face.getOpposite()));
		}
		return best;
	}

	/** The cells of the box on this face. */
	private static List<BlockPos> faceCells(int plot, int n, int height, Direction face) {
		BlockPos min = Workshop.origin(plot);
		List<BlockPos> cells = new java.util.ArrayList<>();
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			boolean on = switch (face) {
				case DOWN -> y == 0;
				case UP -> y == height - 1;
				case NORTH -> z == 0;
				case SOUTH -> z == n - 1;
				case WEST -> x == 0;
				case EAST -> x == n - 1;
			};
			if (on) cells.add(min.offset(x, y, z));
		}
		return cells;
	}

	/** The layer just outside a face as redstone blocks, or back to what is there when nothing powers it. */
	private static void power(ServerLevel level, int plot, int n, int height, Direction face, boolean on) {
		BlockState off = face == Direction.DOWN ? Workshop.FOOTPRINT : Blocks.AIR.defaultBlockState();
		BlockState want = on ? Blocks.REDSTONE_BLOCK.defaultBlockState() : off;
		for (BlockPos cell : faceCells(plot, n, height, face)) {
			BlockPos outside = cell.relative(face);
			if (level.getBlockState(outside) != want) level.setBlock(outside, want, Block.UPDATE_ALL);
		}
	}

	/**
	 * Every face's layer as it is with nothing powering it, quietly. Run after a capture, and before
	 * one: a server stopped in the middle of one leaves its redstone blocks standing.
	 */
	static void unpower(ServerLevel level, int plot, int n, int height) {
		for (Direction face : Direction.values()) {
			BlockState off = face == Direction.DOWN ? Workshop.FOOTPRINT : Blocks.AIR.defaultBlockState();
			for (BlockPos cell : faceCells(plot, n, height, face)) {
				BlockPos outside = cell.relative(face);
				if (level.getBlockState(outside).is(Blocks.REDSTONE_BLOCK)) level.setBlock(outside, off, Block.UPDATE_ALL);
			}
		}
	}

	private static void hand(Job job) {
		ServerLevel level = workshop(job);
		Gate gate = job.table.build();
		Looks looks = new Looks(gate.look(0), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
			Optional.of(job.maker), false, Optional.of(gate));
		Workshop.clear(level, job.plot, job.n);
		Bench.handOver(job.benchLevel, job.bench, job.plot, job.player, looks);
	}

	private static void forceBox(Job job, boolean on) {
		BlockPos min = Workshop.origin(job.plot);
		workshop(job).setChunkForced(min.getX() >> 4, min.getZ() >> 4, on);
	}

	private static ServerLevel workshop(Job job) {
		return Workshop.level(job.benchLevel.getServer());
	}

	private static void tell(Job job, Failure failure) {
		ServerPlayer player = job.benchLevel.getServer().getPlayerList().getPlayer(job.player);
		if (player != null) player.sendSystemMessage(Component.translatableWithFallback(failure.key, failure.fallback));
	}

	static void forgetAll() {
		jobs.clear();
	}
}
