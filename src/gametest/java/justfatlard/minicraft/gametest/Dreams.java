package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Dreams: made pieces are whole miniatures in several cuts, every named piece and the game's own
 * structure pieces turn up, a pedestal fills its block. A player who sleeps with dreams on falls
 * into the dream empty-handed (another mod's added slot too), rolls once a night, lets the night pass
 * when alone, and wakes with their own pack, the miniatures they found, and the health they lay down
 * with; a death in the dream is a waking.
 */
public final class Dreams implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setGenerateStructures(true)).create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runCommand("difficulty peaceful");
			// Server settings are an operator's to change; /op is a dedicated server's command, so straight to the list.
			server.runOnServer(s -> s.getPlayerList().op(connection.getServerPlayer().nameAndId()));
			// A settings command refused for want of op says so only in chat: checked here instead of found later.
			check(server.computeOnServer(s -> s.getPlayerList().isOp(connection.getServerPlayer().nameAndId())),
				"the test player is not an operator, so its server settings commands would be refused");

			// Another mod's maker shares the draw.
			server.runOnServer(s -> justfatlard.minicraft.dream.DreamMiniatures.register(
				net.minecraft.resources.Identifier.fromNamespaceAndPath("minicraft-gametest", "golden_bar"), 1,
				random -> new justfatlard.minicraft.dream.DreamMiniatures.Made(justfatlard.minicraft.dream.DreamMiniatures.sketch(random,
					cells -> cells.box(1, 0, 3, 6, 1, 4, net.minecraft.world.level.block.Blocks.GOLD_BLOCK.defaultBlockState())), "Golden Bar")));

			// Many made, every one a miniature, not all of them a full block's cut.
			Set<Integer> cuts = server.computeOnServer(s -> {
				Random random = new Random(7);
				Set<Integer> seen = new HashSet<>();
				for (int i = 0; i < 300; i++) {
					ItemStack stack = Reveries.made(random);
					Miniature miniature = Miniature.of(stack).orElseThrow(() -> new AssertionError("a made piece is not a miniature"));
					if (miniature.isEmpty()) throw new AssertionError("a made piece is empty");
					if (stack.getHoverName().getString().isBlank()) throw new AssertionError("a made piece has no name");
					seen.add(miniature.n());
				}
				return seen;
			});
			check(cuts.size() > 1 && cuts.contains(16), "made pieces are not cut to several sizes: " + cuts);

			// Every name a made piece can have turns up, over enough draws to hold them all.
			List<String> names = Reveries.names();
			Set<String> missing = server.computeOnServer(s -> {
				Set<String> left = new HashSet<>(names);
				for (int seed = 0; seed < 4000 && !left.isEmpty(); seed++) {
					String name = Reveries.made(new Random(seed)).getHoverName().getString();
					left.removeIf(noun -> name.endsWith(" " + noun));
				}
				return left;
			});
			check(missing.isEmpty(), "never made: " + missing);
			check(server.computeOnServer(s -> {
				for (int seed = 0; seed < 4000; seed++) if (Reveries.made(new Random(seed)).getHoverName().getString().endsWith(" Golden Bar")) return true;
				return false;
			}), "another mod's registered maker was never drawn");

			// The dream's own draw mixes in the game's structure pieces: names no made piece has.
			Set<String> fromTheGame = server.computeOnServer(s -> {
				Random random = new Random(5);
				Set<String> seen = new HashSet<>();
				for (int i = 0; i < 300; i++) {
					ItemStack stack = Reveries.dream(random, s);
					Miniature miniature = Miniature.of(stack).orElseThrow(() -> new AssertionError("a dreamt piece is not a miniature"));
					if (miniature.isEmpty()) throw new AssertionError("a dreamt piece is empty");
					String name = stack.getHoverName().getString();
					if (names.stream().noneMatch(noun -> name.endsWith(" " + noun))) seen.add(name);
				}
				return seen;
			});
			System.out.println("[minicraft dreams] the game's pieces dreamt: " + fromTheGame);
			check(fromTheGame.size() >= 10, "too few of the game's own pieces were dreamt: " + fromTheGame);

			// With structure miniatures on, a village generated now has miniatures standing in it.
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard structureMiniatures true");
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard structureMiniatureChance 100");
			BlockPos village = server.computeOnServer(s -> {
				var overworld = s.overworld();
				var holders = overworld.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
				var plains = net.minecraft.core.HolderSet.direct(holders.getOrThrow(net.minecraft.resources.ResourceKey.create(
					net.minecraft.core.registries.Registries.STRUCTURE, net.minecraft.resources.Identifier.withDefaultNamespace("village_plains"))),
					holders.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE,
						net.minecraft.resources.Identifier.withDefaultNamespace("village_taiga"))),
					holders.getOrThrow(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE,
						net.minecraft.resources.Identifier.withDefaultNamespace("village_desert"))));
				var found = overworld.getChunkSource().getGenerator().findNearestMapStructure(overworld, plains, new BlockPos(4000, 64, 4000), 200, true);
				return found == null ? null : found.getFirst();
			});
			check(village != null, "no unexplored village to find");
			int standing = server.computeOnServer(s -> {
				var overworld = s.overworld();
				for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) overworld.getChunk((village.getX() >> 4) + dx, (village.getZ() >> 4) + dz);
				return 0;
			});
			context.waitTicks(10);
			standing = server.computeOnServer(s -> {
				int count = 0;
				for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
					for (var entity : s.overworld().getChunk((village.getX() >> 4) + dx, (village.getZ() >> 4) + dz).getBlockEntities().values()) {
						if (entity instanceof MiniatureBlockEntity) count++;
					}
				}
				return count;
			});
			System.out.println("[minicraft dreams] miniatures standing in the village at " + village + ": " + standing);
			check(standing > 0, "a village generated with structure miniatures on has none standing in it");
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard structureMiniatures false");

			// Another mod's structure stands miniatures at its chosen spots: its own model in a bottle, one of
			// its templates, a kind of piece. Asked for before the chunk there is even loaded, placed once it is,
			// and a spot something already fills is left as it is.
			BlockPos far = new BlockPos(-6000, 200, -6000);
			BlockPos bottle = far, cairn = far.east(2), furniture = far.east(4), taken = far.east(6), walled = far.east(8);
			server.runOnServer(s -> {
				var overworld = s.overworld();
				net.minecraft.world.level.block.state.BlockState[][][] model = new net.minecraft.world.level.block.state.BlockState[20][6][3];
				for (int x = 0; x < 20; x++) for (int y = 0; y < 3; y++) for (int z = 0; z < 3; z++) {
					model[x][y][z] = net.minecraft.world.level.block.Blocks.DARK_OAK_PLANKS.defaultBlockState();
				}
				for (int y = 3; y < 6; y++) model[10][y][1] = net.minecraft.world.level.block.Blocks.SPRUCE_LOG.defaultBlockState();
				justfatlard.minicraft.dream.DreamMiniatures.standAt(overworld, bottle, model, "Test Ship in a Bottle", "bottle");
				justfatlard.minicraft.dream.DreamMiniatures.standAt(overworld, cairn, "template:minicraft-gametest:structure/dream/golden_cairn.nbt");
				justfatlard.minicraft.dream.DreamMiniatures.standAt(overworld, furniture, "FURNITURE");
				justfatlard.minicraft.dream.DreamMiniatures.standAt(overworld, taken, "HOARD");
				// A castle-sized shell of one-block walls: shrunk seven to one, its walls must still show.
				net.minecraft.world.level.block.state.BlockState[][][] keep = new net.minecraft.world.level.block.state.BlockState[100][20][100];
				for (int x = 0; x < 100; x++) for (int y = 0; y < 20; y++) for (int z = 0; z < 100; z++) {
					if (x == 0 || x == 99 || z == 0 || z == 99 || y == 0) keep[x][y][z] = net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
				}
				justfatlard.minicraft.dream.DreamMiniatures.standAt(overworld, walled, keep, "Test Keep", "plinth");
			});
			context.waitTicks(5);
			server.runOnServer(s -> {
				// The land around too: owed work waits until the chunks around its own are loaded.
				for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) s.overworld().getChunk((far.getX() >> 4) + dx, (far.getZ() >> 4) + dz);
				s.overworld().setBlockAndUpdate(taken, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
			});
			context.waitTicks(10);
			java.util.function.Function<BlockPos, String> standingAt = at -> server.computeOnServer(s ->
				s.overworld().getBlockEntity(at) instanceof MiniatureBlockEntity placed ? placed.name().getString() : null);
			String bottled = standingAt.apply(bottle), cairned = standingAt.apply(cairn), furnished = standingAt.apply(furniture);
			System.out.println("[minicraft dreams] stood by another mod: " + bottled + " / " + cairned + " / " + furnished);
			check(bottled != null && bottled.endsWith(" Test Ship in a Bottle"), "a model asked for was not stood, or misnamed: " + bottled);
			check(server.computeOnServer(s -> s.overworld().getBlockEntity(bottle) instanceof MiniatureBlockEntity placed
				&& placed.miniature().n() == 16), "a model in a bottle is not a whole block's cut");
			check(cairned != null && cairned.endsWith(" Golden Cairn"), "a template asked for was not stood, or misnamed: " + cairned);
			check(furnished != null && List.of("Chair", "Table", "Bed", "Bookcase", "Dresser").stream().anyMatch(furnished::endsWith),
				"a kind of piece asked for was not stood, or was not that kind: " + furnished);
			check(server.computeOnServer(s -> s.overworld().getBlockState(taken).is(net.minecraft.world.level.block.Blocks.STONE)),
				"a spot already filled was not left alone");
			// Its walls and floor whole, not just the corners where two planes happen to fill a cell between them.
			int brickCells = server.computeOnServer(s -> {
				if (!(s.overworld().getBlockEntity(walled) instanceof MiniatureBlockEntity placed)) return 0;
				Miniature keepMiniature = placed.miniature();
				int brick = keepMiniature.palette().indexOf(net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState()) + 1;
				int count = 0;
				for (byte cell : keepMiniature.cells()) if (brick > 0 && cell == brick) count++;
				return count;
			});
			check(brickCells >= 60, "a big model of thin walls kept only " + brickCells + " cells of its walls and floor");

			// A pedestal fills its block, so a head set on it sits on its top, and says so.
			server.runOnServer(s -> {
				for (int seed = 0; seed < 4000; seed++) {
					ItemStack stack = Reveries.made(new Random(seed));
					String name = stack.getHoverName().getString();
					if (!name.endsWith("Pedestal") && !name.endsWith("Plinth") && !name.endsWith("Display Stand")) continue;
					Miniature pedestal = Miniature.of(stack).orElseThrow();
					if (pedestal.n() != 8) throw new AssertionError("a pedestal is not cut to fill its block: " + pedestal.n());
					if (stack.get(net.minecraft.core.component.DataComponents.LORE) == null) throw new AssertionError("a pedestal does not say a head goes on it");
					return;
				}
				throw new AssertionError("no pedestal in 4000 dreams");
			});

			// One stood up as a placed miniature.
			BlockPos spot = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(3));
			server.runOnServer(s -> MiniatureBlock.stand(connection.getServerPlayer().level(), spot, Reveries.made(new Random(3))));
			check(server.computeOnServer(s -> connection.getServerPlayer().level().getBlockEntity(spot) instanceof MiniatureBlockEntity),
				"a made piece did not stand up as a placed miniature");

			// Asleep in a bed at night with dreams on, sure to dream: in, with nothing, a little hurt and hungry.
			server.runCommand("execute as @p run pandorical settings pandorical dreams true");
			server.runCommand("execute as @p run pandorical settings pandorical dreamChance 100");
			// Only the islands in the draw: beside other mods' tests, their dreams would take the pick.
			for (justfatlard.pandorical.api.DreamApi.Dream other : server.computeOnServer(s -> PandoricalApi.dreams().all())) {
				if (other.id().equals(Dreaming.ISLANDS)) continue;
				server.runCommand("execute as @p run pandorical settings pandorical dream." + other.id().getNamespace() + "." + other.id().getPath() + " false");
			}
			server.runCommand("time set midnight");
			// The test world's clock stands still, and a night that passes is the clock moved on.
			server.runCommand("gamerule advance_time true");
			BlockPos bed = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().west(3));
			server.runCommand("setblock " + bed.getX() + " " + bed.getY() + " " + bed.getZ() + " minecraft:red_bed[part=foot,facing=west]");
			server.runCommand("setblock " + (bed.getX() - 1) + " " + bed.getY() + " " + bed.getZ() + " minecraft:red_bed[part=head,facing=west]");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().clearContent();
				player.getInventory().add(new ItemStack(Items.STONE, 5));
				PandoricalApi.playerInventory().setSlot(player, TestRealms.POCKET, 0, new ItemStack(Items.COMPASS));
				player.setHealth(10F);
				player.getFoodData().setFoodLevel(15);
				player.startSleeping(bed);
			});
			context.waitTicks(100);
			for (justfatlard.pandorical.api.DreamApi.Dream other : server.computeOnServer(s -> PandoricalApi.dreams().all())) {
				if (other.id().equals(Dreaming.ISLANDS)) continue;
				server.runCommand("execute as @p run pandorical settings pandorical dream." + other.id().getNamespace() + "." + other.id().getPath() + " "
					+ other.enabledByDefault());
			}
			check(server.computeOnServer(s -> Dreaming.isDream(connection.getServerPlayer().level())), "sleeping did not lead into the dream");
			check(server.computeOnServer(s -> Dreaming.dreaming(connection.getServerPlayer())), "the dreamer is not in the islands dream");
			check(server.computeOnServer(s -> empty(connection.getServerPlayer())), "the dreamer brought something into the dream");
			check(server.computeOnServer(s -> PandoricalApi.playerInventory().getSlot(connection.getServerPlayer(), TestRealms.POCKET, 0).isEmpty()),
				"the compass in another mod's added slot came into the dream");
			// As they lay down, by the dream's own record: the world is peaceful, which heals and feeds them as they fall asleep.
			float laidHealth = server.computeOnServer(s -> laid(connection.getServerPlayer()).health());
			int laidFood = server.computeOnServer(s -> laid(connection.getServerPlayer()).food());

			// Alone on the server, a dreamer counts as asleep in their bed, so their night passes as a sleeper's would.
			check(server.computeOnServer(s -> !s.overworld().isDarkOutside()), "alone on the server, the dreamer's night did not pass");

			// Whatever comes to life there is a jeb_ sheep, and cannot be hurt. The dream has sheep of its own
			// about, wandering, falling from islands overhead, and loading in with their chunks: so it is the
			// summoned villager's own sheep that is looked for, new where it stood, not a count of all of them.
			java.util.function.Function<net.minecraft.world.phys.AABB, List<net.minecraft.world.entity.animal.sheep.Sheep>> jebsIn = box ->
				server.computeOnServer(s -> connection.getServerPlayer().level().getEntitiesOfClass(net.minecraft.world.entity.animal.sheep.Sheep.class, box,
					sheep -> sheep.getCustomName() != null && "jeb_".equals(sheep.getCustomName().getString()) && sheep.isInvulnerable()));
			context.waitTicks(40);
			// A mob where the dream's flock is already near is simply gone, so the flock is cleared away first.
			server.runOnServer(s -> {
				var level = connection.getServerPlayer().level();
				for (var sheep : level.getEntitiesOfClass(net.minecraft.world.entity.animal.sheep.Sheep.class,
						connection.getServerPlayer().getBoundingBox().inflate(64, level.getHeight(), 64))) sheep.discard();
			});
			net.minecraft.world.phys.Vec3 summoned = server.computeOnServer(s -> connection.getServerPlayer().position().add(2, 0, 0));
			net.minecraft.world.phys.AABB there = new net.minecraft.world.phys.AABB(summoned, summoned).inflate(1.5);
			Set<java.util.UUID> before = new HashSet<>();
			for (var sheep : jebsIn.apply(there)) before.add(sheep.getUUID());
			// A villager rather than a zombie: the world is peaceful for sleeping, which would just remove a zombie.
			server.runCommand("execute as @p at @s run summon minecraft:villager ~2 ~ ~");
			java.util.function.BooleanSupplier noVillager = () -> server.computeOnServer(s -> connection.getServerPlayer().level().getEntitiesOfClass(
				net.minecraft.world.entity.npc.villager.Villager.class, connection.getServerPlayer().getBoundingBox().inflate(8)).isEmpty());
			java.util.function.IntSupplier newJebs = () -> (int) jebsIn.apply(there).stream().filter(sheep -> !before.contains(sheep.getUUID())).count();
			for (int waited = 0; waited < 20 && !(noVillager.getAsBoolean() && newJebs.getAsInt() == 1); waited++) context.waitTicks(1);
			check(noVillager.getAsBoolean(), "a villager lives in the dream");
			int fresh = newJebs.getAsInt();
			check(fresh == 1, "the villager did not become an untouchable jeb_ sheep: " + fresh + " new where it stood");

			// The dream's structures are there to be found, on its own biomes (the world must generate structures at all).
			String[] wonders = {"dream_village_plains", "dream_village_desert", "dream_village_savanna", "dream_village_snowy", "dream_village_taiga",
				"dream_pillager_outpost", "dream_shipwreck", "dream_end_city", "dream_igloo", "dream_desert_pyramid", "dream_jungle_pyramid",
				"dream_swamp_hut", "dream_ruined_portal", "dream_trail_ruins", "dream_mansion", "dream_abandoned_camp_meadow"};
			List<String> absent = new ArrayList<>();
			for (String wonder : wonders) {
				if (server.computeOnServer(s -> nearest(connection.getServerPlayer(), wonder)) == null) absent.add(wonder);
			}
			check(absent.isEmpty(), "no " + absent + " anywhere near in the dream");

			// A miniature found, some dream dirt that stays behind, and a fall's worth of hurt that does not follow.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().add(Reveries.made(new Random(11)));
				player.getInventory().add(new ItemStack(Items.DIRT, 3));
				player.setHealth(3F);
				PandoricalApi.dreams().wake(player, DreamApi.Waking.PLAYER);
			});
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "waking did not leave the dream");
			check(server.computeOnServer(s -> !connection.getServerPlayer().isSleeping()), "waking after the night passed laid them back in bed");
			check(server.computeOnServer(s -> !PandoricalApi.dreams().dreaming(connection.getServerPlayer())), "the dream outlived waking");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Items.STONE)) == 5, "the stone did not come home");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Main.MINIATURE_ITEM)) == 1, "the miniature found did not come home");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Items.DIRT)) == 0, "dream dirt came home");
			check(server.computeOnServer(s -> PandoricalApi.playerInventory().getSlot(connection.getServerPlayer(), TestRealms.POCKET, 0).is(Items.COMPASS)),
				"the compass did not come back to its added slot");
			server.runOnServer(s -> PandoricalApi.playerInventory().setSlot(connection.getServerPlayer(), TestRealms.POCKET, 0, ItemStack.EMPTY));
			// Within a point: peaceful keeps healing and feeding between the wake and this look.
			float wokeHealth = server.computeOnServer(s -> connection.getServerPlayer().getHealth());
			int wokeFood = server.computeOnServer(s -> connection.getServerPlayer().getFoodData().getFoodLevel());
			check(Math.abs(wokeHealth - laidHealth) <= 1F, "waking did not bring back the health they lay down with: " + laidHealth + " laid, " + wokeHealth + " woke");
			check(Math.abs(wokeFood - laidFood) <= 1, "waking did not bring back the hunger they lay down with: " + laidFood + " laid, " + wokeFood + " woke");

			// One roll a night: lying down again before the roll runs out leads nowhere.
			server.runCommand("time set midnight");
			server.runOnServer(s -> connection.getServerPlayer().startSleeping(bed));
			context.waitTicks(100);
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "lying down again the same night rolled another dream");
			server.runOnServer(s -> connection.getServerPlayer().stopSleeping());

			// A death in the dream is a waking, with the health they lay down with.
			check(server.computeOnServer(s -> PandoricalApi.dreams().dreamNow(connection.getServerPlayer(), Dreaming.ISLANDS)), "no landing to fall into the dream at");
			// Settled in first: a player just through a dimension change cannot be hurt until their client catches up.
			context.waitTicks(80);
			float beforeDying = server.computeOnServer(s -> laid(connection.getServerPlayer()).health());
			// Killed where they are: a selector run from the server looks only in the overworld.
			server.runOnServer(s -> connection.getServerPlayer().kill((net.minecraft.server.level.ServerLevel) connection.getServerPlayer().level()));
			context.waitTicks(2);
			check(server.computeOnServer(s -> connection.getServerPlayer().isAlive()
				&& connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "dying in the dream did not wake them");
			float afterDying = server.computeOnServer(s -> connection.getServerPlayer().getHealth());
			check(Math.abs(afterDying - beforeDying) <= 1F, "dying in the dream changed their health: " + beforeDying + " before, " + afterDying + " after");
			check(fromTheGame.stream().anyMatch(name -> name.endsWith(" Golden Cairn")), "a mod's own structure/dream template was never dreamt: " + fromTheGame);
		}
	}

	/** How they lay down, by the dream's own record. */
	private static justfatlard.pandorical.api.Pack.Vitals laid(ServerPlayer player) {
		var visit = player.getAttached(justfatlard.pandorical.dream.Dreams.VISIT);
		if (visit == null) throw new AssertionError("the dreamer has no visit");
		return visit.pack().vitals();
	}

	private static Object nearest(ServerPlayer player, String structure) {
		net.minecraft.server.level.ServerLevel dream = (net.minecraft.server.level.ServerLevel) player.level();
		var holder = dream.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).getOrThrow(
			net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.STRUCTURE,
				net.minecraft.resources.Identifier.fromNamespaceAndPath(Main.MOD_ID, structure)));
		var found = dream.getChunkSource().getGenerator().findNearestMapStructure(dream, net.minecraft.core.HolderSet.direct(holder), player.blockPosition(), 60, false);
		return found == null ? null : found.getFirst();
	}

	private static boolean empty(ServerPlayer player) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) if (!inventory.getItem(slot).isEmpty()) return false;
		return true;
	}

	private static int count(ServerPlayer player, net.minecraft.world.item.Item item) {
		Inventory inventory = player.getInventory();
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (inventory.getItem(slot).is(item)) total += inventory.getItem(slot).getCount();
		}
		return total;
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
