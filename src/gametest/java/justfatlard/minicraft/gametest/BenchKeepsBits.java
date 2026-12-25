package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A broken bench drops its whole blocks and keeps the rest on its item, however it is broken;
 * placed again it holds exactly that, and with nothing left over it is a plain bench.
 */
public final class BenchKeepsBits implements FabricClientGameTest {
	private static final int N = 4;
	private static final long PER_BLOCK = N * N * N;

	private interface Break {
		void at(ServerPlayer player, BlockPos pos);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(3));
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(bench.below(), Blocks.STONE.defaultBlockState()));

			// Loot runs after the bench is gone when a player breaks it, and before when the world does.
			Break byHand = (player, pos) -> player.gameMode.destroyBlock(pos);
			Break byWorld = (player, pos) -> player.level().destroyBlock(pos, true);
			for (String how : new String[]{"survival", "world", "creative"}) {
				server.runCommand("gamemode " + (how.equals("creative") ? "creative" : "survival") + " @a");
				Break breaking = how.equals("world") ? byWorld : byHand;
				place(server, connection, bench, new ItemStack(Main.BENCH_ITEM));
				Ledger.Sliver sliver = server.computeOnServer(s -> {
					Ledger ledger = Ledger.get(s);
					int plot = Bench.plotOf(s.overworld(), bench);
					ledger.setSize(plot, N);
					ledger.load(plot, (BlockItem) Items.OAK_PLANKS, 2);
					ledger.change(plot, Items.OAK_PLANKS, 5);
					ledger.load(plot, (BlockItem) Items.STONE, 1);
					// One cell of 5 to a side: no cell of this size, a sliver only.
					ledger.credit(plot, Items.DIRT, 1, 5);
					return ledger.project(plot).sliver(Items.DIRT);
				});
				check(!sliver.isNone(), "no sliver to keep, so this shows nothing");

				server.runOnServer(s -> breaking.at(connection.getServerPlayer(), bench));
				check(dropped(server, bench, Items.OAK_PLANKS) == 2, how + ": the whole planks did not come out: " + dropped(server, bench, Items.OAK_PLANKS));
				check(dropped(server, bench, Items.STONE) == 1, how + ": the whole stone did not come out");
				check(dropped(server, bench, Items.DIRT) == 0, how + ": a sliver came out as a block");
				ItemStack kept = takeBench(server, bench);
				check(kept.has(DataComponents.CUSTOM_DATA), how + ": the broken bench kept nothing");
				check(kept.get(DataComponents.LORE).lines().size() == 2, how + ": the item does not list its two materials: " + kept.get(DataComponents.LORE));

				// Broken again before anything has opened it: still there.
				place(server, connection, bench, kept);
				server.runOnServer(s -> breaking.at(connection.getServerPlayer(), bench));
				ItemStack again = takeBench(server, bench);
				check(ItemStack.isSameItemSameComponents(kept, again), how + ": placed and broken untouched, the bench is not the same: " + again.getComponents());

				place(server, connection, bench, again);
				server.runOnServer(s -> {
					Ledger.Project project = Ledger.get(s).project(Bench.plotOf(s.overworld(), bench));
					check(project.n() == N, how + ": the size was not kept: " + project.n());
					check(project.cells(Items.OAK_PLANKS) == 5, how + ": the planks left over are not five cells: " + project.cells(Items.OAK_PLANKS));
					check(project.cells(Items.STONE) == 0, how + ": stone was made: " + project.cells(Items.STONE));
					check(project.sliver(Items.DIRT).equals(sliver), how + ": the sliver was not kept");
				});

				// Filled up to a whole block, with the sliver gone: a plain bench, that stacks.
				server.runOnServer(s -> {
					Ledger ledger = Ledger.get(s);
					int plot = Bench.plotOf(s.overworld(), bench);
					ledger.sweep(plot);
					ledger.setSize(plot, N);
					ledger.change(plot, Items.OAK_PLANKS, PER_BLOCK);
					breaking.at(connection.getServerPlayer(), bench);
				});
				check(dropped(server, bench, Items.OAK_PLANKS) == 1, how + ": the filled plank did not come out");
				if (!how.equals("creative")) {
					check(ItemStack.isSameItemSameComponents(takeBench(server, bench), new ItemStack(Main.BENCH_ITEM)), how + ": a bench with nothing left over is not a plain one");
				} else {
					check(dropped(server, bench, Main.BENCH_ITEM) == 0, "a plain bench dropped in creative");
				}
				server.runOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(bench).inflate(4)).forEach(ItemEntity::discard));
			}
		}
	}

	private static void place(TestServerContext server, TestServerConnection connection, BlockPos at, ItemStack stack) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
			player.gameMode.useItemOn(player, s.overworld(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false));
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			check(s.overworld().getBlockEntity(at) instanceof BenchBlockEntity, "the bench was not placed");
			// Whatever lay there is cleared, so each breaking is counted alone.
			s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4)).forEach(ItemEntity::discard);
		});
	}

	private static int dropped(TestServerContext server, BlockPos at, Item item) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4),
			entity -> entity.getItem().is(item)).stream().mapToInt(entity -> entity.getItem().getCount()).sum());
	}

	private static ItemStack takeBench(TestServerContext server, BlockPos at) {
		check(dropped(server, at, Main.BENCH_ITEM) == 1, "not one bench dropped: " + dropped(server, at, Main.BENCH_ITEM));
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4),
			entity -> entity.getItem().is(Main.BENCH_ITEM)).get(0).getItem().copy());
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
