package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The miniature bench. Right-click it with blocks to load them, with a miniature to choose
 * between working on it again and breaking it down, or with an empty hand to open it. A block that cannot be a material but can be worked
 * as (a furnace, a chest), or a cushion, goes straight into the functional slot.
 */
public class BenchBlock extends Block implements EntityBlock {
	/**
	 * The worktable, three quarters of a block high; the arm and spyglass over it are left out so
	 * nothing catches on them. Pandorical sends each state's shape with the content sync, so the
	 * client's stand-in takes this one too.
	 */
	private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 12, 16);

	public BenchBlock(Properties properties) {
		super(properties.pushReaction(PushReaction.IMMOVEABLE));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new BenchBlockEntity(pos, state);
	}

	/** Broken in creative, where nothing drops, a bench with leftovers still comes out, as a shulker box with things in it does. */
	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (level instanceof ServerLevel && player.preventsBlockDrops()
				&& level.getBlockEntity(pos) instanceof BenchBlockEntity bench && !bench.leftovers().isEmpty()) {
			ItemStack kept = new ItemStack(this);
			kept.applyComponents(bench.collectComponents());
			popResource(level, pos, kept);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
			if (Workshop.isWorkshop(server)) ConsoleScreen.open(user);
			else BenchScreen.open(user, server, pos);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		// Beside a box it is that box's console, whatever is in hand.
		if (Workshop.isWorkshop(level)) return InteractionResult.TRY_WITH_EMPTY_HAND;
		boolean miniature = stack.is(Main.MINIATURE_ITEM);
		boolean loadable = !miniature && Bench.loadable(stack);
		boolean function = !miniature && !loadable && Functions.worksPlaced(stack.getItem());
		if (!miniature && !loadable && !function) return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
			if (!BenchScreen.canShow(user)) return InteractionResult.SUCCESS;
			if (miniature) MiniatureChoice.open(user, server, pos, hand);
			else if (function) Bench.putFunction(user, server, pos, stack);
			else Bench.load(user, server, pos, stack);
		}
		return InteractionResult.SUCCESS;
	}
}
