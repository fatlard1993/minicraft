package justfatlard.minicraft.gametest;

import justfatlard.minicraft.dream.Dreaming;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A dreamer is told so across the screen and along its top, until they wake; and doors, trapdoors,
 * gates, buttons and levers work for them, while an iron door and a chest stay shut and nothing in
 * their hand is placed on any of it.
 */
public final class DreamsSayTheyAreDreams implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.runCommand("gamemode survival @a");
			server.runOnServer(s -> check(PandoricalApi.dreams().dreamNow(connection.getServerPlayer(), Dreaming.ISLANDS), "no landing in the dream"));

			boolean title = false;
			for (int i = 0; i < 60 && !title; i++) {
				context.waitTicks(5);
				title = context.computeOnClient(client -> field(Hud.class, client.gui.hud, "title") instanceof Component said && said.getString().equals("You are dreaming"));
			}
			String wrong = title ? "" : "nothing across the screen said it is a dream; ";
			context.waitTicks(20);
			context.takeScreenshot("dream-told");
			String bar = context.computeOnClient(DreamsSayTheyAreDreams::bars);
			if (!bar.contains("You are dreaming, 10 minutes left")) wrong += "along the top it says [" + bar + "]; ";

			// The door itself, by the use key.
			BlockPos door = server.computeOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				ServerLevel dream = (ServerLevel) me.level();
				BlockPos at = me.blockPosition().above(20);
				for (BlockPos pos : BlockPos.betweenClosed(at.offset(-3, -1, -3), at.offset(3, 3, 3))) {
					dream.setBlockAndUpdate(pos, pos.getY() < at.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState());
				}
				BlockPos there = at.south(2);
				hang(dream, there, Blocks.OAK_DOOR);
				me.teleportTo(dream, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, Set.<Relative>of(), 0F, 0F, true);
				return there;
			});
			context.waitTicks(40);
			context.getInput().pressKey(options -> options.keyUse);
			context.waitTicks(10);
			if (!server.computeOnServer(s -> connection.getServerPlayer().level().getBlockState(door).getValue(DoorBlock.OPEN))) wrong += "a door did not open to the use key; ";

			wrong += server.computeOnServer(s -> {
				ServerPlayer me = connection.getServerPlayer();
				ServerLevel dream = (ServerLevel) me.level();
				me.setItemInHand(InteractionHand.MAIN_HAND, Reveries.made(new java.util.Random(3)));
				BlockPos at = me.blockPosition().east(2);
				StringBuilder said = new StringBuilder();
				Map<Block, Boolean> works = Map.of(Blocks.OAK_TRAPDOOR, true, Blocks.OAK_FENCE_GATE, true, Blocks.IRON_TRAPDOOR, false, Blocks.OAK_DOOR, true, Blocks.IRON_DOOR, false);
				works.forEach((block, should) -> {
					if (block instanceof DoorBlock) hang(dream, at, block);
					else dream.setBlockAndUpdate(at, block.defaultBlockState());
					use(me, dream, at);
					if (dream.getBlockState(at).getValue(BlockStateProperties.OPEN) != should) said.append(block.getName().getString()).append(should ? " did not open; " : " opened; ");
					clear(dream, at);
				});
				for (Block block : new Block[] {Blocks.LEVER, Blocks.STONE_BUTTON}) {
					dream.setBlockAndUpdate(at, block.defaultBlockState().setValue(BlockStateProperties.ATTACH_FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR));
					use(me, dream, at);
					if (!dream.getBlockState(at).getValue(BlockStateProperties.POWERED)) said.append(block.getName().getString()).append(" did not work; ");
					clear(dream, at);
				}
				dream.setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState());
				use(me, dream, at);
				if (me.hasContainerOpen()) said.append("a chest opened; ");
				if (me.getMainHandItem().getCount() != 1) said.append("the miniature in hand was placed; ");
				return said.toString();
			});
			check(wrong.isEmpty(), wrong);

			server.runOnServer(s -> PandoricalApi.dreams().wake(connection.getServerPlayer(), DreamApi.Waking.PLAYER));
			context.waitTicks(40);
			String after = context.computeOnClient(DreamsSayTheyAreDreams::bars);
			check(!after.contains("dreaming"), "awake, along the top it still says [" + after + "]");
		}
		System.out.println("[minicraft test] PASSED DreamsSayTheyAreDreams");
	}

	private static void hang(ServerLevel level, BlockPos at, Block door) {
		BlockState lower = door.defaultBlockState();
		level.setBlock(at, lower, Block.UPDATE_CLIENTS);
		level.setBlock(at.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
	}

	private static void clear(ServerLevel level, BlockPos at) {
		level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
	}

	/** As a crouched click with something in hand reaches the server: once for each hand. */
	private static void use(ServerPlayer me, ServerLevel level, BlockPos at) {
		for (InteractionHand hand : InteractionHand.values()) {
			me.gameMode.useItemOn(me, level, me.getItemInHand(hand), hand, new BlockHitResult(Vec3.atCenterOf(at), net.minecraft.core.Direction.WEST, at, false));
		}
	}

	@SuppressWarnings("unchecked")
	private static String bars(Minecraft client) {
		for (var field : Hud.class.getDeclaredFields()) {
			if (field.getType() != BossHealthOverlay.class) continue;
			var events = (Map<UUID, LerpingBossEvent>) field(BossHealthOverlay.class, field(Hud.class, client.gui.hud, field.getName()), "events");
			return String.join(" | ", events.values().stream().map(event -> event.getName().getString()).toList());
		}
		throw new AssertionError("no boss bars on the screen to read");
	}

	private static Object field(Class<?> of, Object from, String name) {
		try {
			var field = of.getDeclaredField(name);
			field.setAccessible(true);
			return field.get(from);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private static void check(boolean condition, String failure) {
		if (!condition) throw new AssertionError(failure);
	}
}
