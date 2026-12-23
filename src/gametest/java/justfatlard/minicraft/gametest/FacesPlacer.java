package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Constructing;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.OtherHalf;
import justfatlard.minicraft.api.MinicraftApi;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The front the box marks faces whoever places the miniature, whichever way they look: as it is
 * drawn, as it is built full size, and for a second miniature sharing a block, saved and loaded too.
 */
public class FacesPlacer implements FabricClientGameTest {
	private static final int N = 2;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			List<String> wrong = world.getServer().computeOnServer(server -> {
				List<String> found = new ArrayList<>();
				ServerPlayer player = world.getConnection().getServerPlayer();
				BlockPos start = player.blockPosition().offset(4, 0, 4);
				for (Direction looking : Direction.Plane.HORIZONTAL) {
					found.addAll(faces(server.overworld(), player, start.offset(0, 0, 3 * looking.get2DDataValue()), looking));
				}
				return found;
			});
			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] faces placer passed");
	}

	private static List<String> faces(ServerLevel level, ServerPlayer player, BlockPos at, Direction looking) {
		List<String> wrong = new ArrayList<>();
		Direction front = looking.getOpposite();
		player.setYRot(looking.toYRot());
		place(level, player, build(N), at.below());
		MinicraftApi.Cells cells = MinicraftApi.cells(level, at).orElse(null);
		if (cells == null) return List.of("no miniature was placed looking " + looking);
		if (!goldAt(cells::at, front)) wrong.add("placed looking " + looking + ", its front does not face " + front);
		Constructing.Survey survey = Constructing.survey(player, level, at);
		if (!goldAt(survey.build()::at, front)) wrong.add("placed looking " + looking + ", it would be built full size facing another way");

		BlockPos shared = at.east(3);
		player.setYRot(Direction.NORTH.toYRot());
		place(level, player, build(1), shared.below());
		player.setYRot(looking.toYRot());
		place(level, player, build(1), shared);
		if (!(level.getBlockEntity(shared) instanceof MiniatureBlockEntity host) || !(host.other().orElse(null) instanceof OtherHalf.Mini mini)) {
			wrong.add("a second slab did not share the block");
			return wrong;
		}
		if (mini.facing() != front) wrong.add("a slab sharing a block, placed looking " + looking + ", faces " + mini.facing());
		BlockEntity again = BlockEntity.loadStatic(shared, level.getBlockState(shared), host.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
		if (!(again instanceof MiniatureBlockEntity loaded) || !(loaded.other().orElse(null) instanceof OtherHalf.Mini kept) || kept.facing() != front) {
			wrong.add("saved and loaded, a slab sharing a block lost its facing " + front);
		}
		return wrong;
	}

	private interface Grid {
		BlockState at(int x, int y, int z);
	}

	/** Whether the gold, the build's front, is along this side of the grid and nowhere else. */
	private static boolean goldAt(Grid grid, Direction side) {
		for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
			boolean along = switch (side) {
				case NORTH -> z == 0;
				case SOUTH -> z == N - 1;
				case WEST -> x == 0;
				default -> x == N - 1;
			};
			if (grid.at(x, 0, z).is(Blocks.GOLD_BLOCK) != along) return false;
		}
		return true;
	}

	/** Gold along the front, the box's south side, and stone behind it. */
	private static ItemStack build(int height) {
		byte[] cells = new byte[N * height * N];
		for (int i = 0; i < cells.length; i++) cells[i] = (byte) (i / N % N == N - 1 ? 1 : 2);
		return Looks.plain(new Miniature(N, height, List.of(Blocks.GOLD_BLOCK.defaultBlockState(), Blocks.STONE.defaultBlockState()), cells)).toItem();
	}

	private static void place(ServerLevel level, ServerPlayer player, ItemStack item, BlockPos on) {
		if (!level.getBlockState(on).is(Main.MINIATURE)) {
			level.setBlockAndUpdate(on, Blocks.STONE.defaultBlockState());
			level.setBlockAndUpdate(on.above(), Blocks.AIR.defaultBlockState());
		}
		double top = level.getBlockState(on).is(Main.MINIATURE) ? 0.5 : 1;
		player.setItemInHand(InteractionHand.MAIN_HAND, item);
		player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
			new BlockHitResult(new Vec3(on.getX() + 0.5, on.getY() + top, on.getZ() + 0.5), Direction.UP, on, false));
	}
}
