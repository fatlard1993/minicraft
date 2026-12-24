package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;
import java.util.List;

/**
 * The displays standing in for a miniature's cells stand only while a player whose client cannot
 * draw it is near: none for a client that draws it, up when one that cannot comes near, down when
 * it goes, and never the anchor with them, which the client that can draws from.
 */
public final class FiguresOnlyWhenNeeded implements FabricClientGameTest {
	private static final int CELLS = 8;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			context.waitTicks(110);
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(3);
			byte[] cells = new byte[CELLS];
			Arrays.fill(cells, (byte) 1);
			Looks looks = Looks.plain(new Miniature(2, List.of(Blocks.STONE.defaultBlockState()), cells));
			server.runOnServer(s -> MiniatureBlock.stand(s.overworld(), at, looks.toItem()));
			context.waitTicks(15);
			expect(server, at, 0, "with only a client that draws it near");

			AsVanilla vanilla = server.computeOnServer(s -> new AsVanilla(connection.getServerPlayer()));
			context.waitTicks(15);
			expect(server, at, CELLS, "with a client near that cannot draw it");
			BlockPos beside = at.east(2);
			server.runOnServer(s -> MiniatureBlock.stand(s.overworld(), beside, looks.toItem()));
			expect(server, beside, CELLS, "placed beside a client that cannot draw it");

			// Gone past the far edge, with the miniature's chunk still loaded, and back.
			server.runOnServer(s -> connection.getServerPlayer().teleportTo(at.getX() + 90, at.getY() + 40, at.getZ()));
			context.waitTicks(15);
			check(server.computeOnServer(s -> s.overworld().isLoaded(at)), "the miniature's chunk unloaded, so nothing here is checked");
			expect(server, at, 0, "once that client had gone");
			server.runOnServer(s -> connection.getServerPlayer().teleportTo(at.getX() - 3, at.getY(), at.getZ()));
			context.waitTicks(15);
			expect(server, at, CELLS, "once that client was back");

			server.runOnServer(s -> vanilla.close());
			context.waitTicks(15);
			expect(server, at, 0, "once nobody near needed them");
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
			context.waitTicks(3);
			check(count(server, at, MiniatureBlockEntity.ANCHOR_TAG) == 0, "its anchor outlived the block");
		}
		System.out.println("[minicraft-test] figures only when needed passed");
	}

	private static void expect(TestServerContext server, BlockPos at, int figures, String when) {
		int standing = count(server, at, MiniatureBlockEntity.FIGURE_TAG);
		check(standing == figures, when + ", " + standing + " figures stand, not " + figures);
		int anchors = count(server, at, MiniatureBlockEntity.ANCHOR_TAG);
		check(anchors == 1, when + ", it has " + anchors + " anchors, not one");
	}

	private static int count(TestServerContext server, BlockPos at, String tag) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(0.01),
			piece -> piece.entityTags().contains(tag) && !piece.isRemoved()).size());
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
