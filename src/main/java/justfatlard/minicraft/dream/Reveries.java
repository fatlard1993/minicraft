package justfatlard.minicraft.dream;

import justfatlard.minicraft.Looks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Miniatures made for the dream, each from a random draw of materials, with a dream's kind of
 * name; ordinary miniatures once found. Now and then one of the game's own structure pieces
 * ({@link Templates}) instead.
 *
 * <p>Every piece is designed eight cells across ({@link Cells}) and cut at random 8 to 16 to a
 * side, centred on the floor of its block, unless its kind fixes the cut.
 */
public final class Reveries {
	private Reveries() {}

	/** The cells every piece is designed in. */
	static final int DESIGN = 8;
	private static final int[] CUTS = {8, 8, 10, 12, 16};
	private static final int ANY_CUT = 0;

	/** Copper as it comes, and as it greens: the game keeps copper's ages as a collection. */
	static final Block COPPER = Blocks.COPPER_BLOCK.asList().getFirst(), VERDIGRIS = Blocks.COPPER_BLOCK.asList().get(3);

	static final Block[] WALLS = {Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.CHERRY_PLANKS,
		Blocks.STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.BRICKS, Blocks.MUD_BRICKS, Blocks.CALCITE, Blocks.TERRACOTTA};
	static final Block[] ROOFS = {Blocks.DARK_OAK_PLANKS, Blocks.DEEPSLATE_TILES, Blocks.MOSS_BLOCK, Blocks.PURPUR_BLOCK,
		Blocks.SPRUCE_PLANKS, Blocks.PRISMARINE, Blocks.NETHER_BRICKS};
	static final Block[] FLOORS = {Blocks.COBBLESTONE, Blocks.POLISHED_ANDESITE, Blocks.OAK_PLANKS, Blocks.SMOOTH_STONE};
	static final Block[] LOGS = {Blocks.OAK_LOG, Blocks.BIRCH_LOG, Blocks.CHERRY_LOG, Blocks.SPRUCE_LOG, Blocks.DARK_OAK_LOG};
	static final Block[] LEAVES = {Blocks.OAK_LEAVES, Blocks.BIRCH_LEAVES, Blocks.CHERRY_LEAVES, Blocks.AZALEA_LEAVES,
		Blocks.FLOWERING_AZALEA_LEAVES, Blocks.SPRUCE_LEAVES};
	static final Block[] FLOWERS = {Blocks.POPPY, Blocks.DANDELION, Blocks.CORNFLOWER, Blocks.ALLIUM, Blocks.OXEYE_DAISY};
	static final Block[] WOODS = {Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS, Blocks.DARK_OAK_PLANKS,
		Blocks.CHERRY_PLANKS, Blocks.MANGROVE_PLANKS, Blocks.BAMBOO_PLANKS};
	static final Block[] POSTS = {Blocks.OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.BIRCH_FENCE, Blocks.DARK_OAK_FENCE,
		Blocks.CHERRY_FENCE, Blocks.MANGROVE_FENCE, Blocks.BAMBOO_FENCE};
	static final Block[] LIGHTS = {Blocks.LANTERN, Blocks.SOUL_LANTERN, Blocks.GLOWSTONE, Blocks.SEA_LANTERN};

	private static final String[] MOODS = {"Drowsy", "Hushed", "Moonlit", "Forgotten", "Half-remembered", "Wandering",
		"Lantern-lit", "Sleepy", "Distant", "Quiet", "Velvet", "Drifting"};

	/** Makes one design into the cells, from the draw. */
	interface Shaper {
		void shape(Cells cells, Random random);
	}

	/** A design and its name. */
	record Piece(String name, Shaper shaper) {}

	enum Kind {
		COTTAGE(Reveries::cottage, "Cottage", "Cabin", "Hut"),
		TOWER(Reveries::tower, "Tower", "Spire", "Lookout"),
		TREE((cells, random) -> tree(cells, random, 3, 3, 0), "Tree", "Grove", "Bough"),
		MUSHROOM(Reveries::mushroom, "Toadstool", "Mushroom House"),
		ISLET(Reveries::islet, "Islet", "Isle", "Garden"),
		ARCH(Reveries::arch, "Arch", "Gate", "Ruin"),
		STATUE(Reveries::statue, "Statue", "Figure", "Idol"),
		CANVAS(Reveries::canvas, "Canvas", "Landscape", "View"),
		HOARD(Hoards::build, "Hoard", "Treasure", "Spoils", "Fortune"),
		// Always a whole block's cut, so a head set on top sits on the block's top.
		PEDESTAL(DESIGN, Pedestals::build, "Pedestal", "Plinth", "Display Stand"),
		FURNITURE(Furnishings.FURNITURE),
		DISHES(Furnishings.DISHES),
		GLOW(Glows.PIECES),
		THINGAMABOB(Thingamabobs.PIECES),
		JOURNEY(Journeys.PIECES),
		PLACE(Places.PIECES),
		BONES(Bones.PIECES),
		CREATURE(Creatures.PIECES),
		DREAMLIKE(Dreamlike.PIECES);

