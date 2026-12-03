package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.DreamVisit;
import justfatlard.minicraft.dream.Dreaming;
import justfatlard.minicraft.dream.Reveries;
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
 * into the dream empty-handed, rolls once a night, and wakes back in bed with their own pack, the
 * miniatures they found, and the health they lay down with; a death in the dream is a waking.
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
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard dreams true");
			server.runCommand("execute as @p run pandorical settings minicraft-justfatlard dreamChance 100");
			server.runCommand("time set midnight");
			BlockPos bed = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().west(3));
			server.runCommand("setblock " + bed.getX() + " " + bed.getY() + " " + bed.getZ() + " minecraft:red_bed[part=foot,facing=west]");
			server.runCommand("setblock " + (bed.getX() - 1) + " " + bed.getY() + " " + bed.getZ() + " minecraft:red_bed[part=head,facing=west]");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().clearContent();
				player.getInventory().add(new ItemStack(Items.STONE, 5));
				player.setHealth(10F);
				player.getFoodData().setFoodLevel(15);
				player.startSleeping(bed);
			});
			context.waitTicks(100);
			check(server.computeOnServer(s -> Dreaming.isDream(connection.getServerPlayer().level())), "sleeping did not lead into the dream");
			check(server.computeOnServer(s -> DreamVisit.dreaming(connection.getServerPlayer())), "the dreamer has no visit");
			check(server.computeOnServer(s -> empty(connection.getServerPlayer())), "the dreamer brought something into the dream");

			// Whatever comes to life there is a jeb_ sheep, and cannot be hurt. The dream has sheep of
			// its own about, and chunks still loading bring more a tick after they arrive: settled first.
			java.util.function.Supplier<Integer> jebs = () -> server.computeOnServer(s -> connection.getServerPlayer().level().getEntitiesOfClass(
				net.minecraft.world.entity.animal.sheep.Sheep.class, connection.getServerPlayer().getBoundingBox().inflate(8),
				sheep -> sheep.getCustomName() != null && "jeb_".equals(sheep.getCustomName().getString()) && sheep.isInvulnerable()).size());
			context.waitTicks(40);
			int before = jebs.get();
			server.runCommand("execute as @p at @s run summon minecraft:zombie ~2 ~ ~");
			context.waitTicks(3);
			check(server.computeOnServer(s -> connection.getServerPlayer().level().getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Zombie.class,
				connection.getServerPlayer().getBoundingBox().inflate(8)).isEmpty()), "a zombie lives in the dream");
			int after = jebs.get();
			check(after == before + 1, "the zombie did not become an untouchable jeb_ sheep: " + before + " before, " + after + " after");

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
				Dreaming.wake(player, null);
			});
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "waking did not leave the dream");
			check(server.computeOnServer(s -> connection.getServerPlayer().isSleeping()
				&& connection.getServerPlayer().getSleepingPos().map(bed::equals).orElse(false)), "waking at night did not lay them back in their bed");
			check(server.computeOnServer(s -> !DreamVisit.dreaming(connection.getServerPlayer())), "the visit outlived waking");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Items.STONE)) == 5, "the stone did not come home");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Main.MINIATURE_ITEM)) == 1, "the miniature found did not come home");
			check(server.computeOnServer(s -> count(connection.getServerPlayer(), Items.DIRT)) == 0, "dream dirt came home");
			check(server.computeOnServer(s -> connection.getServerPlayer().getHealth()) == 10F, "waking did not bring back the health they lay down with");
			check(server.computeOnServer(s -> connection.getServerPlayer().getFoodData().getFoodLevel()) == 15, "waking did not bring back the hunger they lay down with");

			// Laid back in bed is no new night, and nor is getting up and lying down again: one roll a night.
			context.waitTicks(100);
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "being laid back in bed rolled another dream");
			server.runOnServer(s -> {
				connection.getServerPlayer().stopSleeping();
				connection.getServerPlayer().startSleeping(bed);
			});
			context.waitTicks(100);
			check(server.computeOnServer(s -> connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "lying down again the same night rolled another dream");
			server.runOnServer(s -> connection.getServerPlayer().stopSleeping());

			// A death in the dream is a waking, with the health they lay down with.
			check(server.computeOnServer(s -> Dreaming.fallIntoDream(connection.getServerPlayer())), "no landing to fall into the dream at");
			server.runCommand("kill @p");
			context.waitTicks(2);
			check(server.computeOnServer(s -> connection.getServerPlayer().isAlive()
				&& connection.getServerPlayer().level().dimension().equals(Level.OVERWORLD)), "dying in the dream did not wake them");
			check(server.computeOnServer(s -> connection.getServerPlayer().getHealth()) == 10F, "dying in the dream changed their health");
		}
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
