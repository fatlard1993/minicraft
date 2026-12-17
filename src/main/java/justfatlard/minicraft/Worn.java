package justfatlard.minicraft;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;
import java.util.Optional;

/**
 * Something worn on the head, in the bench's functional slot: worn, the miniature is that thing.
 *
 * <p>Finishing puts on the miniature what the game reads off anything worn: how it goes on (its
 * sound, whether it swaps, a carved pumpkin's view through it), its armour, its durability and
 * what repairs it, a mob's head's halved sight, a netherite helmet's keeping out of fire. Not the
 * armour's own drawing: worn, the build is what is drawn. What the game asks by what the item is
 * rather than by what it carries (a carved pumpkin to an enderman, a turtle shell's breath, a
 * golden helmet to a piglin, what an anvil enchants it with) it is told by Pandorical's
 * {@code wornAs}, from {@link #countsAs}.
 *
 * <p>The thing itself is kept whole beside the looks, under {@link #KEY}, so taking it back gives
 * it as it went in, with its name, trim and dye; all but what changes while it is worn, which lives
 * on the miniature where the game changes it ({@link #CHANGING}) and is put back on it as it comes
 * out. Worn through, the thing is gone and the miniature stays, worn as nothing, as an anvil worn
 * through leaves a miniature working as nothing.
 */
public final class Worn {
	private Worn() {}

	/** Under the miniature's custom data, beside its looks: the thing worn, without what {@link #CHANGING} keeps on the miniature. */
	static final String KEY = "worn";

	/** Read off the thing worn and put on the miniature as they are, never changed there. */
	private static final List<DataComponentType<?>> FIXED = List.of(
		DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.MAX_DAMAGE, DataComponents.UNBREAKABLE, DataComponents.REPAIRABLE,
		DataComponents.MOB_VISIBILITY, DataComponents.DAMAGE_RESISTANT, DataComponents.BREAK_SOUND);

	/** Changed on the miniature while it is worn, by hits, an anvil, a grindstone, mending; given back to the thing when it comes out. */
	private static final List<DataComponentType<?>> CHANGING = List.of(
		DataComponents.DAMAGE, DataComponents.ENCHANTMENTS, DataComponents.REPAIR_COST);

	/**
	 * Whether this goes in the functional slot as something worn: what is made to be worn on the head,
	 * but never another miniature. By what it is, not what one stack was given: the function is kept
	 * as the item, and a stone given a helmet's slot by a command is still stone.
	 */
	public static boolean fits(ItemStack stack) {
		return fits(stack.getItem());
	}

	/** Whether this is kept on the miniature as the thing it is: something worn on the head, or a weapon held ({@link Wielded}). */
	public static boolean carries(Item item) {
		return fits(item) || Wielded.fits(item);
	}

	/** Whether a miniature's function names something worn. */
	public static boolean fits(Item item) {
		if (item == Main.MINIATURE_ITEM) return false;
		Equippable equippable = item.components().get(DataComponents.EQUIPPABLE);
		return equippable != null && equippable.slot() == EquipmentSlot.HEAD;
	}

	/** Put the thing on a miniature just made to be it, worn, or held as a weapon. */
	static void wear(ItemStack miniature, ItemStack worn, HolderLookup.Provider registries) {
		if (Wielded.fits(worn.getItem())) {
			for (DataComponentType<?> type : Wielded.FIXED) copy(worn, miniature, type);
			keep(miniature, worn, registries);
			return;
		}
		Equippable equippable = worn.has(DataComponents.EQUIPPABLE) ? worn.get(DataComponents.EQUIPPABLE) : worn.getItem().components().get(DataComponents.EQUIPPABLE);
		miniature.set(DataComponents.EQUIPPABLE, new Equippable(equippable.slot(), equippable.equipSound(), Optional.empty(),
			equippable.cameraOverlay(), equippable.allowedEntities(), equippable.dispensable(), equippable.swappable(),
			equippable.damageOnHurt(), equippable.equipOnInteract(), equippable.canBeSheared(), equippable.shearingSound()));
		for (DataComponentType<?> type : FIXED) copy(worn, miniature, type);
		keep(miniature, worn, registries);
	}

	/** What changes while it is carried, on the miniature; the rest of the thing, whole, beside the looks. */
	private static void keep(ItemStack miniature, ItemStack worn, HolderLookup.Provider registries) {
		for (DataComponentType<?> type : CHANGING) copy(worn, miniature, type);
		ItemStack kept = worn.copyWithCount(1);
		for (DataComponentType<?> type : CHANGING) kept.remove(type);
		Tag tag = ItemStack.CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), kept).getOrThrow();
		CustomData.update(DataComponents.CUSTOM_DATA, miniature, root -> root.put(KEY, tag));
	}

	/** The thing a miniature is worn as, as wear, an anvil and a grindstone have left it; empty if it is worn as nothing. */
	public static ItemStack worn(ItemStack miniature, HolderLookup.Provider registries) {
		CustomData data = miniature.get(DataComponents.CUSTOM_DATA);
		Tag tag = data == null ? null : data.copyTag().get(KEY);
		if (tag == null) return ItemStack.EMPTY;
		ItemStack worn = ItemStack.CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(ItemStack.EMPTY);
		for (DataComponentType<?> type : CHANGING) copy(miniature, worn, type);
		return worn;
	}

	/**
	 * Worn through: the thing is gone, the miniature stays, worn or held as nothing. Whether it was a
	 * miniature carrying something; anything else breaks as it would have.
	 */
	public static boolean wearOut(ItemStack stack) {
		if (!stack.is(Main.MINIATURE_ITEM)) return false;
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || !data.copyTag().contains(KEY)) return false;
		stack.remove(DataComponents.EQUIPPABLE);
		for (DataComponentType<?> type : FIXED) stack.remove(type);
		for (DataComponentType<?> type : Wielded.FIXED) stack.remove(type);
		for (DataComponentType<?> type : CHANGING) stack.remove(type);
		CustomData.update(DataComponents.CUSTOM_DATA, stack, root -> {
			root.remove(KEY);
			root.remove(FUNCTION);
		});
		// A view chosen for it stays: still a hat, seen through as it was.
		HatView.apply(stack, HatView.of(stack));
		return true;
	}

	/** Where {@link Looks} keeps the function's id, read here without reading the whole build. */
	private static final String FUNCTION = "function";

	/** The last miniature asked about, by its data, and what that counts as: asked every tick an enderman or a piglin looks. */
	private record Asked(CustomData data, List<ItemStack> as) {}

	private static volatile Asked asked;

	/** What a miniature worn or held as something counts as, for Pandorical's {@code wornAs}: that thing; for anything else, nothing. */
	public static List<ItemStack> countsAs(ItemStack stack) {
		if (!stack.is(Main.MINIATURE_ITEM)) return List.of();
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return List.of();
		Asked last = asked;
		if (last != null && last.data() == data) return last.as();
		CompoundTag root = data.copyTag();
		List<ItemStack> as = root.getString(FUNCTION).flatMap(id -> Optional.ofNullable(Identifier.tryParse(id)))
			.flatMap(BuiltInRegistries.ITEM::getOptional)
			.filter(Worn::carries)
			.map(item -> List.of(new ItemStack(item)))
			.orElse(List.of());
		asked = new Asked(data, as);
		return as;
	}

	/** One component from one stack to another: set as it is there, or reset to what the item has of its own. */
	private static <T> void copy(ItemStack from, ItemStack to, DataComponentType<T> type) {
		T value = from.get(type);
		if (value == null) value = to.getPrototype().get(type);
		if (value != null) to.set(type, value);
		else to.remove(type);
	}
}
