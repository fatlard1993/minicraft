package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Optional;

/**
 * A miniature slab sharing its block, as Mixed Slabs makes two slabs share one, by the same
 * gesture: placed onto the empty half of a half block, the new half goes in beside it rather than
 * in the next space along. Sneak to place in the next space instead. Which half is decided the
 * way vanilla decides it: a top face fills the top of a bottom half, a bottom face the bottom of a
 * top half, and a side by whether it was clicked above or below the middle.
 *
 * <p>What a miniature slab can share with: any slab; another miniature slab; and, with Mixed
 * Slabs, what stands on a slab there (a torch, a carpet, a lever, a plate, a candle) resting on a
 * bottom miniature, or a floor board under a top one. The miniature keeps it ({@link OtherHalf}).
 *
 * <p>Two miniatures share a block only if one of them works as nothing (no function, handle,
 * redstone look or chip): a right-click goes to the one that works, which keeps the block, and
 * the other is carried. Two that both work would each want the click.
 */
final class Sharing {
	private Sharing() {}

	static InteractionResult onUse(Player player, Level level, InteractionHand hand, BlockHitResult hit) {
		if (player.isSecondaryUseActive() || player.isSpectator() || !(level instanceof ServerLevel server)) return InteractionResult.PASS;
		ItemStack held = player.getItemInHand(hand);
		if (held.isEmpty() || !player.mayBuild()) return InteractionResult.PASS;
		BlockPos pos = hit.getBlockPos();
		BlockState there = level.getBlockState(pos);
		if (there.is(Main.MINIATURE)) return ontoMiniature(server, player, held, pos, there, hit);
		return miniatureOnto(server, player, held, pos, there, hit);
	}

