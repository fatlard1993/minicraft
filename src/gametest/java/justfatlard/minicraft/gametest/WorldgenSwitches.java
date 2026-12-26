package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.settings.ServerSettings;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.Map;

/**
 * Miniatures standing in structures and miniatures for village loot are switched apart. A server
 * whose op turned both off with the one old switch comes up with both off; one that never touched
 * it has both on; and turning only the first off now does not take the second with it at a restart.
 */
public final class WorldgenSwitches implements FabricClientGameTest {
	private static final String STANDING = Main.MOD_ID + ":structureMiniatures";
	private static final String LOOT = Main.MOD_ID + ":villageChestMiniatures";

	/** What a village just generated holds, inside its own bounds. */
	private record Village(int miniatures, int lootChests) {}

	private static final int MOST_VILLAGES = 6;

	/** Where the next village is looked for from, so none is met twice. */
	private int from = 4000;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setGenerateStructures(true)).create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> s.getPlayerList().op(world.getConnection().getServerPlayer().nameAndId()));
			check("true".equals(stored(server, LOOT)), "village loot miniatures are not on where nobody touched them: " + stored(server, LOOT));
			set(server, "structureMiniatures false");
			check("false".equals(stored(server, STANDING)), "the settings command was refused");
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			check("true".equals(stored(server, LOOT)), "standing miniatures turned off took village loot with them at a restart");
			// As a world saved before the switches parted: the old one off, the new one never heard of.
			server.runOnServer(s -> forget(s, LOOT));
			save = world.getWorldSave();
		}
		try (TestSingleplayerContext world = save.open()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> s.getPlayerList().op(world.getConnection().getServerPlayer().nameAndId()));
			check("false".equals(stored(server, STANDING)) && "false".equals(stored(server, LOOT)),
				"an op's old switch off did not turn both off: standing " + stored(server, STANDING) + ", loot " + stored(server, LOOT));

			// Both chances at their most throughout, so a switch that did not hold would show in any village.
			set(server, "structureMiniatures true");
			set(server, "structureMiniatureChance 100");
			set(server, "villageChestMiniatures true");
			set(server, "villageChestMiniatureChance 100");

			set(server, "structureMiniatures false");
			set(server, "villageChestMiniatures false");
			Village neither = withChests(context, server);
			check(neither.miniatures() == 0, "both switched off, a village still got miniatures: " + neither);

			set(server, "structureMiniatures true");
			Village standing = withChests(context, server);
			check(standing.miniatures() > 0, "standing miniatures on, a village has none: " + standing);

			set(server, "structureMiniatures false");
			set(server, "villageChestMiniatures true");
			Village loot = new Village(0, 0);
			for (int i = 0; i < MOST_VILLAGES && loot.miniatures() == 0; i++) {
				loot = village(context, server);
				check(loot.lootChests() == 0, "every loot chest should have been a miniature: " + loot);
			}
			check(loot.miniatures() > 0, "village loot on, no village had a miniature for a chest");
			System.out.println("[minicraft-test] worldgen switches passed: neither " + neither + ", standing " + standing + ", loot " + loot);
		}
	}

	/** A village that still has a loot chest, which not every one is built with. */
	private Village withChests(ClientGameTestContext context, TestServerContext server) {
		for (int i = 0; i < MOST_VILLAGES; i++) {
			Village village = village(context, server);
			if (village.lootChests() > 0) return village;
		}
		throw new AssertionError("no village kept a loot chest with village loot miniatures off");
	}

	private static void set(TestServerContext server, String setting) {
		server.runCommand("execute as @p run pandorical settings " + Main.MOD_ID + " " + setting);
	}

	private static String stored(TestServerContext server, String key) {
		return server.computeOnServer(s -> ServerSettings.get(s).get(key));
	}

	@SuppressWarnings("unchecked")
	private static void forget(MinecraftServer server, String key) {
		try {
			ServerSettings settings = ServerSettings.get(server);
			var values = ServerSettings.class.getDeclaredField("values");
			values.setAccessible(true);
			((Map<String, String>) values.get(settings)).remove(key);
			settings.setDirty();
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pandorical keeps its server settings somewhere else now", e);
		}
	}

	private Village village(ClientGameTestContext context, TestServerContext server) {
		int start = from;
		from += 4000;
		BlockPos at = server.computeOnServer(s -> {
			var structures = s.registryAccess().lookupOrThrow(Registries.STRUCTURE);
			var plains = HolderSet.direct(structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace("village_plains"))));
			var found = s.overworld().getChunkSource().getGenerator().findNearestMapStructure(s.overworld(), plains, new BlockPos(start, 64, start), 100, true);
			return found == null ? null : found.getFirst();
		});
		check(at != null, "no unexplored village to find near " + start);
		server.runOnServer(s -> around(at, (x, z) -> s.overworld().getChunk(x, z)));
		// Owed miniatures are stood a tick after the chunks round them load.
		context.waitTicks(10);
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			BoundingBox bounds = level.structureManager().startsForStructure(at.getX() >> 4, at.getZ() >> 4, structure -> true).stream()
				.filter(found -> level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getKey(found.getStructure()).getPath().startsWith("village"))
				.map(StructureStart::getBoundingBox).findFirst().orElseThrow(() -> new AssertionError("no village at " + at));
			int[] seen = new int[2];
			around(at, (x, z) -> level.getChunk(x, z).getBlockEntities().forEach((pos, entity) -> {
				if (!bounds.isInside(pos)) return;
				if (entity instanceof MiniatureBlockEntity) seen[0]++;
				if (entity instanceof ChestBlockEntity chest && chest.getLootTable() != null) seen[1]++;
			}));
			return new Village(seen[0], seen[1]);
		});
	}

	private interface Chunks {
		void at(int x, int z);
	}

	private static void around(BlockPos at, Chunks chunks) {
		for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) chunks.at((at.getX() >> 4) + dx, (at.getZ() >> 4) + dz);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
