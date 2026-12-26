package justfatlard.minicraft.debris;

import net.minecraft.tags.BlockTags;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** What a pebble or a boulder broke off. */
public enum Rock implements StringRepresentable {
	STONE("stone"),
	GRANITE("granite"),
	DIORITE("diorite"),
	ANDESITE("andesite"),
	SANDSTONE("sandstone"),
	RED_SANDSTONE("red_sandstone");

	private final String name;

	Rock(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	/** The rock this block of ground would leave, or null for one that is no rock. */
	static @Nullable Rock of(BlockState ground) {
		if (ground.is(Blocks.GRANITE)) return GRANITE;
		if (ground.is(Blocks.DIORITE)) return DIORITE;
		if (ground.is(Blocks.ANDESITE)) return ANDESITE;
		if (ground.is(Blocks.SAND) || ground.is(Blocks.SANDSTONE)) return SANDSTONE;
		if (ground.is(Blocks.RED_SAND) || ground.is(Blocks.RED_SANDSTONE) || ground.is(BlockTags.TERRACOTTA)) return RED_SANDSTONE;
		if (ground.is(BlockTags.BASE_STONE_OVERWORLD) || ground.is(Blocks.GRAVEL)) return STONE;
		return null;
	}
}
