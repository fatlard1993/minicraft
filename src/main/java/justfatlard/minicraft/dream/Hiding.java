package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Miniatures left about the dream as it is first dreamt. Every loot chest or barrel a structure
 * brings is a miniature ({@link Dreaming#prizeChance} of them) or gone, and one chunk in
 * {@link Dreaming#rarity} gets a miniature stood loose on its land. Other loot containers, a
 * temple's trap dispensers among them, are left as they are.
 *
 * <p>Decided as a chunk generates and placed once it next stands loaded, the tick after: a block
 * entity set down mid-generation would be saved before it was ever drawn. What is decided but not
 * yet placed is kept with the dream's save, so a chunk unloaded at once, or a server stopped in
 * between, still gets it when the chunk next loads.
 */
final class Hiding extends SavedData {
	private static final int TRIES = 10;

	/** What one chunk still owes: its loot chests to make prizes of, and whether a loose miniature goes on it. */
	record Owed(long chunk, List<Long> chests, boolean loose) {
		static final Codec<Owed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.LONG.fieldOf("chunk").forGetter(Owed::chunk),
			Codec.LONG.listOf().fieldOf("chests").forGetter(Owed::chests),
			Codec.BOOL.fieldOf("loose").forGetter(Owed::loose)
		).apply(instance, Owed::new));
	}

	private static final Codec<Hiding> CODEC = Owed.CODEC.listOf().xmap(Hiding::new, Hiding::stored);
	private static final SavedDataType<Hiding> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream_hiding"), Hiding::new, CODEC, DataFixTypes.LEVEL);

	/** Chunks loaded since the last tick that may owe something. */
	private static final ArrayDeque<Long> ready = new ArrayDeque<>();

	private final Map<Long, Owed> owed = new HashMap<>();

	private Hiding() {}

	private Hiding(List<Owed> stored) {
		for (Owed entry : stored) owed.put(entry.chunk(), entry);
	}

	private List<Owed> stored() {
		return List.copyOf(owed.values());
	}

	static void register() {
		ServerChunkEvents.CHUNK_GENERATE.register((level, chunk) -> {
			if (!Dreaming.isDream(level)) return;
			List<Long> chests = new ArrayList<>();
			for (var entry : chunk.getBlockEntities().entrySet()) {
				if (isLootChest(entry.getValue())) chests.add(entry.getKey().asLong());
			}
			long key = chunk.getPos().pack();
			Random random = new Random(level.getSeed() ^ key * 0x9E3779B97F4A7C15L);
			boolean loose = random.nextInt(Dreaming.rarity(level.getServer())) == 0;
			if (chests.isEmpty() && !loose) return;
			Hiding hiding = of(level);
			hiding.owed.put(key, new Owed(key, chests, loose));
			hiding.setDirty();
			ready.add(key);
		});
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			if (!Dreaming.isDream(level)) return;
			Hiding hiding = of(level);
			Settled.completedBy(chunk.getPos(), key -> {
				if (hiding.owed.containsKey(key)) ready.add(key);
			});
		});
		ServerTickEvents.END_SERVER_TICK.register(Hiding::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ready.clear());
	}

	private static Hiding of(ServerLevel dream) {
		return dream.getDataStorage().computeIfAbsent(TYPE);
	}

	private static boolean isLootChest(BlockEntity entity) {
		return (entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
			&& ((RandomizableContainer) entity).getLootTable() != null;
	}

	private static void tick(MinecraftServer server) {
		if (ready.isEmpty()) return;
		ServerLevel dream = server.getLevel(Dreaming.DIMENSION);
		if (dream == null) {
			ready.clear();
			return;
		}
		Hiding hiding = of(dream);
		for (int i = ready.size(); i > 0; i--) {
			long key = ready.poll();
			Owed entry = hiding.owed.get(key);
			ChunkPos chunk = ChunkPos.unpack(key);
			// Still owed, and seen to when it or a chunk around it next loads.
			if (entry == null || !Settled.around(dream, chunk)) continue;
			hiding.owed.remove(key);
			hiding.setDirty();
			for (long chest : entry.chests()) prize(dream, BlockPos.of(chest));
			if (entry.loose()) hide(dream, chunk);
		}
	}

	/** A loot chest made a miniature, or simply gone; the other half of a double chest goes either way. */
	private static void prize(ServerLevel dream, BlockPos at) {
		BlockState state = dream.getBlockState(at);
		if (!isLootChest(dream.getBlockEntity(at))) return;
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = at.relative(ChestBlock.getConnectedDirection(state));
			if (dream.getBlockState(other).getBlock() instanceof ChestBlock) {
				if (dream.getBlockEntity(other) instanceof RandomizableContainer half) half.setLootTable(null);
				dream.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		if (dream.getBlockEntity(at) instanceof RandomizableContainer loot) loot.setLootTable(null);
		Random random = new Random(dream.getSeed() ^ at.asLong());
		if (random.nextInt(100) < Dreaming.prizeChance(dream.getServer())) MiniatureBlock.stand(dream, at, Reveries.dream(random, dream.getServer()));
		else dream.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	private static void hide(ServerLevel dream, ChunkPos chunk) {
		Random random = new Random(dream.getSeed() ^ chunk.pack());
		for (int i = 0; i < TRIES; i++) {
			int x = chunk.getMinBlockX() + 1 + random.nextInt(14), z = chunk.getMinBlockZ() + 1 + random.nextInt(14);
			int y = dream.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (y <= dream.getMinY() + 1 || y >= dream.getMaxY()) continue;
			BlockPos ground = new BlockPos(x, y - 1, z), at = ground.above();
			if (!dream.getFluidState(ground).isEmpty() || !dream.getBlockState(ground).isFaceSturdy(dream, ground, Direction.UP)) continue;
			if (!dream.getBlockState(at).canBeReplaced()) continue;
			MiniatureBlock.stand(dream, at, Reveries.dream(random, dream.getServer()));
			return;
		}
	}
}
