package justfatlard.minicraft;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What shares its block with a placed miniature slab, in the half the slab leaves empty, as a
 * Mixed Slabs block holds two slabs: a block, or another miniature slab. The miniature keeps it,
 * draws it, and gives it back when the block is broken.
 */
public sealed interface OtherHalf {
	/**
	 * A block: a slab filling the other half (any slab, set to that half), or, with Mixed Slabs, a
	 * floor board under a top miniature or a topper resting on a bottom one, as it is carried, with
	 * its bit ({@link Toppers}).
	 */
	record Placed(BlockState state) implements OtherHalf {
		/** Standing on the miniature rather than filling a half: drawn and solid half a block up. */
		public boolean resting(boolean inTop) {
			return inTop && !state.hasProperty(SlabBlock.TYPE);
		}
	}

	/** Another miniature slab, kept as its item, so it comes back exactly as it went in. Only ever one that works as nothing. Its front faces as it was placed, whichever way the one keeping the block does. */
	record Mini(ItemStack item, Looks looks, Direction facing) implements OtherHalf {
		/** One saved before it kept a facing was never turned: south. */
		private static final Codec<Mini> CODEC = RecordCodecBuilder.<Kept>create(instance -> instance.group(
				ItemStack.CODEC.fieldOf("miniature").forGetter(Kept::item),
				Direction.CODEC.optionalFieldOf("facing", Direction.SOUTH).forGetter(Kept::facing)
			).apply(instance, Kept::new))
			.comapFlatMap(kept -> Looks.of(kept.item()).map(looks -> DataResult.success(new Mini(kept.item(), looks, kept.facing())))
				.orElseGet(() -> DataResult.error(() -> "a miniature sharing a block has no build")), mini -> new Kept(mini.item(), mini.facing()));

		private record Kept(ItemStack item, Direction facing) {}
	}

	Codec<OtherHalf> CODEC = Codec.either(BlockState.CODEC.fieldOf("block").codec(), Mini.CODEC)
		.comapFlatMap(either -> either.map(
				state -> DataResult.success((OtherHalf) new Placed(state)),
				DataResult::<OtherHalf>success),
			half -> switch (half) {
				case Placed placed -> Either.left(placed.state());
				case Mini mini -> Either.right(mini);
			});
}
