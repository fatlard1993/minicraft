package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Miniature;
import justfatlard.pandorical.gametest.Curios;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.trading.MerchantOffer;

import java.nio.ByteBuffer;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A wandering trader's curio can be a miniature, made for that trader and not the next. */
public final class TraderCurio implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			String wrong = world.getServer().computeOnServer(s -> wrong(s.overworld(), world.getConnection().getServerPlayer().blockPosition()));
			if (!wrong.isEmpty()) throw new AssertionError(wrong);
		}
		System.out.println("[minicraft test] PASSED TraderCurio");
	}

	private static String wrong(ServerLevel level, BlockPos at) {
		List<MerchantOffer> offers = Curios.offers(level, at, "minicraft-justfatlard:curio", 40);
		if (offers.size() != 40) return "only " + offers.size() + " of 40 traders had a miniature";
		Set<Object> different = new HashSet<>();
		for (MerchantOffer offer : offers) {
			Miniature miniature = Miniature.of(offer.getResult()).orElse(null);
			if (miniature == null || miniature.isEmpty()) return "a trader's miniature has nothing built in it: " + offer.getResult();
			if (!offer.getResult().has(DataComponents.CUSTOM_NAME)) return "a trader's miniature has no name";
			// By what is built: a record compares its byte array by identity, so equal miniatures would count apart.
			different.add(List.of(miniature.n(), miniature.height(), miniature.palette(), ByteBuffer.wrap(miniature.cells())));
		}
		return different.size() >= 30 ? "" : "40 traders had only " + different.size() + " different miniatures between them";
	}
}
