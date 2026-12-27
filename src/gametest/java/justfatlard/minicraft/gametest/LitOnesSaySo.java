package justfatlard.minicraft.gametest;

import java.util.List;
import java.util.Optional;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/** A miniature that gives off light says so under its name and one that gives none does not, those from before it was said included, which stack with new ones. */
public final class LitOnesSaySo implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "minicraft-justfatlard", session -> {
			BlockPos[] at = new BlockPos[1];
			session.onServer(server -> {
				Miniature lit = of(Blocks.GLOWSTONE), dark = of(Blocks.STONE);
				noted(Looks.plain(lit), "gives off light");
				noted(Looks.plain(dark), null);
				noted(new Looks(dark, Optional.of(lit), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false, Optional.empty()), "gives off light when worked");
				at[0] = session.player().blockPosition().offset(3, 0, 0);
				MiniatureBlock.stand(server.overworld(), at[0], Looks.plain(lit).toItem());
				Block.dropResources(server.overworld().getBlockState(at[0]), server.overworld(), at[0], server.overworld().getBlockEntity(at[0]), session.player(), ItemStack.EMPTY);
				List<ItemEntity> dropped = server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(at[0]).inflate(2));
				if (dropped.size() != 1) throw new AssertionError("breaking it dropped " + dropped);
				// As one made before anything said so: its build and its light, and nothing more.
				ItemStack old = new ItemStack(Main.MINIATURE_ITEM);
				old.set(DataComponents.CUSTOM_DATA, Looks.plain(lit).toData());
				old.set(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY.with(MiniatureBlock.LIGHT, 15));
				for (ItemStack stack : List.of(Looks.plain(lit).toItem(), dropped.getFirst().getItem())) {
					if (!ItemStack.isSameItemSameComponents(old, stack)) throw new AssertionError("one from before does not stack with " + stack.getComponentsPatch());
				}
				session.player().getInventory().clearContent();
				session.player().getInventory().setItem(0, old);
				session.player().getInventory().setItem(1, Looks.plain(dark).toItem());
			});
			session.waitTicks(10);
			context.runOnClient(client -> {
				for (int slot = 0; slot < 2; slot++) {
					List<String> lines = Screen.getTooltipFromItem(client, client.player.getInventory().getItem(slot)).stream().map(line -> line.getString()).toList();
					if (lines.contains("Gives off light") != (slot == 0)) throw new AssertionError((slot == 0 ? "a lit one says " : "an unlit one says ") + lines);
				}
			});
			System.out.println("[minicraft test] PASSED LitOnesSaySo");
		});
	}

	private static Miniature of(Block block) {
		return new Miniature(2, List.of(block.defaultBlockState()), new byte[] {1, 0, 0, 1, 1, 0, 0, 0});
	}

	private static void noted(Looks looks, String said) {
		if (!looks.lightNote().equals(Optional.ofNullable(said))) throw new AssertionError("it says " + looks.lightNote() + ", not " + said);
	}
}
