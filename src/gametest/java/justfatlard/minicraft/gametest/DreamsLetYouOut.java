package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.minicraft.dream.Fading;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.Random;
import java.util.Set;

/**
 * A dreamer walled in digs their way out by hand, and what they dig leaves neither rubble nor
 * experience, though a miniature still comes away whole. The dream ends by itself after its
 * minutes, with their own pack and the miniature back; the next starts afresh, and lands on
 * ground even where every landing has been dug away.
 */
public final class DreamsLetYouOut implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				me.getInventory().clearContent();
				me.getInventory().add(new ItemStack(Items.STONE, 5));
				check(PandoricalApi.dreams().dreamNow(me, Dreaming.ISLANDS), "no landing in the dream");
			});
			context.waitTicks(80);

			// Shut in a box of dirt, looking at its wall.
			BlockPos in = server.computeOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				ServerLevel dream = (ServerLevel) me.level();
				BlockPos at = me.blockPosition().above(20);
				for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 2, 1))) {
					dream.setBlockAndUpdate(pos, pos.getX() == at.getX() && pos.getZ() == at.getZ() && (pos.getY() == at.getY() || pos.getY() == at.getY() + 1)
						? Blocks.AIR.defaultBlockState() : Blocks.DIRT.defaultBlockState());
				}
				me.teleportTo(dream, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.<Relative>of(), 0F, 0F, true);
				return at;
			});
			context.waitTicks(40);
			context.getInput().holdKeyFor(options -> options.keyAttack, 60);
			context.waitTicks(20);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				ServerLevel dream = (ServerLevel) me.level();
				check(Dreaming.isDream(dream), "the dream was left before anything was dug");
				check(dream.getBlockState(in.above().south()).isAir(), "a dreamer walled in cannot dig their way out");
				check(me.getInventory().countItem(Items.DIRT) == 0, "what was dug went into the dreamer's pack");

				BlockPos sculk = in.east(), taken = in.west();
				dream.setBlockAndUpdate(sculk, Blocks.SCULK.defaultBlockState());
				MiniatureBlock.stand(dream, taken, Reveries.made(new Random(3)));
				check(dream.getBlockState(taken).is(Main.MINIATURE), "no miniature stands there: the scene is wrong");
				Block.dropResources(Blocks.SPAWNER.defaultBlockState(), dream, sculk);
				check(me.gameMode.destroyBlock(sculk) && me.gameMode.destroyBlock(taken), "a dreamer could not break them");
				AABB near = new AABB(in).inflate(4);
				check(dream.getEntitiesOfClass(ExperienceOrb.class, near).isEmpty(), "something dug in the dream gave experience");
				var left = dream.getEntitiesOfClass(ItemEntity.class, near);
				check(left.stream().allMatch(item -> item.getItem().is(Main.MINIATURE_ITEM)), "something dug in the dream left rubble");
				// Taken here and now: left to fall, it could go off the island.
				for (ItemEntity item : left) {
					me.getInventory().add(item.getItem().copy());
					item.discard();
				}
			});
			context.waitTicks(20);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(me.getInventory().countItem(Main.MINIATURE_ITEM) == 1, "a miniature broken in the dream did not come away");
				// Nearly all of a dream's ten minutes gone.
				check(me.getAttachedOrElse(Fading.SPENT, 0) > 5, "the dream's time is not counted");
				me.setAttached(Fading.SPENT, 594);
			});
			context.waitTicks(60);
			check(server.computeOnServer(s -> Dreaming.isDream(connection.getServerPlayer().level())), "the dream ended before its time");
			context.waitTicks(100);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(me.level().dimension().equals(Level.OVERWORLD) && !PandoricalApi.dreams().dreaming(me), "the dream did not end when its time was up");
				check(me.getInventory().countItem(Items.STONE) == 5, "the pack did not come back");
				check(me.getInventory().countItem(Main.MINIATURE_ITEM) == 1, "the miniature did not come back");
			});

			// Every landing there is dug away, and into the dream again: on ground all the same, with all its time to run.
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				ServerLevel dream = s.getLevel(Dreaming.DIMENSION);
				check(PandoricalApi.dreams().dreamNow(me, Dreaming.ISLANDS), "no landing in the dream the second time");
				int chunkX = me.blockPosition().getX() >> 4 << 4, chunkZ = me.blockPosition().getZ() >> 4 << 4;
				PandoricalApi.dreams().wake(me, justfatlard.pandorical.api.DreamApi.Waking.PLAYER);
				for (int x = chunkX; x < chunkX + 16; x++) for (int z = chunkZ; z < chunkZ + 16; z++) {
					for (int y = dream.getMinY(); y <= dream.getMaxY(); y++) {
						BlockPos pos = new BlockPos(x, y, z);
						if (!dream.getBlockState(pos).isAir()) dream.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
					}
				}
				for (int i = 0; i < 12; i++) {
					check(PandoricalApi.dreams().dreamNow(me, Dreaming.ISLANDS), "no landing in the dream once dug away");
					BlockPos at = me.blockPosition();
					check(dream.getBlockState(at.below()).isFaceSturdy(dream, at.below(), net.minecraft.core.Direction.UP), "a dreamer landed on nothing at " + at);
					check(me.getAttachedOrElse(Fading.SPENT, 0) == 0, "a new dream started with an old one's time");
					PandoricalApi.dreams().wake(me, justfatlard.pandorical.api.DreamApi.Waking.PLAYER);
				}
			});

			// No end, if an op says so.
			server.runOnServer(s -> {
				justfatlard.pandorical.settings.ServerSettings.get(s).put(Main.MOD_ID + ":dreamMinutes", "0");
				check(PandoricalApi.dreams().dreamNow(connection.getServerPlayer(), Dreaming.ISLANDS), "no landing in the dream the last time");
			});
			context.waitTicks(80);
			server.runOnServer(s -> connection.getServerPlayer().setAttached(Fading.SPENT, 5000));
			context.waitTicks(60);
			check(server.computeOnServer(s -> Dreaming.isDream(connection.getServerPlayer().level())), "a dream with no end ended");

			// Off the server with most of a ten-minute dream gone, and back.
			server.runOnServer(s -> {
				justfatlard.pandorical.settings.ServerSettings.get(s).put(Main.MOD_ID + ":dreamMinutes", "10");
				connection.getServerPlayer().setAttached(Fading.SPENT, 580);
			});
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(Dreaming.isDream(me.level()), "coming back, they were not still dreaming: the scene is wrong");
				check(me.getAttachedOrElse(Fading.SPENT, 0) >= 580, "coming back gave a dreamer their time over again: " + me.getAttachedOrElse(Fading.SPENT, 0));
			});
			for (int waited = 0; waited < 460 && server.computeOnServer(s -> Dreaming.isDream(connection.getServerPlayer().level())); waited += 20) context.waitTicks(20);
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)
				&& connection.getServerPlayer().getInventory().countItem(Items.STONE) == 5), "a dreamer who left and came back did not wake, with their pack, when their time was up");
		}
		System.out.println("[minicraft test] PASSED DreamsLetYouOut");
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
