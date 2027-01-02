package justfatlard.minicraft;

import com.mojang.math.Transformation;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.BoxShapes;
import justfatlard.pandorical.api.CellsDrawing;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What a placed miniature is: its looks, what it works as, what it is mostly made of, and how it
 * is drawn.
 *
 * <p>Drawn as part of the land ({@link justfatlard.pandorical.api.BlockCellsApi}): in the chunk's own
 * mesh, with nothing standing there and nothing done for it from tick to tick, by every client that
 * can. For the rest something stands at the block while one of them is near ({@link Onlookers}): for
 * an older Pandorical, one entity with a structure scaled to 1/N hanging from it; for a client with
 * none, a block display for each cell that can be seen, the way Bonsai Saplings draws its trees,
 * capped. One that keeps changing is a structure for everybody until it settles, as every change to
 * the land builds that part of the chunk again. The cells are the record; every drawing, and the
 * shape, is made from them.
 */
public class MiniatureBlockEntity extends BlockEntity {
	public static final String FIGURE_TAG = "minicraft_figure";
	public static final String ANCHOR_TAG = "minicraft_anchor";
	/** Beside the anchor and figure tags, on the drawing of another miniature sharing the block. */
	static final String OTHER_TAG = "minicraft_other_half";
	/** The display drawing a block sharing the block: a slab, a board, a topper. */
	static final String OTHER_PIECE_TAG = "minicraft_other_piece";
	/** Before a figure's cell, which it is tagged with too, so a change of look finds the figures that changed. */
	private static final String CELL_TAG = "minicraft_cell:";
	/** Past this many showing cells the displays stop; the structure has no such limit. */
	static final int MAX_FIGURES = 1024;
	private static final float VIEW_RANGE = 0.6F;

	/** Where an item keeps what its function holds, beside the looks in its custom data. */
	static final String FUNCTION_KEY = "function_state";

	private Looks looks;
	/** A shape and whether it is a whole block, which every face of the miniature asks as its chunk is built. */
	private record Solid(VoxelShape shape, boolean whole) {
		static final Solid BLOCK = new Solid(Shapes.block(), true);

		Solid(VoxelShape shape) {
			this(shape, Block.isShapeFullBlock(shape));
		}
	}

	/**
	 * One per look, built when first wanted, by a thread building a chunk as soon as by the game's own: see {@link #lookIndex}.
	 * Another map once anything they are made from has changed, never this one emptied: one still being worked out goes in the old.
	 */
	private volatile Map<Integer, Solid> shapes = new ConcurrentHashMap<>();
	/** Stamped afresh whenever the look it wears may have changed; see {@link #version}. */
	private long version = VERSIONS.incrementAndGet();
	private static final java.util.concurrent.atomic.AtomicLong VERSIONS = new java.util.concurrent.atomic.AtomicLong();

	/** A chip's state: where its circuit is now; see {@link Circuit}. */
	private int state;
	/** What it works as, made from its looks; null for nothing. */
	private Function function;
	/** The block filling most of its build as built, which it sounds and breaks like. Worked out as its looks are set. */
	private BlockState majority = Blocks.STONE.defaultBlockState();
	/** The name it was given at the bench, or null; carried as the item's custom name. */
	private Component name;
	/** How it is to be turned, mirrored and flipped when built full size; kept here only, never on the item. */
	private Transform transform = Transform.NONE;
	/** What its function held, read from an item before it had a world to be loaded into. */
	private CompoundTag pendingFunction;

	/**
	 * Its looks as saved, where not all of them can be read here (a block or item of a mod that is
	 * missing), with what its function held and what shares its block: saved again as they were, so
	 * it is whole once that mod is back.
	 */
	private CompoundTag unread, unreadFunction, unreadOther;
	/**
	 * The thing it is worn as, kept as the item had it and given back to the item as it was ({@link Worn#KEY}).
	 * What else the item carries of it, its armour and damage, the block entity keeps as any component it does not read.
	 */
	private CompoundTag worn;
	/** What shares its block, in the half its slab leaves; null for nothing. See {@link OtherHalf}. */
	private OtherHalf other;
	/** Which half it fills while something shares its block, whose state then says double. */
	private SlabType ownHalf = SlabType.BOTTOM;

	public MiniatureBlockEntity(BlockPos pos, BlockState state) {
		super(Main.MINIATURE_BLOCK_ENTITY, pos, state);
	}

	/**
	 * A number that changes whenever the look it wears may have: placed, loaded, powered, worked,
	 * stepped, turned. Unique across every miniature since the server started, so one taken from a
	 * block entity that was unloaded and loaded again never matches its old one.
	 */
	public long version() {
		return version;
	}

	public Optional<Looks> looks() {
		return Optional.ofNullable(looks);
	}

	/** The look it wears now, turned, mirrored and flipped as it is to be built full size. */
	public Miniature miniature() {
		if (looks == null) return null;
		BlockState state = getBlockState();
		Miniature look = looks.circuit().map(circuit -> circuit.look(this.state))
			.orElseGet(() -> looks.look(state.getValue(MiniatureBlock.POWERED), state.getValue(MiniatureBlock.HANDLED)));
		if (transform.isNone()) return look;
		Transformed last = transformed;
		if (last == null || look != last.from || !transform.equals(last.by)) transformed = last = new Transformed(look, transform, transform.apply(look).build());
		return last.to;
	}

	private record Transformed(Miniature from, Transform by, Miniature to) {}

	/** The last look transformed: asked for on every redraw and shape. */
	private Transformed transformed;

	/** The four of a miniature's looks are 0 to 3; a chip's are counted on from there. */
	private int lookIndex() {
		if (looks != null && looks.circuit().isPresent()) return 4 + looks.circuit().get().lookIndex(state);
		BlockState state = getBlockState();
		return Looks.index(state.getValue(MiniatureBlock.POWERED), state.getValue(MiniatureBlock.HANDLED));
	}

	public Function function() {
		return function;
	}

	public boolean isSeat() {
		return function instanceof Seat.Sitting;
	}

	/** Sits them down on it; false when it is no seat or is taken. */
	public boolean sit(net.minecraft.world.entity.LivingEntity who, net.minecraft.server.level.ServerLevel level) {
		return function instanceof Seat.Sitting seat && seat.sit(who, level, getBlockPos());
	}

	/** The name it was given at the bench, or null. */
	public Component name() {
		return name;
	}

