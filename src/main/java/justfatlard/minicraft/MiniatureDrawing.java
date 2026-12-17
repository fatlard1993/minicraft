package justfatlard.minicraft;

import justfatlard.pandorical.api.CellsDrawing;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Optional;

/**
 * A miniature carried in a Pandorical structure, such as a Big Boats ship at sea, drawn as its
 * build: the look its state says it wears, turned, mirrored and flipped as it is set to be built,
 * raised for a top slab and turned to its facing, and full scale if it is set to be, read
 * from the block entity data saved with it. Registered with Pandorical's structure drawings, so
 * the mod carrying it needs to know nothing about miniatures.
 */
public final class MiniatureDrawing {
	private MiniatureDrawing() {}

	private static final Logger LOGGER = LoggerFactory.getLogger(Main.MOD_ID);
	/** Whether the Pandorical installed can draw a build full scale; an older one draws every miniature at sea as tiny blocks. */
	private static boolean spans = true;

	public static Optional<CellsDrawing> draw(BlockState state, @Nullable CompoundTag saved) {
		if (!state.is(Main.MINIATURE) || saved == null) return Optional.empty();
		Tag kept = saved.get("looks");
		if (kept == null) return Optional.empty();
		Optional<Looks> looks = CustomData.CODEC.parse(NbtOps.INSTANCE, kept).result().flatMap(Looks::of);
		if (looks.isEmpty()) return Optional.empty();
		Miniature look = looks.get().look(state.getValue(MiniatureBlock.POWERED), state.getValue(MiniatureBlock.HANDLED));
		// Turned, mirrored and flipped as it was set to be built, as it is drawn ashore.
		Transform transform = Transform.unpack(saved.getIntOr("construct_transform", 0));
		if (!transform.isNone()) look = transform.apply(look).build();
		// Sharing its block, the state says double and the half it fills is kept beside it.
		boolean top = state.getValue(MiniatureBlock.TYPE) == SlabType.TOP
			|| state.getValue(MiniatureBlock.TYPE) == SlabType.DOUBLE && saved.getBooleanOr("own_top", false);
		float lift = look.isSlab() && top ? (float) (look.n() - look.height()) / look.n() : 0;
		int turns = turns(state.getValue(MiniatureBlock.FACING));
		// Full scale as it is ashore: one copy of each texture across the whole miniature.
		int span = looks.get().wholeTexture() ? look.n() : 1;
		if (span > 1 && spans) {
			try {
				return Optional.of(new CellsDrawing(look.n(), look.height(), look.palette(), look.cells(), lift, turns, span));
			} catch (LinkageError older) {
				spans = false;
				LOGGER.warn("This Pandorical cannot draw a build full scale: full-scale miniatures carried at sea are drawn as tiny blocks until it is updated");
			}
		}
		return Optional.of(new CellsDrawing(look.n(), look.height(), look.palette(), look.cells(), lift, turns));
	}

	/** Quarter turns clockwise from facing south, as the miniature turns its own drawing. */
	private static int turns(Direction facing) {
		return switch (facing) {
			case WEST -> 1;
			case NORTH -> 2;
			case EAST -> 3;
			default -> 0;
		};
	}
}
