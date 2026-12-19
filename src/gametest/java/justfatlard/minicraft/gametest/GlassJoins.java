package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Set;

/**
 * Glass in a miniature joins as Better Glass joins it full size: a cube of glass cells framed only
 * round its outside, a wall of them one clear sheet, placed, in hand and shown as an item, its
 * texture on each cell and across the whole block. A frame for looking over
 * by eye, left in the run folder; without Better Glass there is nothing to join.
 */
public final class GlassJoins implements FabricClientGameTest {
	private static final int N = 4;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		if (!FabricLoader.getInstance().isModLoaded("better-glass-justfatlard")) {
			System.out.println("[minicraft-test] glass joins: Better Glass is not loaded, so there is no joined glass to show");
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.runCommand("time set noon");
			server.runCommand("gamerule advance_time false");
			BlockPos origin = server.computeOnServer(s -> connection.getServerPlayer().blockPosition());
			BlockPos cube = origin.north(3).west(1);
			BlockPos wall = origin.north(3).east(1);
			BlockPos item = origin.north(2).above();
			for (boolean whole : new boolean[] {false, true}) {
				server.runOnServer(s -> {
					s.overworld().getEntitiesOfClass(Display.ItemDisplay.class, new net.minecraft.world.phys.AABB(item).inflate(1)).forEach(e -> e.discard());
					for (BlockPos at : List.of(cube, wall)) {
						s.overworld().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
						s.overworld().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
						s.overworld().setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
					}
					MiniatureBlock.stand(s.overworld(), cube, glass(false, whole).toItem());
					MiniatureBlock.stand(s.overworld(), wall, glass(true, whole).toItem());
					Display.ItemDisplay shown = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, s.overworld());
					shown.getSlot(0).set(glass(false, whole).toItem());
					shown.setPos(Vec3.atCenterOf(item));
					s.overworld().addFreshEntity(shown);
					ServerPlayer player = connection.getServerPlayer();
					player.setItemInHand(InteractionHand.MAIN_HAND, glass(false, whole).toItem());
					Vec3 feet = Vec3.atBottomCenterOf(origin);
					Vec3 aim = Vec3.atCenterOf(origin.north(3)).subtract(feet.add(0, player.getEyeHeight(), 0));
					float yaw = (float) Math.toDegrees(Math.atan2(-aim.x, aim.z));
					float pitch = (float) -Math.toDegrees(Math.atan2(aim.y, Math.sqrt(aim.x * aim.x + aim.z * aim.z)));
					player.teleportTo(s.overworld(), feet.x, feet.y, feet.z, Set.of(), yaw, pitch, true);
				});
				Pictures.settle(context, connection);
				String name = whole ? "minicraft-glass-joins-whole-texture" : "minicraft-glass-joins";
				java.nio.file.Path frame = context.takeScreenshot(TestScreenshotOptions.of(name)
					.withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
				System.out.println("[minicraft-test] glass joins pictured at " + frame);
			}
		}
	}

	/** A cube of glass cells, or a wall of them one cell deep at the back, its texture on each cell or across the whole block. */
	private static Looks glass(boolean wall, boolean whole) {
		byte[] cells = new byte[N * N * N];
		for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) {
			if (!wall || z == 0) cells[(y * N + z) * N + x] = 1;
		}
		return Looks.plain(new Miniature(N, List.of(Blocks.GLASS.defaultBlockState()), cells)).withWholeTexture(whole);
	}
}
