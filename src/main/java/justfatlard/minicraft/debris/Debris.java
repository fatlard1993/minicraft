package justfatlard.minicraft.debris;

import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.sounds.BlockSoundSet;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.material.PushReaction;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * Small things and the odd larger one lying about in newly generated land. Built of cells as
 * miniatures are, but baked into plain blocks: a miniature is a ticking block entity and a display
 * apiece, too dear for something in every chunk.
 */
public final class Debris {
	private Debris() {}

	private static final Map<Block, BlockRegistration> ALL = new LinkedHashMap<>();

	static final Block PEBBLES = small("pebbles", DebrisBlock.Pebbles::new, BlockSoundSets.STONE);
	static final Block TWIGS = small("twigs", DebrisBlock.Twigs::new, BlockSoundSets.WOOD);
	static final Block TOADSTOOLS = small("toadstools", properties -> new DebrisBlock(properties, 8), BlockSoundSets.FUNGUS);
	static final Block BONES = small("bones", properties -> new DebrisBlock(properties, 4), BlockSoundSets.BONE_BLOCK);
	static final Solid.Boulder BOULDER = solid("boulder", Solid.Boulder::new, BlockSoundSets.STONE);
	static final Solid.Rubble RUBBLE = solid("rubble", Solid.Rubble::new, BlockSoundSets.STONE);
	/** By the leaves each still carries. A block apiece, as a block's colour is the same for all its states. */
	static final Map<Block, Block> BRANCHES = new LinkedHashMap<>();
	static {
		for (Wood wood : Wood.values()) {
			for (Block leaves : wood.leaves()) {
				String name = BuiltInRegistries.BLOCK.getKey(leaves).getPath().replace("_leaves", "_branch");
				BRANCHES.put(leaves, small(name, properties -> new DebrisBlock(properties, 6), BlockSoundSets.GRASS));
			}
		}
	}

	private static final int UNCOLOURED = 0xFFFFFFFF;
	private static final int DEFAULT_AMOUNT = 4;
	private static SettingsApi.Setting<Boolean> on;
	private static SettingsApi.Setting<Integer> amount;

	/** The amount set, 0 while off. Land generates off the server thread, where settings may not be read. */
	private static volatile int perChunk;

	public static void register() {
		SettingsApi.Group group = PandoricalApi.settings().serverGroup(Main.MOD_ID, "Minicraft");
		on = group.toggle("debris", "Debris on the ground", true)
			.describe("Pebbles, twigs and now and then a boulder or a leafy branch, lying about the overworld as suits the place. Holds for land generated after the change; what already lies stays");
		amount = group.number("debrisAmount", "How much debris", 1, 40, 1, DEFAULT_AMOUNT)
			.describe("Roughly how many pieces to a chunk where things gather, under trees and along shores. The foot of a cliff can hold up to four times this, and open ground next to none")
			.shownWhen(on, true);

		ALL.forEach((block, registration) -> PandoricalApi.content().registerBlock(name(block), registration));
		// Every one has its own said, or its crumbs fly in the stand-in's brown.
		for (Block block : ALL.keySet()) PandoricalApi.blockTints().constant(UNCOLOURED, name(block));
		for (Block leaves : new Block[] {Blocks.OAK_LEAVES, Blocks.JUNGLE_LEAVES, Blocks.ACACIA_LEAVES, Blocks.DARK_OAK_LEAVES, Blocks.MANGROVE_LEAVES}) {
			PandoricalApi.blockTints().foliage(name(BRANCHES.get(leaves)));
		}
		tint(Blocks.SPRUCE_LEAVES, FoliageColor.FOLIAGE_EVERGREEN);
		tint(Blocks.BIRCH_LEAVES, FoliageColor.FOLIAGE_BIRCH);

		Registry.register(BuiltInRegistries.FEATURE_TYPE, id("debris"), DebrisFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
			ResourceKey.create(Registries.PLACED_FEATURE, id("debris")));

		// The overworld's own load comes before its first chunk generates.
		ServerLevelEvents.LOAD.register((server, level) -> {
			if (level.dimension() == Level.OVERWORLD) read(server);
		});
		ServerTickEvents.START_SERVER_TICK.register(Debris::read);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> perChunk = 0);
	}

	private static void read(MinecraftServer server) {
		perChunk = on.get(server) ? amount.get(server) : 0;
	}

	static int perChunk() {
		return perChunk;
	}

	private static void tint(Block leaves, int colour) {
		PandoricalApi.blockTints().constant(colour, name(BRANCHES.get(leaves)));
	}

	private static String name(Block block) {
		return BuiltInRegistries.BLOCK.getKey(block).toString();
	}

	private static Block small(String name, Function<BlockBehaviour.Properties, Block> factory, ResourceKey<BlockSoundSet> sound) {
		return block(name, factory, sound, properties -> properties.noCollision().instabreak(), 0F);
	}

	private static <T extends Solid> T solid(String name, Function<BlockBehaviour.Properties, T> factory, ResourceKey<BlockSoundSet> sound) {
		return block(name, factory, sound, properties -> properties.forceSolidOff().strength(SOLID_STRENGTH), SOLID_STRENGTH);
	}

	private static final float SOLID_STRENGTH = 0.5F;

	private static <T extends Block> T block(String name, Function<BlockBehaviour.Properties, T> factory, ResourceKey<BlockSoundSet> sound,
			UnaryOperator<BlockBehaviour.Properties> as, float strength) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		T block = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(as.apply(BlockBehaviour.Properties.of()
			.replaceable().noOcclusion().noLootTable().sound(sound).pushReaction(PushReaction.POPPED).setId(key))));
		// Leaf litter for the stand-in: built over, and nothing to the light. The real shapes follow it.
		ALL.put(block, new BlockRegistration().baseBlock("minecraft:leaf_litter").strength(strength).requiresCorrectTool(false));
		return block;
	}

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(Main.MOD_ID, path);
	}
}
