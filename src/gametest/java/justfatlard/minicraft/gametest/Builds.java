package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.BenchBlockEntity;
import justfatlard.minicraft.Ledger;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Workshop;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * The builds in the site's pictures, the same few from its first page to its last, kept as text in
 * {@code builds/}: a letter for each block, a layer at a time.
 */
final class Builds {
	private Builds() {}

	record Build(int n, Map<BlockPos, BlockState> cells) {}

	static Build read(String name) {
		Map<Character, BlockState> letters = new HashMap<>();
		Map<BlockPos, BlockState> cells = new LinkedHashMap<>();
		int n = 0, y = -1, z = 0;
		try (BufferedReader lines = new BufferedReader(new InputStreamReader(Builds.class.getResourceAsStream("/builds/" + name + ".txt"), StandardCharsets.UTF_8))) {
			for (String line; (line = lines.readLine()) != null; ) {
				if (line.isEmpty() || line.startsWith("#")) continue;
				if (line.startsWith("size ")) n = Integer.parseInt(line.substring(5));
				else if (line.startsWith("layer ")) {
					y++;
					z = 0;
				} else if (y < 0) {
					letters.put(line.charAt(0), BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, line.substring(4), false).blockState());
				} else {
					for (int x = 0; x < n; x++) if (line.charAt(x) != '.') cells.put(new BlockPos(x, y, z), letters.get(line.charAt(x)));
					z++;
				}
			}
		} catch (IOException | com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new AssertionError("could not read the build " + name, e);
		}
		return new Build(n, cells);
	}

	/** Stood up with this corner, up to a layer, then joined as it would be had it been placed by hand; nothing in it may fall. */
	static void raise(ServerLevel level, BlockPos corner, Build build, int layers) {
		build.cells().forEach((at, state) -> {
			if (at.getY() < layers) level.setBlock(corner.offset(at), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		});
		build.cells().forEach((at, state) -> {
			if (at.getY() >= layers) return;
			BlockPos spot = corner.offset(at);
			BlockState joined = Block.updateFromNeighbourShapes(level.getBlockState(spot), level, spot);
			if (joined.isAir()) throw new AssertionError(state + " cannot stand at " + at + " of the build");
			level.setBlock(spot, joined, Block.UPDATE_ALL);
		});
	}

	/** A build finished at a bench of its own, with these choices made on it, and taken out of the pack of whoever finished it. */
	static ItemStack finish(ClientGameTestContext context, TestServerContext server, TestServerConnection connection, BlockPos bench, String name,
			ItemStack function, BiConsumer<Ledger, Integer> choices) {
		Build build = read(name);
		server.runOnServer(s -> {
			s.overworld().setBlockAndUpdate(bench, Main.BENCH.defaultBlockState());
			int plot = ((BenchBlockEntity) s.overworld().getBlockEntity(bench)).plot();
			Ledger ledger = Ledger.get(s);
			ledger.setSize(plot, build.n());
			Workshop.prepare(Workshop.level(s), plot, build.n());
			raise(Workshop.level(s), Workshop.origin(plot), build, build.n());
			if (!function.isEmpty()) ledger.setFunction(plot, function);
			choices.accept(ledger, plot);
			if (!Bench.finish(connection.getServerPlayer(), s.overworld(), bench)) throw new AssertionError("could not finish the " + name);
		});
		for (int tick = 0; tick < 200; tick += 5) {
			ItemStack made = server.computeOnServer(s -> takeMiniature(connection.getServerPlayer()));
			if (!made.isEmpty()) {
				server.runOnServer(s -> s.overworld().setBlockAndUpdate(bench, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
				return made;
			}
			context.waitTicks(5);
		}
		throw new AssertionError("no " + name + " was handed over");
	}

	/** Nothing in reach of the camera, so that no block it looks at is outlined; its reach is given back by {@code false}. */
	static void handsOff(TestServerContext server, TestServerConnection connection, boolean off) {
		server.runOnServer(s -> {
			var reach = connection.getServerPlayer().getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE);
			reach.setBaseValue(off ? 0 : reach.getAttribute().value().getDefaultValue());
		});
	}

	static ItemStack takeMiniature(ServerPlayer player) {
		for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
			if (player.getInventory().getItem(slot).is(Main.MINIATURE_ITEM)) return player.getInventory().removeItemNoUpdate(slot);
		}
		return ItemStack.EMPTY;
	}
}
