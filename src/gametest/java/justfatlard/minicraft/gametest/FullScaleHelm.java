package justfatlard.minicraft.gametest;

import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.BenchScreen;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * A helm built at five to a side and chosen full scale on the bench, finished the way a player
 * finishes it, drawn full scale by the client as soon as it is handed over: held, as its icon in
 * the hotbar, worn on the head, and placed. The build is the one a player made on a server
 * (gilded blackstone, blackstone brick slabs at the corners, a shroomlight lamp at the front),
 * read out of that world's workshop.
 */
public final class FullScaleHelm implements FabricClientGameTest {
	private static final int N = 5;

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

			// The helm, as it stands in the box.
			server.runOnServer(s -> {
				Ledger.get(s).setSize(plot, N);
				ServerLevel workshop = Workshop.level(s);
				Workshop.prepare(workshop, plot, N);
				BlockPos box = Workshop.origin(plot);
				helm().forEach((at, state) -> workshop.setBlock(box.offset(at), state, 2));
			});

			// Full scale chosen and the helm finished, both from the bench's screen.
			press(server, connection, bench, "texture");
			check(server.computeOnServer(s -> Ledger.get(s).project(plot).wholeTexture()), "the bench's texture button did not choose full scale");
			press(server, connection, bench, "finish");
			context.waitTicks(5);
			ItemStack made = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (player.getInventory().getItem(i).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(i);
				}
				return ItemStack.EMPTY;
			});
			check(!made.isEmpty(), "finishing the helm handed nothing over");
			check(spanIn(made) == N, "the finished helm's item does not say its texture spans " + N + " cells: " + spanIn(made));

			List<String> wrong = new ArrayList<>();

			// The view a player holding it sees: finishing reopened the bench's screen, and an earlier
			// test's pictures can leave the HUD hidden, which hides the hand and the hotbar with it.
			context.runOnClient(client -> {
				client.gui.setScreen(null);
				if (client.gui.hud.isHidden()) client.gui.hud.toggle();
				client.options.setCameraType(CameraType.FIRST_PERSON);
				client.player.getInventory().setSelectedSlot(0);
			});
			server.runOnServer(s -> connection.getServerPlayer().getInventory().setSelectedSlot(0));

			// Held, in the first person.
			server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, made.copy()));
			context.waitTicks(10);
			String held = context.computeOnClient(client -> drawn(client.player.getMainHandItem()));
			if (held != null) wrong.add("held: " + held);
			server.runOnServer(s -> connection.getServerPlayer().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY));

			// In the hotbar, not in hand: drawn only as its icon.
			server.runOnServer(s -> connection.getServerPlayer().getInventory().setItem(1, made.copy()));
			context.waitTicks(10);
			String icon = context.computeOnClient(client -> drawn(client.player.getInventory().getItem(1)));
			if (icon != null) wrong.add("in the hotbar: " + icon);
			server.runOnServer(s -> connection.getServerPlayer().getInventory().setItem(1, ItemStack.EMPTY));

			// Worn on the head, seen from behind.
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, made.copy()));
			context.runOnClient(client -> client.options.setCameraType(CameraType.THIRD_PERSON_BACK));
			context.waitTicks(10);
			String worn = context.computeOnClient(client -> drawn(client.player.getItemBySlot(EquipmentSlot.HEAD)));
			context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
			if (worn != null) wrong.add("worn: " + worn);
			server.runOnServer(s -> connection.getServerPlayer().setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY));

			// Placed.
			BlockPos stand = origin.west(3);
			BlockPos at = stand.above();
			server.runOnServer(s -> {
				ServerLevel level = s.overworld();
				level.setBlockAndUpdate(stand, Blocks.STONE.defaultBlockState());
				level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
				ServerPlayer player = connection.getServerPlayer();
				player.setItemInHand(InteractionHand.MAIN_HAND, made.copy());
				player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
					new BlockHitResult(Vec3.atCenterOf(stand).add(0, 0.5, 0), Direction.UP, stand, false));
			});
			check(server.computeOnServer(s -> s.overworld().getBlockState(at).is(Main.MINIATURE)), "the helm was not placed");
			context.waitTicks(20);
			List<Integer> spans = context.computeOnClient(client -> structureSpans());
			if (!spans.contains(N)) wrong.add("placed: the client draws its structures with texture spans " + spans + ", none " + N);

			if (!wrong.isEmpty()) throw new AssertionError("the full-scale helm is drawn as tiny blocks once finished; " + String.join("; ", wrong));
		}
		System.out.println("[minicraft-test] full scale helm passed");
	}

	/** Read out of the server's workshop: the brim and the crown, layers 3 and 4 of a box five to a side. */
	private static Map<BlockPos, BlockState> helm() {
		BlockState gilded = Blocks.GILDED_BLACKSTONE.defaultBlockState();
		BlockState topSlab = Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP);
		BlockState bottomSlab = Blocks.POLISHED_BLACKSTONE_BRICK_SLAB.defaultBlockState();
		Map<BlockPos, BlockState> cells = new java.util.HashMap<>();
		for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) {
			boolean corner = (x == 0 || x == N - 1) && (z == 0 || z == N - 1);
			boolean rim = x == 0 || x == N - 1 || z == 0 || z == N - 1;
			if (rim) cells.put(new BlockPos(x, 3, z), corner ? topSlab : gilded);
			cells.put(new BlockPos(x, 4, z), corner ? bottomSlab : gilded);
		}
		cells.put(new BlockPos(2, 4, 0), Blocks.SHROOMLIGHT.defaultBlockState());
		return cells;
	}

	/**
	 * A button on the bench's own screen, pressed as a client presses it: on the screen already
	 * open (a press reopens it, as the player sees), or on one opened as a right-click opens it.
	 */
	private static void press(TestServerContext server, TestServerConnection connection, BlockPos bench, String button) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			if (justfatlard.pandorical.screen.ScreenRegistry.INSTANCE.openScreenId(player.getUUID()) == null) BenchScreen.open(player, s.overworld(), bench);
			String id = justfatlard.pandorical.screen.ScreenRegistry.INSTANCE.openScreenId(player.getUUID());
			check(id != null, "the bench's screen did not open to press " + button);
			justfatlard.pandorical.screen.ScreenRegistry.INSTANCE.handleAction(player, new justfatlard.pandorical.protocol.ScreenActionC2S(id, button, "click", Map.of()));
		});
	}

	private static int spanIn(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? 0 : data.copyTag().getCompound("miniature").flatMap(cells -> cells.getInt("texture_span")).orElse(1);
	}

	/**
	 * Null if the client has drawn this stack with its textures cut across the whole block; else
	 * what it did instead. Read from Pandorical's cells renderer by reflection, as its client
	 * classes are not on this test's compile path: the cells it parsed for this stack's data, and
	 * the model parts it swapped in as it drew them.
	 */
	private static String drawn(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) return "the client's stack has no data";
		int span = spanIn(stack);
		if (span != N) return "the client's stack says its texture spans " + span;
		try {
			Class<?> renderer = Class.forName("justfatlard.pandorical.client.item.CellsItemRenderer");
			Field parsed = renderer.getDeclaredField("PARSED");
			parsed.setAccessible(true);
			Object cells = ((com.google.common.cache.Cache<?, ?>) parsed.get(null)).getIfPresent(data);
			if (cells == null) return "the cells renderer never drew it";
			Field textureSpan = cells.getClass().getDeclaredField("textureSpan");
			textureSpan.setAccessible(true);
			int parsedSpan = textureSpan.getInt(cells);
			if (parsedSpan != N) return "the cells renderer read its texture span as " + parsedSpan;
			Field spannedField = cells.getClass().getDeclaredField("spanned");
			spannedField.setAccessible(true);
			Object[][] spanned = (Object[][]) spannedField.get(cells);
			if (spanned == null) return "the cells renderer keeps no spanned parts";
			int cellsSpanned = 0, quadsMoved = 0;
			for (Object[] parts : spanned) {
				if (parts == null) continue;
				boolean any = false;
				for (Object part : parts) {
					if (part == null) continue;
					any = true;
					Field own = part.getClass().getDeclaredField("part");
					own.setAccessible(true);
					Object original = own.get(part);
					Method quads = part.getClass().getMethod("getQuads", Direction.class);
					quads.setAccessible(true);
					Method originalQuads = original.getClass().getMethod("getQuads", Direction.class);
					originalQuads.setAccessible(true);
					for (Direction side : Direction.values()) {
						List<?> now = (List<?>) quads.invoke(part, side);
						List<?> was = (List<?>) originalQuads.invoke(original, side);
						for (int i = 0; i < Math.min(now.size(), was.size()); i++) if (now.get(i) != was.get(i)) quadsMoved++;
					}
				}
				if (any) cellsSpanned++;
			}
			if (cellsSpanned == 0) return "the cells renderer drew none of its " + spanned.length + " cells with the span";
			if (quadsMoved == 0) return "the cells renderer spanned " + cellsSpanned + " cells but cut none of their textures";
			return null;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read Pandorical's cells renderer", e);
		}
	}

	private static List<Integer> structureSpans() {
		try {
			Class<?> manager = Class.forName("justfatlard.pandorical.client.structure.StructureManager");
			Map<?, ?> byId = (Map<?, ?>) manager.getMethod("byId").invoke(null);
			List<Integer> spans = new ArrayList<>();
			for (Object drawn : byId.values()) spans.add(drawn.getClass().getField("textureSpan").getInt(drawn));
			return spans;
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not read the client's structures", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
