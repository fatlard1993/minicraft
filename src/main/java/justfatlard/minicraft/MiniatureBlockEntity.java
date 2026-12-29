package justfatlard.minicraft;

import com.mojang.math.Transformation;
import justfatlard.pandorical.api.BlockEntry;
import justfatlard.pandorical.api.BoxShapes;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RelPos;
import justfatlard.pandorical.api.StructurePose;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a placed miniature is: its looks, what it works as, what it is mostly made of, and how it
 * is drawn.
 *
 * <p>Drawn two ways at once, each for the players who can see it. A Pandorical client draws it as
 * a structure scaled to 1/N, anchored to one entity standing at the block: one object, however
 * many cells. Anyone else sees block displays, one per cell that can be seen, the way Bonsai
 * Saplings draws its trees, capped; those displays are never sent to a client that draws the
 * structure, and stand only while somebody who cannot draw it is near ({@link Onlookers}). The cells are the record; both drawings, and the shape, are made from them, and
 * when its look changes only the cells that differ are drawn again.
 */
public class MiniatureBlockEntity extends BlockEntity {
	public static final String FIGURE_TAG = "minicraft_figure";
	public static final String ANCHOR_TAG = "minicraft_anchor";
	/** Beside the anchor and figure tags, on the drawing of another miniature sharing the block. */
	static final String OTHER_TAG = "minicraft_other_half";
	/** The display drawing a block sharing the block: a slab, a board, a topper. Drawn for every client. */
	static final String OTHER_PIECE_TAG = "minicraft_other_piece";
	/** Before a figure's cell, which it is tagged with too, so a change of look finds the figures that changed. */
	private static final String CELL_TAG = "minicraft_cell:";
	/** Past this many showing cells the displays stop; the structure has no such limit. */
	static final int MAX_FIGURES = 1024;
	private static final float VIEW_RANGE = 0.6F;

	/** Where an item keeps what its function holds, beside the looks in its custom data. */
	static final String FUNCTION_KEY = "function_state";

