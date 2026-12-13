package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;

/** A miniature with gold in it, worn on the head, is gold to a piglin; one of plain stone is not. */
public final class GoldMiniatureWorn implements FabricClientGameTest {
	private static final int N = 2;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			int plot = server.computeOnServer(s -> {
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				return ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
			});

			List<String> wrong = new ArrayList<>();
			ItemStack gold = finish(server, connection, bench, plot, Blocks.GOLD_BLOCK);
			ItemStack stone = finish(server, connection, bench, plot, Blocks.STONE);
			if (!worn(server, connection, gold)) wrong.add("a miniature with a block of gold in it, worn on the head, is not gold to a piglin");
			if (worn(server, connection, stone)) wrong.add("a miniature of plain stone, worn on the head, is gold to a piglin");
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] gold miniature worn passed");
	}

	private static boolean worn(TestServerContext server, TestServerConnection connection, ItemStack miniature) {
		return server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemSlot(EquipmentSlot.HEAD, miniature.copy());
			boolean safe = PiglinAi.isWearingSafeArmor(player);
			player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
			return safe;
		});
	}

	/** A miniature of the given block and a stone, finished and taken out of the pack. */
	private static ItemStack finish(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, Block block) {
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			if (ledger.project(plot).n() == 0) ledger.setSize(plot, N);
			ServerLevel workshop = Workshop.level(s);
			Workshop.prepare(workshop, plot, N);
			BlockPos box = Workshop.origin(plot);
			workshop.setBlock(box, block.defaultBlockState(), 2);
			workshop.setBlock(box.east(), Blocks.STONE.defaultBlockState(), 2);
		});
		if (!server.computeOnServer(s -> Bench.finish(connection.getServerPlayer(), s.overworld(), bench))) throw new AssertionError("could not finish the miniature");
		ItemStack made = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(i);
			}
			return ItemStack.EMPTY;
		});
		if (made.isEmpty()) throw new AssertionError("no miniature was handed over");
		return made;
	}
}
