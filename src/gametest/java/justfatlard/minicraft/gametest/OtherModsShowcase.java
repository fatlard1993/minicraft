package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.DreamMiniatures;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * The picture for the With other mods page: miniatures other mods make through Minicraft, on a
 * stand together. Back row, a Cloud Kingdoms spire, a Village Castles castle's own model on its
 * plinth, a castle keep and a pirate sloop; front row, a cloud with a lily pond, a Pillager Pirates
 * ship in a bottle, and Village Mail's mailbox and pile of parcels.
 *
 * <p>Each is made the way its mod makes it: the templates the mods ship for the dream, stood as a
 * structure stands them; the ship in a bottle by Pillager Pirates' own call, from a ship it draws;
 * and the castle model from a castle raised by Village Castles' own command, out of shot behind the
 * camera, then moved onto the stand. The four mods are loaded only in a pictures run (see
 * build.gradle), so without -Ppictures, or without any of them built beside Minicraft, nothing is
 * taken.
 */
public final class OtherModsShowcase implements FabricClientGameTest {
	private static final long SEED = 20261220L;
	private static final List<String> MODS = List.of("cloud-kingdoms-justfatlard", "village-castles", "pillager-pirates-justfatlard", "village-mail");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		for (String mod : MODS) {
			if (!FabricLoader.getInstance().isModLoaded(mod)) {
				System.out.println("[minicraft-test] other mods showcase: " + mod + " is not loaded, so the picture is not taken");
				return;
			}
		}
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));

			// Level plains near spawn, the player taken there first, since the height of a column is
			// only known once its chunk is loaded.
			BlockPos flat = server.computeOnServer(s -> {
				BlockPos from = connection.getServerPlayer().blockPosition();
				BlockPos found = Pictures.flattest(s.overworld(), from, "minecraft:plains", 160, 24);
				return found != null ? found : from;
			});
			server.runCommand("tp @a " + flat.getX() + " " + (flat.getY() + 4) + " " + (flat.getZ() + 6));
			context.waitTicks(40);
			BlockPos stand = server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				for (int cx = -1; cx <= 1; cx++) for (int cz = -1; cz <= 1; cz++) level.getChunk((flat.getX() >> 4) + cx, (flat.getZ() >> 4) + cz);
				BlockPos ground = Pictures.ground(level, flat.getX(), flat.getZ());
				Pictures.clearAround(level, ground, 14, 12);
				// A level patch of grass with a stand of polished andesite on it, a step up for the back row.
				for (int x = -7; x <= 7; x++) for (int z = -6; z <= 8; z++) {
					level.setBlock(ground.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
					for (int y = 0; y <= 6; y++) level.setBlock(ground.offset(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
				for (int x = -3; x <= 2; x++) for (int z = -2; z <= 1; z++) {
					level.setBlock(ground.offset(x, -1, z), Blocks.POLISHED_ANDESITE.defaultBlockState(), Block.UPDATE_ALL);
				}
				for (int x = -2; x <= 1; x++) level.setBlock(ground.offset(x, 0, -1), Blocks.POLISHED_ANDESITE.defaultBlockState(), Block.UPDATE_ALL);
				return ground;
			});
			// Columns west to east; the back row stands a block up, on the step.
			BlockPos[] back = new BlockPos[4], front = new BlockPos[4];
			for (int i = 0; i < 4; i++) {
				back[i] = stand.offset(i - 2, 1, -1);
				front[i] = stand.offset(i - 2, 0, 0);
			}

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				DreamMiniatures.standAt(level, back[0], "template:cloud-kingdoms-justfatlard:structure/dream/cloud_spire.nbt");
				DreamMiniatures.standAt(level, back[2], "template:village-castles:structure/dream/castle_keep.nbt");
				DreamMiniatures.standAt(level, back[3], "template:pillager-pirates-justfatlard:structure/dream/pirate_sloop.nbt");
				DreamMiniatures.standAt(level, front[0], "template:cloud-kingdoms-justfatlard:structure/dream/cloud_tarn.nbt");
				DreamMiniatures.standAt(level, front[2], "template:village-mail:structure/dream/mailbox.nbt");
				DreamMiniatures.standAt(level, front[3], "template:village-mail:structure/dream/parcels.nbt");
				shipInABottle(level, front[1]);
			});

			// A castle raised by Village Castles behind where the camera will stand, its model stood in it by Minicraft.
			BlockPos castle = stand.offset(0, 0, 70);
			server.runCommand("execute as @p positioned " + castle.getX() + " " + stand.getY() + " " + castle.getZ() + " run village-castles villager small plains 7");
			BlockPos model = null;
			for (int tick = 0; tick < 600 && model == null; tick += 10) {
				context.waitTicks(10);
				model = server.computeOnServer(s -> findMiniature(s.overworld(), castle, 40, stand));
			}
			if (model == null) throw new AssertionError("the castle raised for the picture has no model in it");
			BlockPos found = model;
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				if (!(level.getBlockEntity(found) instanceof MiniatureBlockEntity miniature)) return;
				ItemStack item = new ItemStack(Main.MINIATURE_ITEM);
				item.applyComponents(miniature.collectComponents());
				MiniatureBlock.stand(level, back[1], item);
			});

			for (int tick = 0; tick < 400; tick += 10) {
				if (server.computeOnServer(s -> allStanding(s.overworld(), back) && allStanding(s.overworld(), front))) break;
				context.waitTicks(10);
			}
			if (!server.computeOnServer(s -> allStanding(s.overworld(), back) && allStanding(s.overworld(), front))) {
				throw new AssertionError("not every miniature stood on the stand");
			}

			// The two ships turned side on to the camera, as a player turns one by placing it facing across.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (BlockPos ship : new BlockPos[] {front[1], back[3]}) {
					if (!(level.getBlockEntity(ship) instanceof MiniatureBlockEntity miniature)) continue;
					ItemStack item = new ItemStack(Main.MINIATURE_ITEM);
					item.applyComponents(miniature.collectComponents());
					level.setBlock(ship, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
					var turned = Main.MINIATURE.defaultBlockState().setValue(MiniatureBlock.FACING, Direction.EAST);
					level.setBlock(ship, turned, Block.UPDATE_ALL);
					if (level.getBlockEntity(ship) instanceof MiniatureBlockEntity placed) placed.applyComponentsFromItemStack(item);
					Main.MINIATURE.setPlacedBy(level, ship, turned, null, item);
				}
			});
			context.waitTicks(20);

			Pictures.stage(context, server, Pictures.AFTERNOON);
			Vec3 middle = new Vec3(stand.getX(), stand.getY() + 0.7, stand.getZ());
			Pictures.look(server, middle.add(0, 1.9, 3.6), middle);
			context.waitTicks(20);
			Pictures.shoot(context, connection, "other-mods-miniatures");
		}
	}

	private static void shipInABottle(ServerLevel level, BlockPos at) {
		try {
			Class<?> type = Class.forName("justfatlard.pillager_pirates.ship.ShipType");
			Object ship = type.getMethod("byId", String.class).invoke(null, "brigantine");
			Class<?> blueprint = Class.forName("justfatlard.pillager_pirates.ship.Blueprint");
			Object drawn = Class.forName("justfatlard.pillager_pirates.ship.Shipwright").getMethod("draw", type, long.class).invoke(null, ship, 7L);
			Class.forName("justfatlard.pillager_pirates.integration.MinicraftModels")
				.getMethod("shipInABottle", LevelAccessor.class, BlockPos.class, blueprint, type).invoke(null, level, at, drawn, ship);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pillager Pirates could not make a ship in a bottle", e);
		}
	}

	private static boolean allStanding(ServerLevel level, BlockPos[] spots) {
		for (BlockPos spot : spots) if (!level.getBlockState(spot).is(Main.MINIATURE)) return false;
		return true;
	}

	/** The first miniature standing within {@code reach} of a spot, any height, and not on the stand; null if none yet. */
	private static BlockPos findMiniature(ServerLevel level, BlockPos around, int reach, BlockPos stand) {
		for (int cx = (around.getX() - reach) >> 4; cx <= (around.getX() + reach) >> 4; cx++) {
			for (int cz = (around.getZ() - reach) >> 4; cz <= (around.getZ() + reach) >> 4; cz++) {
				if (!level.hasChunk(cx, cz)) continue;
				for (BlockEntity entity : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (entity instanceof MiniatureBlockEntity && entity.getBlockPos().distManhattan(stand) > 12) return entity.getBlockPos();
				}
			}
		}
		return null;
	}
}
