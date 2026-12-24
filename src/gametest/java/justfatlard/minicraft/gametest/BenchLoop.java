package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.Session;
import justfatlard.minicraft.Stations;
import justfatlard.minicraft.Visits;
import justfatlard.minicraft.Workshop;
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
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The whole loop, through the server's own paths: a bench sized and loaded, a builder in and out
 * with their pack untouched, blocks placed and broken against the budget, the box held to its
 * edges, nothing dropped and nothing growing, a miniature finished, placed, drawn, broken and
 * given back whole, the leftovers taken out whole, and a miniature put back on the bench and
 * changed.
 */
public final class BenchLoop implements FabricClientGameTest {
	private static final int N = 4;
	private static final long PER_BLOCK = N * N * N;

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos bench = origin.east(2);

			int plot = server.computeOnServer(s -> {
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				return ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
			});

			// Sized, then loaded: N³ cells a block, the stack spent, and a shulker box refused.
			server.runOnServer(s -> Ledger.get(s).setSize(plot, N));
			hold(server, connection, new ItemStack(Items.OAK_PLANKS, 3));
			server.runOnServer(s -> Bench.load(connection.getServerPlayer(), s.overworld(), bench, connection.getServerPlayer().getMainHandItem()));
			check(cells(server, plot) == PER_BLOCK, "one click did not load one plank: " + cells(server, plot) + " cells");
			check(server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().getCount()) == 2, "one click spent more than one plank");
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				while (!player.getMainHandItem().isEmpty() && Bench.load(player, s.overworld(), bench, player.getMainHandItem())) {}
			});
			check(cells(server, plot) == 3 * PER_BLOCK, "three planks did not load as " + 3 * PER_BLOCK + " cells: " + cells(server, plot));
			check(server.computeOnServer(s -> connection.getServerPlayer().getMainHandItem().isEmpty()), "the loaded planks were not spent");
			check(!Bench.loadable(new ItemStack(Items.SHULKER_BOX)), "a shulker box was loadable");
			footing(server, connection, bench, plot);

			// In: the pack put aside, the materials handed over, flight allowed.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().setItem(0, new ItemStack(Items.IRON_SWORD));
				player.getInventory().setItem(5, new ItemStack(Items.DIAMOND, 7));
			});
			check(server.computeOnServer(s -> Visits.enter(connection.getServerPlayer(), plot)), "could not step in");
			context.waitTicks(5);
			check(server.computeOnServer(s -> Workshop.isWorkshop(connection.getServerPlayer().level())), "not in the workshop");
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Items.DIAMOND)) == 0, "the diamonds came in");
			// A window is a stack, or all there is if less: a stack as this server sizes it, which Stackz raises.
			int window = server.computeOnServer(s -> (int) Math.min(3 * PER_BLOCK, new ItemStack(Items.OAK_PLANKS).getMaxStackSize()));
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Items.OAK_PLANKS)) == window, "the planks window does not show a stack");
			check(server.computeOnServer(s -> connection.getServerPlayer().getAbilities().mayfly), "cannot fly in the workshop");

			// Placing in the box spends a cell; outside the box is refused.
			BlockPos box = Workshop.origin(plot);
			check(place(server, connection, box.below(), Items.OAK_PLANKS).consumesAction(), "could not place in the box");
			check(cells(server, plot) == 3 * PER_BLOCK - 1, "placing did not spend a cell: " + cells(server, plot));
			place(server, connection, box.east().below(), Items.OAK_PLANKS);
			BlockPos outside = box.west(2);
			check(!place(server, connection, outside.below(), Items.OAK_PLANKS).consumesAction(), "placed outside the box");
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(outside).isAir()), "a block stands outside the box");
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "the refused place spent a cell: " + cells(server, plot));

			// Beside the box: the console, a chest of what the bench holds, the model's stand. The pack keeps nothing for them.
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(Stations.console(plot, N)).is(Main.BENCH)), "no console beside the box");
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(Stations.chest(plot, N, 0)).is(Blocks.CHEST)), "no chest beside the box");
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(Stations.stand(plot, N)).equals(Blocks.POLISHED_DEEPSLATE_WALL.defaultBlockState())), "no stand for the model");
			check(server.computeOnServer(s -> {
				var inventory = connection.getServerPlayer().getInventory();
				for (int i = 0; i < inventory.getContainerSize(); i++) if (!inventory.getItem(i).isEmpty() && !inventory.getItem(i).is(Items.OAK_PLANKS)) return false;
				return true;
			}), "the pack holds something that is not a material");
			// The chest shows the planks, and taking from it takes a window: the bench keeps every cell.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.gameMode.useItemOn(player, Workshop.level(s), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(Stations.chest(plot, N, 0)), Direction.EAST, Stations.chest(plot, N, 0), false));
			});
			check(server.computeOnServer(s -> connection.getServerPlayer().containerMenu instanceof net.minecraft.world.inventory.ChestMenu), "the chest beside the box did not open");
			ItemStack taken = server.computeOnServer(s -> connection.getServerPlayer().containerMenu.getSlot(0).remove(5));
			check(taken.is(Items.OAK_PLANKS) && taken.getCount() == 5, "the chest did not give planks: " + taken);
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "taking from the chest touched the budget: " + cells(server, plot));
			// A shift-click takes one stack and stops, though the slot it came from never empties.
			int[] shifted = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				var inventory = player.getInventory();
				java.util.List<ItemStack> pack = new java.util.ArrayList<>();
				for (int i = 0; i < inventory.getContainerSize(); i++) pack.add(inventory.getItem(i).copy());
				int before = inventory.countItem(Items.OAK_PLANKS);
				int shown = player.containerMenu.getSlot(0).getItem().getCount();
				player.containerMenu.clicked(0, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
				int came = inventory.countItem(Items.OAK_PLANKS) - before;
				for (int i = 0; i < pack.size(); i++) inventory.setItem(i, pack.get(i));
				return new int[]{came, shown};
			});
			check(shifted[1] > 0 && shifted[0] == shifted[1], "a shift-click on the chest gave " + shifted[0] + " planks where the slot shows " + shifted[1]);
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "shift-clicking the chest touched the budget: " + cells(server, plot));
			// Dropping the whole stack from it ends too: unguarded, this click never returns.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.containerMenu.clicked(0, 1, net.minecraft.world.inventory.ContainerInput.THROW, player);
			});
			check(server.computeOnServer(s -> connection.getServerPlayer().containerMenu.getSlot(0).getItem().is(Items.OAK_PLANKS)), "the chest lost its planks to a drop");
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "dropping from the chest touched the budget: " + cells(server, plot));
			// A second stack of planks, tidied away as the builder closes the chest: their screen shows it gone,
			// though what told it so was for a chest already closed there.
			server.waitFor(s -> s.getTickCount() % 20 == 1);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().setItem(8, new ItemStack(Items.OAK_PLANKS, 64));
				player.containerMenu.broadcastChanges();
			});
			context.waitTicks(3);
			context.runOnClient(client -> client.player.clientSideCloseContainer());
			server.runOnServer(s -> Visits.refreshPack(connection.getServerPlayer()));
			context.waitTicks(3);
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().getItem(8).isEmpty()), "the second stack was not tidied away");
			check(context.computeOnClient(client -> client.player.getInventory().getItem(8).is(Items.OAK_PLANKS)), "the closed chest did not lose what was sent for it, so this shows nothing");
			server.runOnServer(s -> connection.getServerPlayer().doCloseContainer());
			context.waitTicks(3);
			check(context.computeOnClient(client -> client.player.getInventory().getItem(8).isEmpty()), "the screen still shows a stack the pack does not have");

			// Glass left standing from an outline of another day goes, though it loads after the builder is in.
			server.runOnServer(s -> {
				var pane = new net.minecraft.world.entity.Display.BlockDisplay(net.minecraft.world.entity.EntityTypes.BLOCK_DISPLAY, Workshop.level(s));
				pane.setPos(Vec3.atLowerCornerOf(box.above(2)));
				pane.setBlockState(Blocks.STAINED_GLASS.black().defaultBlockState());
				pane.addTag("minicraft_outline");
				Workshop.level(s).addFreshEntity(pane);
			});
			context.waitTicks(25);
			check(server.computeOnServer(s -> Workshop.level(s).getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, new AABB(box).inflate(16),
				pane -> pane.entityTags().contains("minicraft_outline")).isEmpty()), "glass from an old outline still stands in the box");

			// Asked on the console, the next click marks a block in the box as the handle; asked again, it marks it off.
			Runnable mark = () -> server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				Visits.startMarking(player);
				player.gameMode.useItemOn(player, Workshop.level(s), player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
			});
			mark.run();
			check(server.computeOnServer(s -> BlockPos.ZERO.equals(Ledger.get(s).project(plot).handle())), "the click after asking did not mark the handle");
			check(server.computeOnServer(s -> !Visits.marking(connection.getServerPlayer())), "still marking after marking the handle");
			mark.run();
			check(server.computeOnServer(s -> Ledger.get(s).project(plot).handle() == null), "the click after asking did not mark the handle off");
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "marking the handle touched the budget: " + cells(server, plot));

			// Breaking in the box refunds; the floor cannot be broken; nothing drops.
			place(server, connection, box.above().below(), Items.OAK_PLANKS);
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(box.above()));
			check(cells(server, plot) == 3 * PER_BLOCK - 2, "breaking did not refund: " + cells(server, plot));
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(box.below().west(2)));
			check(server.computeOnServer(s -> !Workshop.level(s).getBlockState(box.below().west(2)).isAir()), "the floor broke");
			int drops = server.computeOnServer(s -> Workshop.level(s).getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(16)).size());
			check(drops == 0, "something dropped in the workshop: " + drops);

			// Nothing grows: a sapling under a furious random tick stays a sapling.
			BlockPos garden = box.offset(-3, 0, -3);
			server.runOnServer(s -> {
				Workshop.level(s).setBlockAndUpdate(garden.below(), Blocks.DIRT.defaultBlockState());
				Workshop.level(s).setBlockAndUpdate(garden, Blocks.OAK_SAPLING.defaultBlockState());
			});
			server.runCommand("gamerule random_tick_speed 4096");
			context.waitTicks(40);
			server.runCommand("gamerule random_tick_speed 3");
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(garden).is(Blocks.OAK_SAPLING)), "a sapling grew in the workshop");
			server.runOnServer(s -> {
				Workshop.level(s).setBlockAndUpdate(garden, Blocks.AIR.defaultBlockState());
				Workshop.level(s).setBlockAndUpdate(garden.below(), Blocks.SMOOTH_STONE.defaultBlockState());
			});

			// The box's front, its south side, marked in the floor.
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(box.offset(1, -1, N)).is(Blocks.CONCRETE.yellow())),
				"the box's front is not marked in the floor");
			// The build as its miniature beside the box, drawn for the builder, in the texture chosen on the bench.
			String model = null;
			for (int tries = 0; tries < 10 && model == null; tries++) {
				context.waitTicks(5);
				model = server.computeOnServer(s -> justfatlard.minicraft.WorkshopModel.structureOf(plot).orElse(null));
			}
			check(model != null, "no miniature of the build stands beside the box");
			String drawn = model;
			context.waitFor(client -> spanOf(drawn) == 1);
			server.runOnServer(s -> Ledger.get(s).setWholeTexture(plot, true));
			context.waitFor(client -> spanOf(drawn) == N);
			server.runOnServer(s -> Ledger.get(s).setWholeTexture(plot, false));

			// The figure wearing the build: none unless asked for, there once asked, gone once unasked. A
			// block in the box first, for an empty box gives it nothing to wear.
			net.minecraft.world.level.block.state.BlockState cornerWas = server.computeOnServer(s -> Workshop.level(s).getBlockState(Workshop.origin(plot)));
			server.runOnServer(s -> Workshop.level(s).setBlockAndUpdate(Workshop.origin(plot), Blocks.STONE.defaultBlockState()));
			check(server.computeOnServer(s -> justfatlard.minicraft.WorkshopModel.figureOf(plot).isEmpty()), "a figure wears the build with nobody asking");
			server.runOnServer(s -> Ledger.get(s).setShowWorn(plot, true));
			check(settles(context, server, s -> justfatlard.minicraft.WorkshopModel.figureOf(plot)
				.filter(body -> body.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Main.MINIATURE_ITEM)).isPresent()), "asked to show the build worn, no figure beside the box wears it");
			server.runOnServer(s -> Ledger.get(s).setShowWorn(plot, false));
			check(settles(context, server, s -> justfatlard.minicraft.WorkshopModel.figureOf(plot).isEmpty()
				&& Workshop.level(s).getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
					new net.minecraft.world.phys.AABB(Stations.figure(plot, N)).inflate(1)).isEmpty()), "unasked, the figure still stands beside the box");

			// A helmet in the functional slot shows it worn without being asked, and taking it out takes the figure away.
			server.runOnServer(s -> Ledger.get(s).setFunction(plot, new ItemStack(Items.IRON_HELMET)));
			check(settles(context, server, s -> justfatlard.minicraft.WorkshopModel.figureOf(plot)
				.filter(body -> body.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Main.MINIATURE_ITEM)).isPresent()), "with a helmet in the functional slot, no figure beside the box wears the build");
			server.runOnServer(s -> Ledger.get(s).setFunction(plot, ItemStack.EMPTY));
			check(settles(context, server, s -> justfatlard.minicraft.WorkshopModel.figureOf(plot).isEmpty()), "the helmet taken out, the figure still stands beside the box");

			server.runOnServer(s -> Workshop.level(s).setBlockAndUpdate(Workshop.origin(plot), cornerWas));

			// One a stopped server left standing goes when builders next come to the box.
			// Out long enough for the box to be seen empty: it is looked at every ten ticks.
			server.runOnServer(s -> Visits.leave(connection.getServerPlayer()));
			context.waitTicks(15);
			boolean left = server.computeOnServer(s -> {
				var leftover = net.minecraft.world.entity.EntityTypes.MANNEQUIN.create(Workshop.level(s), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				BlockPos spot = Stations.figure(plot, N);
				leftover.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0F, 0F);
				leftover.addTag("minicraft_workshop_figure");
				return Workshop.level(s).addFreshEntity(leftover);
			});
			check(left, "the test could not leave a figure standing to be found");
			check(server.computeOnServer(s -> Visits.enter(connection.getServerPlayer(), plot)), "could not step back in");
			check(settles(context, server, s -> Workshop.level(s).getEntitiesOfClass(net.minecraft.world.entity.decoration.Mannequin.class,
				new net.minecraft.world.phys.AABB(Stations.figure(plot, N)).inflate(1)).isEmpty()), "a figure a stopped server left standing is still there");

			// Out: back where they stood, with exactly what they carried.
			server.runOnServer(s -> Visits.leave(connection.getServerPlayer()));
			context.waitTicks(5);
			check(server.computeOnServer(s -> !Workshop.isWorkshop(connection.getServerPlayer().level())), "still in the workshop");
			check(waitGone(context, server, plot),
				"the miniature beside the box stayed after its builder left");
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().getItem(5).getCount()) == 7, "the diamonds did not come back to their slot");
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().getItem(0).is(Items.IRON_SWORD)), "the sword did not come back");
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Items.OAK_PLANKS)) == 0, "planks came out of the workshop");
			check(server.computeOnServer(s -> !connection.getServerPlayer().getAbilities().mayfly), "can still fly outside");
			check(server.computeOnServer(s -> Session.of(connection.getServerPlayer()) == null), "the session outlived the visit");

			// Finished: a miniature of the two planks, and the box empty again.
			check(server.computeOnServer(s -> Bench.finish(connection.getServerPlayer(), s.overworld(), bench)), "could not finish");
			ItemStack made = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().getItem(i).copy();
				}
				return ItemStack.EMPTY;
			});
			Optional<Miniature> data = Miniature.of(made);
			check(data.isPresent() && data.get().n() == N && data.get().filled() == 2, "the miniature does not hold the two planks: " + data);
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(box).isAir()), "the box was not emptied");

			// Placed: drawn as two cells. Broken: given back whole, and the drawing gone.
			BlockPos stand = origin.west(2);
			server.runOnServer(s -> s.overworld().setBlockAndUpdate(stand, Blocks.STONE.defaultBlockState()));
			hold(server, connection, made.copy());
			AsVanilla vanilla = server.computeOnServer(s -> new AsVanilla(connection.getServerPlayer()));
			InteractionResult placed = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				return player.gameMode.useItemOn(player, s.overworld(), player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(stand).add(0, 0.5, 0), Direction.UP, stand, false));
			});
			check(placed.consumesAction(), "the miniature was not placed");
			BlockPos placedAt = stand.above();
			check(server.computeOnServer(s -> s.overworld().getBlockEntity(placedAt) instanceof MiniatureBlockEntity m && m.miniature() != null), "the placed miniature lost its build");
			check(figures(server, placedAt) == 2, "not drawn as two cells: " + figures(server, placedAt));
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(placedAt));
			context.waitTick();
			check(figures(server, placedAt) == 0, "the drawing outlived the block");
			server.runOnServer(s -> vanilla.close());
			List<ItemEntity> back = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(placedAt).inflate(2),
				item -> item.getItem().is(Main.MINIATURE_ITEM)));
			check(back.size() == 1 && Miniature.of(back.get(0).getItem()).map(Miniature::filled).orElse(0) == 2, "the miniature did not come back whole");
			ItemStack again = back.get(0).getItem().copy();
			server.runOnServer(s -> back.get(0).discard());

			System.out.println("[minicraft-test] loop reached the leftovers");
			// Leftovers out whole, crumbs kept: 190 cells is two blocks and 62 over.
			server.runOnServer(s -> connection.getServerPlayer().getInventory().clearContent());
			server.runOnServer(s -> Bench.withdraw(connection.getServerPlayer(), s.overworld(), bench));
			check(server.computeOnServer(s -> connection.getServerPlayer().getInventory().countItem(Items.OAK_PLANKS)) == 2, "did not take out two whole planks");
			check(cells(server, plot) == 3 * PER_BLOCK - 2 - 2 * PER_BLOCK, "the crumbs are wrong: " + cells(server, plot));

			// Back on the bench, changed, finished again.
			hold(server, connection, again);
			server.runOnServer(s -> Bench.edit(connection.getServerPlayer(), s.overworld(), bench, connection.getServerPlayer().getMainHandItem()));
			check(server.computeOnServer(s -> Workshop.level(s).getBlockState(box).is(Blocks.OAK_PLANKS)), "the miniature was not stood up in the box");
			check(server.computeOnServer(s -> Visits.enter(connection.getServerPlayer(), plot)), "could not step in to change it");
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(box.east()));
			server.runOnServer(s -> Visits.leave(connection.getServerPlayer()));
			check(server.computeOnServer(s -> Bench.finish(connection.getServerPlayer(), s.overworld(), bench)), "could not finish the change");
			int filled = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					Optional<Miniature> m = Miniature.of(player.getInventory().getItem(i));
					if (m.isPresent()) return m.get().filled();
				}
				return -1;
			});
			check(filled == 1, "the changed miniature does not hold one plank: " + filled);

			// The bench broken with a build on it: the build comes out as a miniature, the plot goes back.
			hold(server, connection, server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(i);
				}
				return ItemStack.EMPTY;
			}));
			server.runOnServer(s -> Bench.edit(connection.getServerPlayer(), s.overworld(), bench, connection.getServerPlayer().getMainHandItem()));
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(bench));
			context.waitTick();
			int dropped = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(bench).inflate(2),
				item -> item.getItem().is(Main.MINIATURE_ITEM)).size());
			check(dropped == 1, "the broken bench did not give up its build: " + dropped);
			check(server.computeOnServer(s -> Ledger.get(s).project(plot) == null), "the broken bench kept its plot");
			System.out.println("[minicraft-test] whole loop passed");
			standsOnIt(context, server, connection, origin.north(4));
			picture(context, server, connection, origin.south(24));
		}
	}

	/**
	 * A miniature that is a floor a quarter of a block thick is a quarter of a block thick to stand
	 * on, on the server and on this client both, and aimed at as one.
	 */
	private static void standsOnIt(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at) {
		server.runCommand("gamemode survival @a");
		ItemStack floor = server.computeOnServer(s -> {
			ServerLevel workshop = Workshop.level(s);
			BlockPos min = new BlockPos(32, 200, 0);
			for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) workshop.setBlock(min.offset(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState(), 2);
			return Miniature.capture(workshop, min, N).orElseThrow().toItem();
		});
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState());
			if (level.getBlockEntity(at) instanceof MiniatureBlockEntity m) m.applyComponentsFromItemStack(floor);
			Main.MINIATURE.setPlacedBy(level, at, level.getBlockState(at), null, floor);
		});
		context.waitTicks(5);
		double serverTop = server.computeOnServer(s -> s.overworld().getBlockState(at).getCollisionShape(s.overworld(), at)
			.max(net.minecraft.core.Direction.Axis.Y));
		check(Math.abs(serverTop - 0.25) < 1.0E-6, "the server takes the floor as " + serverTop + " high, not a quarter");
		double clientTop = context.computeOnClient(client -> client.level.getBlockState(at).getCollisionShape(client.level, at)
			.max(net.minecraft.core.Direction.Axis.Y));
		check(Math.abs(clientTop - 0.25) < 1.0E-6, "the client takes the floor as " + clientTop + " high, not a quarter");

		// Dropped onto it, the player comes to rest a quarter of a block up.
		server.runOnServer(s -> connection.getServerPlayer().teleportTo(at.getX() + 0.5, at.getY() + 2, at.getZ() + 0.5));
		context.waitTicks(40);
		double standing = server.computeOnServer(s -> connection.getServerPlayer().getY()) - at.getY();
		check(Math.abs(standing - 0.25) < 0.01, "the player does not stand on the floor: " + standing + " above it");
	}

	/** A little cottage, built straight into a box, finished, and placed four times, each as it was built, to look at by eye. */
	private static void picture(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos at) {
		int n = 8;
		ItemStack cottage = server.computeOnServer(s -> {
			ServerLevel workshop = Workshop.level(s);
			BlockPos min = new BlockPos(0, 200, 0);
			net.minecraft.world.level.block.state.BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
			net.minecraft.world.level.block.state.BlockState log = Blocks.STRIPPED_OAK_LOG.defaultBlockState();
			for (int y = 0; y < 4; y++) for (int x = 1; x < 7; x++) for (int z = 1; z < 7; z++) {
				boolean wall = x == 1 || x == 6 || z == 1 || z == 6;
				boolean corner = (x == 1 || x == 6) && (z == 1 || z == 6);
				if (!wall && y > 0) continue;
				net.minecraft.world.level.block.state.BlockState state = y == 0 ? Blocks.COBBLESTONE.defaultBlockState() : corner ? log : planks;
				if (z == 6 && x == 3 && y < 3 && y > 0) state = Blocks.AIR.defaultBlockState();
				if (y == 2 && (x == 1 || x == 6) && z == 3) state = Blocks.GLASS_PANE.defaultBlockState();
				workshop.setBlock(min.offset(x, y, z), state, 2);
			}
			for (int x = 0; x < 8; x++) for (int step = 0; step < 4; step++) {
				workshop.setBlock(min.offset(x, 4 + step, step), Blocks.BRICK_STAIRS.defaultBlockState()
					.setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.SOUTH), 2);
				workshop.setBlock(min.offset(x, 4 + step, 7 - step), Blocks.BRICK_STAIRS.defaultBlockState()
					.setValue(net.minecraft.world.level.block.StairBlock.FACING, Direction.NORTH), 2);
			}
			workshop.setBlock(min.offset(3, 1, 7), Blocks.POPPY.defaultBlockState(), 2);
			return Miniature.capture(workshop, min, n).orElseThrow().toItem();
		});
		// A garden bed built in the bottom half of its box: a slab, half a block when placed.
		ItemStack garden = server.computeOnServer(s -> {
			ServerLevel workshop = Workshop.level(s);
			BlockPos min = new BlockPos(0, 200, 32);
			net.minecraft.world.level.block.state.BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
			for (int x = 0; x < n; x++) for (int z = 0; z < n; z++) {
				boolean edge = x == 0 || x == n - 1 || z == 0 || z == n - 1;
				boolean path = x == 3 || x == 4;
				workshop.setBlock(min.offset(x, 0, z), path ? Blocks.DIRT_PATH.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				net.minecraft.world.level.block.state.BlockState above = edge && !(path && z == n - 1) ? fence
					: path ? Blocks.AIR.defaultBlockState()
					: (x + z) % 3 == 0 ? Blocks.POPPY.defaultBlockState()
					: (x + z) % 3 == 1 ? Blocks.DANDELION.defaultBlockState() : Blocks.CORNFLOWER.defaultBlockState();
				workshop.setBlock(min.offset(x, 1, z), above, 3);
			}
			return Miniature.capture(workshop, min, n, n / 2).orElseThrow().toItem();
		});
		server.runOnServer(s -> {
			for (int i = 0; i < 3; i++) s.overworld().setBlockAndUpdate(at.east(i * 2).below(), Blocks.STONE.defaultBlockState());
			s.overworld().setBlockAndUpdate(at.west(2), Main.BENCH.defaultBlockState());
		});
		ItemStack[] shown = {cottage, garden, cottage};
		for (int i = 0; i < 3; i++) {
			BlockPos spot = at.east(i * 2);
			ItemStack item = shown[i];
			boolean slab = item == garden;
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				var state = Main.MINIATURE.defaultBlockState();
				if (slab) state = state.setValue(MiniatureBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.BOTTOM);
				level.setBlockAndUpdate(spot, state);
				if (level.getBlockEntity(spot) instanceof MiniatureBlockEntity m) m.applyComponentsFromItemStack(item);
				Main.MINIATURE.setPlacedBy(level, spot, level.getBlockState(spot), null, item);
			});
		}
		justfatlard.pandorical.gametest.Pictures.stage(context, server, justfatlard.pandorical.gametest.Pictures.AFTERNOON);
		context.runOnClient(client -> client.gui.toastManager().clear());
		Vec3 middle = Vec3.atBottomCenterOf(at.east(1)).add(0, 0.4, 0);
		justfatlard.pandorical.gametest.Pictures.look(server, middle.add(0.4, 1.5, 3.4), middle);
		context.waitTicks(20);
		// This client draws structures, so it is sent each miniature's anchor and none of its figures.
		int seen = context.computeOnClient(client -> client.level.getEntitiesOfClass(Display.BlockDisplay.class,
			new AABB(at).expandTowards(5, 1, 0).inflate(0.5)).size());
		check(seen == 3, "the client was sent figures, or no anchors: " + seen + " displays for three miniatures");
		justfatlard.pandorical.gametest.Pictures.frame(context, connection, "bench-and-miniatures");
		// The staging hid the HUD for the picture; the tests after this one draw the hand and hotbar.
		context.runOnClient(client -> { if (client.gui.hud.isHidden()) client.gui.hud.toggle(); });
	}

	private static long cells(TestServerContext server, int plot) {
		return server.computeOnServer(s -> Ledger.get(s).project(plot).cells(Items.OAK_PLANKS));
	}

	private static void hold(TestServerContext server, TestServerConnection connection, ItemStack stack) {
		server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, stack));
	}

	/** Place from the pack, the way a click does: the material's window selected, the top of a block clicked. */
	private static InteractionResult place(TestServerContext server, TestServerConnection connection, BlockPos on, net.minecraft.world.item.Item item) {
		return server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			for (int i = 0; i < 9; i++) if (player.getInventory().getItem(i).is(item)) player.getInventory().setSelectedSlot(i);
			ServerLevel level = Workshop.level(s);
			return player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false));
		});
	}

	private static int figures(TestServerContext server, BlockPos pos) {
		return server.computeOnServer(s -> s.overworld().getEntitiesOfClass(Display.BlockDisplay.class, new AABB(pos).inflate(0.1),
			d -> d.entityTags().contains(MiniatureBlockEntity.FIGURE_TAG) && !d.isRemoved()).size());
	}

	/**
	 * Only what can stand in the box goes in: on its floor, or on something loaded. A torch on the
	 * floor at once; seeds and a sapling once what they grow in is loaded; kelp never, with no water.
	 * Everything loaded here is taken back out after.
	 */
	private static void footing(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot) {
		check(loads(server, connection, bench, plot, Items.TORCH), "a torch would not load, and stands on the floor");
		check(!loads(server, connection, bench, plot, Items.WHEAT_SEEDS), "seeds loaded with no farmland to plant them in");
		check(!loads(server, connection, bench, plot, Items.OAK_SAPLING), "a sapling loaded with no dirt to plant it in");
		check(!loads(server, connection, bench, plot, Items.KELP), "kelp loaded, and the box has no water");
		check(!loads(server, connection, bench, plot, Items.SUGAR_CANE), "sugar cane loaded, and the box has no water");
		check(loads(server, connection, bench, plot, Items.FARMLAND), "farmland would not load");
		check(loads(server, connection, bench, plot, Items.WHEAT_SEEDS), "seeds would not load with farmland loaded");
		check(loads(server, connection, bench, plot, Items.DIRT), "dirt would not load");
		check(loads(server, connection, bench, plot, Items.OAK_SAPLING), "a sapling would not load with dirt loaded");
		check(!loads(server, connection, bench, plot, Items.KELP), "kelp loaded once dirt was in");
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			for (Item item : List.of(Items.TORCH, Items.FARMLAND, Items.WHEAT_SEEDS, Items.DIRT, Items.OAK_SAPLING)) {
				ledger.change(plot, item, -ledger.project(plot).cells(item));
			}
		});
	}

	/** One of this, loaded from the hand, and whether it went in; the hand left empty either way. */
	private static boolean loads(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, Item item) {
		return server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
			boolean in = Bench.load(player, s.overworld(), bench, player.getMainHandItem());
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			return in;
		});
	}

	/** The texture span the client draws this structure with, or 0 if it draws no such structure; by reflection, as Pandorical's client classes are not on this test's compile path. */
	private static int spanOf(String id) {
		try {
			Class<?> manager = Class.forName("justfatlard.pandorical.client.structure.StructureManager");
			Object drawn = ((java.util.Map<?, ?>) manager.getMethod("byId").invoke(null)).get(id);
			return drawn == null ? 0 : drawn.getClass().getField("textureSpan").getInt(drawn);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read the client's structures", e);
		}
	}

	/** Whether the box's miniature goes within a second, as the workshop reads its boxes twice a second. */
	private static boolean waitGone(ClientGameTestContext context, TestServerContext server, int plot) {
		context.waitTicks(20);
		return server.computeOnServer(s -> justfatlard.minicraft.WorkshopModel.structureOf(plot).isEmpty());
	}

	/**
	 * Whether this comes to hold within fifty ticks: the workshop's model and figure are looked at
	 * every ten, so a change shows within one of those, but not on the tick it is made.
	 */
	private static boolean settles(ClientGameTestContext context, TestServerContext server, java.util.function.Function<net.minecraft.server.MinecraftServer, Boolean> holds) {
		for (int tries = 0; tries < 10; tries++) {
			context.waitTicks(5);
			if (server.computeOnServer(holds::apply)) return true;
		}
		return false;
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
