package justfatlard.minicraft.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.PlayerInventoryApi;
import justfatlard.pandorical.api.RealmApi;
import net.fabricmc.api.ModInitializer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Set;

/**
 * What the tests stand in for at init: a world another mod holds the player's things in (as an
 * arena or the classroom does), and a slot another mod adds to the inventory (as Map++ does).
 */
public final class TestRealms implements ModInitializer {
	public static final ResourceKey<Level> HELD = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath("minicraft-gametest", "held_standin"));
	public static final Identifier POCKET = Identifier.fromNamespaceAndPath("minicraft-gametest", "pocket");

	@Override
	public void onInitialize() {
		PandoricalApi.realms().register(RealmApi.Realm.covering(Identifier.fromNamespaceAndPath("minicraft-gametest", "held"),
			Component.literal("the held stand-in"), Set.of(HELD), RealmApi.Trait.HOLDS_PACK));
		PandoricalApi.playerInventory().registerSlots(POCKET, List.of(
			new PlayerInventoryApi.SlotEntry(0, 77, 44, stack -> true, null)));
	}
}
