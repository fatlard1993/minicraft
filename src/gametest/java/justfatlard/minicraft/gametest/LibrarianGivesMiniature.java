package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.pandorical.gametest.LootFinds;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A librarian gives a hero of the village a miniature now and then, not the same one twice, and what the game gives as often as ever. */
public final class LibrarianGivesMiniature implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			String wrong = world.getServer().computeOnServer(s -> wrong(s.overworld(), world.getConnection().getServerPlayer().blockPosition()));
			if (!wrong.isEmpty()) throw new AssertionError(wrong);
		}
		System.out.println("[minicraft test] PASSED LibrarianGivesMiniature");
	}

	private static String wrong(ServerLevel level, BlockPos at) {
		String wrong = LootFinds.wrong(level, at, BuiltInLootTables.LIBRARIAN_GIFT, Map.of("1 minicraft-justfatlard:miniature", 0.05), 4_000);
		if (!wrong.isEmpty()) return wrong;
		Set<Object> different = new HashSet<>();
		int miniatures = 0;
		for (ItemStack given : LootFinds.rolls(level, at, BuiltInLootTables.LIBRARIAN_GIFT, 800)) {
			if (!given.is(Main.MINIATURE_ITEM)) continue;
			miniatures++;
			Miniature miniature = Miniature.of(given).orElse(null);
			if (miniature == null || miniature.isEmpty()) return "a miniature has nothing built in it: " + given;
			// By what is built: a record compares its byte array by identity, so equal miniatures would count apart.
			different.add(List.of(miniature.n(), miniature.height(), miniature.palette(), ByteBuffer.wrap(miniature.cells())));
		}
		return different.size() > miniatures * 3 / 4 ? "" : miniatures + " miniatures were only " + different.size() + " different ones";
	}
}