	private Looks looks;
	/** One shape per look, built when first wanted: see {@link #lookIndex}. */
	private final Map<Integer, VoxelShape> shapes = new HashMap<>();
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
		if (look != transformedFrom || !transform.equals(transformedBy)) {
			transformed = transform.apply(look).build();
			transformedFrom = look;
			transformedBy = transform;
		}
		return transformed;
	}

	/** The last look transformed, what it was transformed from and by: asked for on every redraw and shape. */
	private Miniature transformed, transformedFrom;
	private Transform transformedBy;

	/** The four of a miniature's looks are 0 to 3; a chip's are counted on from there. */
	private int lookIndex() {
		if (looks != null && looks.circuit().isPresent()) return 4 + looks.circuit().get().lookIndex(state);
		BlockState state = getBlockState();
		return Looks.index(state.getValue(MiniatureBlock.POWERED), state.getValue(MiniatureBlock.HANDLED));
	}

	public Function function() {
		return function;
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
		shapes.clear();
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
		shapes.clear();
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
		shapes.clear();
		setChanged();
		level.setBlock(worldPosition, withOther(getBlockState().setValue(MiniatureBlock.TYPE, SlabType.DOUBLE)), Block.UPDATE_ALL);
		show(level);
	}

	/** Alone again, in its own half: what shared the block taken off. */
	void part(ServerLevel level) {
		SlabType half = half();
		other = null;
		shapes.clear();
		setChanged();
		level.setBlock(worldPosition, withOther(getBlockState().setValue(MiniatureBlock.TYPE, half)), Block.UPDATE_ALL);
		show(level);
	}

	/** A carried topper's bit written: its state kept, the block's light and source with it, and it drawn so. */
	void setCarried(ServerLevel level, boolean on) {
		BlockState was = carried();
		if (was == null) return;
		other = new OtherHalf.Placed(Toppers.carried(was.getBlock(), on));
		shapes.clear();
		setChanged();
		BlockState next = withOther(getBlockState());
		if (next != getBlockState()) level.setBlock(worldPosition, next, Block.UPDATE_ALL);
		for (Display.BlockDisplay piece : piecesHere(level)) {
			if (piece.entityTags().contains(OTHER_PIECE_TAG)) piece.setBlockState(carried());
		}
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

	/** Draw it from nothing: every showing cell a display, scaled to a cell and turned with the block, and an anchor for the structure. */
	void show(ServerLevel level) {
		version = VERSIONS.incrementAndGet();
		hide(level);
		if (looks == null) return;
		STANDING.add(this);
		figured = Onlookers.of(level).near(worldPosition, Onlookers.NEAR);
		if (figured) figures(level);
		Display.BlockDisplay anchor = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		anchor.setPos(Vec3.atLowerCornerOf(worldPosition));
		anchor.setViewRange(VIEW_RANGE);
		anchor.addTag(ANCHOR_TAG);
		// Its structure is built as it loads, which adding it is the first time of.
		level.addFreshEntity(anchor);
		showOther(level);
	}

	/**
	 * What shares the block, drawn beside it: a block as one display, for every client, standing
	 * half a block up if it rests on the miniature; another miniature as a build of its own, a
	 * structure on an anchor of its own and figures for whoever cannot draw that, turned to its own facing.
	 */
	private void showOther(ServerLevel level) {
		if (other == null) return;
		boolean inTop = otherInTop();
		if (other instanceof OtherHalf.Placed placed) {
			Display.BlockDisplay piece = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
			piece.setPos(Vec3.atLowerCornerOf(worldPosition));
			piece.setBlockState(placed.state());
			piece.setViewRange(VIEW_RANGE);
			if (placed.resting(inTop)) piece.setTransformation(new Transformation(new Vector3f(0, 0.5F, 0), new Quaternionf(), new Vector3f(1), new Quaternionf()));
			piece.addTag(OTHER_PIECE_TAG);
			level.addFreshEntity(piece);
			return;
		}
		OtherHalf.Mini mini = (OtherHalf.Mini) other;
		Display.BlockDisplay anchor = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		anchor.setPos(Vec3.atLowerCornerOf(worldPosition));
		anchor.setViewRange(VIEW_RANGE);
		anchor.addTag(ANCHOR_TAG);
		anchor.addTag(OTHER_TAG);
		level.addFreshEntity(anchor);
	}

	/** How far up the block another miniature sharing it starts: on the upper half if it is there. */
	private double otherLift(Miniature look) {
		return otherInTop() ? (double) (look.n() - look.height()) / look.n() : 0;
	}

	/** The structure of another miniature sharing the block, on its own anchor. */
	private void buildOther(Display.BlockDisplay anchor) {
		if (!(other instanceof OtherHalf.Mini mini)) return;
		Miniature look = mini.looks().off();
		List<BlockEntry> blocks = new ArrayList<>();
		for (Miniature.Cell at : turned(look, look.showing(), turns(mini.facing()))) blocks.add(new BlockEntry(new RelPos(at.x(), at.y(), at.z()), at.state()));
		String id = structureId(anchor);
		PandoricalApi.structures().spawn(anchor, id, blocks, new StructurePose(anchor.getX(), anchor.getY() + otherLift(look), anchor.getZ(), 0));
		PandoricalApi.structures().setScale(id, 1.0F / look.n());
		PandoricalApi.structures().setTextureSpan(id, mini.looks().textureSpan());
		if (level instanceof ServerLevel server) PandoricalApi.blockShapes().setShape(server, worldPosition, shape().toAabbs());
	}

	/**
	 * Draw the look it wears now over the one it wore, on what is already there. Where the cells
	 * sit as they did, only the cells that differ change; otherwise everything is drawn again.
	 */
	private void redraw(ServerLevel level, Miniature before, double liftBefore) {
		version = VERSIONS.incrementAndGet();
		Display.BlockDisplay anchor = null;
		List<Display.BlockDisplay> standing = new ArrayList<>();
		for (Display.BlockDisplay piece : piecesHere(level)) {
			if (piece.entityTags().contains(OTHER_TAG) || piece.entityTags().contains(OTHER_PIECE_TAG)) continue;
			if (piece.entityTags().contains(ANCHOR_TAG)) anchor = piece;
			else standing.add(piece);
		}
		if (anchor == null) {
			show(level);
			return;
		}
		Miniature look = miniature();
		if (before != null && before.n() == look.n() && liftBefore == lift()) {
			if (figured) refigure(level, standing);
			rebuild(anchor, before, look);
		} else {
			for (Display.BlockDisplay piece : standing) piece.discard();
			if (figured) ownFigures(level);
			build(anchor);
		}
	}

	/** A display for every showing cell, its own and those of another miniature sharing the block. */
	private void figures(ServerLevel level) {
		ownFigures(level);
		if (!(other instanceof OtherHalf.Mini mini)) return;
		Miniature look = mini.looks().off();
		List<Miniature.Cell> showing = look.showing();
		spawnFigures(level, showing.subList(0, Math.min(showing.size(), MAX_FIGURES)), look, turns(mini.facing()), (float) otherLift(look), OTHER_TAG);
	}

	private void ownFigures(ServerLevel level) {
		List<Miniature.Cell> showing = miniature().showing();
		spawnFigures(level, showing.subList(0, Math.min(showing.size(), MAX_FIGURES)));
	}

	/** Whether its figures stand now. */
	private boolean figured;

	/** Every drawn miniature in a loaded chunk, of every world. */
	private static final Set<MiniatureBlockEntity> STANDING = Collections.newSetFromMap(new IdentityHashMap<>());

	private static final int FIGURES_EVERY = 10;

	/** Figures put up where somebody who needs them has come near, and taken down where nobody is left who does. */
	private static void settleFigures(MinecraftServer server) {
		if (STANDING.isEmpty()) return;
		Map<ServerLevel, Onlookers> onlookers = new HashMap<>();
		for (MiniatureBlockEntity miniature : List.copyOf(STANDING)) {
			if (miniature.isRemoved() || miniature.looks == null || !(miniature.level instanceof ServerLevel level)) continue;
			BlockPos at = miniature.worldPosition;
			boolean wanted = onlookers.computeIfAbsent(level, Onlookers::of).near(at, miniature.figured ? Onlookers.FAR : Onlookers.NEAR);
			if (wanted == miniature.figured || !level.isLoaded(at) || !level.areEntitiesLoaded(ChunkPos.pack(at))) continue;
			for (Display.BlockDisplay piece : miniature.piecesHere(level)) if (piece.entityTags().contains(FIGURE_TAG)) piece.discard();
			if (wanted) miniature.figures(level);
			miniature.figured = wanted;
		}
	}

	/** The figures standing brought to the look worn now: each kept on its cell, with its block changed if need be, and the rest let go or added. */
	private void refigure(ServerLevel level, List<Display.BlockDisplay> standing) {
		Map<String, Display.BlockDisplay> byCell = new HashMap<>();
		for (Display.BlockDisplay piece : standing) {
			String cell = cellTag(piece);
			if (cell == null || byCell.putIfAbsent(cell, piece) != null) piece.discard();
		}
		List<Miniature.Cell> showing = miniature().showing();
		List<Miniature.Cell> missing = new ArrayList<>();
		for (int i = 0; i < Math.min(showing.size(), MAX_FIGURES); i++) {
			Miniature.Cell at = showing.get(i);
			Display.BlockDisplay piece = byCell.remove(cellTag(at));
			if (piece == null) missing.add(at);
			else piece.setBlockState(at.state());
		}
		for (Display.BlockDisplay piece : byCell.values()) piece.discard();
		spawnFigures(level, missing);
	}

	private static String cellTag(Miniature.Cell at) {
		return CELL_TAG + at.x() + "," + at.y() + "," + at.z();
	}

	private static String cellTag(Display.BlockDisplay piece) {
		for (String tag : piece.entityTags()) if (tag.startsWith(CELL_TAG)) return tag;
		return null;
	}

	private void spawnFigures(ServerLevel level, List<Miniature.Cell> cells) {
		spawnFigures(level, cells, miniature(), turns(), (float) lift(), null);
	}

	private void spawnFigures(ServerLevel level, List<Miniature.Cell> cells, Miniature look, int turns, float lift, String also) {
		Quaternionf turn = new Quaternionf().rotateY(-turns * (float) Math.PI / 2);
		float cell = 1.0F / look.n();
		Vector3f middle = new Vector3f(0.5F, 0, 0.5F);
		for (Miniature.Cell at : cells) {
			Vector3f offset = new Vector3f(at.x() * cell, at.y() * cell, at.z() * cell).sub(middle);
			Vector3f translation = turn.transform(offset).add(middle).add(0, lift, 0);
			Display.BlockDisplay piece = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
			piece.setPos(Vec3.atLowerCornerOf(worldPosition));
			piece.setBlockState(at.state());
			piece.setViewRange(VIEW_RANGE);
			piece.setTransformation(new Transformation(translation, new Quaternionf(turn), new Vector3f(cell), new Quaternionf()));
			piece.addTag(FIGURE_TAG);
			piece.addTag(cellTag(at));
			if (also != null) piece.addTag(also);
			level.addFreshEntity(piece);
		}
	}

	/**
	 * The structure a Pandorical client draws, on this anchor, and the shape and material that go
	 * with it. Pandorical forgets all three when the server stops, so this runs again whenever the
	 * anchor loads.
	 */
	void build(Display.BlockDisplay anchor) {
		if (anchor.entityTags().contains(OTHER_TAG)) {
			buildOther(anchor);
			return;
		}
		Miniature look = miniature();
		if (look == null) return;
		List<BlockEntry> blocks = new ArrayList<>();
		for (Miniature.Cell at : turned(look, look.showing(), turns())) blocks.add(new BlockEntry(new RelPos(at.x(), at.y(), at.z()), at.state()));
		String id = structureId(anchor);
		PandoricalApi.structures().spawn(anchor, id, blocks, new StructurePose(anchor.getX(), anchor.getY() + lift(), anchor.getZ(), 0));
		PandoricalApi.structures().setScale(id, 1.0F / look.n());
		PandoricalApi.structures().setTextureSpan(id, looks.textureSpan());
		if (level instanceof ServerLevel server) {
			PandoricalApi.blockShapes().setShape(server, worldPosition, shape().toAabbs());
			PandoricalApi.blockMaterials().setMaterial(server, worldPosition, majority);
		}
	}

	/** The structure on this anchor, drawn in the look before, brought to the look worn now by the cells that differ, and the shape that goes with it. */
	private void rebuild(Display.BlockDisplay anchor, Miniature before, Miniature look) {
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
		if (level instanceof ServerLevel server) PandoricalApi.blockShapes().setShape(server, worldPosition, shape().toAabbs());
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

	private List<Display.BlockDisplay> piecesHere(ServerLevel level) {
		Vec3 corner = Vec3.atLowerCornerOf(worldPosition);
		return level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(worldPosition).inflate(0.01),
			piece -> isDrawing(piece) && piece.position().distanceToSqr(corner) < 1.0E-6);
	}

	void hide(ServerLevel level) {
		for (Display.BlockDisplay piece : piecesHere(level)) {
			if (piece.entityTags().contains(ANCHOR_TAG)) PandoricalApi.structures().despawn(structureId(piece));
			piece.discard();
		}
		figured = false;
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
		Miniature look = miniature();
		if (look == null) return Shapes.block();
		return shapes.computeIfAbsent(lookIndex(), index -> {
			VoxelShape out = Shapes.or(cellsShape(look, lift(), turns()), otherShape());
			return out.isEmpty() ? MiniatureBlock.fallbackShape(getBlockState().setValue(MiniatureBlock.TYPE, half())) : out;
		});
	}

	/** What shares the block, solid as it is drawn: a block's own outline, half a block up if it rests on the miniature; another miniature's cells. */
	private VoxelShape otherShape() {
		if (other == null) return Shapes.empty();
		if (other instanceof OtherHalf.Mini mini) return cellsShape(mini.looks().off(), otherLift(mini.looks().off()), turns(mini.facing()));
		OtherHalf.Placed placed = (OtherHalf.Placed) other;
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
		if (level instanceof ServerLevel server) {
			leaving = piecesHere(server);
			GONE.add(this);
		}
		STANDING.remove(this);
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
		Optional<Looks> found = Looks.of(data);
		if (found.isEmpty()) return;
		setLooks(found.get());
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
		if (held == null) return;
		if (level != null) loadFunction(level.registryAccess(), held);
		else pendingFunction = held;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		if (looks == null) return;
		CompoundTag root = looks.toData().copyTag();
		CompoundTag held = level == null ? pendingFunction : functionTag(level.registryAccess());
		if (held != null && !held.isEmpty()) root.put(FUNCTION_KEY, held);
		if (worn != null) root.put(Worn.KEY, worn.copy());
		components.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
		looks.carriedLight().ifPresent(light -> components.set(DataComponents.BLOCK_STATE, light));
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
		if (looks != null) output.store("looks", CustomData.CODEC, looks.toData());
		if (function != null) function.save(output.child("function"));
		output.storeNullable(Worn.KEY, CompoundTag.CODEC, worn);
		output.storeNullable("CustomName", ComponentSerialization.CODEC, name);
		if (!transform.isNone()) output.putInt("construct_transform", transform.pack());
		if (state != 0) output.putInt("chip_state", state);
		if (other != null) {
			output.store("other_half", OtherHalf.CODEC, other);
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
		ownHalf = input.getBooleanOr("own_top", false) ? SlabType.TOP : SlabType.BOTTOM;
		input.read("looks", CustomData.CODEC).flatMap(Looks::of).ifPresent(this::setLooks);
		version = VERSIONS.incrementAndGet();
		if (looks == null || looks.circuit().map(circuit -> state >= circuit.states()).orElse(true)) state = 0;
		shapes.clear();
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
	 * Its drawing as it was removed. A ship getting under way carries whatever stands on her deck
	 * the moment she takes the block, the drawing with it, and looked for a tick later where the
	 * miniature stood it is no longer there: it sailed with her, a second copy of the one she draws.
	 */
	private List<Display.BlockDisplay> leaving = List.of();

	/** Drawings come into a world since the last tick, to be looked at for one whose miniature is not there. */
	private static final List<Display.BlockDisplay> LOADED = new ArrayList<>();

	static void loaded(Display.BlockDisplay piece) {
		if (isDrawing(piece)) LOADED.add(piece);
	}

	/**
	 * Lets go a drawing with no miniature: one a ship carried off before this could take it down is
	 * saved wherever she left it. One turned with her at her mooring lies on another corner of its
	 * block, so it may stand over a miniature that has a drawing of its own.
	 */
	private static void clearStrays() {
		if (LOADED.isEmpty()) return;
		List<Display.BlockDisplay> loaded = List.copyOf(LOADED);
		LOADED.clear();
		for (Display.BlockDisplay piece : loaded) {
			if (piece.isRemoved() || !(piece.level() instanceof ServerLevel level)) continue;
			BlockPos at = BlockPos.containing(piece.position().add(0.5, 0.5, 0.5));
			if (!level.isLoaded(at)) {
				LOADED.add(piece);
				continue;
			}
			boolean kept = level.getBlockEntity(at) instanceof MiniatureBlockEntity miniature && !(isAnchor(piece)
				&& miniature.piecesHere(level).stream().anyMatch(other -> other != piece && !other.isRemoved() && isAnchor(other)
					&& other.entityTags().contains(OTHER_TAG) == piece.entityTags().contains(OTHER_TAG)));
			if (!kept) piece.discard();
		}
	}

	private static boolean isAnchor(Display.BlockDisplay piece) {
		return piece.entityTags().contains(ANCHOR_TAG);
	}

	private static boolean isDrawing(Display.BlockDisplay piece) {
		return isAnchor(piece) || piece.entityTags().contains(FIGURE_TAG) || piece.entityTags().contains(OTHER_PIECE_TAG);
	}

	/**
	 * Come into a world since the last tick, by any road: placed, loaded with its chunk, or set
	 * back by something that never places it (a ship docking, a structure pasted), which would
	 * leave it undrawn.
	 */
	private static final List<MiniatureBlockEntity> ARRIVED = new ArrayList<>();

	/** How long one arrived waits for its chunk's entities, which load after its blocks do. */
	private static final int ARRIVAL_PATIENCE = 200;

	private int waited;

	/** The server stopped: nothing of its worlds is kept for the next one's first tick. */
	static void forgetAll() {
		workedWithItem.clear();
		GONE.clear();
		ARRIVED.clear();
		LOADED.clear();
		STANDING.clear();
	}

	/**
	 * Gone: clear the drawing only when the block there is no longer a miniature, which a chunk
	 * unloading never changes, so its drawing unloads with it as usual. Arrived: draw it when its
	 * chunk's entities are in and none of its drawing is here, so a chunk loading back never gets
	 * a second one.
	 */
	public static void upkeep(MinecraftServer server) {
		if (!GONE.isEmpty()) {
			List<MiniatureBlockEntity> gone = List.copyOf(GONE);
			GONE.clear();
			for (MiniatureBlockEntity miniature : gone) {
				if (!(miniature.level instanceof ServerLevel level) || !level.isLoaded(miniature.worldPosition)) continue;
				if (level.getBlockState(miniature.worldPosition).is(Main.MINIATURE)) continue;
				miniature.hide(level);
				for (Display.BlockDisplay piece : miniature.leaving) if (!piece.isRemoved()) piece.discard();
				miniature.leaving = List.of();
			}
		}
		clearStrays();
		if (!ARRIVED.isEmpty()) {
			List<MiniatureBlockEntity> arrived = List.copyOf(ARRIVED);
			ARRIVED.clear();
			for (MiniatureBlockEntity miniature : arrived) {
				if (miniature.isRemoved() || !(miniature.level instanceof ServerLevel level)) continue;
				BlockPos at = miniature.worldPosition;
				if (!level.isLoaded(at) || level.getBlockEntity(at) != miniature) continue;
				if (!level.areEntitiesLoaded(ChunkPos.pack(at))) {
					if (++miniature.waited < ARRIVAL_PATIENCE) ARRIVED.add(miniature);
					continue;
				}
				List<Display.BlockDisplay> pieces = miniature.piecesHere(level);
				if (pieces.isEmpty()) {
					miniature.show(level);
				} else {
					// Figures are saved with their chunk: those nobody here needs go at the next settling.
					miniature.figured = pieces.stream().anyMatch(piece -> piece.entityTags().contains(FIGURE_TAG));
					STANDING.add(miniature);
				}
			}
		}
		if (server.getTickCount() % FIGURES_EVERY == 0) settleFigures(server);
	}
}
