package justfatlard.minicraft.dream;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static justfatlard.minicraft.dream.Reveries.Kind.*;

/**
 * What a structure's found miniatures lean toward: the kinds that fit it, and the game's (or a
 * mod's) own template families that fit it best of all. A village's furniture and its own houses,
 * a wreck's ships, an ancient city's bones. Any structure not named here, a mod's included, draws
 * from everything.
 */
enum Haunt {
	VILLAGE(EnumSet.of(FURNITURE, DISHES, GLOW, COTTAGE)),
	WRECK(EnumSet.of(JOURNEY, HOARD), "pillager-pirates-justfatlard:dream"),
	RUIN(EnumSet.of(HOARD, BONES, DISHES, ARCH), "underwater_ruin", "trail_ruins"),
	PORTAL(EnumSet.of(DREAMLIKE, HOARD, ARCH), "ruined_portal"),
	TEMPLE(EnumSet.of(HOARD, BONES, PEDESTAL, STATUE)),
	DEEP(EnumSet.of(BONES, GLOW, DREAMLIKE, THINGAMABOB), "fossil"),
	MANOR(EnumSet.of(FURNITURE, THINGAMABOB, PEDESTAL, STATUE, CANVAS, DISHES)),
	OUTPOST(EnumSet.of(HOARD, JOURNEY, BONES), "pillager_outpost", "village-castles:dream"),
	COLD(EnumSet.of(DISHES, GLOW, FURNITURE), "igloo"),
	WITCH(EnumSet.of(THINGAMABOB, CREATURE, MUSHROOM, GLOW)),
	MINE(EnumSet.of(JOURNEY, GLOW, BONES, HOARD)),
	SKY(EnumSet.of(DREAMLIKE, THINGAMABOB, PEDESTAL, ISLET), "cloud-kingdoms-justfatlard:dream"),
	NETHER(EnumSet.of(HOARD, BONES, GLOW), "nether_fossils"),
	TRIAL(EnumSet.of(THINGAMABOB, HOARD, PEDESTAL)),
	ANYWHERE(EnumSet.noneOf(Reveries.Kind.class));

	/** Kinds for "now and then something stranger": the dream showing through. */
	private static final Set<Reveries.Kind> STRANGE = EnumSet.of(DREAMLIKE, CREATURE, STATUE, THINGAMABOB, PEDESTAL);
	private static final int FITTING_PERCENT = 70, STRANGE_PERCENT = 10;

	final Set<Reveries.Kind> kinds;
	final List<String> families;

	Haunt(Set<Reveries.Kind> kinds, String... families) {
		this.kinds = kinds;
		this.families = List.of(families);
	}

	static Haunt of(Identifier structure) {
		String path = structure.getPath();
		return switch (structure.getNamespace()) {
			case "pillager-pirates-justfatlard" -> WRECK;
			case "village-castles" -> OUTPOST;
			case "cloud-kingdoms-justfatlard" -> SKY;
			case "minecraft" -> path.startsWith("village") ? VILLAGE
				: path.startsWith("shipwreck") ? WRECK
				: path.startsWith("ocean_ruin") || path.equals("trail_ruins") || path.equals("buried_treasure") ? RUIN
				: path.startsWith("ruined_portal") ? PORTAL
				: path.equals("desert_pyramid") || path.equals("jungle_pyramid") ? TEMPLE
				: path.equals("ancient_city") || path.equals("stronghold") ? DEEP
				: path.equals("mansion") ? MANOR
				: path.equals("pillager_outpost") ? OUTPOST
				: path.equals("igloo") ? COLD
				: path.equals("swamp_hut") ? WITCH
				: path.startsWith("mineshaft") ? MINE
				: path.equals("end_city") ? SKY
				: path.equals("fortress") || path.equals("bastion_remnant") ? NETHER
				: path.equals("trial_chambers") ? TRIAL
				: ANYWHERE;
			default -> ANYWHERE;
		};
	}

	/** Whether a haunt is a place of rooms, where a find belongs under a roof rather than on it. */
	static boolean indoors(String key) {
		String name = key.split(" ", 2)[0];
		return switch (name) {
			case "VILLAGE", "TEMPLE", "DEEP", "MANOR", "COLD", "WITCH", "MINE", "NETHER", "TRIAL", "OUTPOST" -> true;
			default -> false;
		};
	}

	/** The haunt as saved with a spot, with a village's own houses named: "VILLAGE village/plains". */
	String key(Identifier structure) {
		if (this != VILLAGE) return name();
		String path = structure.getPath();
		return name() + " village/" + (path.startsWith("village_") ? path.substring("village_".length()) : "plains");
	}

	/** A miniature for a spot of this haunt: mostly fitting, sometimes anything, now and then something stranger. */
	static ItemStack find(String key, Random random, MinecraftServer server) {
		if (key.startsWith("template:")) {
			ItemStack piece = Templates.piece(server, Identifier.parse(key.substring("template:".length())), random);
			return piece != null ? piece : Reveries.dream(random, server);
		}
		String[] parts = key.split(" ", 2);
		for (Reveries.Kind kind : Reveries.Kind.values()) {
			if (kind.name().equals(parts[0])) return Reveries.made(random, EnumSet.of(kind));
		}
		Haunt haunt;
		try {
			haunt = valueOf(parts[0]);
		} catch (IllegalArgumentException unknown) {
			haunt = ANYWHERE;
		}
		List<String> families = parts.length > 1 ? List.of(parts[1]) : haunt.families;
		int roll = random.nextInt(100);
		if (roll < STRANGE_PERCENT) return Reveries.made(random, STRANGE);
		if (roll >= FITTING_PERCENT + STRANGE_PERCENT || haunt == ANYWHERE) return Reveries.dream(random, server);
		if (!families.isEmpty() && random.nextBoolean()) {
			ItemStack piece = Templates.dream(server, random, families::contains);
			if (piece != null) return piece;
		}
		return haunt.kinds.isEmpty() ? Reveries.dream(random, server) : Reveries.made(random, haunt.kinds);
	}
}
