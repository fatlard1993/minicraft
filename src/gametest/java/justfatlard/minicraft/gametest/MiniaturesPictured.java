package justfatlard.minicraft.gametest;

import justfatlard.minicraft.ConstructScreen;
import justfatlard.minicraft.Constructing;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.Preview;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.CameraType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The site's pictures of finished miniatures: on a shelf, beside themselves at full size, lit,
 * opened, sat on, worn, held and drawn both ways, each finished at a bench and used as a player
 * uses it. Taken only with -Ppictures; {@code site/shots/take} runs it.
 */
public final class MiniaturesPictured implements FabricClientGameTest {
	private static final int NIGHT = 18000;

	private ClientGameTestContext context;
	private TestServerContext server;
	private TestServerConnection connection;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		this.context = context;
		try (TestSingleplayerContext world = Pictures.world(context, 20261220L)) {
			server = world.getServer();
			connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isAvailable(connection.getServerPlayer()));
			BlockPos flat = server.computeOnServer(s -> {
				BlockPos from = connection.getServerPlayer().blockPosition();
				BlockPos found = Pictures.flattest(s.overworld(), from, "minecraft:plains", 160, 48);
				return found != null ? found : from;
			});
			server.runCommand("tp @a " + flat.getX() + " " + (flat.getY() + 4) + " " + flat.getZ());
			context.waitTicks(40);
			BlockPos ground = server.computeOnServer(s -> Pictures.ground(s.overworld(), flat.getX(), flat.getZ()));

			Map<String, ItemStack> made = new HashMap<>();
			BlockPos bench = ground.above(20);
			made.put("lighthouse", finish(bench, "lighthouse", ItemStack.EMPTY, true, null, false));
			made.put("cottage", finish(bench, "cottage", ItemStack.EMPTY, false, new BlockPos(7, 1, 10), false));
			made.put("cottage-carved", finish(bench, "cottage", ItemStack.EMPTY, false, null, true));
			made.put("ship", finish(bench, "ship", new ItemStack(Items.CHEST), false, null, false));
			made.put("stove", finish(bench, "stove", new ItemStack(Items.FURNACE), false, null, false));
			made.put("armchair", finish(bench, "armchair", new ItemStack(Items.CUSHION.pick(DyeColor.RED)), false, null, false));
			made.put("garden", finish(bench, "garden", ItemStack.EMPTY, false, null, false));
			made.put("hat", finish(bench, "helmet", new ItemStack(Items.IRON_HELMET), false, null, false));
			made.put("sword", finish(bench, "sword", new ItemStack(Items.IRON_SWORD), false, null, false));

