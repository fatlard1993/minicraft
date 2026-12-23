package justfatlard.minicraft;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;

import java.util.Set;

/**
 * A miniature nobody built, from a cat or a grateful librarian. Each of the game's tables here rolls this mod's table of the same path besides its own, so the
 * odds are data, and the game's own gift comes as often as it did. A table a data pack has rewritten is
 * left as its author wrote it.
 */
final class Finds {
	private Finds() {}

	private static final Set<ResourceKey<LootTable>> TABLES = Set.of(BuiltInLootTables.CAT_MORNING_GIFT, BuiltInLootTables.LIBRARIAN_GIFT);

	static void register() {
		LootTableEvents.MODIFY.register((key, table, source, registries) -> {
			if (!source.isBuiltin() || !TABLES.contains(key)) return;
			ResourceKey<LootTable> ours = ResourceKey.create(Registries.LOOT_TABLE,
				Identifier.fromNamespaceAndPath(Main.MOD_ID, key.identifier().getPath()));
			table.withPool(LootPool.lootPool()
				.add(NestedLootTable.lootTableReference(registries.lookupOrThrow(Registries.LOOT_TABLE).getOrThrow(ours))));
		});
	}
}
