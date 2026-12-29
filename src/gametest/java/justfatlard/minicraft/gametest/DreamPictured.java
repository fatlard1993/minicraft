package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The site's picture of the dream: a miniature the dream itself hid, found where it stands on its
 * island, with the islands behind. Taken only with -Ppictures; {@code site/shots/take} runs it.
 */
public final class DreamPictured implements FabricClientGameTest {
	private record View(Vec3 eye, Vec3 at, double far) {}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 20261220L)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			// The two commands the pages tell a reader to type, as they are written there.
			server.runCommand("execute as @p run pandorical settings");
			context.waitFor(client -> client.gui.screen() != null);
			context.setScreen(() -> null);
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard dreamMinutes 20");
			String minutes = server.computeOnServer(s -> justfatlard.pandorical.settings.ServerSettings.get(s).get(Main.MOD_ID + ":dreamMinutes"));
			if (!"20".equals(minutes)) throw new AssertionError("the command on the pages did not set the length of a dream: " + minutes);
			Pictures.stage(context, server, Pictures.MORNING);
			server.runOnServer(s -> {
				connection.getServerPlayer().setGameMode(GameType.SURVIVAL);
				if (!PandoricalApi.dreams().dreamNow(connection.getServerPlayer(), Dreaming.ISLANDS)) throw new AssertionError("could not fall into the dream");
			});
			context.waitTicks(100);
			server.runOnServer(s -> connection.getServerPlayer().setGameMode(GameType.SPECTATOR));
			Pictures.settle(context, connection);

			// Of every miniature in the land around, the ones with the longest open view past them; the rest of the few are to choose from.
			List<View> views = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel dream = player.level();
				List<View> best = new ArrayList<>();
				int found = 0;
				for (int cx = -9; cx <= 9; cx++) for (int cz = -9; cz <= 9; cz++) {
					int x = player.chunkPosition().x() + cx, z = player.chunkPosition().z() + cz;
					if (!dream.hasChunk(x, z)) continue;
					for (BlockEntity entity : dream.getChunk(x, z).getBlockEntities().values()) {
						if (!(entity instanceof MiniatureBlockEntity) || !entity.getBlockState().is(Main.MINIATURE)) continue;
						found++;
						View here = view(dream, player, entity.getBlockPos());
						if (here != null) best.add(here);
					}
				}
				System.out.println("[minicraft pictures] miniatures in the dream around: " + found + ", in the open: " + best.size());
				best.sort(Comparator.comparingDouble(View::far).reversed());
				return List.copyOf(best.subList(0, Math.min(6, best.size())));
			});
			if (views.isEmpty()) throw new AssertionError("no miniature in the dream stands in the open");
			Builds.handsOff(server, connection, true);
			for (int i = views.size() - 1; i >= 0; i--) {
				View view = views.get(i);
				server.runOnServer(s -> {
					Vec3 way = view.at().subtract(view.eye());
					connection.getServerPlayer().connection.teleport(view.eye().x, view.eye().y - 1.62, view.eye().z,
						(float) -Math.toDegrees(Math.atan2(way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z))));
				});
				context.waitTicks(40);
				Pictures.shoot(context, connection, "a-miniature-in-a-dream" + (i == 0 ? "" : "-" + (i + 1)));
			}
		}
	}

	private static View view(ServerLevel dream, ServerPlayer player, BlockPos at) {
		Vec3 middle = Vec3.atCenterOf(at);
		View best = null;
		for (int turn = 0; turn < 360; turn += 30) {
			Vec3 back = Vec3.directionFromRotation(0, turn);
			Vec3 eye = middle.add(back.scale(2.6)).add(0, 1.1, 0);
			Vec3 over = middle.add(0, 0.9, 0);
			if (!open(dream, player, eye, over) || !dream.getBlockState(BlockPos.containing(eye)).isAir()) continue;
			Vec3 horizon = over.add(back.scale(-90));
			double far = dream.clip(new ClipContext(eye, horizon, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, CollisionContext.empty())).getLocation().distanceTo(eye);
			if (best == null || far > best.far()) best = new View(eye, middle.add(0, 0.35, 0), far);
		}
		return best;
	}

	private static boolean open(ServerLevel dream, ServerPlayer player, Vec3 from, Vec3 to) {
		return dream.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, CollisionContext.empty())).getType() == HitResult.Type.MISS;
	}
}
