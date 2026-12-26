package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.Workshop;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Miniatures found in the world's own structures, standing on a floor somewhere inside them: a
 * village house's furniture, a temple's hoard, an ancient city's bones. What stands where follows
 * {@link Haunt}: mostly something that fits the place, sometimes anything, now and then something
 * stranger. In a village a loot chest is sometimes a miniature instead.
 *
 * <p>Each structure piece is rolled once (seeded by the world and the piece), and the spot chosen
 * inside it is acted on by whichever chunk holds it, as that chunk generates. Placed the next time
 * that chunk stands loaded, and kept in the level's save meanwhile, as the dream's are ({@link Hiding}).
 * Never in the dream, which hides its own, or the workshop.
 */
final class Findings extends SavedData {
	/** Floor spots tried inside a piece before giving it up. */
	private static final int TRIES = 8;

	/**
	 * A miniature owed at a spot: what fits there ({@link Haunt#find}'s key), or a structure's own
	 * model of itself and its name.
	 */
	record Owed(long pos, String haunt, Optional<Miniature> model, Optional<String> name) {
		static final Codec<Owed> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.LONG.fieldOf("pos").forGetter(Owed::pos),
			Codec.STRING.fieldOf("haunt").forGetter(Owed::haunt),
			Miniature.CODEC.optionalFieldOf("model").forGetter(Owed::model),
			Codec.STRING.optionalFieldOf("name").forGetter(Owed::name)
		).apply(instance, Owed::new));

		Owed(long pos, String haunt) {
			this(pos, haunt, Optional.empty(), Optional.empty());
		}
	}

	/**
	 * What one chunk still owes: miniatures to stand somewhere about a spot, village chests to make
	 * miniatures of, and miniatures another mod asked for at exact spots ({@link DreamMiniatures#standAt}).
	 */
	record Chunk(long chunk, List<Owed> standing, List<Owed> chests, List<Owed> placed) {
		static final Codec<Chunk> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.LONG.fieldOf("chunk").forGetter(Chunk::chunk),
			Owed.CODEC.listOf().fieldOf("standing").forGetter(Chunk::standing),
			Owed.CODEC.listOf().fieldOf("chests").forGetter(Chunk::chests),
			Owed.CODEC.listOf().optionalFieldOf("placed", List.of()).forGetter(Chunk::placed)
		).apply(instance, Chunk::new));
	}

	/** Asked for from structure generation, off the server thread: taken in on the next tick. */
	private record Asked(ResourceKey<Level> level, Owed owed) {}

	private static final ConcurrentLinkedQueue<Asked> asked = new ConcurrentLinkedQueue<>();

	private static final Codec<Findings> CODEC = Chunk.CODEC.listOf().xmap(Findings::new, Findings::stored);
	private static final SavedDataType<Findings> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "structure_miniatures"), Findings::new, CODEC, DataFixTypes.LEVEL);

	/** Levels and chunks loaded since the last tick that may owe something. */
	private static final ArrayDeque<Map.Entry<ServerLevel, Long>> ready = new ArrayDeque<>();

	private final Map<Long, Chunk> owed = new HashMap<>();

	private Findings() {}

	private Findings(List<Chunk> stored) {
		for (Chunk entry : stored) owed.put(entry.chunk(), entry);
	}

	private List<Chunk> stored() {
		return List.copyOf(owed.values());
	}

	static void register() {
		ServerChunkEvents.CHUNK_GENERATE.register(Findings::generated);
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
			Findings findings = of(level);
			Settled.completedBy(chunk.getPos(), key -> {
				if (findings.owed.containsKey(key)) ready.add(Map.entry(level, key));
			});
		});
		ServerTickEvents.END_SERVER_TICK.register(Findings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ready.clear();
			asked.clear();
		});
	}

	private static Findings of(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(TYPE);
	}

	private static boolean findsThings(ServerLevel level) {
		return !Dreaming.isDream(level) && !Workshop.isWorkshop(level);
	}

	private static void generated(ServerLevel level, LevelChunk chunk) {
		if (!findsThings(level)) return;
		ChunkPos here = chunk.getPos();
		MinecraftServer server = level.getServer();
		int chance = Dreaming.structureMiniatures(server) ? Dreaming.structureMiniatureChance(server) : 0;
		int chestChance = Dreaming.villageChestMiniatures(server) ? Dreaming.villageChestMiniatureChance(server) : 0;
		if (chance == 0 && chestChance == 0) return;
		List<Owed> standing = new ArrayList<>(), chests = new ArrayList<>();
		for (StructureStart start : level.structureManager().startsForStructure(here.x(), here.z(), structure -> true)) {
			Identifier id = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure());
			if (id == null) continue;
			Haunt haunt = Haunt.of(id);
			for (StructurePiece piece : start.getPieces()) {
				BoundingBox box = piece.getBoundingBox();
				Random random = new Random(level.getSeed() ^ BlockPos.asLong(box.minX(), box.minY(), box.minZ()) * 0x9E3779B97F4A7C15L);
				if (random.nextInt(100) >= chance) continue;
				// The spot is the piece's own, so only the chunk holding it acts, and only once.
				int x = box.minX() + random.nextInt(box.getXSpan()), z = box.minZ() + random.nextInt(box.getZSpan());
				if ((x >> 4) == here.x() && (z >> 4) == here.z()) standing.add(new Owed(BlockPos.asLong(x, box.minY(), z), haunt.key(id)));
			}
			if (haunt == Haunt.VILLAGE && chestChance > 0) {
				for (var entry : chunk.getBlockEntities().entrySet()) {
					if (!(entry.getValue() instanceof ChestBlockEntity loot) || loot.getLootTable() == null) continue;
					if (!start.getBoundingBox().isInside(entry.getKey())) continue;
					if (new Random(level.getSeed() ^ entry.getKey().asLong()).nextInt(100) < chestChance) chests.add(new Owed(entry.getKey().asLong(), haunt.key(id)));
				}
			}
		}
		if (standing.isEmpty() && chests.isEmpty()) return;
		of(level).add(here.pack(), new Chunk(here.pack(), standing, chests, List.of()));
		ready.add(Map.entry(level, here.pack()));
	}

	/** A miniature another mod asked for at an exact spot; any thread. */
	static void owe(ServerLevel level, BlockPos pos, Owed owed) {
		asked.add(new Asked(level.dimension(), owed));
	}

	private void add(long chunk, Chunk more) {
		Chunk had = owed.get(chunk);
		owed.put(chunk, had == null ? more : new Chunk(chunk, join(had.standing(), more.standing()),
			join(had.chests(), more.chests()), join(had.placed(), more.placed())));
		setDirty();
	}

	private static List<Owed> join(List<Owed> a, List<Owed> b) {
		if (a.isEmpty()) return b;
		if (b.isEmpty()) return a;
		List<Owed> both = new ArrayList<>(a);
		both.addAll(b);
		return both;
	}

	private static void tick(MinecraftServer server) {
		for (Asked next; (next = asked.poll()) != null; ) {
			ServerLevel level = server.getLevel(next.level());
			if (level == null) continue;
			ChunkPos chunk = ChunkPos.containing(BlockPos.of(next.owed().pos()));
			of(level).add(chunk.pack(), new Chunk(chunk.pack(), List.of(), List.of(), List.of(next.owed())));
			if (Settled.around(level, chunk)) ready.add(Map.entry(level, chunk.pack()));
		}
		for (int i = ready.size(); i > 0; i--) {
			Map.Entry<ServerLevel, Long> next = ready.poll();
			ServerLevel level = next.getKey();
			Findings findings = of(level);
			Chunk entry = findings.owed.get(next.getValue());
			ChunkPos chunk = ChunkPos.unpack(next.getValue());
			if (entry == null || !Settled.around(level, chunk)) continue;
			findings.owed.remove(next.getValue());
			findings.setDirty();
			for (Owed owed : entry.standing()) stand(level, BlockPos.of(owed.pos()), owed.haunt());
			for (Owed owed : entry.chests()) chest(level, BlockPos.of(owed.pos()), owed.haunt());
			for (Owed owed : entry.placed()) placed(level, owed);
		}
	}

	/**
	 * A floor inside the piece near its chosen spot, from the top down so an upper storey is as likely
	 * as the ground. In a place with rooms, a covered floor first: from the top down the first floor
	 * found is otherwise a roof.
	 */
	private static void stand(ServerLevel level, BlockPos spot, String haunt) {
		boolean indoors = Haunt.indoors(haunt);
		if (indoors && stand(level, spot, haunt, true)) return;
		stand(level, spot, haunt, false);
	}

	private static boolean stand(ServerLevel level, BlockPos spot, String haunt, boolean covered) {
		Random random = new Random(level.getSeed() ^ spot.asLong());
		for (int i = 0; i < TRIES; i++) {
			int x = spot.getX() + (i == 0 ? 0 : random.nextInt(7) - 3), z = spot.getZ() + (i == 0 ? 0 : random.nextInt(7) - 3);
			if ((x >> 4) != (spot.getX() >> 4) || (z >> 4) != (spot.getZ() >> 4)) continue;
			for (int y = Math.min(level.getMaxY() - 2, spot.getY() + 24); y > Math.max(level.getMinY(), spot.getY() - 2); y--) {
				BlockPos floor = new BlockPos(x, y - 1, z), at = floor.above();
				if (!level.getBlockState(at).canBeReplaced() || !level.getFluidState(at).isEmpty()) continue;
				if (!level.getBlockState(at.above()).canBeReplaced()) continue;
				if (!level.getFluidState(floor).isEmpty() || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
				if (covered && level.canSeeSky(at)) continue;
				MiniatureBlock.stand(level, at, Haunt.find(haunt, random, level.getServer()));
				return true;
			}
		}
		return false;
	}

	/** At exactly the spot asked for, if nothing has filled it since. */
	private static void placed(ServerLevel level, Owed owed) {
		BlockPos at = BlockPos.of(owed.pos());
		if (!level.getBlockState(at).canBeReplaced()) return;
		Random random = new Random(level.getSeed() ^ at.asLong());
		ItemStack stack;
		if (owed.model().isPresent()) {
			stack = Looks.plain(owed.model().get()).toItem();
			stack.set(DataComponents.CUSTOM_NAME, Component.literal("The " + Reveries.mood(random) + " " + owed.name().orElse("Model")));
		} else {
			stack = Haunt.find(owed.haunt(), random, level.getServer());
		}
		MiniatureBlock.stand(level, at, stack);
	}

	/** A village loot chest made a miniature; the other half of a double chest goes too. */
	private static void chest(ServerLevel level, BlockPos at, String haunt) {
		BlockState state = level.getBlockState(at);
		if (!(level.getBlockEntity(at) instanceof ChestBlockEntity loot) || loot.getLootTable() == null) return;
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			BlockPos other = at.relative(ChestBlock.getConnectedDirection(state));
			if (level.getBlockEntity(other) instanceof RandomizableContainer half) half.setLootTable(null);
			if (level.getBlockState(other).getBlock() instanceof ChestBlock) level.setBlock(other, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		loot.setLootTable(null);
		MiniatureBlock.stand(level, at, Haunt.find(haunt, new Random(level.getSeed() ^ at.asLong()), level.getServer()));
	}
}
