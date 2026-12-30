package justfatlard.minicraft.gametest;

import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A player who cannot be shown the bench's screens loses nothing into it: whatever they click it with stays in hand. */
public final class BenchTurnsAway implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			server.runCommand("gamemode survival @a");
			List<String> taken = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				BlockPos bench = player.blockPosition().east(2);
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				int plot = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
				Ledger.get(s).setSize(plot, 4);
				BlockState stone = Blocks.STONE.defaultBlockState();
				ItemStack miniature = justfatlard.minicraft.Looks.plain(Behaviours.mini(4, 4, List.of(new Behaviours.Cell(0, 0, 0, stone)))).toItem();

				List<String> lost = new ArrayList<>();
				try (AsVanilla screenless = AsVanilla.screenless(player)) {
					for (ItemStack held : List.of(new ItemStack(Items.STONE, 5), new ItemStack(Items.CHEST, 2), miniature)) {
						if (click(player, bench, held) != held.getCount()) lost.add(held.getHoverName().getString());
					}
				}
				if (!Ledger.get(s).project(plot).materials().isEmpty()) lost.add("materials on the bench");
				// The same click from a player who can be shown the bench does load it.
				if (click(player, bench, new ItemStack(Items.STONE, 5)) != 4) throw new AssertionError("a player with Pandorical loads nothing by clicking, so this shows nothing");
				return lost;
			});
			if (!taken.isEmpty()) throw new AssertionError("the bench took from a player who cannot open it: " + taken);
		}
		System.out.println("[minicraft test] PASSED BenchTurnsAway");
	}

	private static int click(ServerPlayer player, BlockPos bench, ItemStack held) {
		player.setItemInHand(InteractionHand.MAIN_HAND, held.copy());
		player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(bench).add(-0.5, 0, 0), Direction.WEST, bench, false));
		int left = player.getMainHandItem().getCount();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return left;
	}
}
