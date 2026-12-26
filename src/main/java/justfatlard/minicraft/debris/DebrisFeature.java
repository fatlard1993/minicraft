package justfatlard.minicraft.debris;

import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.longs.LongSet;
import justfatlard.minicraft.Main;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * One chunk's debris: spots tried, each left bare unless it is open natural ground and the
 * {@link Band} of it is one where things gather. Runs once a chunk, after everything else has grown,
 * and only ever sets blocks in that chunk.
 */
final class DebrisFeature implements Feature {
	static final MapCodec<DebrisFeature> CODEC = MapCodec.unit(DebrisFeature::new);
	/** Natural ground, by name: a path, farmland or a floor is not in it. */
	static final TagKey<Block> GROUND = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Main.MOD_ID, "debris_ground"));

	/** Of spots under a tree, per cent that get something of the tree's rather than of the rock's; fewer at the foot of a slope. */
	private static final int WOODY_UNDER_TREES = 75, WOODY_BY_ROCK = 35;
	/** Tries for each piece the amount asks for. Most come to nothing, but at a cliff's foot nearly all may leave something. */
	static final int GATHERS = 4;
	/** Blocks across a district: some are littered and some are clean, whatever their ground. */
	private static final double DISTRICT = 72;
	/** Small pieces tried for close round a large one, which broke or fell with it. */
	private static final int CRUMBS = 3, CRUMB_REACH = 2;
	/** Of small things off a tree where it is damp, per cent that are toadstools: at its trunk, and further out. */
	private static final int TOADSTOOLS_AT_TRUNK = 30, TOADSTOOLS = 3;
	/** Of small things on open sand or bare badlands, per cent that are old bones. */
	private static final int BONES = 25;
	/** The boulders low enough for a bank to have dropped: the flat one, and the pair. */
	private static final int[] LOW_BOULDERS = {0, 3};
	/** How far under the soil the local rock is looked for. */
	private static final int SOIL = 8;
	/** Bare ground left round a structure: more for what would be in the way of a door. */
	private static final int STRUCTURE_MARGIN = 1, LARGE_MARGIN = 3;
	/** A structure deeper than this under a spot is a mineshaft or the like, and no reason to leave it bare. */
	private static final int BURIED = 8;

	@Override
	public MapCodec<? extends Feature> codec() {
		return CODEC;
	}

	@Override
	public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
		int most = Debris.perChunk() * GATHERS;
		if (most == 0 || level.getLevel().dimension() != Level.OVERWORLD) return false;
		ChunkPos chunk = ChunkPos.containing(origin);
		List<BoundingBox> structures = structures(level, chunk);
		float district = district(level, chunk);
		int laid = 0;
		for (int i = 0; i < most && laid < most; i++) {
			BlockPos at = surface(level, chunk.getMinBlockX() + random.nextInt(16), chunk.getMinBlockZ() + random.nextInt(16));
			if (!open(level, at)) continue;
			Block leaves = overhead(level, at);
			Band band = Band.of(level, at, leaves != null);
			if (random.nextFloat() >= band.share * district) continue;
			boolean large = band.largeOneIn > 0 && random.nextInt(band.largeOneIn) == 0;
			boolean byRock = band == Band.WALL || band == Band.BANK || band == Band.SCREE;
			boolean woody = leaves != null && random.nextInt(100) < (byRock ? WOODY_BY_ROCK : WOODY_UNDER_TREES);
			if (!lay(level, at, structures, band, woody ? leaves : null, leaves != null, large, random)) continue;
			laid++;
			for (int crumb = 0; large && crumb < CRUMBS && laid < most; crumb++) {
				BlockPos by = surface(level, at.getX() + random.nextInt(2 * CRUMB_REACH + 1) - CRUMB_REACH, at.getZ() + random.nextInt(2 * CRUMB_REACH + 1) - CRUMB_REACH);
				if (!chunk.contains(by) || Math.abs(by.getY() - at.getY()) > 1 || !open(level, by)) continue;
				Block over = overhead(level, by);
				if (lay(level, by, structures, band, woody ? over : null, over != null, false, random)) laid++;
			}
		}
		return laid > 0;
	}

	/** How littered this part of the world is, from nearly clean to half as much again. */
	private static float district(WorldGenLevel level, ChunkPos chunk) {
		SimplexNoise noise = new SimplexNoise(RandomSource.create(level.getSeed() ^ 0x6465627269734CL));
		return Math.clamp(0.7F + 1.1F * noise.get(chunk.getMiddleBlockX() / DISTRICT, chunk.getMiddleBlockZ() / DISTRICT), 0.1F, 1.5F);
	}

	private static BlockPos surface(WorldGenLevel level, int x, int z) {
		return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
	}

	/** Natural ground with nothing on it but, at most, leaf litter. */
	private static boolean open(WorldGenLevel level, BlockPos at) {
		BlockState there = level.getBlockState(at);
		return (there.isAir() || there.is(Blocks.LEAF_LITTER)) && level.getBlockState(at.below()).is(GROUND);
	}

	/** @param leaves the tree it is to be off, or null for something of the rock */
	private static boolean lay(WorldGenLevel level, BlockPos at, List<BoundingBox> structures, Band band, @Nullable Block leaves,
			boolean shaded, boolean large, RandomSource random) {
		if (within(structures, at, large ? LARGE_MARGIN : STRUCTURE_MARGIN)) return false;
		// Leaf litter covers most of the ground under trees: only what falls from one lies in place of a patch of it.
		if (leaves == null && level.getBlockState(at).is(Blocks.LEAF_LITTER)) return false;
		boolean damp = level.getBiome(at).value().hasPrecipitation();
		BlockState debris = leaves != null ? fallen(leaves, band, damp, large, random) : broken(level, at, band, shaded && damp, large, random);
		if (debris == null || !debris.canSurvive(level, at)) return false;
		level.setBlock(at, debris, Block.UPDATE_CLIENTS);
		return true;
	}

	/** The lowest leaves over this spot. */
	private static @Nullable Block overhead(WorldGenLevel level, BlockPos at) {
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, at.getX(), at.getZ());
		BlockPos.MutableBlockPos up = at.mutable();
		while (up.getY() < top) {
			BlockState state = level.getBlockState(up.move(0, 1, 0));
			if (Wood.of(state) != null) return state.getBlock();
		}
		return null;
	}

	/** Something off the tree these leaves are, or grown under it. */
	private static BlockState fallen(Block leaves, Band band, boolean damp, boolean large, RandomSource random) {
		if (large) return Debris.BRANCHES.get(leaves).defaultBlockState();
		if (damp && random.nextInt(100) < (band == Band.TRUNK ? TOADSTOOLS_AT_TRUNK : TOADSTOOLS)) return Debris.TOADSTOOLS.defaultBlockState();
		return Debris.TWIGS.defaultBlockState().setValue(DebrisBlock.Twigs.WOOD, Wood.of(leaves.defaultBlockState()));
	}

	/** Something of the first rock under this spot, or old bones where the ground is dry and bare. */
	private static @Nullable BlockState broken(WorldGenLevel level, BlockPos at, Band band, boolean mossy, boolean large, RandomSource random) {
		Rock rock = rock(level, at);
		if (rock == null) return null;
		if (large) {
			int boulders = switch (band) {
				case WALL -> 75;
				case BANK -> 50;
				case OPEN -> 100;
				default -> 25;
			};
			if (random.nextInt(100) >= boulders) return Debris.RUBBLE.lying(random).setValue(DebrisBlock.Pebbles.ROCK, rock);
			// Tall ones only against a cliff, or alone in the open, where the ice or the ages left them.
			BlockState boulder = band == Band.WALL || band == Band.OPEN ? Debris.BOULDER.lying(random)
				: Debris.BOULDER.lying(LOW_BOULDERS[random.nextInt(LOW_BOULDERS.length)], random);
			return boulder.setValue(DebrisBlock.Pebbles.ROCK, rock).setValue(Solid.Boulder.MOSSY, mossy);
		}
		boolean arid = (rock == Rock.SANDSTONE || rock == Rock.RED_SANDSTONE) && !level.getBiome(at).value().hasPrecipitation();
		if (arid && (band == Band.OPEN || band == Band.BARE) && random.nextInt(100) < BONES) return Debris.BONES.defaultBlockState();
		return Debris.PEBBLES.defaultBlockState().setValue(DebrisBlock.Pebbles.ROCK, rock);
	}

	private static @Nullable Rock rock(WorldGenLevel level, BlockPos at) {
		BlockPos.MutableBlockPos down = at.mutable();
		for (int i = 0; i < SOIL; i++) {
			Rock rock = Rock.of(level.getBlockState(down.move(0, -1, 0)));
			if (rock != null) return rock;
		}
		return null;
	}

	private static boolean within(List<BoundingBox> structures, BlockPos at, int margin) {
		for (BoundingBox box : structures) {
			// By column: a village's streets follow the ground up and down past their own boxes.
			if (at.getX() >= box.minX() - margin && at.getX() <= box.maxX() + margin
				&& at.getZ() >= box.minZ() - margin && at.getZ() <= box.maxZ() + margin
				&& box.maxY() >= at.getY() - BURIED) return true;
		}
		return false;
	}

	/**
	 * The pieces of every structure reaching into this chunk. Read from the chunk's own references:
	 * StructureManager would load the chunk each structure starts in, which can lie outside what a
	 * generating chunk may ask for, and that wait never ends. A start out of reach is passed over.
	 */
	private static List<BoundingBox> structures(WorldGenLevel level, ChunkPos chunk) {
		List<BoundingBox> boxes = new ArrayList<>();
		ChunkAccess here = level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_REFERENCES, false);
		if (here == null) return boxes;
		for (Map.Entry<Structure, LongSet> reference : here.getAllReferences().entrySet()) {
			for (long packed : reference.getValue()) {
				int x = ChunkPos.getX(packed), z = ChunkPos.getZ(packed);
				if (!level.hasChunk(x, z)) continue;
				ChunkAccess from = level.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS, false);
				StructureStart start = from == null ? null : from.getStartForStructure(reference.getKey());
				if (start == null) continue;
				for (StructurePiece piece : start.getPieces()) boxes.add(piece.getBoundingBox());
			}
		}
		return boxes;
	}
}