	/** What a menu it opens is called: its own name if it has one, as a renamed chest's is, or the block's. */
	public Component title(Component otherwise) {
		return name != null ? name : otherwise;
	}

	/** How it is to be turned, mirrored and flipped when built full size, which is how it is drawn too. */
	public Transform transform() {
		return transform;
	}

	/** How it stands in the world, and so how it is built full size: its transform, then turned with the block. */
	public Transform standing() {
		return transform.turned(turns());
	}

	private int turns() {
		return turns(getBlockState().getValue(MiniatureBlock.FACING));
	}

	/** Turned, mirrored or flipped: drawn so at once, by the cells that change, and kept. */
	public void setTransform(Transform transform) {
		if (transform.equals(this.transform)) return;
		Miniature before = miniature();
		double liftBefore = lift();
		this.transform = transform;
		shapes = new ConcurrentHashMap<>();
		setChanged();
		if (level instanceof ServerLevel server && looks != null) {
			redraw(server, before, liftBefore);
			// A chip's faces turned with it: its outputs give where they face now, and its inputs are read from there.
			if (looks.isChip()) {
				tellAround(server);
				server.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
			}
		}
	}

	/** Whether it is drawn as one block carved to its shape rather than as tiny blocks. */
	public boolean wholeTexture() {
		return looks != null && looks.wholeTexture();
	}

	/** The block it sounds and breaks like: whichever fills the most cells as built. */
	public BlockState majority() {
		return majority;
	}

	/** Take on these looks: the function they name made afresh if it is not the one held, the majority worked out again. */
	private void setLooks(Looks found) {
		Item before = looks == null ? null : looks.function().orElse(null);
		looks = found;
		unread = unreadFunction = null;
		shapes = new ConcurrentHashMap<>();
		BlockState most = found.off().majority();
		majority = most.isAir() ? Blocks.STONE.defaultBlockState() : most;
		Item now = found.function().orElse(null);
		if (function == null || before != now) {
			if (function != null) function.removed();
			function = now == null ? null : Functions.create(now, this);
		}
	}

	/**
	 * Every cell of every look that this picks out is cleared to air, and it is drawn again: a
	 * fuse built inside it blown. A chip's cells are its circuit's, and are left alone. How many
	 * cells went.
	 */
	public int removeCells(ServerLevel level, java.util.function.Predicate<BlockState> which) {
		if (looks == null || looks.isChip()) return 0;
		int[] removed = {0};
		java.util.function.UnaryOperator<Miniature> clear = look -> {
			byte[] cells = look.cells().clone();
			for (int i = 0; i < cells.length; i++) {
				int cell = cells[i] & 0xFF;
				if (cell != 0 && which.test(look.palette().get(cell - 1))) {
					cells[i] = 0;
					removed[0]++;
				}
			}
			return new Miniature(look.n(), look.height(), look.palette(), cells);
		};
		Looks cleared = new Looks(clear.apply(looks.off()), looks.powered().map(clear), looks.handled().map(clear),
			looks.handledPowered().map(clear), looks.handle(), looks.function(), looks.maker(), looks.wholeTexture(), looks.circuit());
		if (removed[0] == 0) return 0;
		setLooks(cleared);
		setChanged();
		show(level);
		return removed[0];
	}

	/**
	 * Clears the cell at x, y, z of the build, in its own frame, from every look that holds it there
	 * and this picks out. Whether it went.
	 */
	public boolean removeCell(ServerLevel level, int x, int y, int z, java.util.function.Predicate<BlockState> which) {
		if (looks == null || looks.isChip()) return false;
		Miniature off = looks.off();
		if (x < 0 || z < 0 || y < 0 || x >= off.n() || z >= off.n() || y >= off.height() || !which.test(off.at(x, y, z))) return false;
		java.util.function.UnaryOperator<Miniature> clear = look -> {
			if (y >= look.height() || !which.test(look.at(x, y, z))) return look;
			byte[] cells = look.cells().clone();
			cells[look.index(x, y, z)] = 0;
			return new Miniature(look.n(), look.height(), look.palette(), cells);
		};
		setLooks(new Looks(clear.apply(off), looks.powered().map(clear), looks.handled().map(clear),
			looks.handledPowered().map(clear), looks.handle(), looks.function(), looks.maker(), looks.wholeTexture(), looks.circuit()));
		setChanged();
		show(level);
		return true;
	}

	/** It works as something else now, or as nothing: an anvil worn through. What it held is let go, since only an anvil wears. */
	void changeFunction(Optional<Item> item) {
		if (looks == null) return;
		setLooks(looks.withFunction(item.filter(Functions::supported)));
		setChanged();
	}

	/** A tick on the server, for a function that works over time. */
	void tick(ServerLevel level, BlockPos pos, BlockState state) {
		if (function != null && function.ticks()) function.tick(level, pos, state);
	}

	/** How far up the block its cells start: a top slab sits on the upper half. */
	private double lift() {
		Miniature look = miniature();
		if (look == null || !look.isSlab()) return 0;
		return half() == SlabType.TOP ? (double) (look.n() - look.height()) / look.n() : 0;
	}

	// --- Sharing the block ---

	public Optional<OtherHalf> other() {
		return Optional.ofNullable(other);
	}

	/** The half it fills: as its state says, or as kept while something shares the block. */
	public SlabType half() {
		SlabType type = getBlockState().getValue(MiniatureBlock.TYPE);
		return type == SlabType.DOUBLE && other != null ? ownHalf : type;
	}

	/** Whether what shares the block is in the top half. */
	private boolean otherInTop() {
		return half() == SlabType.BOTTOM;
	}

	/** A block sharing it, as it stands now with its bit; null for none, or for another miniature. */
	public BlockState carried() {
		return other instanceof OtherHalf.Placed placed ? placed.state() : null;
	}

	/** Its state with what shares the block counted: the brighter light, and whether a carried topper is a signal source. */
	BlockState withOther(BlockState state) {
		Miniature look = looks == null ? null : looks.circuit().map(circuit -> circuit.look(this.state))
			.orElseGet(() -> looks.look(state.getValue(MiniatureBlock.POWERED), state.getValue(MiniatureBlock.HANDLED)));
		int light = Math.max(look == null ? 0 : look.light(), otherLight());
		BlockState carried = carried();
		return state.setValue(MiniatureBlock.LIGHT, light).setValue(MiniatureBlock.CARRIES_SIGNAL, carried != null && carried.isSignalSource());
	}

