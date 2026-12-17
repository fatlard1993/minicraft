package justfatlard.minicraft;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.equipment.Equippable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a miniature worn on the head puts over the wearer's view, chosen on the bench beside the box:
 * as what it is worn as gives it (a carved pumpkin's, or none), none, a carved pumpkin's, frost, or
 * a tint in any dye's colour. Only the view: what it is worn as still does everything else, so a
 * miniature worn as a carved pumpkin keeps endermen calm whatever it is seen through.
 *
 * <p>Kept on the miniature under {@link #KEY}, so it comes back onto the bench with it, goes onto a
 * copy, and stays once a helmet it was worn as is worn through.
 */
public final class HatView {
	private HatView() {}

	/** Under the miniature's custom data: the view chosen, when one was. */
	static final String KEY = "view";

	public static final String AS_WORN = "as_worn";
	public static final String NONE = "none";
	public static final String PUMPKIN = "pumpkin";
	public static final String FROST = "frost";
	private static final String TINT = "tint_";

	/** Every view, in the order the bench steps through them. */
	public static final List<String> ALL;
	static {
		List<String> all = new ArrayList<>(List.of(AS_WORN, NONE, PUMPKIN, FROST));
		for (DyeColor dye : DyeColor.values()) all.add(TINT + dye.getName());
		ALL = List.copyOf(all);
	}

	/** A known view, or as worn for anything else: one saved by a later version, or nothing. */
	public static String known(String view) {
		return ALL.contains(view) ? view : AS_WORN;
	}

	/** The view after this one, or before it, round the list. */
	public static String step(String view, int by) {
		int at = ALL.indexOf(known(view));
		return ALL.get(Math.floorMod(at + by, ALL.size()));
	}

	/** The texture over the screen for a view other than as worn; empty for none. */
	static Optional<Identifier> overlay(String view) {
		return switch (known(view)) {
			case PUMPKIN -> Optional.of(Identifier.withDefaultNamespace("misc/pumpkinblur"));
			case FROST -> Optional.of(Identifier.withDefaultNamespace("misc/powder_snow_outline"));
			case AS_WORN, NONE -> Optional.empty();
			default -> Optional.of(Identifier.fromNamespaceAndPath(Main.MOD_ID, "misc/tint/" + view.substring(TINT.length())));
		};
	}

	/** What the bench calls it. */
	public static Component label(String view) {
		String known = known(view);
		return switch (known) {
			case AS_WORN -> Component.translatableWithFallback("minicraft-justfatlard.view.as_worn", "as worn");
			case NONE -> Component.translatableWithFallback("minicraft-justfatlard.view.none", "clear");
			case PUMPKIN -> Component.translatableWithFallback("minicraft-justfatlard.view.pumpkin", "a carved pumpkin");
			case FROST -> Component.translatableWithFallback("minicraft-justfatlard.view.frost", "frost");
			default -> {
				String dye = known.substring(TINT.length());
				String name = dye.replace('_', ' ');
				yield Component.translatableWithFallback("minicraft-justfatlard.view.tint", "a %s tint",
					Component.translatableWithFallback("color.minecraft." + dye, name));
			}
		};
	}

	/** The view kept on a miniature; as worn if none was chosen. */
	public static String of(ItemStack miniature) {
		CustomData data = miniature.get(DataComponents.CUSTOM_DATA);
		return data == null ? AS_WORN : known(data.copyTag().getStringOr(KEY, AS_WORN));
	}

	/**
	 * Put this view on a miniature: over the view of whatever it is worn as, or, worn as nothing, on
	 * the head with only the view. As worn changes nothing.
	 */
	public static void apply(ItemStack miniature, String view) {
		String known = known(view);
		if (known.equals(AS_WORN)) return;
		Equippable worn = miniature.get(DataComponents.EQUIPPABLE);
		Equippable base = worn != null ? worn : Equippable.builder(EquipmentSlot.HEAD).build();
		miniature.set(DataComponents.EQUIPPABLE, new Equippable(base.slot(), base.equipSound(), base.assetId(),
			overlay(known), base.allowedEntities(), base.dispensable(), base.swappable(),
			base.damageOnHurt(), base.equipOnInteract(), base.canBeSheared(), base.shearingSound()));
		CustomData.update(DataComponents.CUSTOM_DATA, miniature, root -> root.putString(KEY, known));
	}
}
