package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.BenchScreen;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.Visits;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The site's first miniature, made the way its page says to: the bench crafted, sized, loaded with
 * one block of wool, one of planks and a cushion, and the armchair built in the box a click at a
 * time from what that gives. So the page's recipe is one that works, and its pictures are of it.
 * Then the cottage part built, for the box at its largest. Taken only with -Ppictures;
 * {@code site/shots/take} runs it.
 */
public final class WorkshopPictured implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestServerContext server;
	private TestServerConnection connection;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		this.context = context;
		try (TestSingleplayerContext world = Pictures.world(context, 20261220L)) {
			server = world.getServer();
			connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.AFTERNOON);
			BlockPos bench = server.computeOnServer(s -> {
				BlockPos at = Pictures.dryGround(s.overworld(), connection.getServerPlayer().getBlockX(), connection.getServerPlayer().getBlockZ(), 32);
				Pictures.clearAround(s.overworld(), at, 8, 10);
				return at;
			});
			recipe(bench);
			firstMiniature(bench);
			cottage(bench.east(3));
		}
	}

	private void recipe(BlockPos at) {
		server.runOnServer(s -> s.overworld().setBlockAndUpdate(at, Blocks.CRAFTING_TABLE.defaultBlockState()));
		Pictures.open(context, server, connection, at);
		Item[] grid = {Items.IRON_NUGGET, Items.SPYGLASS, null, Items.OAK_PLANKS, Items.OAK_PLANKS, null, Items.OAK_PLANKS, Items.OAK_PLANKS, null};
		server.runOnServer(s -> {
			var menu = connection.getServerPlayer().containerMenu;
			for (int i = 0; i < 9; i++) if (grid[i] != null) menu.getSlot(i + 1).set(new ItemStack(grid[i]));
			menu.broadcastChanges();
		});
		context.waitTicks(10);
		if (!server.computeOnServer(s -> connection.getServerPlayer().containerMenu.getSlot(0).getItem().is(Main.BENCH.asItem()))) throw new AssertionError("the recipe makes no bench");
		Pictures.shootScreen(context, connection, "crafting-a-bench");
		close();
		server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());
	}

	private void firstMiniature(BlockPos bench) {
		Item wool = Items.WOOL.pick(DyeColor.RED), planks = Items.SPRUCE_PLANKS;
		int plot = server.computeOnServer(s -> {
			s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
			connection.getServerPlayer().setGameMode(GameType.SURVIVAL);
			return ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
		});
		server.runOnServer(s -> BenchScreen.openSizes(connection.getServerPlayer(), s.overworld(), bench));
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(10);
		Pictures.shootScreen(context, connection, "choosing-a-size");
		close();
		server.runOnServer(s -> Ledger.get(s).setSize(plot, 8));
		for (Item item : List.of(wool, planks, Items.CUSHION.pick(DyeColor.RED))) {
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
				player.gameMode.useItemOn(player, s.overworld(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(bench), Direction.UP, bench, false));
				if (!player.getMainHandItem().isEmpty()) throw new AssertionError("the bench did not take the " + item);
			});
		}
		close();

		Builds.Build chair = Builds.read("armchair");
		server.runOnServer(s -> {
			if (!Visits.enter(connection.getServerPlayer(), plot)) throw new AssertionError("could not step in");
		});
		context.waitTicks(20);
		BlockPos box = Workshop.origin(plot);
		place(box, chair, 0, 4);
		watch(new Vec3(box.getX() + 5.2, box.getY() + 4.4, box.getZ() + 17), Vec3.atLowerCornerOf(box).add(4, 1.4, 6));
		Pictures.shoot(context, connection, "building-the-armchair");
		place(box, chair, 4, 8);
		server.runOnServer(s -> {
			Visits.leave(connection.getServerPlayer());
			Bench.name(s.overworld(), bench, "Fireside Chair");
			BenchScreen.open(connection.getServerPlayer(), s.overworld(), bench);
		});
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(40);
		Pictures.shootScreen(context, connection, "ready-to-finish");
		close();
		ItemStack made = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.getInventory().clearContent();
			if (!Bench.finish(player, s.overworld(), bench)) throw new AssertionError("could not finish the armchair");
			return Builds.takeMiniature(player);
		});
		Optional<Miniature> miniature = Miniature.of(made);
		if (miniature.isEmpty() || miniature.get().filled() != chair.cells().size()) throw new AssertionError("the armchair did not come out whole");
		if (Looks.of(made).orElseThrow().function().isEmpty()) throw new AssertionError("the armchair is no seat");
	}

	/** The cottage half up, at sixteen to a block, seen from where its builder flies. */
	private void cottage(BlockPos bench) {
		Builds.Build cottage = Builds.read("cottage");
		int plot = server.computeOnServer(s -> {
			s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
			int own = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
			Ledger ledger = Ledger.get(s);
			ledger.setSize(own, cottage.n());
			ServerPlayer player = connection.getServerPlayer();
			for (Item item : List.of(Items.OAK_PLANKS, Items.SPRUCE_STAIRS, Items.CALCITE, Items.COBBLESTONE, Items.DARK_OAK_LOG, Items.GLASS_PANE, Items.GRASS_BLOCK)) {
				ItemStack stack = new ItemStack(item);
				if (!Bench.load(player, s.overworld(), bench, stack)) throw new AssertionError("the bench would not take " + item);
			}
			return own;
		});
		server.runOnServer(s -> {
			if (!Visits.enter(connection.getServerPlayer(), plot)) throw new AssertionError("could not step in");
			Builds.raise(Workshop.level(s), Workshop.origin(plot), cottage, 7);
		});
		context.waitTicks(30);
		Vec3 box = Vec3.atLowerCornerOf(Workshop.origin(plot));
		watch(box.add(11, 9, 25), box.add(9, 2.4, 9));
		Pictures.shoot(context, connection, "in-the-box");
	}

	/** Every block of these layers placed by hand, each against one already there, from what the bench holds. */
	private void place(BlockPos box, Builds.Build build, int from, int to) {
		for (int layer = from; layer < to; layer++) {
			int y = layer;
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				ServerLevel level = Workshop.level(s);
				List<Map.Entry<BlockPos, BlockState>> left = new java.util.ArrayList<>(build.cells().entrySet().stream().filter(cell -> cell.getKey().getY() == y).toList());
				while (!left.isEmpty()) {
					int before = left.size();
					left.removeIf(cell -> placeOne(player, level, box.offset(cell.getKey()), cell.getValue()));
					if (left.size() == before) throw new AssertionError("no way to place " + left.getFirst() + ": the page's armchair cannot be built from what it says to load");
				}
			});
			context.waitTicks(2);
		}
	}

	private static boolean placeOne(ServerPlayer player, ServerLevel level, BlockPos at, BlockState want) {
		for (Direction side : Direction.values()) {
			BlockPos on = at.relative(side);
			if (level.getBlockState(on).isAir()) continue;
			Visits.refreshPack(player);
			for (int slot = 0; slot < 9; slot++) if (player.getInventory().getItem(slot).is(want.getBlock().asItem())) player.getInventory().setSelectedSlot(slot);
			player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(on).relative(side.getOpposite(), 0.5), side.getOpposite(), on, false));
			if (level.getBlockState(at).is(want.getBlock())) return true;
		}
		return false;
	}

	/** The builder flown here and turned to look there; in the workshop, where a command would move them out. */
	private void watch(Vec3 eye, Vec3 at) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.getAbilities().flying = true;
			player.onUpdateAbilities();
			Vec3 way = at.subtract(eye);
			float yaw = (float) -Math.toDegrees(Math.atan2(way.x, way.z));
			float pitch = (float) -Math.toDegrees(Math.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z)));
			player.connection.teleport(eye.x, eye.y - 1.62, eye.z, yaw, pitch);
		});
		context.waitTicks(30);
	}

	private void close() {
		server.runOnServer(s -> connection.getServerPlayer().closeContainer());
		context.runOnClient(client -> client.gui.setScreen(null));
		context.waitTicks(5);
	}
}