	private int otherLight() {
		if (other instanceof OtherHalf.Mini mini) return mini.looks().off().light();
		BlockState carried = carried();
		return carried == null ? 0 : carried.getLightEmission();
	}

	/** Share the block with this, in the half its slab leaves: the state says double, and both are drawn. */
	void join(ServerLevel level, OtherHalf joining) {
		ownHalf = getBlockState().getValue(MiniatureBlock.TYPE);
		other = joining;
		shapes = new ConcurrentHashMap<>();
		setChanged();
		level.setBlock(worldPosition, withOther(getBlockState().setValue(MiniatureBlock.TYPE, SlabType.DOUBLE)), Block.UPDATE_ALL);
		show(level);
	}

	/** Alone again, in its own half: what shared the block taken off. */
	void part(ServerLevel level) {
		SlabType half = half();
		other = null;
		shapes = new ConcurrentHashMap<>();
		setChanged();
		level.setBlock(worldPosition, withOther(getBlockState().setValue(MiniatureBlock.TYPE, half)), Block.UPDATE_ALL);
		show(level);
	}

	/** A carried topper's bit written: its state kept, the block's light and source with it, and it drawn so. */
	void setCarried(ServerLevel level, boolean on) {
		BlockState was = carried();
		if (was == null) return;
		other = new OtherHalf.Placed(Toppers.carried(was.getBlock(), on));
		shapes = new ConcurrentHashMap<>();
		setChanged();
		BlockState next = withOther(getBlockState());
		if (next != getBlockState()) level.setBlock(worldPosition, next, Block.UPDATE_ALL);
		for (Piece piece : pieces) if (piece.other && piece.entityTags().contains(OTHER_PIECE_TAG)) piece.setBlockState(carried());
		stand(level);
	}

	/** The block the top of it is: what its surface sounds like underfoot. */
	public BlockState surface() {
		if (other != null && otherInTop()) {
			if (other instanceof OtherHalf.Mini mini) {
				BlockState most = mini.looks().off().majority();
				return most.isAir() ? majority : most;
			}
			return carried();
		}
		return majority;
	}

	/** The block it shares with as its own item would be: the miniature placed, given back whole. */
	ItemStack asItem() {
		ItemStack stack = new ItemStack(Main.MINIATURE_ITEM);
		stack.applyComponents(collectComponents());
		return stack;
	}

	// --- Wearing a look ---

	/** Just placed: powered if a neighbour already powers it, then drawn. A chip reads its inputs as it comes down. */
	void placed(ServerLevel level) {
		if (looks != null && looks.isChip()) {
			state = 0;
			BlockState next = withOther(getBlockState().setValue(MiniatureBlock.CHIP, true));
			if (next != getBlockState()) level.setBlock(worldPosition, next, Block.UPDATE_ALL);
			show(level);
			if (!circuit().atRest(state, readInputs(level))) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
			return;
		}
		boolean powered = looks != null && looks.respondsToRedstone() && level.hasNeighborSignal(worldPosition);
		setLook(level, powered, false);
		show(level);
	}

	/** Change look: the state that says which, its light, and the drawing and shape that go with it. */
	void wear(ServerLevel level, boolean powered, boolean handled) {
		boolean wasHandled = getBlockState().getValue(MiniatureBlock.HANDLED);
		Miniature before = miniature();
		double liftBefore = lift();
		setLook(level, powered, handled);
		redraw(level, before, liftBefore);
		if (wasHandled != getBlockState().getValue(MiniatureBlock.HANDLED)) {
			level.playSound(null, worldPosition, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3F, handled ? 0.6F : 0.5F);
		}
	}

	// --- A chip ---

	private Circuit circuit() {
		return looks.circuit().orElseThrow();
	}

	/** Whether a chip's inputs as they are now would move it on: it ticks while they would, and sleeps when they would not. */
	boolean chipMoves(ServerLevel level) {
		return looks != null && looks.isChip() && !circuit().atRest(state, readInputs(level));
	}

	/** The inputs on now: bit i set when input i's face is powered from outside. */
	private int readInputs(ServerLevel level) {
		List<Direction> inputs = circuit().inputs();
		int read = 0;
		for (int i = 0; i < inputs.size(); i++) {
			Direction face = worldFace(inputs.get(i));
			if (level.getSignal(worldPosition.relative(face), face) > 0) read |= 1 << i;
		}
		return read;
	}

	/**
	 * One tick of a chip: the state its circuit goes to with the inputs on now, worn (its look and
	 * light, if they changed), its outputs told to everything around, and another tick asked for
	 * if it is still moving.
	 */
	void stepChip(ServerLevel level) {
		if (looks == null || !looks.isChip()) return;
		Circuit circuit = circuit();
		int inputs = readInputs(level);
		int next = circuit.next(state, inputs);
		if (next != state) {
			Miniature before = miniature();
			double liftBefore = lift();
			boolean newLook = circuit.lookIndex(next) != circuit.lookIndex(state);
			state = next;
			setChanged();
			if (newLook) {
				BlockState lit = withOther(getBlockState());
				if (lit != getBlockState()) level.setBlock(worldPosition, lit, Block.UPDATE_ALL);
				redraw(level, before, liftBefore);
			}
			tellAround(level);
		}
		if (!circuit.atRest(state, readInputs(level))) level.scheduleTick(worldPosition, getBlockState().getBlock(), 1);
	}

	/** Its outputs changed: told as a lever tells them, what is beside it and what is beside that, for a signal passed through a block. */
	private void tellAround(ServerLevel level) {
		Block block = getBlockState().getBlock();
		level.updateNeighborsAt(worldPosition, block);
		for (Direction face : Direction.values()) level.updateNeighborsAt(worldPosition.relative(face), block);
	}

	/** The strength it gives out of this side, as placed: a chip's output in the state it is in. */
	int chipSignal(Direction worldFace) {
		if (looks == null || !looks.isChip()) return 0;
		return circuit().strength(state, boxFace(worldFace));
	}

	/** Where a face of its box faces as it stands: turned, mirrored and flipped as it is drawn, then turned with the block. */
	private Direction worldFace(Direction boxFace) {
		return standing().face(boxFace);
	}

	private Direction boxFace(Direction worldFace) {
		for (Direction face : Direction.values()) if (worldFace(face) == worldFace) return face;
		return worldFace;
	}