		final Piece[] pieces;
		/** Other words for a kind of one design, one drawn for each; null where each piece has its own name. */
		final String[] synonyms;
		final int cut;

		Kind(Shaper shaper, String... synonyms) {
			this(ANY_CUT, shaper, synonyms);
		}

		Kind(int cut, Shaper shaper, String... synonyms) {
			this.pieces = new Piece[] {new Piece(synonyms[0], shaper)};
			this.synonyms = synonyms;
			this.cut = cut;
		}

		Kind(Piece... pieces) {
			this.pieces = pieces;
			this.synonyms = null;
			this.cut = ANY_CUT;
		}
	}

	private record Design(Kind kind, Piece piece) {}

	/** Every design once, so each is as likely as any other and a kind of many pieces turns up more than a kind of one. */
	private static final List<Design> DESIGNS = Arrays.stream(Kind.values())
		.flatMap(kind -> Arrays.stream(kind.pieces).map(piece -> new Design(kind, piece))).toList();

	/** Share of pieces, in per cent, drawn from the game's own structure templates where one fits. */
	private static final int TEMPLATE_PERCENT = 40;

	/** Every name a made piece can be given, after its mood. */
	public static List<String> names() {
		List<String> names = new ArrayList<>();
		for (Kind kind : Kind.values()) {
			if (kind.synonyms != null) names.addAll(List.of(kind.synonyms));
			else for (Piece piece : kind.pieces) names.add(piece.name());
		}
		return names;
	}

	/** A new one for the dream: now and then one of the game's own structure pieces, otherwise one made here. */
	public static ItemStack dream(Random seeded, MinecraftServer server) {
		Random random = stirred(seeded);
		if (random.nextInt(100) < TEMPLATE_PERCENT) {
			ItemStack piece = Templates.dream(server, random);
			if (piece != null) return piece;
		}
		return make(random);
	}

	/** A new one made here, different for every draw of {@code seeded}. */
	public static ItemStack made(Random seeded) {
		return make(stirred(seeded));
	}

	/** A new one made here, of one of {@code kinds}. */
	static ItemStack made(Random seeded, java.util.Set<Kind> kinds) {
		Random random = stirred(seeded);
		List<Design> fitting = DESIGNS.stream().filter(design -> kinds.contains(design.kind())).toList();
		return fitting.isEmpty() ? make(random) : finish(fitting.get(random.nextInt(fitting.size())), random);
	}

	static String mood(Random random) {
		return pick(random, MOODS);
	}

	static int cut(Random random) {
		return CUTS[random.nextInt(CUTS.length)];
	}

	private static ItemStack make(Random random) {
		// Other mods' makers share the draw, each counted as its weight in designs.
		List<DreamMiniatures.Registered> others = DreamMiniatures.registered();
		int total = DESIGNS.size();
		for (DreamMiniatures.Registered other : others) total += other.weight();
		int drawn = random.nextInt(total);
		if (drawn >= DESIGNS.size()) {
			drawn -= DESIGNS.size();
			for (DreamMiniatures.Registered other : others) {
				if ((drawn -= other.weight()) >= 0) continue;
				DreamMiniatures.Made made = DreamMiniatures.make(other, random);
				if (made == null) break;
				ItemStack stack = Looks.plain(made.miniature()).toItem();
				stack.set(DataComponents.CUSTOM_NAME, Component.literal("The " + mood(random) + " " + made.name()));
				if (!made.notes().isEmpty()) stack.set(DataComponents.LORE, new ItemLore(made.notes()));
				return stack;
			}
			drawn = random.nextInt(DESIGNS.size());
		}
		return finish(DESIGNS.get(drawn), random);
	}

