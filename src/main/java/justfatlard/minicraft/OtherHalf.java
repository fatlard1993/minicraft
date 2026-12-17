package justfatlard.minicraft;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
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

	/** Another miniature slab, kept as its item, so it comes back exactly as it went in. Only ever one that works as nothing. */
	record Mini(ItemStack item, Looks looks) implements OtherHalf {}

	Codec<OtherHalf> CODEC = Codec.either(BlockState.CODEC.fieldOf("block").codec(), ItemStack.CODEC.fieldOf("miniature").codec())
		.comapFlatMap(either -> either.map(
				state -> DataResult.success((OtherHalf) new Placed(state)),
				item -> Looks.of(item).<DataResult<OtherHalf>>map(looks -> DataResult.success(new Mini(item, looks)))
					.orElseGet(() -> DataResult.error(() -> "a miniature sharing a block has no build"))),
			half -> switch (half) {
				case Placed placed -> Either.left(placed.state());
				case Mini mini -> Either.right(mini.item());
			});
}