	/** Throw its handle, or throw it back, if it has one: a right-click, a sneak with an item, the dialog's button. */
	public void workHandle(ServerLevel level) {
		if (looks == null || !looks.hasHandle()) return;
		BlockState state = getBlockState();
		wear(level, state.getValue(MiniatureBlock.POWERED), !state.getValue(MiniatureBlock.HANDLED));
	}

	/** Who worked a handle with something in hand, and in which tick: the item is not used as well. */
	private static final java.util.Map<java.util.UUID, Integer> workedWithItem = new java.util.HashMap<>();

	static void workedWithItem(net.minecraft.server.level.ServerPlayer player) {
		workedWithItem.put(player.getUUID(), player.level().getServer().getTickCount());
	}

	/**
	 * Whether this player worked a handle with something in hand this tick. Their client, not
	 * knowing the click was taken, goes on to use the item in the air (a bucket, food) in the
	 * same tick; that is refused.
	 */
	static boolean justWorkedWithItem(net.minecraft.server.level.ServerPlayer player) {
		Integer at = workedWithItem.get(player.getUUID());
		if (at == null) return false;
		if (at == player.level().getServer().getTickCount()) return true;
		workedWithItem.remove(player.getUUID());
		return false;
	}

	static void forget(java.util.UUID player) {
		workedWithItem.remove(player);
	}

	private void setLook(ServerLevel level, boolean powered, boolean handled) {
		if (looks == null) return;
		boolean isHandled = handled && looks.hasHandle();
		BlockState next = withOther(getBlockState().setValue(MiniatureBlock.POWERED, powered).setValue(MiniatureBlock.HANDLED, isHandled));
		if (next != getBlockState()) level.setBlock(worldPosition, next, Block.UPDATE_ALL);
	}

	// --- Drawing ---

	/** What stands here now for whoever does not see it in the land. */
	private final List<Piece> pieces = new ArrayList<>();
	/** Whether figures stand, and whether anything does for an older client. */
	private boolean figured, older;

	/** Draw it from nothing. */
	void show(ServerLevel level) {
		version = VERSIONS.incrementAndGet();
		takeDown(piece -> true);
		figured = older = lively = false;
		LIVELY.remove(this);
		if (looks == null) {
			hide(level);
			return;
		}
		STANDING.add(this);
		stand(level);
		if (other instanceof OtherHalf.Placed placed && !inLand(placed)) putOther(level, placed, Piece.For.EVERYONE);
		settle(level, Onlookers.of(level));
	}

	/** Into the land, with the shape and material that go with it. One that keeps changing is left out, and only what shares its block drawn. */
	private void stand(ServerLevel level) {
		Miniature look = miniature();
		List<CellsDrawing> drawings = new ArrayList<>();
		if (!lively) drawings.add(new CellsDrawing(look.n(), look.height(), look.palette(), look.cells(), (float) lift(), turns(), looks.textureSpan()));
		if (other instanceof OtherHalf.Mini mini) {
			Miniature its = mini.looks().off();
			drawings.add(new CellsDrawing(its.n(), its.height(), its.palette(), its.cells(), (float) otherLift(its), turns(mini.facing()), mini.looks().textureSpan()));
		} else if (other instanceof OtherHalf.Placed placed && inLand(placed)) {
			drawings.add(new CellsDrawing(1, 1, List.of(placed.state()), new byte[] {1}, placed.resting(otherInTop()) ? 0.5F : 0, 0));
		}
		if (drawings.isEmpty()) PandoricalApi.blockCells().clearCells(level, worldPosition);
		else PandoricalApi.blockCells().setCells(level, worldPosition, drawings);
		PandoricalApi.blockShapes().setShape(level, worldPosition, shape().toAabbs());
		PandoricalApi.blockMaterials().setMaterial(level, worldPosition, majority);
	}

	/** A block the game draws some other way than by its model alone, a chest, is no part of any mesh. */
	private static boolean inLand(OtherHalf.Placed placed) {
		return placed.state().getRenderShape() == RenderShape.MODEL && !placed.state().hasBlockEntity();
	}

	/** Put up what somebody near now needs, and take down what nobody near does. */
	private void settle(ServerLevel level, Onlookers onlookers) {
		boolean olderWanted = onlookers.olderAt(worldPosition, older), figuresWanted = onlookers.figuresAt(worldPosition, figured);
		if (olderWanted != older) {
			older = olderWanted;
			if (older) {
				build(anchor(level, Piece.For.OLDER, false));
				if (other instanceof OtherHalf.Mini) buildOther(anchor(level, Piece.For.OLDER, true));
				else if (other instanceof OtherHalf.Placed placed && inLand(placed)) putOther(level, placed, Piece.For.OLDER);
			} else {
				takeDown(piece -> piece.whom == Piece.For.OLDER);
			}
		}
		if (figuresWanted != figured) {
			figured = figuresWanted;
			if (figured) figures(level);
			else takeDown(piece -> piece.whom == Piece.For.FIGURE);
		}
		if (older || figured) ATTENDED.add(this);
		else ATTENDED.remove(this);
	}

	private void takeDown(java.util.function.Predicate<Piece> which) {
		pieces.removeIf(piece -> {
			if (!which.test(piece)) return false;
			piece.discard();
			return true;
		});
	}

	private Piece put(ServerLevel level, Piece piece) {
		piece.setPos(Vec3.atLowerCornerOf(worldPosition));
		piece.setViewRange(VIEW_RANGE);
		pieces.add(piece);
		level.addFreshEntity(piece);
		return piece;
	}

	private Piece anchor(ServerLevel level, Piece.For whom, boolean ofOther) {
		Piece anchor = new Piece(level, whom, ofOther);
		anchor.addTag(ANCHOR_TAG);
		if (ofOther) anchor.addTag(OTHER_TAG);
		return put(level, anchor);
	}

	/** A block sharing the block, as one display, standing half a block up if it rests on the miniature. */
	private void putOther(ServerLevel level, OtherHalf.Placed placed, Piece.For whom) {
		Piece piece = new Piece(level, whom, true);
		piece.setBlockState(placed.state());
		if (placed.resting(otherInTop())) piece.setTransformation(new Transformation(new Vector3f(0, 0.5F, 0), new Quaternionf(), new Vector3f(1), new Quaternionf()));
		piece.addTag(OTHER_PIECE_TAG);
		put(level, piece);
	}

	/** How far up the block another miniature sharing it starts: on the upper half if it is there. */
	private double otherLift(Miniature look) {
		return otherInTop() ? (double) (look.n() - look.height()) / look.n() : 0;
	}

