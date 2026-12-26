package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Main;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The few islands every dreamer lands on, the same ones night after night, so the dream fills in
 * around them and one dreamer's trail is there for the next.
 *
 * <p>Each lies on a ring round the dream's centre, turned by the world seed. Its ground is searched
 * a few chunks at a time, outward from where it should be, and remembered once found: searching
 * generates chunks on the server thread, so a night pays for at most {@link #PROBES} of them (more
 * once, for the first landing), and a night with no landing found is a night without a dream.
 */
final class Landings extends SavedData {
	static final int COUNT = 6;
	/** Blocks from the centre to each landing. */
	private static final int RING = 600;
	/** Chunks either way of a landing's spot its ground is searched for. */
	private static final int REACH = 4;
	/** New chunks a night may generate looking for ground. */
	private static final int PROBES = 4;
	/** As many for the very first landing, once, so the first dreamer on a server is not kept waiting nights for it. */
	private static final int FIRST_PROBES = 160;

	record Landing(Optional<BlockPos> ground, int searched) {
		static final Codec<Landing> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			BlockPos.CODEC.optionalFieldOf("ground").forGetter(Landing::ground),
			Codec.INT.fieldOf("searched").forGetter(Landing::searched)
		).apply(instance, Landing::new));
	}

	private static final Codec<Landings> CODEC = Landing.CODEC.listOf().xmap(Landings::new, landings -> landings.landings);
	private static final SavedDataType<Landings> TYPE = new SavedDataType<>(
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream_landings"), Landings::new, CODEC, DataFixTypes.LEVEL);

	/** Chunk offsets from a landing's spot, nearest first. */
	private static final List<int[]> SPIRAL = new ArrayList<>();

	static {
		for (int dx = -REACH; dx <= REACH; dx++) for (int dz = -REACH; dz <= REACH; dz++) SPIRAL.add(new int[] {dx, dz});
		SPIRAL.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1], b[0] * b[0] + b[1] * b[1]));
	}

	private final List<Landing> landings;

	private Landings() {
		this(List.of());
	}

	private Landings(List<Landing> stored) {
		landings = new ArrayList<>(stored);
		while (landings.size() < COUNT) landings.add(new Landing(Optional.empty(), 0));
	}

	/** Where a dreamer lands tonight, or null if no landing's ground has been found yet. */
	static BlockPos arrival(ServerLevel dream) {
		Landings data = dream.getDataStorage().computeIfAbsent(TYPE);
		int first = ThreadLocalRandom.current().nextInt(COUNT);
		boolean anyFound = data.landings.stream().anyMatch(landing -> landing.ground().isPresent());
		BlockPos ground = null;
		if (anyFound) {
			// Tonight's landing, searched further if need be; failing that, any landing already found.
			ground = data.search(dream, first, PROBES);
			for (int i = 0; ground == null && i < COUNT; i++) ground = data.landings.get(i).ground().orElse(null);
		} else {
			// None found yet: the first search goes round every landing until one is, so one patch of
			// open sky where a landing should be does not keep the very first dreamer waiting.
			int budget = FIRST_PROBES;
			for (int i = 0; ground == null && i < COUNT && budget > 0; i++) {
				int index = (first + i) % COUNT, before = data.landings.get(index).searched();
				ground = data.search(dream, index, budget);
				budget -= data.landings.get(index).searched() - before;
			}
		}
		return ground == null ? null : standNear(dream, ground);
	}

	private BlockPos search(ServerLevel dream, int index, int probes) {
		Landing landing = landings.get(index);
		if (landing.ground().isPresent()) return landing.ground().get();
		BlockPos spot = spot(dream.getSeed(), index);
		int searched = landing.searched();
		for (int probe = 0; probe < probes && searched < SPIRAL.size(); probe++, searched++) {
			int[] offset = SPIRAL.get(searched);
			BlockPos found = groundIn(dream, (spot.getX() >> 4) + offset[0], (spot.getZ() >> 4) + offset[1]);
			if (found != null) {
				landings.set(index, new Landing(Optional.of(found), searched + 1));
				setDirty();
				return found;
			}
		}
		landings.set(index, new Landing(Optional.empty(), searched));
		setDirty();
		return null;
	}

	private static BlockPos spot(long seed, int index) {
		double turn = new Random(seed).nextDouble() * Math.PI * 2;
		double angle = turn + index * Math.PI * 2 / COUNT;
		return BlockPos.containing(Math.cos(angle) * RING, 0, Math.sin(angle) * RING);
	}

	/** Somewhere in this chunk two blocks of air stand on a sturdy, dry floor, or null. */
	private static BlockPos groundIn(ServerLevel dream, int chunkX, int chunkZ) {
		dream.getChunk(chunkX, chunkZ);
		for (int i = 0; i < 9; i++) {
			BlockPos found = standing(dream, (chunkX << 4) + 3 + (i % 3) * 5, (chunkZ << 4) + 3 + (i / 3) * 5);
			if (found != null) return found;
		}
		return null;
	}

	private static BlockPos standing(ServerLevel dream, int x, int z) {
		int y = dream.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (y <= dream.getMinY() + 1 || y >= dream.getMaxY() - 2) return null;
		BlockPos floor = new BlockPos(x, y - 1, z), at = floor.above();
		if (!dream.getFluidState(floor).isEmpty() || !dream.getBlockState(floor).isFaceSturdy(dream, floor, Direction.UP)) return null;
		if (!dream.getBlockState(at).canBeReplaced() || !dream.getBlockState(at.above()).canBeReplaced()) return null;
		return at;
	}

	/** A few blocks from the landing's own spot, where there is room, so dreamers arriving together do not stand in each other. */
	private static BlockPos standNear(ServerLevel dream, BlockPos ground) {
		dream.getChunk(ground.getX() >> 4, ground.getZ() >> 4);
		ThreadLocalRandom random = ThreadLocalRandom.current();
		for (int i = 0; i < 8; i++) {
			int x = ground.getX() + random.nextInt(-4, 5), z = ground.getZ() + random.nextInt(-4, 5);
			if ((x >> 4) != (ground.getX() >> 4) || (z >> 4) != (ground.getZ() >> 4)) continue;
			BlockPos found = standing(dream, x, z);
			if (found != null) return found;
		}
		return stillThere(dream, ground);
	}

	/** Dreamers dig, so a landing's ground may be gone: the nearest left in its chunk, or a sod laid back where it was. */
	static BlockPos stillThere(ServerLevel dream, BlockPos ground) {
		BlockPos nearest = null;
		int chunkX = ground.getX() >> 4 << 4, chunkZ = ground.getZ() >> 4 << 4;
		for (int x = chunkX; x < chunkX + 16; x++) for (int z = chunkZ; z < chunkZ + 16; z++) {
			BlockPos found = standing(dream, x, z);
			if (found != null && (nearest == null || found.distSqr(ground) < nearest.distSqr(ground))) nearest = found;
		}
		if (nearest != null) return nearest;
		dream.setBlock(ground.below(), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
		dream.setBlock(ground, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		dream.setBlock(ground.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		return ground;
	}
}
