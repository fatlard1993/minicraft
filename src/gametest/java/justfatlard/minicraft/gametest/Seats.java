package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Copying;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.minicraft.api.MinicraftApi;
import justfatlard.pandorical.gametest.Smoke;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** A cushion in the functional slot makes a chair of a miniature chair: sat on by its seat, one at a time, and nothing left behind. */
public class Seats implements FabricClientGameTest {
	private static final int N = 2;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		BlockPos[] chair = new BlockPos[1];
		var save = new Object() { net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave world; };
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			save.world = world.getWorldSave();
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			BlockPos at = bench.offset(-5, 0, 0);
			chair[0] = at;
			ItemStack item = finish(server, connection, bench);
			check(Looks.of(item).orElseThrow().function().equals(Optional.of(cushion(DyeColor.RED))), "the chair is not a red cushion's: " + Looks.of(item).orElseThrow().function());
			check(Copying.matches(cushion(DyeColor.RED), new ItemStack(cushion(DyeColor.BLUE))), "a blue cushion will not do for a copy");
			check(!Copying.matches(cushion(DyeColor.RED), new ItemStack(Items.CHEST)), "a chest does for a copy of a seat");

			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				for (BlockPos clear : BlockPos.betweenClosed(at.offset(-2, 0, -2), at.offset(2, 2, 2))) level.setBlockAndUpdate(clear, Blocks.AIR.defaultBlockState());
				for (BlockPos floor : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, -1, 2))) level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
				ServerPlayer player = connection.getServerPlayer();
				player.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 2.0, java.util.Set.of(), 180, 20, true);
				player.setItemInHand(InteractionHand.MAIN_HAND, item.copy());
				player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(at.below()).add(0, 0.5, 0), Direction.UP, at.below(), false));
			});
			check(server.computeOnServer(s -> s.overworld().getBlockState(at).is(Main.MINIATURE)), "the chair was not placed");

			sit(server, connection, at);
			context.waitTicks(5);
			check(server.computeOnServer(s -> connection.getServerPlayer().isPassenger()), "a right-click did not sit on the chair");
			check(context.computeOnClient(client -> client.player.isPassenger()), "the player's own client does not see them sitting");
			double height = server.computeOnServer(s -> connection.getServerPlayer().getVehicle().getY()) - at.getY();
			check(Math.abs(height - 0.5) < 0.001, "sat " + height + " up the block, not on the chair's seat at a half");
			float yaw = context.computeOnClient(client -> client.player.getYRot());
			check(Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw)) < 1, "sat facing " + yaw + ", not south, away from the chair's back");
			sit(server, connection, at);
			context.waitTicks(3);
			check(seats(server, at) == 1, "a click while seated left " + seats(server, at) + " seats");
			context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT));
			context.waitTicks(3);
			context.takeScreenshot("sitting-on-a-miniature");
			context.runOnClient(client -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));

			server.runOnServer(s -> connection.getServerPlayer().stopRiding());
			context.waitTicks(5);
			check(seats(server, at) == 0, "getting up left the seat behind");
			check(server.computeOnServer(s -> s.overworld().noCollision(connection.getServerPlayer())), "getting up stood the player inside something");

			context.waitTicks(70);
			sit(server, connection, at);
			context.waitTicks(3);
			check(seats(server, at) == 1, "the chair could not be sat on again");
			server.runOnServer(s -> s.overworld().destroyBlock(at, false));
			context.waitTicks(3);
			check(!server.computeOnServer(s -> connection.getServerPlayer().isPassenger()), "still sitting on a chair that was broken");
			check(seats(server, at) == 0, "breaking the chair left its seat behind");

			server.runOnServer(s -> justfatlard.minicraft.MiniatureBlock.stand(s.overworld(), at, item.copy()));
			context.waitTicks(70);
			sit(server, connection, at);
			context.waitTicks(3);
			check(seats(server, at) == 1, "the chair stood again could not be sat on");

			// Another mod sits a villager down on a second chair, where the world is then closed on both.
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				BlockPos second = at.east(2);
				justfatlard.minicraft.MiniatureBlock.stand(level, second, item.copy());
				check(MinicraftApi.isSeat(level, second) && !MinicraftApi.isSeat(level, second.below()), "a chair is not told from the floor");
				var villager = net.minecraft.world.entity.EntityTypes.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
				villager.snapTo(second.getX() + 0.5, second.getY(), second.getZ() + 1.5, 90, 0);
				level.addFreshEntity(villager);
				check(!MinicraftApi.sit(level, at, villager), "a villager sat down on a chair the player sits on");
				check(MinicraftApi.sit(level, second, villager) && villager.isPassenger(), "the villager could not sit down");
				check(!MinicraftApi.sit(level, second, villager), "a chair with somebody on it was given away again");
				check(villager.getYRot() == 0, "the villager sits facing " + villager.getYRot() + ", not away from the chair's back");
			});
		}
		// Left while sitting: the world comes back with the player stood up and no seat in it.
		try (TestSingleplayerContext world = save.world.open()) {
			world.getConnection().waitForChunksRender();
			context.waitTicks(10);
			check(!world.getServer().computeOnServer(s -> world.getConnection().getServerPlayer().isPassenger()), "back in the world, still riding something");
			double y = world.getServer().computeOnServer(server -> world.getConnection().getServerPlayer().getY());
			check(y >= chair[0].getY(), "back in the world " + (chair[0].getY() - y) + " under the floor the chair stands on");
			check(world.getServer().computeOnServer(server -> server.overworld().noCollision(world.getConnection().getServerPlayer())), "back in the world stood inside something");
			check(seats(world.getServer(), chair[0]) == 0, "leaving while sitting left the seat in the world");
			world.getServer().runOnServer(s -> {
				var villagers = s.overworld().getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class, new AABB(chair[0]).inflate(12));
				check(villagers.size() == 1, villagers.size() + " villagers came back of the one that sat on a chair as the world closed");
				check(!villagers.getFirst().isPassenger() && s.overworld().noCollision(villagers.getFirst()), "the villager came back still sitting, or stood inside something");
				check(seats(s.overworld(), chair[0].east(2)) == 0, "the villager's seat was left in the world");
			});
		}
		System.out.println("[minicraft-test] seats passed");
	}

	private static net.minecraft.world.item.Item cushion(DyeColor color) {
		return Items.CUSHION.pick(color);
	}

	/** A chair cut two to a side, a seat with a back along the north, the cushion right-clicked onto the bench. */
	private static ItemStack finish(TestServerContext server, TestServerConnection connection, BlockPos bench) {
		return server.computeOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer player = connection.getServerPlayer();
			level.setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
			int plot = ((BenchBlockEntity) level.getBlockEntity(bench)).plot();
			Ledger.get(s).setSize(plot, N);
			ServerLevel workshop = Workshop.level(s);
			Workshop.prepare(workshop, plot, N);
			BlockPos origin = Workshop.origin(plot);
			for (int x = 0; x < N; x++) {
				for (int z = 0; z < N; z++) workshop.setBlock(origin.offset(x, 0, z), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
				workshop.setBlock(origin.offset(x, 1, 0), Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
			}
			player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(cushion(DyeColor.RED)));
			player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(bench), Direction.UP, bench, false));
			check(player.getMainHandItem().isEmpty(), "the bench did not take the cushion");
			player.getInventory().clearContent();
			check(Bench.finish(player, level, bench), "could not finish the chair");
			for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
				ItemStack stack = player.getInventory().getItem(slot);
				if (stack.is(Main.MINIATURE_ITEM)) return stack.copyAndClear();
			}
			throw new AssertionError("no chair was handed over");
		});
	}

	private static void sit(TestServerContext server, TestServerConnection connection, BlockPos at) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.gameMode.useItemOn(player, s.overworld(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
		});
	}

	/** The seats at the chair, by their tag. */
	private static int seats(TestServerContext server, BlockPos at) {
		return server.computeOnServer(s -> seats(s.overworld(), at));
	}

	private static int seats(ServerLevel level, BlockPos at) {
		return level.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(at).inflate(0.9),
			piece -> piece.entityTags().contains("minicraft_seat") && !((Entity) piece).isRemoved()).size();
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
