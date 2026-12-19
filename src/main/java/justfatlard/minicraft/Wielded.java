package justfatlard.minicraft;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A sword or a spear, in the bench's functional slot: held, the miniature is that weapon.
 *
 * <p>The weapon gives everything the game reads off it (its damage and speed, its reach and charge,
 * its durability and what repairs it, the enchantments it takes) and the build gives only how it
 * looks: a bigger build, or one of diamond blocks, is no better a sword. What the game asks by what
 * the item is (a sword's sweep, a spear's hold, the enchantments a table offers) it is told by
 * Pandorical's {@code wornAs}, as for a helmet. The weapon itself is kept beside the looks as
 * {@link Worn} keeps a helmet, given back as it is and gone when worn through.
 *
 * <p>Its box shows the weapon's own art as an outline in its middle slice ({@link #outline}): built
 * over it, the miniature is held where and as the weapon's sprite is. A sword is turned over along its
 * blade from vanilla's angle ({@code miniature_cells_sword.json}), so the box's floor is toward the
 * ground in the hand, as a spear's already is: what hangs under the blade, such as vines, hangs down.
 */
public final class Wielded {
	private Wielded() {}

	/** Read off the weapon and put on the miniature as they are: everything that makes it fight as the weapon does. */
	static final List<DataComponentType<?>> FIXED = List.of(
		DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.MAX_DAMAGE, DataComponents.UNBREAKABLE, DataComponents.REPAIRABLE,
		DataComponents.ENCHANTABLE, DataComponents.TOOL, DataComponents.WEAPON, DataComponents.DAMAGE_TYPE,
		DataComponents.KINETIC_WEAPON, DataComponents.PIERCING_WEAPON, DataComponents.ATTACK_RANGE,
		DataComponents.MINIMUM_ATTACK_CHARGE, DataComponents.ATTACK_ANIMATION, DataComponents.USE_EFFECTS,
		DataComponents.USE_COOLDOWN, DataComponents.DAMAGE_RESISTANT, DataComponents.BREAK_SOUND);

	/** Whether this goes in the functional slot as a weapon: a sword or a spear, by its tag, so another mod's counts too. */
	public static boolean fits(Item item) {
		if (item == Main.MINIATURE_ITEM) return false;
		var holder = item.builtInRegistryHolder();
		return holder.is(ItemTags.SWORDS) || holder.is(ItemTags.SPEARS);
	}

	public static boolean isSpear(Item item) {
		return item.builtInRegistryHolder().is(ItemTags.SPEARS);
	}

	/**
	 * A weapon's art as its box shows it: sixteen rows from the top, each sixteen colours from the
	 * left, as 0xRRGGBB or -1 where the sprite is clear. Vanilla's own for vanilla's weapons; an
	 * iron one's for anything else of the kind, whose art a server cannot read.
	 */
	public static Optional<int[][]> outline(Item item) {
		if (!fits(item)) return Optional.empty();
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		String name = id.getNamespace().equals("minecraft") ? id.getPath() : null;
		int[][] found = name == null ? null : OUTLINES.computeIfAbsent(name, Wielded::read).orElse(null);
		if (found == null) found = OUTLINES.computeIfAbsent(isSpear(item) ? "iron_spear" : "iron_sword", Wielded::read).orElse(null);
		return Optional.ofNullable(found);
	}

	private static final Map<String, Optional<int[][]>> OUTLINES = new ConcurrentHashMap<>();
	private static final String DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";

	/** One outline as generate_outlines.py writes it: a palette line, then sixteen rows. */
	private static Optional<int[][]> read(String name) {
		try (InputStream in = Wielded.class.getResourceAsStream("/minicraft-justfatlard/outlines/" + name + ".txt")) {
			if (in == null) return Optional.empty();
			List<String> lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines().toList();
			String[] colours = lines.getFirst().substring("palette ".length()).split(" ");
			int[][] rows = new int[16][16];
			for (int y = 0; y < 16; y++) {
				String row = lines.get(1 + y);
				for (int x = 0; x < 16; x++) {
					char c = row.charAt(x);
					rows[y][x] = c == '.' ? -1 : Integer.parseInt(colours[DIGITS.indexOf(c)], 16);
				}
			}
			return Optional.of(rows);
		} catch (IOException | RuntimeException e) {
			return Optional.empty();
		}
	}
}