	private static ItemStack finish(Design design, Random random) {
		Kind kind = design.kind();
		Cells cells = new Cells(kind.cut != ANY_CUT ? kind.cut : cut(random));
		design.piece().shaper().shape(cells, random);
		ItemStack stack = Looks.plain(cells.miniature()).toItem();
		String noun = kind.synonyms != null ? pick(random, kind.synonyms) : design.piece().name();
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("The " + mood(random) + " " + noun));
		if (kind == Kind.PEDESTAL) {
			stack.set(DataComponents.LORE, new ItemLore(List.of(
				Component.translatableWithFallback("minicraft-justfatlard.dream.pedestal", "Set a head on top").withStyle(ChatFormatting.GRAY))));
		}
		return stack;
	}

	/**
	 * Neighbouring seeds (one chunk's and the next's) give java.util.Random nearly the same first
	 * draws: stirred first, or a whole region dreams the same kind of piece.
	 */
	private static Random stirred(Random seeded) {
		long z = seeded.nextLong();
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return new Random(z ^ (z >>> 31));
	}

	private static void cottage(Cells cells, Random random) {
		BlockState wall = state(random, WALLS), roof = state(random, ROOFS), floor = state(random, FLOORS);
		for (int z = 1; z <= 6; z++) for (int x = 1; x <= 6; x++) cells.set(x, 0, z, floor);
		for (int y = 1; y <= 3; y++) {
			for (int i = 1; i <= 6; i++) {
				cells.set(i, y, 1, wall);
				cells.set(i, y, 6, wall);
				cells.set(1, y, i, wall);
				cells.set(6, y, i, wall);
			}
		}
		cells.clear(3, 1, 6);
		cells.clear(3, 2, 6);
		cells.set(4, 2, 1, Blocks.GLASS.defaultBlockState());
		cells.set(1, 2, 3, Blocks.GLASS.defaultBlockState());
		cells.set(6, 2, 4, Blocks.GLASS.defaultBlockState());
		for (int k = 0; k <= 3; k++) {
			for (int z = k; z <= 7 - k; z++) for (int x = k; x <= 7 - k; x++) cells.set(x, 4 + k, z, roof);
		}
		cells.set(3, 3, 3, state(random, LIGHTS));
	}

	private static void tower(Cells cells, Random random) {
		BlockState wall = state(random, WALLS), floor = state(random, FLOORS);
		double centre = 3.5;
		for (int z = 0; z < DESIGN; z++) {
			for (int x = 0; x < DESIGN; x++) {
				double r = Math.hypot(x - centre, z - centre);
				if (r <= 3.0) cells.set(x, 0, z, floor);
				if (r < 2.3 || r > 3.2) continue;
				for (int y = 1; y <= 5; y++) cells.set(x, y, z, random.nextInt(9) == 0 && y >= 2 ? Blocks.GLASS.defaultBlockState() : wall);
				if ((x + z) % 2 == 0) cells.set(x, 6, z, wall);
			}
		}
		cells.clear(3, 1, 7);
		cells.clear(3, 2, 7);
		cells.set(3, 6, 3, state(random, LIGHTS));
	}

	private static void tree(Cells cells, Random random, int x0, int z0, int y0) {
		BlockState log = state(random, LOGS);
		BlockState leaves = leafy(pick(random, LEAVES));
		int trunk = 3 + random.nextInt(2);
		for (int y = y0; y < Math.min(DESIGN, y0 + trunk); y++) cells.set(x0, y, z0, log);
		double radius = 2.2 + random.nextDouble() * 0.8;
		double cy = y0 + trunk + 0.5;
		for (int y = y0 + trunk - 1; y < DESIGN; y++) {
			for (int z = 0; z < DESIGN; z++) {
				for (int x = 0; x < DESIGN; x++) {
					if (Math.hypot(Math.hypot(x - x0, z - z0), (y - cy) * 1.3) <= radius && cells.isAir(x, y, z)) cells.set(x, y, z, leaves);
				}
			}
		}
	}

	private static void mushroom(Cells cells, Random random) {
		BlockState stem = Blocks.MUSHROOM_STEM.defaultBlockState();
		BlockState cap = (random.nextBoolean() ? Blocks.RED_MUSHROOM_BLOCK : Blocks.BROWN_MUSHROOM_BLOCK).defaultBlockState();
		for (int y = 0; y <= 3; y++) for (int z = 3; z <= 4; z++) for (int x = 3; x <= 4; x++) cells.set(x, y, z, stem);
		cells.clear(3, 0, 4);
		cells.clear(3, 1, 4);
		for (int y = 4; y < DESIGN; y++) {
			for (int z = 0; z < DESIGN; z++) {
				for (int x = 0; x < DESIGN; x++) {
					double r = Math.hypot(Math.hypot(x - 3.5, z - 3.5), (y - 3.5) * 1.6);
					if (r <= 4.0 && r >= 2.6) cells.set(x, y, z, cap);
				}
			}
		}
		// The dome rounds away to nothing at its crown: a lid closes it.
		for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) cells.set(x, 6, z, cap);
		cells.set(3, 4, 3, state(random, LIGHTS));
	}

	private static void islet(Cells cells, Random random) {
		BlockState stone = Blocks.STONE.defaultBlockState(), dirt = Blocks.DIRT.defaultBlockState(), grass = Blocks.GRASS_BLOCK.defaultBlockState();
		for (int y = 0; y <= 3; y++) {
			double radius = 1.2 + y * 0.8;
			for (int z = 0; z < DESIGN; z++) {
				for (int x = 0; x < DESIGN; x++) {
					if (Math.hypot(x - 3.5, z - 3.5) > radius) continue;
					cells.set(x, y, z, y == 3 ? grass : y == 2 ? dirt : stone);
				}
			}
		}
		cells.set(5, 3, 4, Blocks.WATER.defaultBlockState());
		for (int i = 0; i < 3; i++) {
			int x = 1 + random.nextInt(6), z = 1 + random.nextInt(6);
			if (cells.at(x, 3, z) == grass && cells.isAir(x, 4, z)) cells.set(x, 4, z, state(random, FLOWERS));
		}
		tree(cells, random, 2, 3, 4);
	}

	private static void arch(Cells cells, Random random) {
		BlockState stone = state(random, new Block[] {Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.CALCITE});
		for (int z = 2; z <= 5; z++) for (int x = 0; x < DESIGN; x++) cells.set(x, 0, z, Blocks.GRASS_BLOCK.defaultBlockState());
		for (int y = 1; y <= 5; y++) {
			for (int z = 3; z <= 4; z++) {
				cells.set(1, y, z, stone);
				cells.set(6, y, z, stone);
			}
		}
		for (int z = 3; z <= 4; z++) for (int x = 1; x <= 6; x++) cells.set(x, 6, z, stone);
		for (int i = 0; i < 6; i++) cells.clear(random.nextBoolean() ? 1 : 6, 2 + random.nextInt(5), 3 + random.nextInt(2));
		cells.set(3 + random.nextInt(2), 1, 2, state(random, FLOWERS));
		cells.set(3, 5, 3, Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true));
	}

	/** A figure of the dream on a pedestal: the sleeper in a nightcap, or a hollow. */
	private static void statue(Cells cells, Random random) {
		BlockState plinth = state(random, new Block[] {Blocks.POLISHED_ANDESITE, Blocks.QUARTZ_BLOCK, Blocks.POLISHED_DEEPSLATE, Blocks.SMOOTH_STONE});
		for (int z = 2; z <= 5; z++) for (int x = 2; x <= 5; x++) cells.set(x, 0, z, plinth);
		if (random.nextBoolean()) {
			BlockState cloak = state(random, new Block[] {Blocks.LAPIS_BLOCK, Blocks.PURPUR_BLOCK, Blocks.PRISMARINE_BRICKS, Blocks.AMETHYST_BLOCK});
			BlockState face = Blocks.SMOOTH_SANDSTONE.defaultBlockState();
			cells.set(3, 1, 3, cloak);
			cells.set(4, 1, 3, cloak);
			for (int y = 2; y <= 3; y++) for (int z = 3; z <= 4; z++) for (int x = 3; x <= 4; x++) cells.set(x, y, z, cloak);
			for (int z = 3; z <= 4; z++) for (int x = 3; x <= 4; x++) cells.set(x, 4, z, face);
			for (int x = 3; x <= 4; x++) cells.set(x, 5, 4, cloak);
			cells.set(4, 5, 3, cloak);
			cells.set(4, 6, 4, cloak);
			cells.set(5, 6, 4, Blocks.GLOWSTONE.defaultBlockState());
		} else {
			BlockState shadow = state(random, new Block[] {Blocks.BLACKSTONE, Blocks.OBSIDIAN, Blocks.POLISHED_BLACKSTONE});
			for (int y = 1; y <= 5; y++) {
				for (int z = 2; z <= 5; z++) {
					for (int x = 2; x <= 5; x++) {
						if (Math.hypot(Math.hypot(x - 3.5, z - 3.5), (y - 3.2) * 0.7) <= 2.1) cells.set(x, y, z, shadow);
					}
				}
			}
			for (int i = 0; i < 3; i++) cells.clear(2 + random.nextInt(4), 1, 2 + random.nextInt(4));
			BlockState eye = Blocks.REDSTONE_BLOCK.defaultBlockState();
			cells.set(3, 4, 5, eye);
			cells.set(4, 4, 5, eye);
		}
	}

	/** A framed scene on an easel, its sky at the back, its land in front of that, and something nearer still. */
	private static void canvas(Cells cells, Random random) {
		BlockState frame = state(random, new Block[] {Blocks.DARK_OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.GOLD_BLOCK, Blocks.STRIPPED_OAK_LOG});
		BlockState[][] skies = {
			{Blocks.PURPUR_BLOCK.defaultBlockState(), Blocks.HONEYCOMB_BLOCK.defaultBlockState()},
			{Blocks.LAPIS_BLOCK.defaultBlockState(), Blocks.OBSIDIAN.defaultBlockState()},
			{Blocks.PACKED_ICE.defaultBlockState(), Blocks.DIAMOND_BLOCK.defaultBlockState()},
			{Blocks.AMETHYST_BLOCK.defaultBlockState(), Blocks.CRYING_OBSIDIAN.defaultBlockState()},
		};
		BlockState[] sky = skies[random.nextInt(skies.length)];
		BlockState land = state(random, new Block[] {Blocks.MOSS_BLOCK, Blocks.GRASS_BLOCK, Blocks.SAND, Blocks.DEEPSLATE, Blocks.SNOW_BLOCK, Blocks.DARK_PRISMARINE});
		BlockState light = state(random, new Block[] {Blocks.GLOWSTONE, Blocks.SEA_LANTERN, Blocks.SHROOMLIGHT, Blocks.GOLD_BLOCK});
		int back = 5, middle = 4, front = 3;
		for (int y = 0; y <= 1; y++) {
			cells.set(1, y, back, frame);
			cells.set(6, y, back, frame);
		}
		for (int x = 0; x <= 7; x++) {
			cells.set(x, 2, back, frame);
			cells.set(x, 7, back, frame);
		}
		for (int y = 2; y <= 7; y++) {
			cells.set(0, y, back, frame);
			cells.set(7, y, back, frame);
		}
		for (int y = 3; y <= 6; y++) for (int x = 1; x <= 6; x++) cells.set(x, y, back, y >= 5 ? sky[0] : sky[1]);
		// A back, so the sky layer does not show through from behind.
		for (int y = 3; y <= 6; y++) for (int x = 1; x <= 6; x++) cells.set(x, y, back + 1, frame);
		int sunX = 1 + random.nextInt(6);
		cells.set(sunX, 5 + random.nextInt(2), middle, light);
		double phase = random.nextDouble() * Math.PI * 2, wave = 0.6 + random.nextDouble() * 0.9;
		for (int x = 1; x <= 6; x++) {
			int top = 3 + (int) Math.round(0.8 + Math.sin(phase + x * wave) * 0.9);
			for (int y = 3; y <= top; y++) cells.set(x, y, middle, land);
		}
		if (random.nextBoolean()) {
			int x = 1 + random.nextInt(6);
			cells.set(x, 3, front, state(random, LOGS));
			cells.set(x, 4, front, leafy(pick(random, LEAVES)));
		} else {
			for (int x = 1; x <= 6; x++) if (random.nextInt(3) == 0) cells.set(x, 3, front, state(random, FLOWERS));
		}
	}

	static BlockState leafy(Block block) {
		BlockState state = block.defaultBlockState();
		return state.hasProperty(LeavesBlock.PERSISTENT) ? state.setValue(LeavesBlock.PERSISTENT, true) : state;
	}

	static BlockState b(Block block) {
		return block.defaultBlockState();
	}

	static BlockState state(Random random, Block[] from) {
		return from[random.nextInt(from.length)].defaultBlockState();
	}

	static <T> T pick(Random random, T[] from) {
		return from[random.nextInt(from.length)];
	}
}
