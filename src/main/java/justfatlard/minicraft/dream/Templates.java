package justfatlard.minicraft.dream;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Miniature;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.HolderGetter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

/**
 * Miniatures of the game's own structure pieces, a village house, an igloo, a fossil, read from the
 * structure templates the server has (a data pack's included), never copied into this mod. Only
 * pieces that fit 16 to a side are used, without the blocks that only steer generation.
 *
 * <p>Read straight from the template's NBT rather than through the template manager, which keeps
 * its palettes to itself. Each file is read once and kept until the data packs reload.
 */
final class Templates {
	private Templates() {}

	private static final Logger LOG = LoggerFactory.getLogger("minicraft-justfatlard");

	/** Templates to try before giving up on this draw: most do not fit, and only reading one tells. */
	private static final int TRIES = 12;
	/** Fewer filled cells than this is a scrap, not a piece. */
	private static final int MIN_FILLED_CELLS = 12;
	/**
	 * Only families whose pieces are whole things: a house, a tent, a fossil, a portal's ruin. The
	 * rest (a mansion's corner, a bastion's stage, a street) are fragments of something larger and
	 * read as rubble once cut out.
	 */
	private static final java.util.regex.Pattern WHOLE = java.util.regex.Pattern.compile(
		"structure/(village/[^/]+/(houses|town_centers|decor)/|igloo/top|fossil/|nether_fossils/|desert_well|"
			+ "pillager_outpost/feature_|ruined_portal/|abandoned_camp/|trail_ruins/buildings/|underwater_ruin/|dream/).*");
	/** Pieces that look like nothing much once small. */
	private static final Set<String> CUT = Set.of(
		"abandoned_camp/camp/default/campsite_default_barrel_9",
		"abandoned_camp/camp/default/campsite_default_chest_15",
		"abandoned_camp/camp/old_growth_spruce_taiga/campsite_old_growth_spruce_taiga_1",
		"abandoned_camp/camp/snowy_taiga/campsite_snowy_taiga_4",
		"fossil/skull_3_coal",
		"fossil/skull_4",
		"fossil/spine_4_coal",
		"nether_fossils/fossil_13",
		"nether_fossils/fossil_7",
		"nether_fossils/fossil_9",
		"pillager_outpost/feature_cage1",
		"pillager_outpost/feature_cage2",
		"pillager_outpost/feature_logs",
		"pillager_outpost/feature_tent1",
		"pillager_outpost/feature_tent2",
		"trail_ruins/buildings/group_full_2",
		"trail_ruins/buildings/group_full_5",
		"trail_ruins/buildings/group_lower_2",
		"trail_ruins/buildings/group_upper_4",
		"trail_ruins/buildings/one_room_4",
		"underwater_ruin/brick_8",
		"underwater_ruin/mossy_5",
		"underwater_ruin/warm_6",
		"village/plains/houses/plains_accessory_1",
		"village/plains/houses/plains_animal_pen_1",
		"village/savanna/houses/savanna_animal_pen_2",
		"village/snowy/houses/snowy_animal_pen_2");
	/** Words in template names that say how they are used, not what they are. */
	private static final Set<String> PLUMBING = Set.of("default", "special", "top", "feature", "nbt", "group");
	private static final Set<Block> STEERING = Set.of(Blocks.JIGSAW, Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK, Blocks.AIR);

	/** A template's blocks, as read: each block's state and place. */
	private record Shape(int sx, int sy, int sz, BlockState[] states, int[] places) {}

	/** The templates by family, so a family with hundreds of tents is drawn no more often than the igloo. */
	private static List<List<Identifier>> families;
	/** Templates read so far; empty for one that does not fit or could not be read. */
	private static final Map<Identifier, Optional<Shape>> shapes = new HashMap<>();

