package justfatlard.minicraft.debris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A scrap of something lying on the ground: built over, gone with its ground, and worth nothing.
 * Which of its models it shows and which way that lies is the blockstate file's, picked by
 * position, so it costs no states here; {@link Solid} is the exception.
 */
class DebrisBlock extends Block {
	private final VoxelShape outline;

	/** @param height of its outline, in sixteenths of a block */
	DebrisBlock(Properties properties, int height) {
		super(properties);
		this.outline = Block.box(2, 0, 2, 14, height, 14);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return outline;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		BlockPos ground = pos.below();
		return level.getBlockState(ground).isFaceSturdy(level, ground, Direction.UP);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction side, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		if (side == Direction.DOWN && !canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
		return super.updateShape(state, level, ticks, pos, side, neighbourPos, neighbour, random);
	}

	static final class Pebbles extends DebrisBlock {
		static final EnumProperty<Rock> ROCK = EnumProperty.create("rock", Rock.class);

		Pebbles(Properties properties) {
			super(properties, 2);
			registerDefaultState(stateDefinition.any().setValue(ROCK, Rock.STONE));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(ROCK);
		}
	}

	static final class Twigs extends DebrisBlock {
		static final EnumProperty<Wood> WOOD = EnumProperty.create("wood", Wood.class);

		Twigs(Properties properties) {
			super(properties, 2);
			registerDefaultState(stateDefinition.any().setValue(WOOD, Wood.OAK));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(WOOD);
		}
	}
}
