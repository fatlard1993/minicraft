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
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * A miniature is drawn once, in the land, with no entity standing for it. One that keeps changing
 * comes out of the land for a structure, and goes back when it has been still. What an older
 * version saved with a chunk is taken away, its miniature there or not. Its chunk unloaded and
 * loaded again, what stands for an older client stands once.
 */
public final class DrawnInTheLand implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			// Sent far off and high up below, and one who dies of the fall is never back.
			server.runCommand("gamemode creative @a");
			context.waitTicks(110);
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(4);
			Looks looks = new Looks(filled(Blocks.STONE), Optional.of(filled(Blocks.GOLD_BLOCK)), Optional.empty(), Optional.empty(), Optional.empty(),
				Optional.empty(), Optional.empty(), false, Optional.empty());
			server.runOnServer(s -> {
				// On solid ground, so the open sky ends in its block and nothing under it is as bright.
				s.overworld().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
				MiniatureBlock.stand(s.overworld(), at, looks.toItem());
			});
			context.waitTicks(20);
			expect(context, server, at, 1, 0, "standing still");
			int sky = server.computeOnServer(s -> s.overworld().getBrightness(LightLayer.SKY, at)), open = server.computeOnServer(s -> s.overworld().getBrightness(LightLayer.SKY, at.above()));
			check(open == 15 && sky == 15, "under a sky of " + open + " it has " + sky + " within: a stair loses none, and one that does is drawn darker");

			// A redstone block coming and going beside it, as from a clock.
			for (int i = 0; i < 4; i++) {
				BlockState beside = (i & 1) == 0 ? Blocks.REDSTONE_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
				server.runOnServer(s -> s.overworld().setBlockAndUpdate(at.north(), beside));
				context.waitTicks(4);
			}
			context.waitTicks(10);
			expect(context, server, at, 0, 1, "changing every few ticks");
			check(context.computeOnClient(client -> client.level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(0.01)).size()) == 1,
				"the client was not told of what its structure hangs from");
			context.waitTicks(200);
			expect(context, server, at, 1, 1, "just back in the land");
			context.waitTicks(30);
			expect(context, server, at, 1, 0, "still again");

			// As the version before saved them: one lot at a miniature, one left where none stands.
			BlockPos bare = at.south(3);
			server.runOnServer(s -> {
				for (BlockPos where : List.of(at, bare)) {
					for (String tag : List.of(MiniatureBlockEntity.FIGURE_TAG, MiniatureBlockEntity.ANCHOR_TAG, "minicraft_other_piece")) {
						Display.BlockDisplay old = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
						old.setPos(Vec3.atLowerCornerOf(where));
						old.addTag(tag);
						s.overworld().addFreshEntity(old);
					}
				}
				Display.BlockDisplay other = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, s.overworld());
				other.setPos(Vec3.atLowerCornerOf(bare));
				s.overworld().addFreshEntity(other);
			});
			context.waitTicks(3);
			expect(context, server, at, 1, 0, "with an older version's pieces taken away");
			check(standing(server, bare) == 1, "where no miniature is, " + standing(server, bare) + " displays stand, not just the one that is nobody's");

			// Out of its chunk and back, for a client that needs an anchor.
			AsVanilla older = server.computeOnServer(s -> AsVanilla.older(connection.getServerPlayer()));
			context.waitTicks(15);
			expect(context, server, at, 1, 1, "with an older Pandorical near");
			awayAndBack(context, server, connection, at);
			int again = standing(server, at);
			check(again == 1, "its chunk loaded again, " + again + " pieces stand for it, not one: " + state(server, connection, at));
			server.runOnServer(s -> older.close());
			context.waitTicks(15);
			check(standing(server, at) == 0, "a piece from before the chunk unloaded was left standing");
			savedDark(context, server, at);
			awayAndBack(context, server, connection, at);
			expect(context, server, at, 1, 0, "its chunk loaded again");
			context.waitTicks(60);
			int lit = server.computeOnServer(s -> s.overworld().getBrightness(LightLayer.SKY, at)), over = server.computeOnServer(s -> s.overworld().getBrightness(LightLayer.SKY, at.above()));
			check(lit == 15, "saved by an older version with a level of its light gone, it has " + lit + " within once its chunk is back, not 15, under " + over + ", with the sky's light ending at " + server.computeOnServer(s -> s.overworld().getChunk(at).getSkyLightSources().getLowestSourceY(at.getX() & 15, at.getZ() & 15)) + " where it stands at " + at.getY() + ": " + state(server, connection, at));
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
			});
			context.waitTicks(10);
			check(context.computeOnClient(client -> drawnIn(at)) == 0, "it is still drawn where it was broken");
		}
		System.out.println("[minicraft-test] drawn in the land passed");
	}

	/** Its block a level darker than the sky over it, as a miniature used to leave it, for its chunk to be saved so. */
	private static void savedDark(ClientGameTestContext context, TestServerContext server, BlockPos at) {
		server.runOnServer(s -> {
			var light = s.overworld().getChunkSource().getLightEngine();
			var section = SectionPos.of(at);
			var sky = light.getLayerListener(LightLayer.SKY).getDataLayerData(section);
			var darker = sky == null ? new DataLayer(15) : sky.copy();
			darker.set(at.getX() & 15, at.getY() & 15, at.getZ() & 15, 14);
			light.queueSectionData(LightLayer.SKY, section, darker);
			s.overworld().getChunk(at).markUnsaved();
		});
		context.waitTicks(10);
		int within = server.computeOnServer(s -> s.overworld().getBrightness(LightLayer.SKY, at));
		check(within == 14, "its block could not be left dark: it has " + within);
	}

	/** Far enough that its chunk unloads, on the server and the client, and back beside it. */
	private static void awayAndBack(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at) {
		Vec3 home = server.computeOnServer(s -> connection.getServerPlayer().position());
		// Out of reach is not yet unloaded: until this one is let go, coming back finds it as it was.
		BlockEntity here = server.computeOnServer(s -> s.overworld().getBlockEntity(at));
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(home.x + 3000, home.y + 60, home.z));
		boolean unloaded = false;
		for (int i = 0; i < 60 && !unloaded; i++) {
			context.waitTicks(20);
			unloaded = server.computeOnServer(s -> {
				// It lets chunks go in what time a tick leaves over, and beside a test client that may be none.
				s.overworld().getChunkSource().save(true);
				return here.isRemoved() && !s.overworld().isLoaded(at);
			});
		}
		check(server.computeOnServer(s -> connection.getServerPlayer().isAlive()), "the player died while away, so nothing here is checked");
		check(unloaded, "the miniature's chunk never unloaded, so nothing here is checked");
		context.waitTicks(20);
		check(context.computeOnClient(client -> drawnIn(at)) == 0, "the client still holds a build in a chunk it let go");
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(home.x, home.y, home.z));
		context.waitTicks(20);
		connection.waitForChunksRender();
		context.waitTicks(40);
	}

	private static Miniature filled(Block block) {
		byte[] cells = new byte[8];
		Arrays.fill(cells, (byte) 1);
		return new Miniature(2, List.of(block.defaultBlockState()), cells);
	}

	private static void expect(ClientGameTestContext context, TestServerContext server, BlockPos at, int drawn, int standing, String when) {
		int drawnNow = context.computeOnClient(client -> drawnIn(at)), standingNow = standing(server, at);
		check(drawnNow == drawn, when + ", the client draws " + drawnNow + " builds in the land there, not " + drawn);
		check(standingNow == standing, when + ", " + standingNow + " entities stand for it, not " + standing);
	}

	/** What the server holds of it, for when it is not what was wanted. */
	private static String state(TestServerContext server, TestServerConnection connection, BlockPos at) {
		return server.computeOnServer(s -> {
			var player = connection.getServerPlayer();
			String of = "player at " + player.blockPosition() + " of " + at + ", alive " + player.isAlive() + ", loaded " + s.overworld().isLoaded(at);
			var entity = s.overworld().getBlockEntity(at);
			if (entity == null) return of + ", no miniature";
			for (String name : List.of("pieces", "older", "looks", "STANDING")) {
				try {
					var field = MiniatureBlockEntity.class.getDeclaredField(name);
					field.setAccessible(true);
					Object value = field.get(entity);
					of += ", " + name + " " + (name.equals("looks") ? value != null : value instanceof java.util.Collection<?> all && !name.equals("pieces") ? all.contains(entity) : value);
				} catch (ReflectiveOperationException e) {
					of += ", no " + name;
				}
			}
			return of;
		});
	}

	private static int standing(TestServerContext server, BlockPos at) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(0.01), piece -> !piece.isRemoved()).size());
	}

	/** Pandorical's client classes are not on this source set's compile path. */
	private static int drawnIn(BlockPos at) {
		try {
			return (int) Class.forName("justfatlard.pandorical.client.cells.LandCells").getMethod("drawnIn", BlockPos.class).invoke(null, at);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pandorical says what is drawn in a block somewhere else now", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