	static void register() {
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> forget());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
	}

	private static synchronized void forget() {
		families = null;
		shapes.clear();
	}

	/** A miniature of one of the game's own pieces, or null if none of those tried would fit. */
	static ItemStack dream(MinecraftServer server, Random random) {
		return dream(server, random, family -> true);
	}

	/** As {@link #dream(MinecraftServer, Random)}, from the families {@code fits} accepts by name ("village/plains", "fossil", "a-mod:dream"). */
	static ItemStack dream(MinecraftServer server, Random random, java.util.function.Predicate<String> fits) {
		List<List<Identifier>> all = families(server).stream().filter(list -> fits.test(family(list.getFirst()))).toList();
		if (all.isEmpty()) return null;
		for (int i = 0; i < TRIES; i++) {
			List<Identifier> family = all.get(random.nextInt(all.size()));
			Identifier name = family.get(random.nextInt(family.size()));
			Optional<Shape> shape = shape(server, name);
			if (shape.isEmpty()) continue;
			ItemStack stack = Looks.plain(cut(shape.get(), random)).toItem();
			stack.set(DataComponents.CUSTOM_NAME, Component.literal("The " + Reveries.mood(random) + " " + title(name)));
			return stack;
		}
		return null;
	}

	/** The template named, as a miniature, or null if it does not fit or cannot be read. */
	static ItemStack piece(MinecraftServer server, Identifier name, Random random) {
		Optional<Shape> shape = shape(server, name);
		if (shape.isEmpty()) return null;
		ItemStack stack = Looks.plain(cut(shape.get(), random)).toItem();
		stack.set(DataComponents.CUSTOM_NAME, Component.literal("The " + Reveries.mood(random) + " " + title(name)));
		return stack;
	}

	/** Every template a dream may draw from. */
	static List<Identifier> all(MinecraftServer server) {
		return families(server).stream().flatMap(List::stream).toList();
	}

	private static synchronized List<List<Identifier>> families(MinecraftServer server) {
		if (families == null) {
			Map<String, List<Identifier>> by = new java.util.TreeMap<>();
			for (Identifier id : server.getResourceManager().listResources("structure",
					id -> id.getPath().endsWith(".nbt") && WHOLE.matcher(id.getPath()).matches()
						&& !CUT.contains(id.getPath().replaceAll("^structure/|\\.nbt$", ""))).keySet()) {
				by.computeIfAbsent(family(id), f -> new ArrayList<>()).add(id);
			}
			by.values().forEach(list -> list.sort(null));
			families = List.copyOf(by.values());
		}
		return families;
	}

	/**
	 * "structure/abandoned_camp/tent/swamp/tent_swamp_1.nbt" is of the family "abandoned_camp/tent".
	 * A mod's own dream pieces are a family per namespace and folder, never merged with another's.
	 */
	private static String family(Identifier name) {
		String[] parts = name.getPath().split("/");
		String family = parts.length > 3 ? parts[1] + "/" + parts[2] : parts[1];
		return parts[1].equals("dream") ? name.getNamespace() + ":" + family : family;
	}

	/** What a family's pieces are, where their own names leave it out. */
	private static final Map<String, String> NOUNS = Map.of("underwater_ruin", "Ruin", "fossil", "Fossil", "nether_fossils", "Fossil",
		"ruined_portal", "Ruined Portal", "trail_ruins", "Ruin", "igloo", "Igloo", "desert_well", "Well");
	/** Families whose pieces are parts of something, named for it first. */
	private static final Map<String, String> OF = Map.of("pillager_outpost", "Outpost");
	/** Names that lead with the thing: "tent" reads after what is left, as in "Barrel Campsite". */
	private static final Set<String> LEADING = Set.of("tent", "campsite");

	/**
	 * "village/plains/houses/plains_small_house_3" reads "Plains Small House", "underwater_ruin/big_brick_1"
	 * "Big Brick Ruin", "abandoned_camp/tent/swamp/tent_swamp_1" "Tent": the words of the folder
	 * a template sits in (a camp's biome, a family's own name) are dropped from its own.
	 */
	static String title(Identifier name) {
		String[] folders = name.getPath().split("/");
		Set<String> folder = Set.of(folders[folders.length - 2].split("_"));
		String last = folders[folders.length - 1].replace(".nbt", "");
		List<String> words = new ArrayList<>();
		for (String word : last.split("_")) {
			word = word.replaceAll("\\d+$", "");
			if (word.isEmpty() || PLUMBING.contains(word) || folder.contains(word)) continue;
			words.add(word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1));
		}
		if (words.size() > 1 && LEADING.contains(words.getFirst().toLowerCase(Locale.ROOT))) words.add(words.removeFirst());
		String family = folders[1];
		String noun = NOUNS.get(family);
		if (noun != null) {
			for (String word : noun.split(" ")) words.remove(word);
			words.add(noun);
		}
		if (OF.containsKey(family)) words.addFirst(OF.get(family));
		return words.isEmpty() ? "Piece" : String.join(" ", words);
	}

	private static synchronized Optional<Shape> shape(MinecraftServer server, Identifier name) {
		return shapes.computeIfAbsent(name, id -> Optional.ofNullable(read(server, id)));
	}

	private static Shape read(MinecraftServer server, Identifier name) {
		CompoundTag root;
		try (InputStream in = server.getResourceManager().getResourceOrThrow(name).open()) {
			root = NbtIo.readCompressed(in, NbtAccounter.defaultQuota());
		} catch (IOException | RuntimeException e) {
			LOG.warn("Could not read structure template {} for the dream: {}", name, e.toString());
			return null;
		}
		ListTag size = root.getListOrEmpty("size");
		int sx = size.getIntOr(0, 0), sy = size.getIntOr(1, 0), sz = size.getIntOr(2, 0);
		if (sx < 1 || sy < 1 || sz < 1 || Math.max(sx, Math.max(sy, sz)) > Miniature.MAX_SIZE) return null;

		ListTag palette = root.getListOrEmpty("palette");
		if (palette.isEmpty()) palette = root.getListOrEmpty("palettes").getListOrEmpty(0);
		HolderGetter<Block> blocks = server.registryAccess().lookupOrThrow(Registries.BLOCK);
		BlockState[] paletteStates = new BlockState[palette.size()];
		for (int i = 0; i < paletteStates.length; i++) paletteStates[i] = NbtUtils.readBlockState(blocks, palette.getCompoundOrEmpty(i));

		ListTag placed = root.getListOrEmpty("blocks");
		List<BlockState> states = new ArrayList<>();
		List<Integer> places = new ArrayList<>();
		Set<BlockState> distinct = new java.util.HashSet<>();
		for (int i = 0; i < placed.size(); i++) {
			CompoundTag block = placed.getCompoundOrEmpty(i);
			int index = block.getIntOr("state", -1);
			if (index < 0 || index >= paletteStates.length) continue;
			BlockState state = paletteStates[index];
			if (STEERING.contains(state.getBlock()) || state.isAir()) continue;
			ListTag pos = block.getListOrEmpty("pos");
			int x = pos.getIntOr(0, -1), y = pos.getIntOr(1, -1), z = pos.getIntOr(2, -1);
			if (x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz) continue;
			states.add(state);
			places.add((y * Miniature.MAX_SIZE + z) * Miniature.MAX_SIZE + x);
			distinct.add(state);
		}
		if (states.isEmpty() && !placed.isEmpty()) {
			// Blocks listed and none read: a palette in a form this game does not know, such as the
			// "Name"/"Properties" keys older versions wrote, which read as air.
			LOG.warn("Structure template {} read as empty: its palette may be in an older form", name);
		}
		if (states.size() < MIN_FILLED_CELLS || distinct.size() > Miniature.MAX_STATES) return null;
		return new Shape(sx, sy, sz, states.toArray(BlockState[]::new), places.stream().mapToInt(Integer::intValue).toArray());
	}

	/** Cut no finer than the piece needs, now and then finer still, so not every piece fills its block. */
	private static Miniature cut(Shape shape, Random random) {
		int n = Math.max(Miniature.MIN_SIZE, Math.max(shape.sx(), Math.max(shape.sy(), shape.sz())));
		if (random.nextInt(3) == 0) n = n + random.nextInt(Miniature.MAX_SIZE - n + 1);
		int ox = (n - shape.sx()) / 2, oz = (n - shape.sz()) / 2;
		List<BlockState> used = new ArrayList<>();
		Map<BlockState, Integer> indices = new HashMap<>();
		byte[] cells = new byte[n * n * n];
		int side = Miniature.MAX_SIZE;
		for (int i = 0; i < shape.states().length; i++) {
			int place = shape.places()[i];
			int x = place % side + ox, z = place / side % side + oz, y = place / (side * side);
			Integer at = indices.computeIfAbsent(shape.states()[i], state -> {
				used.add(state);
				return used.size();
			});
			cells[(y * n + z) * n + x] = (byte) (int) at;
		}
		return new Miniature(n, List.copyOf(used), cells);
	}
}
