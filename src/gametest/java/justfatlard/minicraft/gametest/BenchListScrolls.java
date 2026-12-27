package justfatlard.minicraft.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.BenchScreen;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

/**
 * The bench's materials list, longer than it shows, scrolls by buttons beside it: rows of icons and
 * words give a pad's pointer and the keyboard nothing to land on, so the buttons are the way down
 * it. Down walks to the end and stops, up walks back.
 */
public final class BenchListScrolls implements FabricClientGameTest {
	private static final List<Item> LOADED = List.of(Items.OAK_PLANKS, Items.STONE, Items.COBBLESTONE, Items.BRICKS, Items.GLASS);
	private static final String UP = "^";
	private static final String DOWN = "v";

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(2));

			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				int plot = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
				Ledger.get(s).setSize(plot, 4);
				for (Item item : LOADED) {
					player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(item));
					if (!Bench.load(player, s.overworld(), bench, player.getMainHandItem())) throw new AssertionError(item + " would not load");
				}
				if (Ledger.get(s).project(plot).materials().size() != LOADED.size()) {
					throw new AssertionError("the bench holds " + Ledger.get(s).project(plot).materials() + ", not five kinds");
				}
				BenchScreen.open(player, s.overworld(), bench);
			});
			context.waitTicks(10);

			// A window too low for the whole bench has a row less.
			int shown = context.computeOnClient(client -> client.gui.screen().height) < 262 ? 2 : 3;
			check(!active(context, UP), "the list's up button can be pressed at its top");
			check(active(context, DOWN), "the list's down button cannot be pressed, with more rows below");
			for (int i = 1; i <= LOADED.size() - shown; i++) {
				press(context, DOWN);
				context.waitTicks(5);
				int at = i;
				int now = server.computeOnServer(s -> BenchScreen.materialsScrolledTo(connection.getServerPlayer()));
				check(now == at, "the down button left the list at row " + now + ", not " + at);
			}
			check(!active(context, DOWN), "the down button can still be pressed at the end of the list");
			check(active(context, UP), "the up button cannot be pressed at the end of the list");
			press(context, UP);
			context.waitTicks(5);
			int back = server.computeOnServer(s -> BenchScreen.materialsScrolledTo(connection.getServerPlayer()));
			check(back == LOADED.size() - shown - 1, "the up button left the list at row " + back);
			context.setScreen(() -> null);
			context.waitTicks(5);
		}
	}

	private static AbstractWidget widget(ClientGameTestContext context, String label) {
		return context.computeOnClient(client -> {
			if (client.gui.screen() == null) throw new AssertionError("no screen is open");
			return client.gui.screen().children().stream()
				.filter(child -> child instanceof AbstractWidget w && w.isVisible() && w.getMessage().getString().equals(label))
				.map(child -> (AbstractWidget) child).findFirst()
				.orElseThrow(() -> new AssertionError("the bench has no " + label + " button beside its materials"));
		});
	}

	private static boolean active(ClientGameTestContext context, String label) {
		AbstractWidget widget = widget(context, label);
		return context.computeOnClient(client -> widget.active);
	}

	private static void press(ClientGameTestContext context, String label) {
		AbstractWidget widget = widget(context, label);
		context.runOnClient(client -> ((AbstractButton) widget).onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false)));
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}
}
