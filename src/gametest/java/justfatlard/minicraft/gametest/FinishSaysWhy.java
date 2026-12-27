package justfatlard.minicraft.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.BenchScreen;
import justfatlard.minicraft.ConstructScreen;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * Finish pressed and turned down says why on the screen it reopens: told over the hotbar alone,
 * the reason is hidden under that screen and the press seems to do nothing. A sword in the
 * functional slot with a side set to in makes a chip that cannot also be a sword, and the screen
 * names the side.
 */
public final class FinishSaysWhy implements FabricClientGameTest {
	/** What a 1080p window holds from top to bottom at GUI scale 4. */
	private static final int SMALLEST = 270;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		for (int window : new int[] {240, SMALLEST, 360, 1080}) for (int lines = 0; lines <= 40; lines++) {
			int listed = ConstructScreen.listed(lines, window), height = ConstructScreen.height(lines, listed);
			check(height <= window, "building a miniature of " + lines + " materials full size takes a screen " + height + " tall, in a window of " + window);
			check(listed == lines || listed >= 1 && listed < lines, "of " + lines + " materials " + listed + " are listed");
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(2));

			server.runOnServer(s -> {
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				int plot = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
				Ledger ledger = Ledger.get(s);
				ledger.setSize(plot, 4);
				ServerLevel workshop = Workshop.level(s);
				Workshop.prepare(workshop, plot, 4);
				workshop.setBlock(Workshop.origin(plot), Blocks.STONE.defaultBlockState(), 2);
				ledger.setFunction(plot, new ItemStack(Items.COPPER_SWORD));
				ledger.setPin(plot, Direction.UP, Ledger.Pin.IN);
				BenchScreen.open(connection.getServerPlayer(), s.overworld(), bench);
			});
			context.waitTicks(10);
			check(server.computeOnServer(s -> BenchScreen.noticeShown(connection.getServerPlayer())).isEmpty(), "the bench says something before anything was pressed");

			int quiet = server.computeOnServer(s -> BenchScreen.heightShown(connection.getServerPlayer()));
			int window = context.computeOnClient(client -> client.gui.screen().height);
			check(quiet > 0 && quiet <= Math.min(window, SMALLEST), "the bench screen is " + quiet + " tall, in a window of " + window + "; a full HD one at its largest scale holds " + SMALLEST);

			AbstractButton finish = context.computeOnClient(client -> {
				if (client.gui.screen() == null) throw new AssertionError("no screen is open");
				return client.gui.screen().children().stream()
					.filter(child -> child instanceof AbstractButton b && b.isVisible() && b.getMessage().getString().equals("Finish"))
					.map(child -> (AbstractButton) child).findFirst()
					.orElseThrow(() -> new AssertionError("the bench has no Finish button"));
			});
			context.runOnClient(client -> finish.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false)));
			context.waitTicks(10);

			String said = server.computeOnServer(s -> BenchScreen.noticeShown(connection.getServerPlayer()));
			check(said.contains("chip") && said.contains("(U)") && said.contains("Copper Sword"), "the reopened screen says \"" + said + "\", not why the sword would not finish");
			check(context.computeOnClient(client -> client.gui.screen() != null), "the bench screen did not reopen");
			int saying = server.computeOnServer(s -> BenchScreen.heightShown(connection.getServerPlayer()));
			check(saying == quiet, "the bench screen grew from " + quiet + " to " + saying + " tall to say something");
			context.takeScreenshot("bench-says-why");
			context.waitTicks(100 + 2 * said.length() + 10);
			check(server.computeOnServer(s -> BenchScreen.noticeShown(connection.getServerPlayer())).isEmpty(), "what the bench said never gives its place back to the build");
			context.takeScreenshot("bench-said-why");
			context.setScreen(() -> null);
			context.waitTicks(5);
		}
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
