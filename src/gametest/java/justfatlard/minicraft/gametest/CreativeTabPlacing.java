package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.pandorical.gametest.CreativePlacing;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Items;

/**
 * The Miniature Bench sits in Functional Blocks straight after the loom, the last of vanilla's
 * worktables, and the mod has no creative tab of its own. The mod gives a bare miniature no entry:
 * with no build on it, it has nothing to place.
 */
public final class CreativeTabPlacing implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> CreativePlacing.check(session, Main.MOD_ID)
			.after(CreativeModeTabs.FUNCTIONAL_BLOCKS, Items.LOOM, Main.BENCH_ITEM)
			.verify());
		System.out.println("[minicraft test] PASSED CreativeTabPlacing");
	}
}
