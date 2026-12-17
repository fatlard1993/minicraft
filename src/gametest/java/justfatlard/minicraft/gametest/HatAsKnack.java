package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Miniature;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * A miniature finished to be worn, an iron helmet in its functional slot, is set down on a table
 * as Knick Knacks sets down a helmet, not placed as a block, and picked up again it is the same
 * miniature, helmet and all.
 */
public final class HatAsKnack implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		if (!FabricLoader.getInstance().isModLoaded("knick-knacks-justfatlard")) {
			System.out.println("[minicraft-test] hat as knack: Knick Knacks is not loaded, so nothing was set down");
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			BlockPos table = server.computeOnServer(s -> connection.getServerPlayer().blockPosition()).east(2);
			ItemStack hat = server.computeOnServer(s -> Bench.made(
				Looks.plain(new Miniature(2, 2, List.of(Blocks.GOLD_BLOCK.defaultBlockState()), new byte[] {1, 1, 1, 1, 1, 0, 0, 1})).withFunction(Optional.of(Items.IRON_HELMET)),
				new ItemStack(Items.IRON_HELMET), s.registryAccess()));

			boolean setDown = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				s.overworld().setBlockAndUpdate(table, Blocks.OAK_PLANKS.defaultBlockState());
				s.overworld().setBlockAndUpdate(table.above(), Blocks.AIR.defaultBlockState());
				player.getInventory().clearContent();
				player.setItemInHand(InteractionHand.OFF_HAND, hat.copy());
				player.setShiftKeyDown(true);
				player.gameMode.useItemOn(player, s.overworld(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
					new BlockHitResult(new Vec3(table.getX() + 0.5, table.getY() + 1, table.getZ() + 0.5), Direction.UP, table, false));
				player.setShiftKeyDown(false);
				return player.getOffhandItem().isEmpty();
			});
			if (!setDown) throw new AssertionError("the hat stayed in hand: not set down");
			if (server.computeOnServer(s -> !s.overworld().getBlockState(table.above()).isAir())) {
				throw new AssertionError("the hat was placed as a miniature block, not set down as a helmet is");
			}
			List<Interaction> knacks = server.computeOnServer(s -> s.overworld().getEntitiesOfClass(Interaction.class,
				new AABB(table).expandTowards(0, 1.5, 0), e -> e.entityTags().contains("knick_knacks") && !e.isRemoved()));
			if (knacks.size() != 1) throw new AssertionError("the hat is not one knack on the table: " + knacks.size());

			ItemStack back = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.connection.handleAttack(new ServerboundAttackPacket(knacks.get(0).getId()));
				for (ItemStack stack : player.getInventory()) if (!stack.isEmpty()) return stack.copy();
				return ItemStack.EMPTY;
			});
			if (!ItemStack.isSameItemSameComponents(back, hat)) throw new AssertionError("picked up, it is not the hat that was set down: " + back + " " + back.getComponentsPatch());
		}
		System.out.println("[minicraft-test] hat as knack passed");
	}
}