	/** The structure of another miniature sharing the block, on its own anchor. */
	private void buildOther(Piece anchor) {
		if (!(other instanceof OtherHalf.Mini mini)) return;
		Miniature look = mini.looks().off();
		build(anchor, look, turns(mini.facing()), otherLift(look), mini.looks().textureSpan());
	}

	/**
	 * Draw the look it wears now over the one it wore. Where something stands for it and the cells
	 * sit as they did, only the cells that differ change; otherwise what stands is drawn again.
	 */
	private void redraw(ServerLevel level, Miniature before, double liftBefore) {
		if (!STANDING.contains(this)) {
			show(level);
			return;
		}
		version = VERSIONS.incrementAndGet();
		Miniature look = miniature();
		boolean sameGrid = before != null && before.n() == look.n() && liftBefore == lift();
		if (figured) {
			if (sameGrid) {
				refigure(level);
			} else {
				takeDown(piece -> piece.whom == Piece.For.FIGURE && !piece.other);
				ownFigures(level);
			}
		}
		for (Piece piece : pieces) {
			if (piece.other || piece.whom == Piece.For.FIGURE) continue;
			if (sameGrid) rebuild(piece, before, look);
			else build(piece);
		}
		stir(level);
		stand(level);
	}

	// --- One that keeps changing ---

	/** Changed this many times within this many ticks, it is out of the land until it has been still for so many. */
	private static final int LIVELY_CHANGES = 3, LIVELY_WITHIN = 100, STILL_AFTER = 200;
	/** How long its structure stays once it is back in the land, for clients to have built it there. */
	private static final int HANDOVER = 20;

	private boolean lively;
	private int changes;
	private long changesFrom, changedAt;

	/** Those a structure stands for in place of the land. */
	private static final Set<MiniatureBlockEntity> LIVELY = Collections.newSetFromMap(new IdentityHashMap<>());

	private void stir(ServerLevel level) {
		long now = level.getGameTime();
		if (now - changesFrom > LIVELY_WITHIN) {
			changesFrom = now;
			changes = 0;
		}
		changedAt = now;
		if (++changes < LIVELY_CHANGES || lively) return;
		lively = true;
		if (LIVELY.add(this)) build(anchor(level, Piece.For.LIVELY, false));
	}

	private static void settleLively() {
		for (MiniatureBlockEntity miniature : List.copyOf(LIVELY)) {
			if (miniature.isRemoved() || !(miniature.level instanceof ServerLevel level)) continue;
			long still = level.getGameTime() - miniature.changedAt;
			if (miniature.lively && still >= STILL_AFTER) {
				miniature.lively = false;
				miniature.stand(level);
			} else if (!miniature.lively && still >= STILL_AFTER + HANDOVER) {
				miniature.takeDown(piece -> piece.whom == Piece.For.LIVELY);
				LIVELY.remove(miniature);
			}
		}
	}

	/** This player's client has said what it draws, and may have been told of the entity first: a structure is only sent with it, so it stands afresh. */
	static void ready(ServerPlayer player) {
		for (MiniatureBlockEntity miniature : List.copyOf(LIVELY)) {
			if (miniature.isRemoved() || miniature.level != player.level()) continue;
			miniature.takeDown(piece -> piece.whom == Piece.For.LIVELY);
			miniature.build(miniature.anchor(player.level(), Piece.For.LIVELY, false));
		}
	}

	/** A display for every showing cell, its own and those of another miniature sharing the block. */
	private void figures(ServerLevel level) {
		ownFigures(level);
		if (!(other instanceof OtherHalf.Mini mini)) return;
		Miniature look = mini.looks().off();
		List<Miniature.Cell> showing = look.showing();
		spawnFigures(level, showing.subList(0, Math.min(showing.size(), MAX_FIGURES)), look, turns(mini.facing()), (float) otherLift(look), true);
	}

	private void ownFigures(ServerLevel level) {
		List<Miniature.Cell> showing = miniature().showing();
		spawnFigures(level, showing.subList(0, Math.min(showing.size(), MAX_FIGURES)));
	}

	/** Every drawn miniature in a loaded chunk, of every world. */
	private static final Set<MiniatureBlockEntity> STANDING = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Those of them something stands at for somebody whose client does not draw it in the land. */
	private static final Set<MiniatureBlockEntity> ATTENDED = Collections.newSetFromMap(new IdentityHashMap<>());

	private static final int SETTLE_EVERY = 10;

	/** With nobody on who needs anything standing, only what still stands is looked at: none, as a rule. */
	private static void settleOnlookers(MinecraftServer server) {
		if (STANDING.isEmpty()) return;
		Map<ServerLevel, Onlookers> onlookers = new HashMap<>();
		boolean anybody = false;
		for (ServerLevel level : server.getAllLevels()) {
			Onlookers here = Onlookers.of(level);
			onlookers.put(level, here);
			anybody |= !here.older().isEmpty();
		}
		for (MiniatureBlockEntity miniature : List.copyOf(anybody ? STANDING : ATTENDED)) {
			if (miniature.isRemoved() || miniature.looks == null || !(miniature.level instanceof ServerLevel level) || !level.isLoaded(miniature.worldPosition)) continue;
			miniature.settle(level, onlookers.get(level));
		}
	}

	/** The figures standing brought to the look worn now: each kept on its cell, with its block changed if need be, and the rest let go or added. */
	private void refigure(ServerLevel level) {
		Map<String, Piece> byCell = new HashMap<>();
		for (Piece piece : pieces) if (piece.whom == Piece.For.FIGURE && !piece.other) byCell.put(cellTag(piece), piece);
		List<Miniature.Cell> showing = miniature().showing();
		List<Miniature.Cell> missing = new ArrayList<>();
		for (int i = 0; i < Math.min(showing.size(), MAX_FIGURES); i++) {
			Miniature.Cell at = showing.get(i);
			Piece piece = byCell.remove(cellTag(at));
			if (piece == null) missing.add(at);
			else piece.setBlockState(at.state());
		}
		takeDown(byCell::containsValue);
		spawnFigures(level, missing);
	}

	private static String cellTag(Miniature.Cell at) {
		return CELL_TAG + at.x() + "," + at.y() + "," + at.z();
	}

	private static String cellTag(Piece piece) {
		for (String tag : piece.entityTags()) if (tag.startsWith(CELL_TAG)) return tag;
		return null;
	}

