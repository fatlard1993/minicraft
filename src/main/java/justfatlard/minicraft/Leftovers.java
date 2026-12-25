package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a bench holds that is less than a whole block, and the size it is cut to: what a broken
 * bench keeps, carried on its item. A bench with none is a plain one, and stacks with any other.
 */
public record Leftovers(int n, Map<Identifier, Long> cells, Map<Identifier, Ledger.Sliver> slivers) {
	public static final Leftovers NONE = new Leftovers(0, Map.of(), Map.of());

	private static final String KEY = "leftovers";
	/** The most materials named on the item; past that, how many more. */
	private static final int NAMED = 6;

	static final Codec<Leftovers> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.intRange(0, Miniature.MAX_SIZE).fieldOf("n").forGetter(Leftovers::n),
		Codec.unboundedMap(Identifier.CODEC, Codec.LONG).optionalFieldOf("cells", Map.of()).forGetter(Leftovers::cells),
		Codec.unboundedMap(Identifier.CODEC, Ledger.Sliver.CODEC).optionalFieldOf("slivers", Map.of()).forGetter(Leftovers::slivers)
	).apply(instance, Leftovers::new));

	/** What withdrawing every whole block from this project leaves, whether or not that has been done yet. */
	static Leftovers of(Ledger.Project project) {
		Map<Identifier, Long> cells = new LinkedHashMap<>();
		if (project.n > 0) {
			project.budget.forEach((id, held) -> {
				long over = held % project.cellsPerBlock();
				if (over > 0) cells.put(id, over);
			});
		}
		return new Leftovers(project.n, cells, new LinkedHashMap<>(project.slivers));
	}

	static Leftovers of(CustomData data) {
		if (data == null) return NONE;
		return data.copyTag().getCompound(KEY).flatMap(tag -> CODEC.parse(NbtOps.INSTANCE, tag).result()).orElse(NONE);
	}

	public boolean isEmpty() {
		return cells.isEmpty() && slivers.isEmpty();
	}

	/** Onto the bench's item, with a line for each material; nothing at all when there is nothing. */
	void put(DataComponentMap.Builder components) {
		if (isEmpty()) return;
		CompoundTag root = new CompoundTag();
		root.put(KEY, CODEC.encodeStart(NbtOps.INSTANCE, this).getOrThrow());
		components.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
		components.set(DataComponents.LORE, new ItemLore(lines()));
	}

	private List<Component> lines() {
		Style plain = Style.EMPTY.withItalic(false).withColor(ChatFormatting.GRAY);
		Set<Identifier> ids = new LinkedHashSet<>(cells.keySet());
		ids.addAll(slivers.keySet());
		List<Component> lines = new ArrayList<>();
		int more = 0;
		for (Identifier id : ids) {
			Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
			if (item == null) continue;
			if (lines.size() == NAMED) {
				more++;
				continue;
			}
			Component name = new ItemStack(item).getHoverName();
			Long held = cells.get(id);
			lines.add((held == null
				? Component.translatableWithFallback("minicraft-justfatlard.leftovers.sliver", "%s: a sliver", name)
				: Component.translatableWithFallback("minicraft-justfatlard.leftovers.cells", "%s: %s of %s cells", name, held, (long) n * n * n))
				.withStyle(plain));
		}
		if (more > 0) lines.add(Component.translatableWithFallback("minicraft-justfatlard.leftovers.more", "and %s more", more).withStyle(plain));
		return lines;
	}
}
