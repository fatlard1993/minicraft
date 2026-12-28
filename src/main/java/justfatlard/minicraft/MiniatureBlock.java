package justfatlard.minicraft;

import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Optional;

/**
 * A finished miniature, placed. The block itself draws nothing: what is seen is the build, at
 * 1/N scale, turned to face whoever placed it. Breaking it gives the miniature back, whole.
 *
 * <p>Which look it wears is in its state: powered by a neighbour, its handle worked, and how
 * bright its look is, so the world's light and redstone treat it like any block that changes. So
 * is which half a slab miniature fills: double for a block, bottom or top for a slab, and double
 * again for a slab sharing its block with another half, which its block entity keeps.
 *
 * <p>It sounds and breaks like whatever fills most of its build, through its block entity: the
 * time to break it, quicker with the tool that block wants, and the particles and sound as it goes.
 * It always comes away whole, whatever it is broken with.
 */
public class MiniatureBlock extends Block implements EntityBlock, WorldlyContainerHolder {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty POWERED = BooleanProperty.create("powered");
	public static final BooleanProperty HANDLED = BooleanProperty.create("handled");
	/** A chip, which redstone dust turns to as it does to a lever: whether a block is a source is asked of its state alone. */
	public static final BooleanProperty CHIP = BooleanProperty.create("chip");
	public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);
	/** A lever, a button, a plate or a redstone torch standing on it ({@link OtherHalf}): a source, which dust asks of the state alone. */
	public static final BooleanProperty CARRIES_SIGNAL = BooleanProperty.create("carries_signal");
	public static final EnumProperty<SlabType> TYPE = BlockStateProperties.SLAB_TYPE;

	private static final VoxelShape BOTTOM = Block.box(0, 0, 0, 16, 8, 16);
	private static final VoxelShape TOP = Block.box(0, 8, 0, 16, 16, 16);

	public MiniatureBlock(Properties properties) {
		super(properties.noOcclusion().dynamicShape().pushReaction(PushReaction.POPPED).lightLevel(state -> state.getValue(LIGHT)));
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.SOUTH)
			.setValue(POWERED, false).setValue(HANDLED, false).setValue(CHIP, false).setValue(LIGHT, 0).setValue(TYPE, SlabType.DOUBLE).setValue(CARRIES_SIGNAL, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, POWERED, HANDLED, CHIP, LIGHT, TYPE, CARRIES_SIGNAL);
	}

	/**
	 * Its front, the side the yellow row marks in the box, to whoever places it, as a furnace goes.
	 * A slab goes on the half clicked, as a vanilla slab goes. South is no turn at all: the front is
	 * the box's south side.
	 */
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		// A miniature item with no build on it (picked from a creative tab, or given bare) has nothing to be.
		Optional<Looks> looks = Looks.of(context.getItemInHand());
		if (looks.isEmpty()) return null;
		BlockState state = defaultBlockState().setValue(FACING, facing(context.getHorizontalDirection()));
		if (!looks.get().isSlab()) return state;
		Direction face = context.getClickedFace();
		boolean top = face == Direction.DOWN || face != Direction.UP && context.getClickLocation().y - context.getClickedPos().getY() > 0.5;
		return state.setValue(TYPE, top ? SlabType.TOP : SlabType.BOTTOM);
	}

	/** Which way its front faces, placed by somebody looking this way: at them. */
	static Direction facing(Direction looking) {
		return looking.getOpposite();
	}

	/** The shape when the build's own is not known: the whole block, or the half a slab fills. */
	static VoxelShape fallbackShape(BlockState state) {
		return switch (state.getValue(TYPE)) {
			case BOTTOM -> BOTTOM;
			case TOP -> TOP;
			case DOUBLE -> Shapes.block();
		};
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	/** A bucket emptied at it pours beside it, rather than breaking it for the water, as it would anything the game does not call solid. */
	@Override
	protected boolean canBeReplaced(BlockState state, net.minecraft.world.level.material.Fluid fluid) {
		return false;
	}

	/** The game asks the state alone, which says a whole block, and would take a level of light from it: its inner faces a tenth darker than a stair's. */
	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shapeFor(state, level, pos, context);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shapeFor(state, level, pos, context);
	}

	/** The game remembers this for a block whose shape is always the same, and works it out at every asking for any other. */
	@Override
	protected boolean isCollisionShapeFullBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature ? miniature.whole() : super.isCollisionShapeFullBlock(state, level, pos);
	}

	/**
	 * The build's own shape, except to a player whose client cannot know it: a plain block (or
	 * the half a slab fills) for them, which is what their client takes it for, so the two sides
	 * never disagree under anybody.
	 */
	private static VoxelShape shapeFor(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (context instanceof EntityCollisionContext entity && entity.getEntity() instanceof ServerPlayer player
				&& !PandoricalApi.hasCapability(player, Capabilities.BLOCK_SHAPES)) {
			return fallbackShape(state);
		}
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature ? miniature.shape() : fallbackShape(state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	// --- Redstone ---

	/** A neighbour's signal changed: one that responds to redstone puts on its powered look, or takes it off. */
	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, Orientation orientation, boolean movedByPiston) {
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return;
		// A redstone torch standing on it decides in a tick of its own whether to burn, as on a mixed
		// slab. Only a torch: one tick is kept per block, and a pressed button's is its letting go.
		if (state.getValue(CARRIES_SIGNAL) && miniature.carried() instanceof BlockState carried && carried.getBlock() instanceof net.minecraft.world.level.block.RedstoneTorchBlock
				&& !server.getBlockTicks().hasScheduledTick(pos, this)) server.scheduleTick(pos, this, 2);
		// A chip moves on in its own ticks, never inside the update: one wired back into itself
		// would otherwise answer itself forever within it.
		if (miniature.looks().map(Looks::isChip).orElse(false)) {
			if (miniature.chipMoves(server) && !server.getBlockTicks().hasScheduledTick(pos, this)) server.scheduleTick(pos, this, 1);
			return;
		}
		if (!miniature.looks().map(Looks::respondsToRedstone).orElse(false)) return;
		boolean powered = level.hasNeighborSignal(pos);
		if (powered != state.getValue(POWERED)) miniature.wear(server, powered, state.getValue(HANDLED));
	}

	/** The tick a chip asked for: one step of its circuit. */
	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, net.minecraft.util.RandomSource random) {
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return;
		miniature.stepChip(level);
		BlockState carried = miniature.carried();
		if (carried != null) Toppers.tick(carried, level, pos, on -> miniature.setCarried(level, on));
	}

	/** Something in its space: a plate standing on it pressed, or let go. */
	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, net.minecraft.world.entity.InsideBlockEffectApplier applier, boolean flag) {
		if (!state.getValue(CARRIES_SIGNAL) || !(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return;
		BlockState carried = miniature.carried();
		if (carried != null) Toppers.pressure(carried, server, pos, on -> miniature.setCarried(server, on));
	}

	/** A worked handle is a lever thrown: a signal on every side while it is on. A trapped chest gives one while it is open. */
	@Override
	protected boolean isSignalSource(BlockState state) {
		return state.getValue(HANDLED) || state.getValue(CHIP) || state.getValue(CARRIES_SIGNAL);
	}

	/** A chip powers what is against an output as a repeater does what it faces: through a block, too. */
	@Override
	protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		int carried = carriedSignal(state, level, pos, direction, true);
		if (!state.getValue(CHIP)) return carried;
		return Math.max(carried, level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature ? miniature.chipSignal(direction.getOpposite()) : 0);
	}

	@Override
	protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		return Math.max(carriedSignal(state, level, pos, direction, false), ownSignal(state, level, pos, direction));
	}

	/** What a lever, a plate or a redstone torch standing on it gives, asked of the very component, as Mixed Slabs asks it. */
	private static int carriedSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction, boolean direct) {
		if (!state.getValue(CARRIES_SIGNAL) || !(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return 0;
		BlockState carried = miniature.carried();
		if (carried == null) return 0;
		return direct ? carried.getDirectSignal(level, pos, direction) : carried.getSignal(level, pos, direction);
	}

	private static int ownSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		if (state.getValue(HANDLED)) return 15;
		if (state.getValue(CHIP)) return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature ? miniature.chipSignal(direction.getOpposite()) : 0;
		return level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.function() != null ? miniature.function().signal() : 0;
	}

	/**
	 * A comparator reads what its function holds, as it would read the block's own; with no function,
	 * what another mod reads of the build inside ({@link justfatlard.minicraft.api.MinicraftApi#readComparator}).
	 */
	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction) {
		if (level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.function() != null) return miniature.function().analogSignal();
		return Math.max(0, justfatlard.minicraft.api.MinicraftApi.comparatorReading(level, pos));
	}

	/** What hoppers reach: what its function holds, if it holds anything. */
	@Override
	public WorldlyContainer getContainer(BlockState state, LevelAccessor level, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature) || miniature.function() == null) return null;
		Container container = miniature.function().container();
		return container == null ? null : Functions.forHoppers(container);
	}

	// --- Using it ---

	/**
	 * A sneaking right-click with both hands empty, on any miniature, opens the dialog for building
	 * it full size ({@link ConstructScreen}). Otherwise a right-click works its handle, if it has
	 * one, or its function, if it has one: opens the crafting table, the furnace, the chest it
	 * works as. A miniature has one or the other, never both. Sneaking with a block in hand places
	 * the block against it, as vanilla does; sneaking with anything else is caught by
	 * {@link #sneakWithItem}, as vanilla would hand that click straight to the item.
	 */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return InteractionResult.PASS;
		if (usesTopper(miniature, level, pos, player, hit, ItemStack.EMPTY, InteractionHand.MAIN_HAND)) return InteractionResult.SUCCESS;
		Looks looks = miniature.looks().orElse(null);
		if (looks == null) return InteractionResult.PASS;
		if (player.isSecondaryUseActive() && player.getMainHandItem().isEmpty() && player.getOffhandItem().isEmpty()) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer user) ConstructScreen.open(user, server, pos);
			return InteractionResult.SUCCESS;
		}
		if (!looks.hasHandle() && miniature.function() == null) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
		if (looks.hasHandle()) miniature.workHandle(server);
		else miniature.function().use(user, server, pos);
		return InteractionResult.SUCCESS;
	}

	/**
	 * Holding something: a handle is worked whatever is held; a function takes what it takes (a
	 * disc for a jukebox), and anything else is an empty-handed click.
	 */
	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		// A candle standing on it is lit by what lights candles, as on a mixed slab.
		boolean lights = stack.getItem() instanceof net.minecraft.world.item.FlintAndSteelItem || stack.getItem() instanceof net.minecraft.world.item.FireChargeItem;
		if (lights && level.getBlockEntity(pos) instanceof MiniatureBlockEntity carrier && usesTopper(carrier, level, pos, player, hit, stack, hand)) {
			return InteractionResult.SUCCESS;
		}
		// Empty-handed, it comes here too: on to useWithoutItem, which opens the dialog for a sneak.
		if (!stack.isEmpty() && level instanceof ServerLevel server && player instanceof ServerPlayer user && level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature) {
			if (miniature.looks().map(Looks::hasHandle).orElse(false)) {
				miniature.workHandle(server);
				MiniatureBlockEntity.workedWithItem(user);
				return InteractionResult.SUCCESS;
			}
			if (!player.isSecondaryUseActive() && miniature.function() != null && miniature.function().useItem(user, server, pos, stack)) {
				return InteractionResult.SUCCESS;
			}
		}
		return InteractionResult.TRY_WITH_EMPTY_HAND;
	}

	/**
	 * A sneaking right-click holding something that is not a block, as Fabric's use event sees it
	 * before vanilla passes a sneaking click with something in hand straight to the item: on a
	 * miniature with a handle, it works the handle, as every click but the two above does.
	 */
	static InteractionResult sneakWithItem(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (!player.isSecondaryUseActive() || player.isSpectator()) return InteractionResult.PASS;
		ItemStack held = player.getItemInHand(hand);
		if (held.isEmpty() || held.getItem() instanceof net.minecraft.world.item.BlockItem) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(hit.getBlockPos()) instanceof MiniatureBlockEntity miniature)
				|| !miniature.looks().map(Looks::hasHandle).orElse(false)) {
			return InteractionResult.PASS;
		}
		miniature.workHandle(server);
		if (player instanceof ServerPlayer user) MiniatureBlockEntity.workedWithItem(user);
		return InteractionResult.SUCCESS;
	}

	/** A click on the top half, where a topper stands: it is worked as Mixed Slabs works one, a lever flipped, a candle lit or put out. */
	private static boolean usesTopper(MiniatureBlockEntity miniature, Level level, BlockPos pos, Player player, BlockHitResult hit, ItemStack held, InteractionHand hand) {
		BlockState carried = miniature.carried();
		if (carried == null || player.isSecondaryUseActive() || hit.getLocation().y - pos.getY() <= 0.5 || miniature.half() != SlabType.BOTTOM) return false;
		if (!(level instanceof ServerLevel server)) return true;
		return Toppers.use(carried, level, pos, player, held, hand, on -> miniature.setCarried(server, on));
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || type != Main.MINIATURE_BLOCK_ENTITY) return null;
		return (at, pos, now, entity) -> ((MiniatureBlockEntity) entity).tick((ServerLevel) at, pos, now);
	}

	// --- Breaking it like what it is made of ---

	/**
	 * As long to break as its majority block, and as quick with the right tool. Divided by the
	 * pace {@link Breaking} sets on the player's own break speed, which is there only so their
	 * client, which takes this for a plain block, reaches the end at the same moment.
	 */
	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.looks().isPresent()) {
			// A torch or a lever standing on it comes off at its own speed when it is what is hit: see Sharing#knockOff.
			BlockState carried = miniature.carried();
			if (carried != null && miniature.half() == SlabType.BOTTOM && !carried.hasProperty(net.minecraft.world.level.block.SlabBlock.TYPE)
					&& Sharing.aimsAtTop(player, pos)) {
				return carried.getBlock().defaultBlockState().getDestroyProgress(player, level, pos) / Breaking.pace(player);
			}
			BlockState most = miniature.majority();
			if (most.getDestroySpeed(level, pos) >= 0) {
				float progress = most.getDestroyProgress(player, level, pos);
				// Sharing its block, as hard as the harder half, as a mixed slab is: pairing it with something soft is no quicker way to break it.
				BlockState other = miniature.other().map(half -> half instanceof OtherHalf.Placed placed ? placed.state() : ((OtherHalf.Mini) half).looks().off().majority()).orElse(null);
				if (other != null && !other.isAir() && other.getDestroySpeed(level, pos) >= 0) progress = Math.min(progress, other.getDestroyProgress(player, level, pos));
				return progress / Breaking.pace(player);
			}
		}
		return super.getDestroyProgress(state, player, level, pos) / Breaking.pace(player);
	}

	/** What a plain miniature takes to break, which is what a client predicts: the pace is measured against it. */
	float plainProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return super.getDestroyProgress(state, player, level, pos);
	}

	/**
	 * Breaking particles and sound are its majority block's, for everyone but the breaker, whose
	 * client plays its own from the material Pandorical tells it. Sent as the majority block rather
	 * than left to the material so a client without one hears the build too.
	 */
	@Override
	public void spawnDestroyByEntityParticles(Level level, Entity entity, BlockPos pos, BlockState state) {
		if (level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature && miniature.looks().isPresent()) {
			level.levelEvent(entity, 2001, pos, getId(miniature.majority()));
			return;
		}
		super.spawnDestroyByEntityParticles(level, entity, pos, state);
	}

	/**
	 * The miniature, whole, by its loot table; and what shared its block: another miniature as its
	 * item, a block as its own loot table gives it, if the tool could have got it on its own.
	 */
	@Override
	protected java.util.List<ItemStack> getDrops(BlockState state, net.minecraft.world.level.storage.loot.LootParams.Builder params) {
		java.util.List<ItemStack> drops = new java.util.ArrayList<>(super.getDrops(state, params));
		if (!(params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY) instanceof MiniatureBlockEntity miniature)) return drops;
		miniature.other().ifPresent(other -> {
			if (other instanceof OtherHalf.Mini mini) {
				drops.add(mini.item().copy());
				return;
			}
			BlockState placed = ((OtherHalf.Placed) other).state();
			// A slab as it lay; anything else as it stands by default, a lit candle a candle.
			BlockState half = placed.hasProperty(net.minecraft.world.level.block.SlabBlock.TYPE) ? placed : placed.getBlock().defaultBlockState();
			// The tool is asked only of a player, as vanilla asks it only in a player's breaking: an explosion takes a stone slab with it.
			boolean byPlayer = params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.THIS_ENTITY) instanceof Player;
			ItemStack tool = params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.TOOL) instanceof ItemStack held ? held : ItemStack.EMPTY;
			if (byPlayer && half.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(half)) return;
			drops.addAll(half.getDrops(params));
		});
		return drops;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new MiniatureBlockEntity(pos, state);
	}

	/** Stand a miniature item up as a placed miniature, as if somebody had placed it there. */
	public static void stand(ServerLevel level, BlockPos pos, ItemStack stack) {
		level.setBlock(pos, Main.MINIATURE.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature) {
			miniature.applyComponentsFromItemStack(stack);
			miniature.placed(level);
		}
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature) {
			miniature.placed(server);
		}
	}
}