	private void spawnFigures(ServerLevel level, List<Miniature.Cell> cells) {
		spawnFigures(level, cells, miniature(), turns(), (float) lift(), false);
	}

	private void spawnFigures(ServerLevel level, List<Miniature.Cell> cells, Miniature look, int turns, float lift, boolean ofOther) {
		Quaternionf turn = new Quaternionf().rotateY(-turns * (float) Math.PI / 2);
		float cell = 1.0F / look.n();
		Vector3f middle = new Vector3f(0.5F, 0, 0.5F);
		for (Miniature.Cell at : cells) {
			Vector3f offset = new Vector3f(at.x() * cell, at.y() * cell, at.z() * cell).sub(middle);
			Vector3f translation = turn.transform(offset).add(middle).add(0, lift, 0);
			Piece piece = new Piece(level, Piece.For.FIGURE, ofOther);
			piece.setBlockState(at.state());
			piece.setTransformation(new Transformation(translation, new Quaternionf(turn), new Vector3f(cell), new Quaternionf()));
			piece.addTag(FIGURE_TAG);
			piece.addTag(cellTag(at));
			if (ofOther) piece.addTag(OTHER_TAG);
			put(level, piece);
		}
	}

	/** The structure of its look, on this anchor. */
	private void build(Piece anchor) {
		build(anchor, miniature(), turns(), lift(), looks.textureSpan());
	}

	private static void build(Piece anchor, Miniature look, int turns, double lift, int textureSpan) {
		List<BlockEntry> blocks = new ArrayList<>();
		for (Miniature.Cell at : turned(look, look.showing(), turns)) blocks.add(new BlockEntry(new RelPos(at.x(), at.y(), at.z()), at.state()));
		String id = structureId(anchor);
		PandoricalApi.structures().spawn(anchor, id, blocks, new StructurePose(anchor.getX(), anchor.getY() + lift, anchor.getZ(), 0));
		PandoricalApi.structures().setScale(id, 1.0F / look.n());
		PandoricalApi.structures().setTextureSpan(id, textureSpan);
	}

	/** The structure on this anchor, drawn in the look before, brought to the look worn now by the cells that differ. */
	private void rebuild(Piece anchor, Miniature before, Miniature look) {
		Map<RelPos, BlockState> gone = new HashMap<>();
		for (Miniature.Cell at : turned(before, before.showing(), turns())) gone.put(new RelPos(at.x(), at.y(), at.z()), at.state());
		List<BlockEntry> added = new ArrayList<>();
		Map<RelPos, BlockState> changed = new HashMap<>();
		for (Miniature.Cell at : turned(look, look.showing(), turns())) {
			RelPos pos = new RelPos(at.x(), at.y(), at.z());
			BlockState was = gone.remove(pos);
			if (was == null) added.add(new BlockEntry(pos, at.state()));
			else if (was != at.state()) changed.put(pos, at.state());
		}
		if (!added.isEmpty() || !gone.isEmpty() || !changed.isEmpty()) {
			PandoricalApi.structures().updateBlocks(structureId(anchor), added, List.copyOf(gone.keySet()), changed);
		}
	}

	static String structureId(Display.BlockDisplay anchor) {
		return Main.MOD_ID + ":" + anchor.getUUID();
	}

	/** Quarter turns clockwise from facing south, which is how the build faced its builder. */
	private static int turns(Direction facing) {
		return switch (facing) {
			case WEST -> 1;
			case NORTH -> 2;
			case EAST -> 3;
			default -> 0;
		};
	}

	/** Cells turned this many quarters clockwise, as a block facing so turns them: the grid turned and each block state with it. */
	private static List<Miniature.Cell> turned(Miniature look, List<Miniature.Cell> cells, int turns) {
		int n = look.n();
		List<Miniature.Cell> out = new ArrayList<>(cells.size());
		for (Miniature.Cell at : cells) {
			int x = at.x(), z = at.z();
			BlockState state = at.state();
			for (int i = 0; i < turns; i++) {
				int was = x;
				x = n - 1 - z;
				z = was;
				state = state.rotate(Rotation.CLOCKWISE_90);
			}
			out.add(new Miniature.Cell(x, at.y(), z, state));
		}
		return out;
	}

	void hide(ServerLevel level) {
		takeDown(piece -> true);
		figured = older = lively = false;
		STANDING.remove(this);
		ATTENDED.remove(this);
		LIVELY.remove(this);
		PandoricalApi.blockCells().clearCells(level, worldPosition);
		PandoricalApi.blockShapes().clearShape(level, worldPosition);
		PandoricalApi.blockMaterials().clearMaterial(level, worldPosition);
	}

	// --- Shape ---

	/**
	 * What it is solid as in the look it wears: every cell's own collision shape at 1/N, or its
	 * outline where it has none (a flower is a sliver to catch the eye, not nothing), so it is
	 * stood on, walked under and aimed at exactly as it looks. Whole cells are run together along
	 * their rows first, so a solid wall is a handful of boxes, not hundreds. Built once per look.
	 */
	public VoxelShape shape() {
		return solid().shape();
	}

	/** Whether its shape is a whole block. */
	boolean whole() {
		return solid().whole();
	}

	private Solid solid() {
		Map<Integer, Solid> into = shapes;
		int index = lookIndex();
		Solid known = into.get(index);
		if (known != null) return known;
		Miniature look = miniature();
		if (look == null) return Solid.BLOCK;
		VoxelShape out = cellsShape(look, lift(), turns());
		// Never the game's own join: even with nothing to join it takes the shape apart and joins it box by box.
		if (other instanceof OtherHalf sharing) {
			List<AABB> boxes = new ArrayList<>(out.toAabbs());
			boxes.addAll(otherShape(sharing).toAabbs());
			out = BoxShapes.union(boxes);
		}
		Solid made = new Solid(out.isEmpty() ? MiniatureBlock.fallbackShape(getBlockState().setValue(MiniatureBlock.TYPE, half())) : out);
		// It may have changed its look meanwhile, on the game's own thread.
		if (lookIndex() == index) into.put(index, made);
		return made;
	}

	/** What shares the block, solid as it is drawn: a block's own outline, half a block up if it rests on the miniature; another miniature's cells. */
	private VoxelShape otherShape(OtherHalf sharing) {
		if (sharing instanceof OtherHalf.Mini mini) return cellsShape(mini.looks().off(), otherLift(mini.looks().off()), turns(mini.facing()));
		OtherHalf.Placed placed = (OtherHalf.Placed) sharing;
		VoxelShape own = placed.state().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		return placed.resting(otherInTop()) ? own.move(0, 0.5, 0) : own;
	}

