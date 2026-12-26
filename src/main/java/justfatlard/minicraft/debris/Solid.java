package justfatlard.minicraft.debris;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Debris big enough to walk into and stand on, shaped as it is drawn. Which of its forms it is and
 * which way it lies are states, so the shape can follow them. Still built over like the rest.
 */
abstract class Solid extends DebrisBlock {
	static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;

	/** By form, then by the facing's quarter turns from north. */
	private final List<VoxelShape[]> shapes;

	private Solid(Properties properties, String name) {
		super(properties, 16);
		this.shapes = DebrisShapes.of(name);
		if (shapes.size() != form().getPossibleValues().size()) throw new IllegalStateException(name + " has shapes for " + shapes.size() + " forms");
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(form(), 0));
	}

	abstract IntegerProperty form();

	BlockState lying(int form, RandomSource random) {
		return defaultBlockState().setValue(form(), form).setValue(FACING, Util.getRandom(List.copyOf(FACING.getPossibleValues()), random));
	}

	BlockState lying(RandomSource random) {
		return lying(random.nextInt(shapes.size()), random);
	}

	static int quarters(Direction facing) {
		return (facing.get2DDataValue() + 2) % 4;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return shapes.get(state.getValue(form()))[quarters(state.getValue(FACING))];
	}

	/** Mobs go round it. */
	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return rotate(state, mirror.getRotation(state.getValue(FACING)));
	}

	static final class Boulder extends Solid {
		static final IntegerProperty FORM = IntegerProperty.create("form", 0, 4);
		static final BooleanProperty MOSSY = BooleanProperty.create("mossy");

		Boulder(Properties properties) {
			super(properties, "boulder");
			registerDefaultState(defaultBlockState().setValue(Pebbles.ROCK, Rock.STONE).setValue(MOSSY, false));
		}

		@Override
		IntegerProperty form() {
			return FORM;
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, FORM, MOSSY, Pebbles.ROCK);
		}
	}

	static final class Rubble extends Solid {
		static final IntegerProperty FORM = IntegerProperty.create("form", 0, 2);

		Rubble(Properties properties) {
			super(properties, "rubble");
			registerDefaultState(defaultBlockState().setValue(Pebbles.ROCK, Rock.STONE));
		}

		@Override
		IntegerProperty form() {
			return FORM;
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FACING, FORM, Pebbles.ROCK);
		}
	}
}
