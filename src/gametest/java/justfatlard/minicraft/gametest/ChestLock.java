package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Properties;
import java.util.UUID;

/** A chest miniature locked with Chest Utils opens and breaks for its owner and nobody else. */
public final class ChestLock implements FabricClientGameTest {
	private static final UUID SAM = UUID.fromString("00000000-0000-4000-8000-00000000005a");

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!FabricLoader.getInstance().isModLoaded("chest-utils")) return;
		// A dedicated server: whoever hosts a singleplayer world is an op in it, and the lock lets ops by.
		Properties properties = new Properties();
		properties.setProperty("server-port", "25597");
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(properties);
				TestDedicatedServerConnection connection = server.connect()) {
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			// An earlier test on a server of its own may have made them an op, which the next server reads back.
			server.runCommand("deop @a");
			BlockPos at = server.computeOnServer(s -> connection.getServerPlayer().blockPosition().east(2));
			server.runCommand("setblock " + at.getX() + " " + at.getY() + " " + at.getZ()
				+ " minicraft-justfatlard:miniature{looks:{miniature:{n:2,palette:[\"minecraft:dirt\"],cells:[B;1,1,1,1,1,1,1,1]},"
				+ "function:\"minecraft:chest\"},function:{Items:[{Slot:0b,id:\"minecraft:diamond\",count:3}]}}");
			check(server.computeOnServer(s -> opens(connection.getServerPlayer(), s.overworld(), at)), "one nobody has locked does not open");

			server.runOnServer(s -> lock(s.overworld(), at, SAM, "Sam"));
			check(!server.computeOnServer(s -> opens(connection.getServerPlayer(), s.overworld(), at)), "it opened for somebody else");
			check(!server.computeOnServer(s -> connection.getServerPlayer().gameMode.destroyBlock(at)), "somebody else broke it");
			check(server.computeOnServer(s -> s.overworld().getBlockState(at).is(Main.MINIATURE)), "it is gone");

			server.runOnServer(s -> lock(s.overworld(), at, connection.getServerPlayer().getUUID(), "Me"));
			server.runOnServer(s -> use(connection.getServerPlayer(), s.overworld(), at));
			context.waitTicks(10);
			check(server.computeOnServer(s -> connection.getServerPlayer().containerMenu.getSlot(0).getItem().is(Items.DIAMOND)),
				"its owner does not find what is in it, or it did not stay open");
			check(context.computeOnClient(client -> client.player.containerMenu != client.player.inventoryMenu), "its owner's client shows nothing");
			check(server.computeOnServer(s -> {
				connection.getServerPlayer().closeContainer();
				return connection.getServerPlayer().gameMode.destroyBlock(at);
			}), "its owner could not break it");
		}
	}

	/** Chest Utils' own way of putting a lock back where a chest has been carried, by name as the mod reaches it. */
	private static void lock(ServerLevel level, BlockPos at, UUID owner, String name) {
		CompoundTag lock = new CompoundTag();
		lock.putIntArray("owner", UUIDUtil.uuidToIntArray(owner));
		lock.putString("owner_name", name);
		try {
			Class<?> locks = Class.forName("justfatlard.chest_utils.block.ChestLocks");
			Object here = locks.getMethod("get", ServerLevel.class).invoke(null, level);
			locks.getMethod("restore", BlockPos.class, net.minecraft.nbt.Tag.class).invoke(here, at, lock);
			check(locks.getMethod("lockAt", BlockPos.class).invoke(here, at) != null, "the lock did not go on, so this shows nothing");
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Chest Utils has no lock to put on", e);
		}
	}

	private static boolean opens(ServerPlayer player, ServerLevel level, BlockPos at) {
		use(player, level, at);
		boolean open = player.containerMenu != player.inventoryMenu;
		player.closeContainer();
		return open;
	}

	private static void use(ServerPlayer player, ServerLevel level, BlockPos at) {
		player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
			new BlockHitResult(Vec3.atCenterOf(at), Direction.WEST, at, false));
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