			Pictures.stage(context, server, Pictures.AFTERNOON);
			context.runOnClient(client -> client.gui.toastManager().clear());
			List<String> failed = new ArrayList<>();
			Map<String, Runnable> scenes = new java.util.LinkedHashMap<>();
			scenes.put("shelf", () -> shelf(ground, made));
			scenes.put("worn", () -> worn(ground, made));
			scenes.put("textures", () -> textures(ground, made));
			scenes.put("handle", () -> handle(ground, made));
			scenes.put("lit", () -> lit(ground, made));
			scenes.put("room", () -> room(ground, made));
			scenes.put("full size", () -> fullSize(ground, made));
			// A turn at the game is long in coming, so one scene that fails does not lose the others.
			scenes.forEach((name, scene) -> {
				try {
					scene.run();
				} catch (AssertionError | RuntimeException e) {
					e.printStackTrace();
					failed.add(name + ": " + e.getMessage());
				}
			});
			if (!failed.isEmpty()) throw new AssertionError("scenes not taken: " + failed);
		}
	}

	private ItemStack finish(BlockPos bench, String name, ItemStack function, boolean redstone, BlockPos handle, boolean carved) {
		return Builds.finish(context, server, connection, bench, name, function, (ledger, plot) -> {
			if (redstone) ledger.setRedstone(plot, true);
			if (handle != null) ledger.setHandle(plot, handle);
			if (carved) ledger.setWholeTexture(plot, true);
		});
	}

	/** All of them on two shelves against a plank wall. */
	private void shelf(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int x = -4; x <= 4; x++) for (int y = 0; y <= 4; y++) {
				boolean post = Math.abs(x) == 4;
				set(level, ground.offset(x, y, -1), post ? "stripped_dark_oak_log" : "spruce_planks");
				if (post) set(level, ground.offset(x, y, 0), "stripped_dark_oak_log");
				else if (y == 0 || y == 2 || y == 4) set(level, ground.offset(x, y, 0), "dark_oak_slab[type=top]");
			}
			String[] top = {"ship", null, "lighthouse", null, "stove"}, low = {"armchair", null, "cottage", null, "garden"};
			for (int i = 0; i < 5; i++) {
				if (top[i] != null) MiniatureBlock.stand(level, ground.offset(i - 2, 3, 0), made.get(top[i]).copy());
				if (low[i] != null) stand(level, ground.offset(i - 2, 1, 0), made.get(low[i]).copy());
			}
			set(level, ground.offset(-1, 3, 0), "potted_fern");
			set(level, ground.offset(1, 3, 0), "candle[candles=3,lit=true]");
			set(level, ground.offset(-1, 1, 0), "white_candle[candles=2,lit=true]");
			set(level, ground.offset(1, 1, 0), "potted_azure_bluet");
		});
		Vec3 middle = Vec3.atBottomCenterOf(ground).add(0, 2.35, 0);
		shoot("a-shelf-of-miniatures", middle.add(0, -0.75, 3.1), middle);
	}

	/** Two made-up players, one in a lighthouse and one with the sword. */
	private void worn(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		server.runOnServer(s -> {
			figure(s.overworld(), Vec3.atBottomCenterOf(ground).add(-0.7, 0, 0), -12, 3, "Wren").setItemSlot(EquipmentSlot.HEAD, made.get("hat").copy());
			// Turned until the blade is side on: it points where its holder faces.
			figure(s.overworld(), Vec3.atBottomCenterOf(ground).add(0.5, 0, 0), -65, 6, "Tam").setItemSlot(EquipmentSlot.MAINHAND, made.get("sword").copy());
		});
		Vec3 middle = Vec3.atBottomCenterOf(ground).add(0, 1.35, 0);
		shoot("worn-and-held", middle.add(0, -1.3, 2.7), middle);
		server.runOnServer(s -> {
			for (Mannequin old : s.overworld().getEntitiesOfClass(Mannequin.class, new AABB(ground).inflate(16))) old.discard();
		});
	}

	/** The same cottage as tiny blocks and as one carved block. */
	private void textures(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		plinth(ground, 3);
		server.runOnServer(s -> {
			MiniatureBlock.stand(s.overworld(), ground.offset(-1, 1, 0), made.get("cottage").copy());
			MiniatureBlock.stand(s.overworld(), ground.offset(1, 1, 0), made.get("cottage-carved").copy());
		});
		Vec3 middle = Vec3.atBottomCenterOf(ground).add(0, 1.4, 0);
		shoot("tiny-blocks-and-full-scale", middle.add(0, -0.9, 2.1), middle);
	}

	/** Two cottages by lamps, the door of one shut and of the other opened by a click, its lamp lit. */
	private void handle(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		plinth(ground, 4);
		BlockPos open = ground.offset(1, 1, 0);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			MiniatureBlock.stand(level, ground.offset(-1, 1, 0), made.get("cottage").copy());
			MiniatureBlock.stand(level, open, made.get("cottage").copy());
			set(level, ground.offset(-2, 1, 0), "redstone_lamp");
			set(level, ground.offset(2, 1, 0), "redstone_lamp");
		});
		server.runCommand("gamemode creative @a");
		click(open);
		context.waitTicks(10);
		if (!server.computeOnServer(s -> s.overworld().getBlockState(open).getValue(MiniatureBlock.HANDLED))) throw new AssertionError("a click did not work the cottage's door");
		if (!server.computeOnServer(s -> s.overworld().getBlockState(open.east()).getValue(net.minecraft.world.level.block.RedstoneLampBlock.LIT))) throw new AssertionError("the open door did not light the lamp");
		server.runCommand("gamemode spectator @a");
		Vec3 middle = Vec3.atBottomCenterOf(ground).add(0, 1.4, 0);
		shoot("a-door-that-opens", middle.add(0, -1.305, 1.65), middle);
	}

	/** Two lighthouses at night, a lever by each, one thrown. */
	private void lit(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		plinth(ground, 3);
		BlockPos on = ground.offset(1, 1, 0);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int side = -1; side <= 1; side += 2) {
				set(level, ground.offset(side, 0, 1), "lever[face=wall,facing=south,powered=" + (side > 0) + "]");
				MiniatureBlock.stand(level, ground.offset(side, 1, 0), made.get("lighthouse").copy());
			}
			level.updateNeighborsAt(on, Blocks.LEVER);
			level.updateNeighborsAt(on.below(), Blocks.LEVER);
		});
		context.waitTicks(10);
		if (!server.computeOnServer(s -> s.overworld().getBlockState(on).getLightEmission() == 15)) throw new AssertionError("the powered lighthouse gives no light: its wiring did not reach the lamp");
		if (server.computeOnServer(s -> s.overworld().getBlockState(on.west(2)).getLightEmission() != 0)) throw new AssertionError("the lighthouse nobody powered is lit");
		server.runCommand("time set " + NIGHT);
		Vec3 middle = Vec3.atBottomCenterOf(ground).add(0, 1.4, 0);
		shoot("a-lever-lights-it", middle.add(0, -1.0, 2.6), middle);
		server.runCommand("time set " + Pictures.AFTERNOON);
	}

	/** A small room furnished with miniatures, and the player sitting in the armchair. */
	private void room(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 12);
		BlockPos chair = ground.offset(0, 0, 0);
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			for (int x = -4; x <= 4; x++) for (int z = -2; z <= 5; z++) set(level, ground.offset(x, -1, z), "spruce_planks");
			for (int y = 0; y <= 3; y++) {
				for (int x = -4; x <= 4; x++) set(level, ground.offset(x, y, -2), y == 0 ? "stripped_dark_oak_log[axis=x]" : Math.abs(x) == 4 ? "stripped_dark_oak_log" : "calcite");
				for (int z = -1; z <= 4; z++) for (int side : new int[] {-4, 4}) set(level, ground.offset(side, y, z), y == 0 ? "stripped_dark_oak_log[axis=z]" : "calcite");
			}
			for (int x = -1; x <= 1; x++) for (int z = 0; z <= 2; z++) set(level, ground.offset(x, 0, z), "light_blue_carpet");
			set(level, ground.offset(0, 0, 0), "air");
			set(level, ground.offset(-3, 0, -1), "smooth_stone");
			set(level, ground.offset(-2, 0, -1), "smooth_stone");
			MiniatureBlock.stand(level, ground.offset(-2, 1, -1), made.get("stove").copy());
			set(level, ground.offset(-3, 1, -1), "potted_fern");
			set(level, ground.offset(2, 0, -1), "dark_oak_planks");
			set(level, ground.offset(3, 0, -1), "dark_oak_planks");
			MiniatureBlock.stand(level, ground.offset(2, 1, -1), made.get("ship").copy());
			set(level, ground.offset(3, 1, -1), "candle[candles=3,lit=true]");
			for (int x = -1; x <= 1; x++) set(level, ground.offset(x, 2, -1), "dark_oak_slab[type=top]");
			set(level, ground.offset(-3, 0, 1), "redstone_block");
			MiniatureBlock.stand(level, ground.offset(-3, 1, 1), made.get("lighthouse").copy());
			stand(level, ground.offset(0, 3, -1), made.get("garden").copy());
			MiniatureBlock.stand(level, chair, made.get("armchair").copy());
			ServerPlayer player = connection.getServerPlayer();
			player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			player.teleportTo(level, chair.getX() + 0.5, chair.getY(), chair.getZ() + 1.6, java.util.Set.of(), 180, 0, true);
		});
		context.waitTicks(5);
		click(chair);
		context.waitTicks(10);
		if (!server.computeOnServer(s -> connection.getServerPlayer().isPassenger())) throw new AssertionError("a click did not sit on the armchair");
		context.runOnClient(client -> {
			client.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
			client.player.setXRot(-14);
			client.player.setYRot(8);
			client.player.setYHeadRot(8);
		});
		context.waitTicks(20);
		Pictures.shoot(context, connection, "a-room-of-miniatures");
		context.runOnClient(client -> client.options.setCameraType(CameraType.FIRST_PERSON));
		server.runOnServer(s -> connection.getServerPlayer().stopRiding());
		server.runCommand("gamemode spectator @a");
	}

	/** The cottage and the lighthouse built full size from their miniatures, which come back and stand in front. */
	private void fullSize(BlockPos ground, Map<String, ItemStack> made) {
		clear(ground, 30);
		BlockPos cottage = ground.offset(-20, 0, 0), lighthouse = ground.offset(3, 0, 0), post = ground.offset(0, 0, 9);
		server.runCommand("gamemode creative @a");

		// The dialog and the preview first, on the cottage's own spot, a hay bale left in the way.
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			MiniatureBlock.stand(level, cottage, made.get("cottage").copy());
			set(level, cottage.offset(9, 0, -6), "hay_block");
			set(level, cottage.offset(10, 0, -6), "hay_block");
			set(level, cottage.offset(9, 1, -6), "hay_block");
			Preview.toggle(connection.getServerPlayer(), level, cottage);
		});
		Vec3 box = Vec3.atBottomCenterOf(cottage).add(7.5, 1.5, -6);
		shoot("full-size-preview", box.add(-3, 5, 13), box);
		server.runOnServer(s -> {
			for (int x = 9; x <= 10; x++) for (int y = 0; y <= 1; y++) set(s.overworld(), cottage.offset(x, y, -6), "air");
			// Carrying the wool and too few planks, so the dialog has one line it can pay and one it cannot.
			MiniatureBlock.stand(s.overworld(), post, made.get("armchair").copy());
			ServerPlayer player = connection.getServerPlayer();
			player.getInventory().clearContent();
			player.getInventory().add(new ItemStack(Items.WOOL.pick(DyeColor.RED), 64));
			player.getInventory().add(new ItemStack(Items.WOOL.pick(DyeColor.RED), 64));
			player.getInventory().add(new ItemStack(Items.SPRUCE_PLANKS, 32));
			player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
			player.teleportTo(s.overworld(), post.getX() + 0.5, post.getY(), post.getZ() + 2.5, java.util.Set.of(), 180, 20, true);
		});
		context.waitTicks(10);
		server.runOnServer(s -> ConstructScreen.open(connection.getServerPlayer(), s.overworld(), post));
		context.waitFor(client -> client.gui.screen() != null);
		context.waitTicks(10);
		Pictures.shootScreen(context, connection, "build-it-full-size");
		server.runOnServer(s -> connection.getServerPlayer().closeContainer());
		context.runOnClient(client -> client.gui.setScreen(null));
		server.runCommand("gamemode creative @a");

		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			ServerPlayer player = connection.getServerPlayer();
			player.getInventory().clearContent();
			MiniatureBlock.stand(level, lighthouse, made.get("lighthouse").copy());
			for (BlockPos at : new BlockPos[] {cottage, lighthouse}) {
				Constructing.Why why = Constructing.construct(player, level, at);
				if (why != Constructing.Why.READY) throw new AssertionError("could not build full size: " + why);
			}
			for (int x = -1; x <= 1; x++) set(level, post.offset(x, 0, 0), "polished_andesite");
			ItemStack first = Builds.takeMiniature(player), second = Builds.takeMiniature(player);
			if (first.isEmpty() || second.isEmpty()) throw new AssertionError("the miniatures did not come back");
			MiniatureBlock.stand(level, post.offset(-1, 1, 0), first);
			MiniatureBlock.stand(level, post.offset(1, 1, 0), second);
			figure(level, Vec3.atBottomCenterOf(post).add(0.1, 0, -2.6), 155, 3, "Wren");
		});
		server.runCommand("gamemode spectator @a");
		Vec3 look = Vec3.atBottomCenterOf(post).add(0, 2.6, 0);
		shoot("full-size-and-one-block", look.add(0, -1.3, 4.2), look);
	}

	/** A miniature stood where it must be. */
	private static void stand(ServerLevel level, BlockPos at, ItemStack item) {
		MiniatureBlock.stand(level, at, item);
		if (!level.getBlockState(at).is(Main.MINIATURE)) throw new AssertionError("nothing stood at " + at);
	}

	private void click(BlockPos at) {
		server.runOnServer(s -> {
			ServerPlayer player = connection.getServerPlayer();
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			player.gameMode.useItemOn(player, s.overworld(), ItemStack.EMPTY, InteractionHand.MAIN_HAND,
				new BlockHitResult(Vec3.atCenterOf(at), Direction.SOUTH, at, false));
		});
	}

	/** The picture; with SHOTS_SPARES set, in the run folder, the same from nearer, from farther and from higher too, to choose from. */
	private void shoot(String name, Vec3 from, Vec3 at) {
		Builds.handsOff(server, connection, true);
		Vec3 eye = from.add(0, 1.62, 0), back = eye.subtract(at);
		Map<String, Vec3> others = Map.of("-near", at.add(back.scale(0.75)), "-far", at.add(back.scale(1.35)), "-high", eye.add(0, back.length() * 0.35, 0));
		others.forEach((which, other) -> {
			if (System.getenv("SHOTS_SPARES") == null) return;
			Pictures.look(server, other.subtract(0, 1.62, 0), at);
			context.waitTicks(20);
			Pictures.settle(context, connection);
			context.takeScreenshot(TestScreenshotOptions.of(name + which).withSize(Pictures.WIDTH, Pictures.HEIGHT).disableCounterPrefix());
		});
		Pictures.look(server, from, at);
		context.waitTicks(20);
		Pictures.shoot(context, connection, name);
		Builds.handsOff(server, connection, false);
	}

	/** A made-up player standing about, their skin one of the game's own by their id. */
	private static Mannequin figure(ServerLevel level, Vec3 at, float yaw, int id, String name) {
		Mannequin body = net.minecraft.world.entity.EntityTypes.MANNEQUIN.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		body.snapTo(at.x, at.y, at.z, yaw, 0);
		body.setYHeadRot(yaw);
		body.setYBodyRot(yaw);
		((justfatlard.pandorical.mixin.MannequinAccess) body).pandorical$setHideDescription(true);
		body.setComponent(net.minecraft.core.component.DataComponents.PROFILE, net.minecraft.world.item.component.ResolvableProfile.createResolved(
			new com.mojang.authlib.GameProfile(new java.util.UUID(0, id), name)));
		level.addFreshEntity(body);
		return body;
	}

	/** A low wall of andesite to stand things on, this many blocks each side of the middle at most. */
	private void plinth(BlockPos ground, int reach) {
		server.runOnServer(s -> {
			for (int x = -reach; x <= reach; x++) set(s.overworld(), ground.offset(x, 0, 0), "polished_andesite");
		});
	}

	/** Level grass and open air for this far round, whatever stood there before. */
	private void clear(BlockPos ground, int reach) {
		server.runOnServer(s -> {
			ServerLevel level = s.overworld();
			BlockState air = Blocks.AIR.defaultBlockState();
			for (int x = -reach; x <= reach; x++) for (int z = -reach; z <= reach; z++) {
				for (int y = 0; y <= 18; y++) if (!level.getBlockState(ground.offset(x, y, z)).isAir()) level.setBlock(ground.offset(x, y, z), air, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				level.setBlock(ground.offset(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
				level.setBlock(ground.offset(x, -2, z), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		});
	}

	static void set(ServerLevel level, BlockPos at, String state) {
		try {
			level.setBlock(at, net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, state, false).blockState(), Block.UPDATE_ALL);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new AssertionError("no such block: " + state, e);
		}
	}
}
