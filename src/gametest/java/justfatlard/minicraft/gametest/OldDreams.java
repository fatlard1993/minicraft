package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.dream.DreamVisit;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.Pack;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.dream.Dreams;
import justfatlard.pandorical.settings.ServerSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Random;

/**
 * A player saved dreaming by Minicraft's own dreams, before they moved onto Pandorical's, joins
 * still in the dream and dreams on, and wakes with everything they lay down with: their pack, their
 * health and hunger, and the miniature they found. One saved with such a record outside the dream
 * gets their pack back as they join. Their nights and an op's old dream odds carry over too.
 */
public final class OldDreams implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		TestWorldSave save;
		BlockPos[] bed = new BlockPos[1];
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			// Not peaceful: it would heal and feed them between looks.
			server.runCommand("difficulty easy");
			server.runCommand("gamerule natural_health_regeneration false");
			// An op's odds as Minicraft kept them.
			server.runOnServer(s -> {
				ServerSettings stored = ServerSettings.get(s);
				stored.put(Main.MOD_ID + ":dreams", "true");
				stored.put(Main.MOD_ID + ":dreamChance", "77");
				stored.put(Main.MOD_ID + ":dreamChanceGrowth", "9");
			});
			// Into the dream world for real, then the record swapped for one as Minicraft saved it.
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				bed[0] = me.blockPosition();
				me.getInventory().clearContent();
				check(PandoricalApi.dreams().dreamNow(me, Dreaming.ISLANDS), "no landing in the dream");
				check(Dreaming.isDream(me.level()), "not in the dream world");
				me.removeAttached(Dreams.VISIT);
				me.setAttached(DreamVisit.ATTACHMENT, new DreamVisit(
					new Home(Level.OVERWORLD, bed[0].getX() + 0.5, bed[0].getY(), bed[0].getZ() + 0.5, 0F, 0F), bed[0],
					List.of(new Pack.Slot(0, new ItemStack(Items.STONE, 5)), new Pack.Slot(9, new ItemStack(Items.DIAMOND, 2))),
					"survival", false, 7F, 9, 1.5F));
				me.setAttached(DreamVisit.DRY_SPELL, 4);
				me.setAttached(DreamVisit.LAST_ROLLED, 1234L);
				me.getInventory().add(new ItemStack(Items.DIRT, 3));
				me.getInventory().add(Reveries.made(new Random(11)));
			});
			context.waitTicks(5);
			save = world.getWorldSave();
		}

		// Back on: still dreaming, now Pandorical's dreamer, with the old records gone.
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(Dreaming.isDream(me.level()), "an old dreamer did not come back in the dream");
				check(Dreaming.dreaming(me), "an old dreamer is not dreaming the islands after joining");
				check(!me.hasAttached(DreamVisit.ATTACHMENT), "the old dream record outlived the hand-over");
				check(!me.hasAttached(DreamVisit.DRY_SPELL) && !me.hasAttached(DreamVisit.LAST_ROLLED), "the old nights outlived the hand-over");
				check(Integer.valueOf(4).equals(me.getAttached(Dreams.DRY_SPELL)), "the dreamless nights did not carry over: " + me.getAttached(Dreams.DRY_SPELL));
				check(Long.valueOf(1234L).equals(me.getAttached(Dreams.LAST_ROLLED)), "the last roll did not carry over: " + me.getAttached(Dreams.LAST_ROLLED));
				check(Dreams.INSTANCE.on(s), "an op's dreams switched on did not carry over");
				check(Dreams.INSTANCE.chance(s) == 77, "an op's dream chance did not carry over: " + Dreams.INSTANCE.chance(s));
				check(Dreams.INSTANCE.growth(s) == 9, "an op's dream growth did not carry over: " + Dreams.INSTANCE.growth(s));
			});
			// Settled in: a player just through a level change is briefly out of reach.
			context.waitTicks(40);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(Dreaming.dreaming(me), "the handed-over dream ended by itself");
				check(PandoricalApi.dreams().wake(me, DreamApi.Waking.PLAYER), "could not wake the handed-over dreamer");
				check(me.level().dimension().equals(Level.OVERWORLD), "waking did not leave the dream");
				check(!PandoricalApi.dreams().dreaming(me), "the dream outlived waking");
				check(me.getInventory().getItem(0).is(Items.STONE) && me.getInventory().getItem(0).getCount() == 5, "the stone did not come back to its slot");
				check(me.getInventory().getItem(9).is(Items.DIAMOND) && me.getInventory().getItem(9).getCount() == 2, "the diamonds did not come back to their slot");
				check(count(me, Main.MINIATURE_ITEM) == 1, "the miniature found did not come back");
				check(count(me, Items.DIRT) == 0, "dream dirt came back");
				check(Math.abs(me.getHealth() - 7F) < 0.01F, "the health they lay down with did not come back: " + me.getHealth());
				check(me.getFoodData().getFoodLevel() == 9, "the hunger they lay down with did not come back: " + me.getFoodData().getFoodLevel());

				// Saved with an old record but outside the dream (it ended some way the old mod missed).
				me.stopSleeping();
				me.getInventory().clearContent();
				me.getInventory().setItem(0, new ItemStack(Items.APPLE));
				me.setAttached(DreamVisit.ATTACHMENT, new DreamVisit(
					new Home(Level.OVERWORLD, me.getX(), me.getY(), me.getZ(), 0F, 0F), me.blockPosition(),
					List.of(new Pack.Slot(0, new ItemStack(Items.EMERALD, 3))), "survival", false, 6F, 8, 1F));
			});
			context.waitTicks(5);
			save = world.getWorldSave();
		}

		// Back on: their pack back round what they carry, nothing lost, dreaming nothing.
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			context.waitTicks(45);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(!me.hasAttached(DreamVisit.ATTACHMENT), "the old dream record outlived joining");
				check(!PandoricalApi.dreams().dreaming(me), "a player outside the dream is still held dreaming");
				check(count(me, Items.EMERALD) == 3, "the pack of an old record outside the dream did not come back");
				check(count(me, Items.APPLE) == 1, "what they carried was lost handing their pack back");
				check(Math.abs(me.getHealth() - 6F) < 0.01F, "the health they lay down with did not come back: " + me.getHealth());
			});
			System.out.println("[minicraft-test] old dreams passed");
		}
	}

	private static int count(ServerPlayer player, Item item) {
		Inventory inventory = player.getInventory();
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(item)) total += inventory.getItem(slot).getCount();
		}
		return total;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