	/** Something placed into a miniature slab's empty half: a slab, a topper, a board, another miniature slab. */
	private static InteractionResult ontoMiniature(ServerLevel level, Player player, ItemStack held, BlockPos pos, BlockState there, BlockHitResult hit) {
		SlabType mine = there.getValue(MiniatureBlock.TYPE);
		if (mine == SlabType.DOUBLE || !(level.getBlockEntity(pos) instanceof MiniatureBlockEntity host) || host.looks().isEmpty()) return InteractionResult.PASS;
		if (!fillsEmptyHalf(mine, pos, hit)) return InteractionResult.PASS;
		SlabType empty = mine == SlabType.BOTTOM ? SlabType.TOP : SlabType.BOTTOM;

		if (held.is(Main.MINIATURE_ITEM)) {
			Optional<Looks> joining = Looks.of(held);
			if (joining.isEmpty() || !joining.get().isSlab()) return InteractionResult.PASS;
			if (!clear(level, pos, empty)) return InteractionResult.FAIL;
			Direction facing = MiniatureBlock.facing(player.getDirection());
			boolean hostWorks = works(host.looks().get()), joiningWorks = works(joining.get());
			if (hostWorks && joiningWorks) {
				if (player instanceof ServerPlayer user) {
					user.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.share.both_work",
						"Both miniatures work as something: only one that works as nothing can share a block."));
				}
				return InteractionResult.FAIL;
			}
			if (joiningWorks) {
				// The one that works keeps the block, in the half it is going into; the one that was there is carried.
				ItemStack was = host.asItem();
				host.hide(level);
				// Cleared first, so the block entity is a new one, with nothing of the old one's.
				level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(pos, Main.MINIATURE.defaultBlockState().setValue(MiniatureBlock.TYPE, empty).setValue(MiniatureBlock.FACING, facing), Block.UPDATE_ALL);
				if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity keeper)) return InteractionResult.FAIL;
				keeper.applyComponentsFromItemStack(held);
				keeper.placed(level);
				keeper.join(level, new OtherHalf.Mini(was, Looks.of(was).orElseThrow(), there.getValue(MiniatureBlock.FACING)));
			} else {
				host.join(level, new OtherHalf.Mini(held.copyWithCount(1), joining.get(), facing));
			}
			return placed(level, player, held, pos);
		}

		if (!(held.getItem() instanceof BlockItem item)) return InteractionResult.PASS;
		Block block = item.getBlock();
		BlockState state = block.defaultBlockState();
		OtherHalf half = null;
		if (state.hasProperty(SlabBlock.TYPE) && !state.is(Main.MINIATURE)) {
			if (state.hasProperty(BlockStateProperties.WATERLOGGED)) state = state.setValue(BlockStateProperties.WATERLOGGED, false);
			if (!clear(level, pos, empty)) return InteractionResult.FAIL;
			half = new OtherHalf.Placed(state.setValue(SlabBlock.TYPE, empty));
		} else {
			Toppers.Kind kind = Toppers.kind(block);
			// What stands on a slab stands on a bottom miniature; a floor board lies under a top one too.
			if (kind != null && empty == SlabType.TOP) half = new OtherHalf.Placed(Toppers.carried(block, false));
			else if (kind == Toppers.Kind.FLOOR) half = new OtherHalf.Placed(state);
		}
		if (half == null) return InteractionResult.PASS;
		host.join(level, half);
		// A redstone torch decides whether to burn, as one placed on a mixed slab does.
		if (half instanceof OtherHalf.Placed placed && placed.state().getBlock() instanceof net.minecraft.world.level.block.RedstoneTorchBlock) level.scheduleTick(pos, Main.MINIATURE, 2);
		return placed(level, player, held, pos);
	}

	/** A miniature slab placed into a slab's empty half, or onto a floor board: it takes the block, and carries what was there. */
	private static InteractionResult miniatureOnto(ServerLevel level, Player player, ItemStack held, BlockPos pos, BlockState there, BlockHitResult hit) {
		if (!held.is(Main.MINIATURE_ITEM)) return InteractionResult.PASS;
		Optional<Looks> looks = Looks.of(held);
		if (looks.isEmpty() || !looks.get().isSlab()) return InteractionResult.PASS;
		SlabType filled;
		if (there.hasProperty(SlabBlock.TYPE)) filled = there.getValue(SlabBlock.TYPE);
		else if (Toppers.kind(there.getBlock()) == Toppers.Kind.FLOOR) filled = SlabType.BOTTOM;
		else return InteractionResult.PASS;
		if (filled == SlabType.DOUBLE || !fillsEmptyHalf(filled, pos, hit)) return InteractionResult.PASS;
		SlabType mine = filled == SlabType.BOTTOM ? SlabType.TOP : SlabType.BOTTOM;
		if (!clear(level, pos, mine)) return InteractionResult.FAIL;
		BlockState kept = there.hasProperty(BlockStateProperties.WATERLOGGED) ? there.setValue(BlockStateProperties.WATERLOGGED, false) : there;
		level.setBlock(pos, Main.MINIATURE.defaultBlockState().setValue(MiniatureBlock.TYPE, mine)
			.setValue(MiniatureBlock.FACING, MiniatureBlock.facing(player.getDirection())), Block.UPDATE_ALL);
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature)) return InteractionResult.FAIL;
		miniature.applyComponentsFromItemStack(held);
		miniature.placed(level);
		miniature.join(level, new OtherHalf.Placed(kept));
		return placed(level, player, held, pos);
	}

	private static InteractionResult placed(ServerLevel level, Player player, ItemStack held, BlockPos pos) {
		var sound = level.getBlockState(pos).getSounds(level);
		sound.placeSound().ifPresent(place -> level.playSound(null, pos, place.value(), SoundSource.BLOCKS, (sound.volume() + 1.0F) / 2.0F, sound.pitch() * 0.8F));
		level.gameEvent(player, GameEvent.BLOCK_PLACE, pos);
		held.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	/** Whether nothing stands where a half would go, as vanilla will not place a block into a player or a mob. */
	private static boolean clear(ServerLevel level, BlockPos pos, SlabType half) {
		double low = half == SlabType.TOP ? 0.5 : 0;
		AABB box = new AABB(pos.getX(), pos.getY() + low, pos.getZ(), pos.getX() + 1, pos.getY() + low + 0.5, pos.getZ() + 1);
		return level.getEntities((net.minecraft.world.entity.Entity) null, box, entity -> entity.blocksBuilding).isEmpty();
	}

	/** Whether it works as anything when placed: what a right-click on it is for. */
	static boolean works(Looks looks) {
		return looks.function().filter(Functions::supported).isPresent() || looks.hasHandle() || looks.isChip() || looks.respondsToRedstone();
	}

	/** Whether this click means into the empty half, by vanilla's own rule for slabs, as Mixed Slabs reads it. */
	private static boolean fillsEmptyHalf(SlabType filled, BlockPos pos, BlockHitResult hit) {
		boolean aboveMiddle = hit.getLocation().y - pos.getY() > 0.5;
		Direction face = hit.getDirection();
		if (filled == SlabType.BOTTOM) return face == Direction.UP || (aboveMiddle && face.getAxis().isHorizontal());
		return face == Direction.DOWN || (!aboveMiddle && face.getAxis().isHorizontal());
	}

	/**
	 * Hitting the top of a block where something stands on a miniature knocks just that off, at its
	 * own speed, by its own loot table, and leaves the miniature: as on a mixed slab. Whether it did.
	 */
	static boolean knockOff(ServerLevel level, Player player, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof MiniatureBlockEntity miniature) || !aimsAtTop(player, pos)) return false;
		BlockState carried = miniature.carried();
		if (carried == null || miniature.half() != SlabType.BOTTOM || carried.hasProperty(SlabBlock.TYPE)) return false;
		if (!player.isCreative()) {
			for (ItemStack drop : Block.getDrops(carried.getBlock().defaultBlockState(), level, pos, null, player, player.getMainHandItem())) Block.popResource(level, pos, drop);
		}
		level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(carried));
		miniature.part(level);
		level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);
		return true;
	}

	/** Whether the player is looking at the top half of this block. */
	static boolean aimsAtTop(Player player, BlockPos pos) {
		return player.pick(player.blockInteractionRange(), 1.0F, false) instanceof BlockHitResult hit
			&& hit.getBlockPos().equals(pos) && hit.getLocation().y - pos.getY() > 0.5;
	}
}
