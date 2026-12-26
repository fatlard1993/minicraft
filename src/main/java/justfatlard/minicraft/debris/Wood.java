package justfatlard.minicraft.debris;

import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** What a twig or a branch came from. */
public enum Wood implements StringRepresentable {
	OAK("oak", Blocks.OAK_LEAVES, Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES),
	SPRUCE("spruce", Blocks.SPRUCE_LEAVES),
	BIRCH("birch", Blocks.BIRCH_LEAVES),
	JUNGLE("jungle", Blocks.JUNGLE_LEAVES),
	ACACIA("acacia", Blocks.ACACIA_LEAVES),
	DARK_OAK("dark_oak", Blocks.DARK_OAK_LEAVES),
	MANGROVE("mangrove", Blocks.MANGROVE_LEAVES),
	CHERRY("cherry", Blocks.CHERRY_LEAVES),
	PALE_OAK("pale_oak", Blocks.PALE_OAK_LEAVES),
	POPLAR("poplar", Blocks.RED_POPLAR_LEAVES, Blocks.ORANGE_POPLAR_LEAVES, Blocks.YELLOW_POPLAR_LEAVES);

	private final String name;
	private final List<Block> leaves;

	Wood(String name, Block... leaves) {
		this.name = name;
		this.leaves = List.of(leaves);
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	List<Block> leaves() {
		return leaves;
	}

	/** The wood of the tree these leaves are, or null for anything else. */
	static @Nullable Wood of(BlockState leaves) {
		for (Wood wood : values()) if (wood.leaves.contains(leaves.getBlock())) return wood;
		return null;
	}
}
