package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.api.MinicraftApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Another mod clears cells from a placed miniature, as a fuse built inside one blows: the cells
 * picked out go in every look, the rest stay, its version changes, and the item it breaks back
 * into is the build as it is now. Nothing picked out, nothing changes. One cell cleared by its place
 * in the world goes alone, however the miniature is turned.
 */
public final class CellsRemoved implements FabricClientGameTest {
	private static final int N = 4;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(3);

			// A bottom row of gold with an iron chain in it.
			long before = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				byte[] cells = new byte[N * N * N];
				for (int x = 0; x < N; x++) cells[x] = 1;
				cells[1] = 2;
				ItemStack item = new Miniature(N, List.of(Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.IRON_CHAIN.defaultBlockState()), cells).toItem();
				level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState());
				MiniatureBlockEntity entity = (MiniatureBlockEntity) level.getBlockEntity(at);
				entity.applyComponentsFromItemStack(item);
				return entity.version();
			});

			int none = server.computeOnServer(s -> MinicraftApi.removeCells(s.overworld(), at, state -> state.is(Blocks.DIAMOND_BLOCK)));
			check(none == 0, "clearing cells that are not there cleared " + none);

			int removed = server.computeOnServer(s -> MinicraftApi.removeCells(s.overworld(), at, state -> state.is(Blocks.IRON_CHAIN)));
			check(removed == 1, "clearing the one chain cell cleared " + removed);
			int[] left = server.computeOnServer(s -> {
				MinicraftApi.Cells cells = MinicraftApi.cells(s.overworld(), at).orElseThrow();
				int chains = 0, gold = 0;
				for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) {
					BlockState state = cells.at(x, y, z);
					if (state.is(Blocks.IRON_CHAIN)) chains++;
					if (state.is(Blocks.GOLD_BLOCK)) gold++;
				}
				return new int[] {chains, gold};
			});
			check(left[0] == 0 && left[1] == N - 1, "after clearing the chain: " + left[0] + " chains, " + left[1] + " gold");
			long after = server.computeOnServer(s -> ((MiniatureBlockEntity) s.overworld().getBlockEntity(at)).version());
			check(after != before, "clearing cells did not change the miniature's version");

			boolean kept = server.computeOnServer(s -> {
				MiniatureBlockEntity entity = (MiniatureBlockEntity) s.overworld().getBlockEntity(at);
				Miniature off = Looks.of(entity.collectComponents().get(DataComponents.CUSTOM_DATA)).orElseThrow().off();
				for (int x = 0; x < N; x++) if (off.at(x, 0, 0).is(Blocks.IRON_CHAIN)) return false;
				return true;
			});
			check(kept, "the item the miniature breaks into still has the chain");

			// One cell cleared by where it stands in the world, from a miniature turned to face east:
			// the chain asked for goes, the other chain stays, and a gold cell is not picked out.
			BlockPos turned = at.east(2);
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				byte[] cells = new byte[N * N * N];
				for (int x = 0; x < N; x++) cells[x] = 1;
				cells[1] = 2;
				cells[3] = 2;
				ItemStack item = new Miniature(N, List.of(Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.IRON_CHAIN.defaultBlockState()), cells).toItem();
				level.setBlockAndUpdate(turned, Main.MINIATURE.defaultBlockState().setValue(MiniatureBlock.FACING, Direction.EAST));
				((MiniatureBlockEntity) level.getBlockEntity(turned)).applyComponentsFromItemStack(item);
			});
			int[][] chains = server.computeOnServer(s -> {
				MinicraftApi.Cells cells = MinicraftApi.cells(s.overworld(), turned).orElseThrow();
				List<int[]> found = new java.util.ArrayList<>();
				for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) {
					if (cells.at(x, y, z).is(Blocks.IRON_CHAIN)) found.add(new int[] {x, y, z});
				}
				return found.toArray(new int[0][]);
			});
			check(chains.length == 2, "the turned miniature reads " + chains.length + " chain cells, not 2");
			int[] gone = chains[0], stays = chains[1];
			boolean gold = server.computeOnServer(s -> MinicraftApi.removeCell(s.overworld(), turned, stays[0], stays[1], stays[2], state -> state.is(Blocks.GOLD_BLOCK)));
			check(!gold, "a chain cell was cleared by asking for gold");
			boolean went = server.computeOnServer(s -> MinicraftApi.removeCell(s.overworld(), turned, gone[0], gone[1], gone[2], state -> state.is(Blocks.IRON_CHAIN)));
			boolean[] now = server.computeOnServer(s -> {
				MinicraftApi.Cells cells = MinicraftApi.cells(s.overworld(), turned).orElseThrow();
				return new boolean[] {cells.at(gone[0], gone[1], gone[2]).is(Blocks.IRON_CHAIN), cells.at(stays[0], stays[1], stays[2]).is(Blocks.IRON_CHAIN)};
			});
			check(went && !now[0] && now[1], "clearing one chain cell by its place: cleared " + went + ", that chain still there " + now[0]
				+ ", the other still there " + now[1]);
		}
		context.waitTicks(10);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