	private static final int EXACT_BOX_LIMIT = 64;

	private VoxelShape cellsShape(Miniature look, double lift, int turns) {
		int n = look.n();
		int height = look.height();
		double cell = 1.0 / n;
		boolean[] whole = new boolean[n * height * n];
		List<AABB> out = new ArrayList<>();
		List<Miniature.Cell> all = new ArrayList<>();
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			BlockState state = look.at(x, y, z);
			if (!state.isAir()) all.add(new Miniature.Cell(x, y, z, state));
		}
		List<Miniature.Cell> partial = new ArrayList<>();
		List<List<AABB>> partialBoxes = new ArrayList<>();
		int boxes = 0;
		for (Miniature.Cell at : turned(look, all, turns)) {
			VoxelShape own = at.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (own.isEmpty()) own = at.state().getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (own.isEmpty()) continue;
			if (Block.isShapeFullBlock(own)) {
				whole[(at.y() * n + at.z()) * n + at.x()] = true;
				continue;
			}
			List<AABB> ownBoxes = own.toAabbs();
			partial.add(at);
			partialBoxes.add(ownBoxes);
			boxes += ownBoxes.size();
		}
		// Each off-grid box adds edges to the shape's grid, so the cost is cubic in the
		// boxes; past the limit a partial block fills its whole cell, keeping the grid to the cells.
		boolean exact = boxes <= EXACT_BOX_LIMIT;
		for (int i = 0; i < partial.size(); i++) {
			Miniature.Cell at = partial.get(i);
			if (!exact) {
				whole[(at.y() * n + at.z()) * n + at.x()] = true;
				continue;
			}
			for (AABB box : partialBoxes.get(i)) {
				out.add(new AABB((at.x() + box.minX) * cell, (at.y() + box.minY) * cell + lift, (at.z() + box.minZ) * cell,
					(at.x() + box.maxX) * cell, (at.y() + box.maxY) * cell + lift, (at.z() + box.maxZ) * cell));
			}
		}
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; ) {
				if (!whole[(y * n + z) * n + x]) {
					x++;
					continue;
				}
				int from = x;
				while (x < n && whole[(y * n + z) * n + x]) x++;
				out.add(new AABB(from * cell, y * cell + lift, z * cell, x * cell, (y + 1) * cell + lift, (z + 1) * cell));
			}
		}
		return BoxShapes.union(out);
	}

	// --- Kept ---

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (level instanceof ServerLevel server) hide(server);
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		if (level instanceof ServerLevel) GONE.add(this);
		if (function != null) function.removed();
	}

	@Override
	public void setLevel(Level level) {
		super.setLevel(level);
		if (level instanceof ServerLevel) ARRIVED.add(this);
		if (function != null) function.setLevel(level);
		if (pendingFunction != null && function != null) {
			loadFunction(level.registryAccess(), pendingFunction);
			pendingFunction = null;
		}
	}

	private void loadFunction(HolderLookup.Provider registries, CompoundTag tag) {
		if (function != null) function.load(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
	}

	/** What the function holds, as the item carries it; null if it holds nothing worth carrying. */
	private CompoundTag functionTag(HolderLookup.Provider registries) {
		if (function == null || !looks.keepsThings()) return null;
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		function.save(output);
		return output.buildResult();
	}

	@Override
	protected void applyImplicitComponents(DataComponentGetter components) {
		super.applyImplicitComponents(components);
		name = components.get(DataComponents.CUSTOM_NAME);
		CustomData data = components.get(DataComponents.CUSTOM_DATA);
		if (data == null) return;
		Looks.of(data).ifPresent(this::setLooks);
		if (data.copyTag().contains(Miniature.KEY) && !Looks.readable(data)) {
			unread = data.copyTag();
			unread.remove(Worn.KEY);
			unread.remove(FUNCTION_KEY);
			unreadFunction = data.copyTag().getCompound(FUNCTION_KEY).orElse(null);
		}
		if (looks == null && unread == null) return;
		worn = data.copyTag().getCompound(Worn.KEY).orElse(null);
		CompoundTag held = data.copyTag().getCompound(FUNCTION_KEY).orElse(null);
		// A miniature from before the functional slot kept its chest's things as a container.
		ItemContainerContents contents = components.get(DataComponents.CONTAINER);
		if (held == null && contents != null && function != null && function.container() != null) {
			Container container = function.container();
			NonNullList<ItemStack> items = NonNullList.withSize(container.getContainerSize(), ItemStack.EMPTY);
			contents.copyInto(items);
			for (int i = 0; i < items.size(); i++) container.setItem(i, items.get(i));
			return;
		}
		if (held == null || unread != null) return;
		if (level != null) loadFunction(level.registryAccess(), held);
		else pendingFunction = held;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		if (looks == null && unread == null) return;
		CompoundTag root = unread != null ? unread.copy() : looks.toData().copyTag();
		CompoundTag held = unread != null ? unreadFunction : level == null ? pendingFunction : functionTag(level.registryAccess());
		if (held != null && !held.isEmpty()) root.put(FUNCTION_KEY, held);
		if (worn != null) root.put(Worn.KEY, worn.copy());
		components.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
		if (looks != null) looks.carriedLight().ifPresent(light -> components.set(DataComponents.BLOCK_STATE, light));
		if (name != null) components.set(DataComponents.CUSTOM_NAME, name);
	}

	@Override
	public void removeComponentsFromTag(ValueOutput output) {
		super.removeComponentsFromTag(output);
		output.discard("CustomName");
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		if (unread != null) {
			output.store("looks", CompoundTag.CODEC, unread);
			output.storeNullable("function", CompoundTag.CODEC, unreadFunction);
		} else {
			if (looks != null) output.store("looks", CustomData.CODEC, looks.toData());
			if (function != null) function.save(output.child("function"));
		}
		output.storeNullable(Worn.KEY, CompoundTag.CODEC, worn);
		output.storeNullable("CustomName", ComponentSerialization.CODEC, name);
		if (!transform.isNone()) output.putInt("construct_transform", transform.pack());
		if (state != 0) output.putInt("chip_state", state);
		if (other != null) {
			output.store("other_half", OtherHalf.CODEC, other);
			output.putBoolean("own_top", ownHalf == SlabType.TOP);
		} else if (unreadOther != null) {
			output.store("other_half", CompoundTag.CODEC, unreadOther);
			output.putBoolean("own_top", ownHalf == SlabType.TOP);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		looks = null;
		function = null;
		worn = input.read(Worn.KEY, CompoundTag.CODEC).orElse(null);
		name = parseCustomNameSafe(input, "CustomName");
		transform = Transform.unpack(input.getIntOr("construct_transform", 0));
		state = input.getIntOr("chip_state", 0);
		other = input.read("other_half", OtherHalf.CODEC).orElse(null);
		unreadOther = other == null ? input.read("other_half", CompoundTag.CODEC).orElse(null) : null;
		ownHalf = input.getBooleanOr("own_top", false) ? SlabType.TOP : SlabType.BOTTOM;
		unread = unreadFunction = null;
		input.read("looks", CustomData.CODEC).ifPresent(data -> {
			Looks.of(data).ifPresent(this::setLooks);
			if (Looks.readable(data)) return;
			unread = data.copyTag();
			unreadFunction = input.read("function", CompoundTag.CODEC).orElse(null);
		});
		version = VERSIONS.incrementAndGet();
		if (looks == null || looks.circuit().map(circuit -> state >= circuit.states()).orElse(true)) state = 0;
		shapes = new ConcurrentHashMap<>();
		if (function == null) return;
		Optional<ValueInput> held = input.child("function");
		if (held.isPresent()) function.load(held.get());
		// Saved before the functional slot: the chest's things at the top, as "Items".
		else function.load(input);
	}

	// --- Moved without being placed or broken ---

	/**
	 * Removed since the last tick: a block entity can go without the block's own removal being
	 * told (Big Boats takes the block entity first and then clears the block with no neighbour
	 * update, so neither removal hook runs), and its drawing would stay where it stood.
	 */
	private static final List<MiniatureBlockEntity> GONE = new ArrayList<>();

	/**
	 * Come into a world since the last tick, by any road: placed, loaded with its chunk, or set
	 * back by something that never places it (a ship docking, a structure pasted), which would
	 * leave it undrawn.
	 */
	private static final List<MiniatureBlockEntity> ARRIVED = new ArrayList<>();

	/**
	 * Everything drawn before builds were part of the land was a saved entity, up to a thousand to a
	 * miniature: each is taken away as its chunk brings it back, whether or not its miniature is
	 * still there. Not as it loads, while the game is still handing out what loaded with it.
	 */
	private static final List<Display.BlockDisplay> SAVED = new ArrayList<>();

	/** Whether this player's client is to be told of this display; one saved by an older version is told of for the tick it has left. */
	public static boolean sentTo(Display.BlockDisplay display, ServerPlayer player) {
		return display instanceof Piece piece ? piece.seenBy(player)
			: !display.entityTags().contains(FIGURE_TAG) || !Onlookers.drawsBuilds(player);
	}

	static void loaded(Display.BlockDisplay display) {
		if (display instanceof Piece) return;
		var tags = display.entityTags();
		if (tags.contains(FIGURE_TAG) || tags.contains(ANCHOR_TAG) || tags.contains(OTHER_PIECE_TAG)) SAVED.add(display);
	}

	/** The server stopped: nothing of its worlds is kept for the next one's first tick. */
	static void forgetAll() {
		workedWithItem.clear();
		GONE.clear();
		ARRIVED.clear();
		LIT_WHEN_SAVED.clear();
		STANDING.clear();
		ATTENDED.clear();
		LIVELY.clear();
		SAVED.clear();
	}

	/** Newly arrived, in the order they came; and how long the light saved with a chunk is given to be read, as it comes after the chunk does. */
	private static final Deque<MiniatureBlockEntity> LIT_WHEN_SAVED = new ArrayDeque<>();
	private static final int LIGHT_READ_AFTER = 40;
	private int arrivedAt;

	/** A miniature used to take a level of the sky's light, and a chunk saved then says so still: worked out again. */
	private static void lightAgain(int now) {
		while (!LIT_WHEN_SAVED.isEmpty() && now - LIT_WHEN_SAVED.peek().arrivedAt >= LIGHT_READ_AFTER) {
			MiniatureBlockEntity miniature = LIT_WHEN_SAVED.poll();
			if (miniature.isRemoved() || !(miniature.level instanceof ServerLevel level)) continue;
			BlockPos at = miniature.worldPosition;
			if (level.getBrightness(LightLayer.SKY, at) < 15 && level.getBrightness(LightLayer.SKY, at.above()) == 15) level.getChunkSource().getLightEngine().checkBlock(at);
		}
	}

	/**
	 * Gone: what stood for it is taken down, and what the land has of it cleared, unless another is
	 * already in its place. Arrived: drawn.
	 */
	public static void upkeep(MinecraftServer server) {
		if (!SAVED.isEmpty()) {
			for (Display.BlockDisplay piece : SAVED) piece.discard();
			SAVED.clear();
		}
		if (!GONE.isEmpty()) {
			List<MiniatureBlockEntity> gone = List.copyOf(GONE);
			GONE.clear();
			for (MiniatureBlockEntity miniature : gone) {
				if (!miniature.isRemoved() || !(miniature.level instanceof ServerLevel level)) continue;
				BlockPos at = miniature.worldPosition;
				if (level.isLoaded(at) && level.getBlockEntity(at) instanceof MiniatureBlockEntity) {
					miniature.takeDown(piece -> true);
					STANDING.remove(miniature);
					ATTENDED.remove(miniature);
					LIVELY.remove(miniature);
				} else {
					miniature.hide(level);
				}
			}
		}
		if (!ARRIVED.isEmpty()) {
			List<MiniatureBlockEntity> arrived = List.copyOf(ARRIVED);
			ARRIVED.clear();
			for (MiniatureBlockEntity miniature : arrived) {
				if (miniature.isRemoved() || STANDING.contains(miniature) || !(miniature.level instanceof ServerLevel level)) continue;
				BlockPos at = miniature.worldPosition;
				if (level.isLoaded(at) && level.getBlockEntity(at) == miniature) {
					miniature.show(level);
					miniature.arrivedAt = server.getTickCount();
					LIT_WHEN_SAVED.add(miniature);
				}
			}
		}
		if (!LIT_WHEN_SAVED.isEmpty()) lightAgain(server.getTickCount());
		if (!LIVELY.isEmpty()) settleLively();
		if (server.getTickCount() % SETTLE_EVERY == 0) settleOnlookers(server);
	}
}
