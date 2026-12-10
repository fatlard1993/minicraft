package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Session;
import justfatlard.minicraft.Visits;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * What a builder carries that is not in their pack comes back too: the effects they had running
 * (a potion of speed drunk before stepping in) and what was in a slot another mod adds to the
 * inventory (a compass in its pocket), both set aside in the box and handed back on the way out.
 */
public final class PackComesBack implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos bench = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			int plot = server.computeOnServer(s -> {
				s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
				int made = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
				Ledger.get(s).setSize(made, 4);
				ServerPlayer me = connection.getServerPlayer();
				me.getInventory().clearContent();
				me.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 8));
				while (!me.getMainHandItem().isEmpty() && Bench.load(me, s.overworld(), bench, me.getMainHandItem())) {}
				me.addEffect(new MobEffectInstance(MobEffects.SPEED, 20 * 600, 1));
				PandoricalApi.playerInventory().setSlot(me, TestRealms.POCKET, 0, new ItemStack(Items.COMPASS));
				return made;
			});

			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				check(Visits.enter(me, plot), "could not step in");
				check(Workshop.isWorkshop(me.level()), "not in the workshop");
				check(!me.hasEffect(MobEffects.SPEED), "speed came into the box");
				check(PandoricalApi.playerInventory().getSlot(me, TestRealms.POCKET, 0).isEmpty(), "the added slot's compass came into the box");
			});
			context.waitTicks(25);
			server.runOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				Visits.leave(me);
				check(Session.of(me) == null && !Workshop.isWorkshop(me.level()), "did not step out");
				MobEffectInstance speed = me.getEffect(MobEffects.SPEED);
				check(speed != null && speed.getAmplifier() == 1, "the builder's own speed did not come back: " + speed);
				check(PandoricalApi.playerInventory().getSlot(me, TestRealms.POCKET, 0).is(Items.COMPASS),
					"the compass did not come back to its added slot: " + PandoricalApi.playerInventory().getSlot(me, TestRealms.POCKET, 0));
				check(me.getInventory().countItem(Items.COMPASS) == 0, "a second compass came back into the pack");
				me.removeAllEffects();
				PandoricalApi.playerInventory().setSlot(me, TestRealms.POCKET, 0, ItemStack.EMPTY);
			});
			System.out.println("[minicraft-test] pack comes back passed");
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
