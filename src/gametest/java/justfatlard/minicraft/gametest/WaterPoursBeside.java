package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Water emptied at a miniature goes in the block beside it, and the miniature stands. */
public final class WaterPoursBeside implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> {
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				BlockPos at = session.player().blockPosition().offset(3, 0, 3);
				HoldsThingsUp.table(level, at);
				BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.5, 0), Direction.UP, at, false);
				((BucketItem) Items.WATER_BUCKET).emptyContents(session.player(), level, at, hit);
				if (!level.getBlockState(at).is(Main.MINIATURE)) throw new AssertionError("a bucket of water broke the miniature");
				if (!level.getFluidState(at.above()).is(Fluids.WATER)) throw new AssertionError("the water went nowhere");
			});
			System.out.println("[minicraft test] PASSED WaterPoursBeside");
		});
	}
}
