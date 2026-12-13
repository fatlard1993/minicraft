package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * A miniature with something bright in it lights what is around it when it is carried, as a torch
 * or a lantern does: worn on the head, held, and as it comes back from being placed and broken.
 * A dark one gives no light.
 */
public final class WornLight implements FabricClientGameTest {
	private static final int N = 2;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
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

			// Glowstone and stone, finished at the bench.
			ItemStack lit = finish(server, connection, bench, plot, true);
			ItemStack dark = finish(server, connection, bench, plot, false);
			check(levelOf(dark) == 0, "a miniature of plain stone gives light " + levelOf(dark));
			check(levelOf(lit) == 15, "a miniature with glowstone in it gives light " + levelOf(lit) + " as an item, not glowstone's 15");

			// Worn on the head, by the player as their client sees them.
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, lit.copy()));
			context.waitTicks(5);
			int worn = context.computeOnClient(client -> levelOf(client.player));
			check(worn == 15, "a miniature with glowstone in it, worn on the head, lights the world " + worn + ", not 15");
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));

			// Held.
			server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, lit.copy()));
			context.waitTicks(5);
			int held = context.computeOnClient(client -> levelOf(client.player));
			check(held == 15, "a miniature with glowstone in it, held, lights the world " + held + ", not 15");

			// Placed and broken: what comes back still gives light.
			BlockPos stand = origin.west(3);
			BlockPos at = stand.above();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(stand, Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				ServerPlayer player = connection.getServerPlayer();
				player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(stand).add(0, 0.5, 0), Direction.UP, stand, false));
			});
			check(server.computeOnServer(s -> s.overworld().getBlockState(at).is(Main.MINIATURE)), "the lit miniature was not placed");
			server.runOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(at));
			context.waitTick();
			List<ItemStack> back = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(2),
				item -> item.getItem().is(Main.MINIATURE_ITEM)).stream().map(item -> item.getItem().copy()).toList());
			check(back.size() == 1, "the broken miniature did not drop: " + back.size());
			check(levelOf(back.get(0)) == 15, "broken and picked up again, the lit miniature gives light " + levelOf(back.get(0)));
			// And placed again, it lights the world as it did.
			check(server.computeOnServer(s -> {
				ServerLevel level = s.overworld();
				ServerPlayer player = connection.getServerPlayer();
				player.setItemInHand(InteractionHand.MAIN_HAND, back.get(0).copy());
				player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(stand).add(0, 0.5, 0), Direction.UP, stand, false));
				return level.getBlockState(at).is(Main.MINIATURE) && level.getBlockState(at).getLightEmission() == 15;
			}), "placed again, the lit miniature does not give glowstone's light");
			System.out.println("[minicraft-test] worn light passed");
		}
	}

	/** A miniature of a glowstone and a stone, or of two stones, finished and taken out of the pack. */
	private static ItemStack finish(TestServerContext server, TestServerConnection connection, BlockPos bench, int plot, boolean glowing) {
		server.runOnServer(s -> {
			Ledger ledger = Ledger.get(s);
			if (ledger.project(plot).n() == 0) ledger.setSize(plot, N);
			ServerLevel workshop = Workshop.level(s);
			Workshop.prepare(workshop, plot, N);
			BlockPos box = Workshop.origin(plot);
			workshop.setBlock(box, (glowing ? Blocks.GLOWSTONE : Blocks.STONE).defaultBlockState(), 2);
			workshop.setBlock(box.east(), Blocks.STONE.defaultBlockState(), 2);
		});
		check(server.computeOnServer(s -> Bench.finish(connection.getServerPlayer(), s.overworld(), bench)), "could not finish the miniature");
		ItemStack made = server.computeOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(i);
			}
			return ItemStack.EMPTY;
		});
		check(!made.isEmpty(), "no miniature was handed over");
		return made;
	}

	/** What Pandorical's dynamic lights give for this item; by reflection, as Pandorical's client classes are not on this test's compile path. */
	private static int levelOf(ItemStack stack) {
		try {
			return (int) Class.forName("justfatlard.pandorical.client.render.DynamicLights").getMethod("levelOf", ItemStack.class).invoke(null, stack);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read Pandorical's dynamic lights", e);
		}
	}

	/** What Pandorical's dynamic lights give for this entity, everything it holds and wears counted. */
	private static int levelOf(Entity entity) {
		try {
			return (int) Class.forName("justfatlard.pandorical.client.render.DynamicLights").getMethod("levelOf", Entity.class).invoke(null, entity);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read Pandorical's dynamic lights", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
