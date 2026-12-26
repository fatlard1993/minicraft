package justfatlard.minicraft.gametest;

import java.util.ArrayList;
import java.util.List;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A miniature table holds what a block holds: a cake, a sign and a banner stand on it, a sign, a
 * banner, an item frame and a painting hang on it, each put there by hand and still there after the
 * blocks round it have changed. The path under one stays a path, and a cake
 * still does not stand on a torch.
 */
public final class HoldsThingsUp implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			List<String> wrong = new ArrayList<>();
			BlockPos[] start = new BlockPos[1];
			Item[] onTop = {Items.CAKE, Items.OAK_SIGN, Items.BANNER.pick(DyeColor.WHITE)};
			Item[] onSide = {Items.OAK_SIGN, Items.BANNER.pick(DyeColor.WHITE)};
			Item[] hung = {Items.ITEM_FRAME, Items.PAINTING};
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				ServerPlayer player = session.player();
				start[0] = player.blockPosition().offset(3, 0, 3);
				BlockPos at = start[0];
				for (Item item : onTop) {
					table(level, at);
					use(level, player, item, at, Direction.UP);
					at = at.east(3);
				}
				at = start[0].south(4);
				for (Item item : onSide) {
					table(level, at);
					use(level, player, item, at, Direction.SOUTH);
					at = at.east(3);
				}
				for (Item item : hung) {
					table(level, at);
					use(level, player, item, at, Direction.SOUTH);
					at = at.east(3);
				}
				BlockPos path = start[0].south(8).east(4);
				table(level, path);
				level.setBlockAndUpdate(path.below(), Blocks.DIRT_PATH.defaultBlockState());
				level.setBlockAndUpdate(path.above(), Blocks.STONE.defaultBlockState());
				level.updateNeighborsAt(path, Blocks.STONE);
				level.getBlockState(path).updateNeighbourShapes(level, path, Block.UPDATE_ALL);
				BlockPos torch = start[0].south(8).east(8);
				level.setBlockAndUpdate(torch, Blocks.TORCH.defaultBlockState());
				if (Blocks.CAKE.defaultBlockState().canSurvive(level, torch.above())) wrong.add("a cake stands on a torch");
			});
			// A frame or a painting looks at what holds it every hundred ticks.
			session.waitTicks(120);
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos at = start[0];
				for (Item item : onTop) {
					settle(level, at);
					holds(level, at.above(), item, wrong, "on");
					at = at.east(3);
				}
				at = start[0].south(4);
				for (Item item : onSide) {
					settle(level, at);
					holds(level, at.south(), item, wrong, "against");
					at = at.east(3);
				}
				for (Item item : hung) {
					if (level.getEntitiesOfClass(HangingEntity.class, new AABB(at.south())).isEmpty()) wrong.add(item + " does not hang on a miniature");
					at = at.east(3);
				}
				if (!level.getBlockState(start[0].south(8).east(4).below()).is(Blocks.DIRT_PATH)) wrong.add("the path under a miniature is gone");
			});
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
			System.out.println("[minicraft test] PASSED HoldsThingsUp");
		});
	}

	/** One leg and a whole top. */
	static void table(ServerLevel level, BlockPos at) {
		level.setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
		Miniature build = new Miniature(2, 2, List.of(Blocks.OAK_PLANKS.defaultBlockState()), new byte[] {1, 0, 0, 0, 1, 1, 1, 1});
		MiniatureBlock.stand(level, at, Looks.plain(build).toItem());
		if (!level.getBlockState(at).is(Main.MINIATURE)) throw new AssertionError("no miniature to test with at " + at);
	}

	private static void use(ServerLevel level, ServerPlayer player, Item item, BlockPos on, Direction face) {
		ItemStack stack = new ItemStack(item);
		player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		Vec3 at = Vec3.atCenterOf(on).add(face.getStepX() * 0.5, face.getStepY() * 0.5, face.getStepZ() * 0.5);
		player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(at, face, on, false));
	}

	private static void settle(ServerLevel level, BlockPos at) {
		level.getBlockState(at).updateNeighbourShapes(level, at, Block.UPDATE_ALL);
	}

	private static void holds(ServerLevel level, BlockPos at, Item item, List<String> wrong, String how) {
		BlockState there = level.getBlockState(at);
		if (there.isAir()) wrong.add(item + " does not stay " + how + " a miniature");
	}
}
