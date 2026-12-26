package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Optional;

/**
 * A finished miniature: how it looks as built, and how it looks when something has happened to
 * it, each captured from the full-size build at the bench.
 *
 * <p>As built is the only look a plain miniature has. One that responds to redstone also has a
 * powered look; one with a handle has a look with the handle worked, and with both, a look for
 * both at once. Four at most, which keeps a capture a fixed amount of work. The handle is the
 * cell that was worked, kept so the miniature can go back on a bench and keep it. The function is
 * what was in the bench's functional slot: a block a placed miniature works as (a furnace, a
 * crafting table; see {@link Functions}), or something worn on the head that the miniature is when
 * worn (a helmet, a carved pumpkin; see {@link Worn}). Kept as an item, by the id the block shares. A chip has a look for each state its circuit can be
 * in, with the strength it gives out of each output; see {@link Circuit}. The maker is whoever
 * finished it, by name, for the card.
 * Whole texture draws it as one block carved to its shape, each material's texture cut once across
 * the whole block, rather than as many tiny blocks each with a texture of its own.
 *
 * <p>A miniature made before the functional slot had its storage from a chest or barrel built
 * into it, kept as a slot count; read back, that is a chest or barrel function.
 */
public record Looks(Miniature off, Optional<Miniature> powered, Optional<Miniature> handled,
		Optional<Miniature> handledPowered, Optional<BlockPos> handle, Optional<Item> function, Optional<String> maker,
		boolean wholeTexture, Optional<Circuit> circuit) {

	/**
	 * Block or slab, as built: a slab, half a block high, when every look stands in the same half of
	 * the box, the bottom or the top, as a vanilla slab is whichever half it fills; a block
	 * otherwise, and always at an odd size, which has no half. Placed, a slab goes on the half
	 * clicked, wherever in the box it was built. A handle in the top half moves down with it.
	 */
	public Looks asFound() {
		List<Miniature> every = new java.util.ArrayList<>();
		every.add(off);
		powered.ifPresent(every::add);
		handled.ifPresent(every::add);
		handledPowered.ifPresent(every::add);
		circuit.ifPresent(c -> every.addAll(c.looks()));
		for (boolean top : new boolean[] {false, true}) {
			if (!every.stream().allMatch(look -> look.within(top))) continue;
			int down = top ? off.n() / 2 : 0;
			return new Looks(off.half(top), powered.map(m -> m.half(top)), handled.map(m -> m.half(top)), handledPowered.map(m -> m.half(top)),
				handle.map(at -> at.below(down)), function, maker, wholeTexture,
				circuit.map(c -> c.withLooks(c.looks().stream().map(m -> m.half(top)).toList())));
		}
		return this;
	}

	/** Under the as-built look's cells, how many cells one copy of a texture spans, as Pandorical's cells renderer reads it. */
	private static final String TEXTURE_SPAN = "texture_span";

	private record Extras(Optional<Miniature> powered, Optional<Miniature> handled, Optional<Miniature> handledPowered,
			Optional<BlockPos> handle, Optional<Item> function, int storage, Optional<String> maker, Optional<Circuit> circuit) {
		static final Codec<Extras> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Miniature.CODEC.optionalFieldOf("powered").forGetter(Extras::powered),
			Miniature.CODEC.optionalFieldOf("handled").forGetter(Extras::handled),
			Miniature.CODEC.optionalFieldOf("handled_powered").forGetter(Extras::handledPowered),
			BlockPos.CODEC.optionalFieldOf("handle").forGetter(Extras::handle),
			BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("function").forGetter(Extras::function),
			// Only ever read: how a miniature from before the functional slot said it had storage.
			Codec.INT.optionalFieldOf("storage", 0).forGetter(Extras::storage),
			Codec.STRING.optionalFieldOf("maker").forGetter(Extras::maker),
			Circuit.CODEC.optionalFieldOf("circuit").forGetter(Extras::circuit)
		).apply(instance, Extras::new));
	}

	public static Looks plain(Miniature off) {
		return new Looks(off, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty());
	}

	/** The same looks working as this, or as nothing. */
	public Looks withFunction(Optional<Item> item) {
		return new Looks(off, powered, handled, handledPowered, handle, item, maker, wholeTexture, circuit);
	}

	/** The same looks, drawn as one block carved to its shape, or as tiny blocks. */
	public Looks withWholeTexture(boolean whole) {
		return new Looks(off, powered, handled, handledPowered, handle, function, maker, whole, circuit);
	}

	/** How many cells one copy of a texture spans when it is drawn: the whole block, or each cell. */
	public int textureSpan() {
		return wholeTexture ? off.n() : 1;
	}

	/** A chip: a circuit whose every combination of inputs was tried at the bench; see {@link Circuit}. */
	public boolean isChip() {
		return circuit.isPresent();
	}

	public boolean respondsToRedstone() {
		return powered.isPresent();
	}

	/**
	 * Whether it has a handle to work. A miniature has a handle or a function, never both; one made
	 * with both before that was settled keeps its function and what it holds, and its handle's
	 * looks stay in its data unused.
	 */
	public boolean hasHandle() {
		return handled.isPresent() && function.isEmpty();
	}

	public boolean hasFunction() {
		return function.isPresent();
	}

	/** Whether what it works as is worn on the head: the miniature, worn, is that. */
	public boolean worn() {
		return function.map(Worn::fits).orElse(false);
	}

	/** Whether what it works as is a weapon: the miniature, held, is that. */
	public boolean wielded() {
		return function.map(Wielded::fits).orElse(false);
	}

	/** Whether what it works as keeps things in it: a chest, a furnace, a jukebox. */
	public boolean keepsThings() {
		return function.map(Functions::keepsThings).orElse(false);
	}

	public boolean isSlab() {
		return off.isSlab();
	}

	/** The look for this moment: the nearest one captured, falling back to as built. */
	public Miniature look(boolean isPowered, boolean isHandled) {
		if (isHandled && isPowered && hasHandle() && handledPowered.isPresent()) return handledPowered.get();
		if (isHandled && hasHandle()) return handled.get();
		if (isPowered && powered.isPresent()) return powered.get();
		return off;
	}

	/** Which of the four this is, for keeping one shape per look. */
	public static int index(boolean isPowered, boolean isHandled) {
		return (isPowered ? 1 : 0) | (isHandled ? 2 : 0);
	}

	// --- On an item ---

	public static Optional<Looks> of(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? Optional.empty() : of(data);
	}

	public static Optional<Looks> of(CustomData data) {
		CompoundTag root = data.copyTag();
		Optional<Miniature> off = Miniature.of(data);
		if (off.isEmpty()) return Optional.empty();
		Optional<Extras> read = Extras.CODEC.parse(NbtOps.INSTANCE, root).result();
		boolean whole = root.getCompound(Miniature.KEY).flatMap(cells -> cells.getInt(TEXTURE_SPAN)).orElse(1) > 1;
		if (read.isEmpty()) return Optional.of(plain(off.get()).withWholeTexture(whole));
		Extras extras = read.get();
		Optional<Item> function = extras.function();
		if (function.isEmpty() && extras.storage() > 0) {
			function = Optional.of(off.get().palette().stream().anyMatch(state -> state.is(Blocks.BARREL))
				&& off.get().palette().stream().noneMatch(state -> state.is(Blocks.CHEST)) ? Items.BARREL : Items.CHEST);
		}
		return Optional.of(new Looks(off.get(), extras.powered(), extras.handled(), extras.handledPowered(), extras.handle(), function, extras.maker(), whole, extras.circuit()));
	}

	/** Whether all of it can be read here: not where it is built of, or works as, what a mod now missing added. */
	static boolean readable(CustomData data) {
		return Miniature.of(data).isPresent() && Extras.CODEC.parse(NbtOps.INSTANCE, data.copyTag()).isSuccess();
	}

	public CustomData toData() {
		CompoundTag root = off.toData().copyTag();
		Tag extras = Extras.CODEC.encodeStart(NbtOps.INSTANCE, new Extras(powered, handled, handledPowered, handle, function, 0, maker, circuit)).getOrThrow();
		if (extras instanceof CompoundTag more) root.merge(more);
		if (wholeTexture) root.getCompound(Miniature.KEY).ifPresent(cells -> cells.putInt(TEXTURE_SPAN, textureSpan()));
		return CustomData.of(root);
	}

	public ItemStack toItem() {
		ItemStack stack = new ItemStack(Main.MINIATURE_ITEM);
		stack.set(DataComponents.CUSTOM_DATA, toData());
		carriedLight().ifPresent(light -> stack.set(DataComponents.BLOCK_STATE, light));
		return stack;
	}

	/** What a card says of its light, if it gives any; its item says so by itself, where Pandorical shows it. */
	public Optional<String> lightNote() {
		if (off.light() > 0) return Optional.of("gives off light");
		return java.util.stream.Stream.of(powered, handled, handledPowered).flatMap(Optional::stream).anyMatch(look -> look.light() > 0)
			? Optional.of("gives off light when worked") : Optional.empty();
	}

	/**
	 * The light it gives as built, put on the item as the block state it would be placed in, for
	 * one that gives any: that is where a carried item's light is read from (Pandorical's dynamic
	 * lights, as for a light block's level), so a bright miniature held or worn lights what is
	 * around it as a torch does. Placing it sets its light from its look again regardless.
	 */
	public Optional<BlockItemStateProperties> carriedLight() {
		int light = off.light();
		return light > 0 ? Optional.of(BlockItemStateProperties.EMPTY.with(MiniatureBlock.LIGHT, light)) : Optional.empty();
	}
}
