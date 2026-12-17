package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Finishing a chip: its build run through every state it can get into, one game tick at a time,
 * so the miniature can do what the build did without a box of its own ({@link Circuit}).
 *
 * <p>At the start of a tick a state found earlier is put back, the inputs are set to one
 * combination (each input face's outer layer as redstone blocks, or not), and the world ticks;
 * at the end of it whatever the box became is read. A state not seen before is kept and tried
 * in its turn with every combination, until no new state turns up. One step a tick.
 *
 * <p>A state is the box's blocks, its scheduled ticks with how far off each is, and the inputs
 * on: two boxes with the same blocks and a pulse still inside a repeater are different states,
 * and a T flip-flop read by its blocks alone would compile wrong without a word. Putting a
 * state back writes the blocks with no side effects at all, since writing them is a change an
 * observer would see, and then schedules its ticks again in their order.
 *
 * <p>Torches in a box being run are never toggled too often: the burnout record is kept outside
 * the world, so running one torch through its states would burn it out partway, and the
 * burnt-out torch would be read as part of the circuit.
 */
public final class Chips {
	private Chips() {}

	/** More states than this, and the circuit is too complicated to shrink. */
	static final int MAX_STATES = 256;
	/** Steps tried at most, one a tick: two minutes. */
	static final int MAX_STEPS = 2400;

	/** Writing a state back as it was: no neighbour told, no shape updated, nothing placed or removed doing anything. */
	private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS;

	private enum Failure {
		TOO_MANY("minicraft-justfatlard.finish.too_many", "Too many different blocks to fit in one miniature."),
		TOO_COMPLICATED("minicraft-justfatlard.chip.too_complicated", "Too complicated to shrink: it can be in more states than a chip can hold. Try fewer inputs, or a simpler circuit."),
		PISTON("minicraft-justfatlard.chip.piston", "A moving piston is more than a chip can keep track of: chips cannot have pistons yet.");

		final String key;
		final String fallback;

		Failure(String key, String fallback) {
			this.key = key;
			this.fallback = fallback;
		}
	}

	/** A scheduled tick as a state keeps it: where in the box, for which block, how many ticks off, how urgent. */
	private record Pending(int cell, Block block, int delay, TickPriority priority) {}

	/** A state of the box: compared by its key, kept to be put back. */
	private record State(int[] key, BlockState[] cells, List<Pending> ticks, int inputs) {
		@Override
		public boolean equals(Object other) {
			return other instanceof State state && Arrays.equals(key, state.key);
		}

		@Override
		public int hashCode() {
			return Arrays.hashCode(key);
		}
	}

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
		final Circuit.Builder circuit;
		final List<State> states = new ArrayList<>();
		final Map<State, Integer> known = new HashMap<>();
		/** Steps still to try: a state and a combination of inputs, packed as state * combinations + inputs. */
		final Deque<Integer> todo = new ArrayDeque<>();
		/** The step put in motion at the start of this tick, read at its end; -1 for none. */
		int running = -1;
		int steps;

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
			this.circuit = new Circuit.Builder(inputs, outputs);
		}

		BlockPos min() {
			return Workshop.origin(plot);
		}

		BoundingBox box() {
			BlockPos min = min();
			return new BoundingBox(min.getX(), min.getY(), min.getZ(), min.getX() + n - 1, min.getY() + height - 1, min.getZ() + n - 1);
		}
	}

	private static final Map<Integer, Job> jobs = new HashMap<>();

	static void start(ServerPlayer player, ServerLevel level, BlockPos bench, int plot, Ledger.Project project) {
		Job job = new Job(plot, project, level, bench, player);
		// Kept ticking with nobody there, as for any capture: see Capture.start.
		forceBox(job, true);
		Ledger.get(level.getServer()).setCapturing(plot, true);
		jobs.put(plot, job);
		wake(workshop(job), job);
		Failure failed = found(job, read(workshop(job), job, 0));
		if (failed != null) finish(level.getServer(), job, failed);
	}

	/** The start of a tick: each chip puts back the state it tries next and sets its inputs. */
	public static void startTick(MinecraftServer server) {
		for (Job job : jobs.values()) {
			Integer step = job.todo.poll();
			if (step == null) continue;
			job.running = step;
			int combinations = job.circuit.combinations();
			ServerLevel level = workshop(job);
			restore(level, job, job.states.get(step / combinations));
			setInputs(level, job, step % combinations, Block.UPDATE_ALL);
			job.steps++;
		}
	}

	/** The end of a tick: each chip reads what its box became, and is finished once nothing is left to try. */
	public static void endTick(MinecraftServer server) {
		if (jobs.isEmpty()) return;
		Map<Job, Optional<Failure>> done = new HashMap<>();
		for (Job job : jobs.values()) {
			Failure failed = null;
			if (job.running >= 0) {
				int combinations = job.circuit.combinations();
				int from = job.running / combinations;
				int inputs = job.running % combinations;
				job.running = -1;
				State reached = read(workshop(job), job, inputs);
				Integer to = job.known.get(reached);
				if (to == null) {
					failed = found(job, reached);
					to = job.states.size() - 1;
				}
				if (failed == null) job.circuit.step(from, inputs, to);
			}
			if (failed == null && job.steps + job.todo.size() > MAX_STEPS) failed = Failure.TOO_COMPLICATED;
			if (failed != null || job.todo.isEmpty()) done.put(job, Optional.ofNullable(failed));
		}
		done.forEach((job, failed) -> finish(server, job, failed.orElse(null)));
	}

	/** A state seen for the first time: kept, its look and outputs taken, and every combination from it put on the list. */
	private static Failure found(Job job, State state) {
		if (job.states.size() >= MAX_STATES) return Failure.TOO_COMPLICATED;
		for (BlockState cell : state.cells()) if (cell.is(Blocks.MOVING_PISTON)) return Failure.PISTON;
		ServerLevel level = workshop(job);
		Optional<Miniature> look = Miniature.capture(level, job.min(), job.n, job.height);
		if (look.isEmpty()) return Failure.TOO_MANY;
		int[] out = new int[job.outputs.size()];
		for (int i = 0; i < out.length; i++) out[i] = strength(level, job, job.outputs.get(i));
		int index = job.circuit.state(look.get(), out);
		job.states.add(state);
		job.known.put(state, index);
		for (int inputs = 0; inputs < job.circuit.combinations(); inputs++) job.todo.add(index * job.circuit.combinations() + inputs);
		return null;
	}

	/** Done, or given up: the build put back as it was finished, the inputs taken away, and the chip handed over if it was found. */
	private static void finish(MinecraftServer server, Job job, Failure failed) {
		jobs.remove(job.plot);
		ServerLevel level = workshop(job);
		if (!job.states.isEmpty()) restore(level, job, job.states.get(0));
		unpower(level, job.plot, job.n, job.height);
		forceBox(job, false);
		Ledger.get(server).setCapturing(job.plot, false);
		if (failed != null) {
			tell(job, failed);
			return;
		}
		Circuit circuit = job.circuit.build();
		Looks looks = new Looks(circuit.look(0), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
			Optional.of(job.maker), false, Optional.of(circuit));
		Workshop.clear(level, job.plot, job.n);
		Bench.handOver(job.benchLevel, job.bench, job.plot, job.player, looks);
	}

	// --- A state, read and put back ---

	private static State read(ServerLevel level, Job job, int inputs) {
		BlockPos min = job.min();
		BlockState[] cells = new BlockState[job.n * job.height * job.n];
		int[] ids = new int[cells.length];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = 0; y < job.height; y++) for (int z = 0; z < job.n; z++) for (int x = 0; x < job.n; x++) {
			int i = (y * job.n + z) * job.n + x;
			cells[i] = level.getBlockState(at.setWithOffset(min, x, y, z));
			ids[i] = Block.BLOCK_STATE_REGISTRY.getId(cells[i]);
		}
		// A box is never more than one chunk: plots start on chunk corners.
		@SuppressWarnings("unchecked")
		LevelChunkTicks<Block> chunkTicks = (LevelChunkTicks<Block>) level.getChunkAt(min).getBlockTicks();
		BoundingBox box = job.box();
		long now = level.getGameTime();
		List<Pending> ticks = new ArrayList<>();
		chunkTicks.getAll().filter(tick -> box.isInside(tick.pos())).sorted(ScheduledTick.DRAIN_ORDER).forEach(tick -> {
			BlockPos rel = tick.pos().subtract(min);
			int cell = (rel.getY() * job.n + rel.getZ()) * job.n + rel.getX();
			ticks.add(new Pending(cell, tick.type(), (int) Math.max(1, tick.triggerTick() - now), tick.priority()));
		});
		int[] key = Arrays.copyOf(ids, ids.length + 1 + ticks.size() * 4);
		key[ids.length] = inputs;
		int k = ids.length + 1;
		for (Pending tick : ticks) {
			key[k++] = tick.cell();
			key[k++] = BuiltInRegistries.BLOCK.getId(tick.block());
			key[k++] = tick.delay();
			key[k++] = tick.priority().getValue();
		}
		return new State(key, cells, List.copyOf(ticks), inputs);
	}

	/** Put a state back exactly: its blocks with no side effects, its inputs as they were, its ticks scheduled again in order. */
	private static void restore(ServerLevel level, Job job, State state) {
		BlockPos min = job.min();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = 0; y < job.height; y++) for (int z = 0; z < job.n; z++) for (int x = 0; x < job.n; x++) {
			BlockState want = state.cells()[(y * job.n + z) * job.n + x];
			at.setWithOffset(min, x, y, z);
			if (level.getBlockState(at) != want) level.setBlock(at, want, QUIET);
		}
		setInputs(level, job, state.inputs(), QUIET);
		level.getBlockTicks().clearArea(job.box());
		for (Pending tick : state.ticks()) {
			int x = tick.cell() % job.n, z = tick.cell() / job.n % job.n, y = tick.cell() / (job.n * job.n);
			level.scheduleTick(min.offset(x, y, z), tick.block(), tick.delay(), tick.priority());
		}
		forgetCopper(level);
	}

	/**
	 * Conductive Copper's caches, dropped: it answers a read from what it worked out earlier in the
	 * same game time, which a state put back at the start of a tick shares with the one read at
	 * the end of the last, and a quiet write never reaches what would clear them.
	 */
	private static void forgetCopper(ServerLevel level) {
		if (COPPER_INVALIDATE == null) return;
		try {
			COPPER_INVALIDATE.invoke(null, level);
		} catch (ReflectiveOperationException | RuntimeException e) {
			LOGGER.warn("Conductive Copper's invalidate failed; a chip with copper in it may be read wrong", e);
		}
	}

	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(Main.MOD_ID);
	private static final java.lang.reflect.Method COPPER_INVALIDATE = copperInvalidate();

	private static java.lang.reflect.Method copperInvalidate() {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("conductive_copper")) return null;
		try {
			return Class.forName("justfatlard.conductive_copper.api.ConductiveCopperApi").getMethod("invalidate", ServerLevel.class);
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("Conductive Copper is here without ConductiveCopperApi.invalidate; a chip with copper in it may be read wrong");
			return null;
		}
	}

	/**
	 * Every block in the box told once that something beside it changed, as placing it by hand
	 * would have: a build stood up quietly (back on a bench to be changed, or pasted in) has a
	 * torch that has not noticed its block is powered, and a clock that has never been started.
	 */
	private static void wake(ServerLevel level, Job job) {
		BlockPos min = job.min();
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int y = 0; y < job.height; y++) for (int z = 0; z < job.n; z++) for (int x = 0; x < job.n; x++) {
			at.setWithOffset(min, x, y, z);
			if (!level.getBlockState(at).isAir()) level.neighborChanged(at.immutable(), Blocks.AIR, null);
		}
	}

	private static void setInputs(ServerLevel level, Job job, int inputs, int flags) {
		for (int i = 0; i < job.inputs.size(); i++) power(level, job.plot, job.n, job.height, job.inputs.get(i), (inputs & 1 << i) != 0, flags);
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
		List<BlockPos> cells = new ArrayList<>();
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

	private static BlockState unpowered(Direction face) {
		return face == Direction.DOWN ? Workshop.FOOTPRINT : Blocks.AIR.defaultBlockState();
	}

	/** The layer just outside a face as redstone blocks, or back to what is there when nothing powers it. */
	private static void power(ServerLevel level, int plot, int n, int height, Direction face, boolean on, int flags) {
		BlockState want = on ? Blocks.REDSTONE_BLOCK.defaultBlockState() : unpowered(face);
		for (BlockPos cell : faceCells(plot, n, height, face)) {
			BlockPos outside = cell.relative(face);
			if (level.getBlockState(outside) != want) level.setBlock(outside, want, flags);
		}
	}

	/**
	 * Every face's layer as it is with nothing powering it, quietly. Run after a capture, and before
	 * one: a server stopped in the middle of one leaves its redstone blocks standing.
	 */
	static void unpower(ServerLevel level, int plot, int n, int height) {
		for (Direction face : Direction.values()) {
			for (BlockPos cell : faceCells(plot, n, height, face)) {
				BlockPos outside = cell.relative(face);
				if (level.getBlockState(outside).is(Blocks.REDSTONE_BLOCK)) level.setBlock(outside, unpowered(face), QUIET);
			}
		}
	}

	/** Whether this spot is in a box being run through its states, where a torch may toggle as often as it is told. */
	public static boolean running(ServerLevel level, BlockPos pos) {
		if (jobs.isEmpty() || !Workshop.isWorkshop(level)) return false;
		for (Job job : jobs.values()) if (job.box().isInside(pos)) return true;
		return false;
	}

	private static void forceBox(Job job, boolean on) {
		BlockPos min = job.min();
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
