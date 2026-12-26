package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.gametest.Pictures;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** Every piece of debris close up beside real miniatures, and the usual amount of it lying in several biomes, for judging by eye. */
public final class DebrisPictured implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, 4242)) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			server.runOnServer(s -> s.getPlayerList().op(world.getConnection().getServerPlayer().nameAndId()));
			Pictures.stage(context, server, Pictures.MORNING);
			context.runOnClient(client -> client.options.renderDistance().set(8));
			for (String row : ROWS) row(context, server, row);
			for (String biome : List.of("forest", "old_growth_spruce_taiga", "plains", "desert", "badlands", "windswept_hills")) {
				BlockPos at = server.computeOnServer(s -> {
					ServerLevel level = s.overworld();
					var key = ResourceKey.create(Registries.BIOME, Identifier.withDefaultNamespace(biome));
					var near = level.findClosestBiome3d(holder -> holder.is(key), new BlockPos(0, 80, 0), 6400, 32, 64);
					if (near == null) return null;
					BlockPos flat = Pictures.flattest(level, near.getFirst(), "minecraft:" + biome, 96, 24);
					return flat == null ? near.getFirst() : flat;
				});
				if (at == null) {
					System.out.println("[debris] no " + biome);
					continue;
				}
				server.runCommand("tp @a %d %d %d".formatted(at.getX(), at.getY() + 20, at.getZ()));
				context.waitTicks(100);
				int laid = server.computeOnServer(s -> relay(s.overworld(), at));
				System.out.println("[debris] " + biome + ": " + laid + " pieces in 121 chunks");
				String map = server.computeOnServer(s -> map(s.overworld(), at));
				try {
					Files.writeString(Path.of("debris_map_" + biome + ".txt"), map);
				} catch (IOException e) {
					throw new UncheckedIOException(e);
				}
				List<View> views = server.computeOnServer(s -> views(s.overworld(), at));
				for (int i = 0; i < views.size(); i++) {
					View view = views.get(i);
					server.runCommand("tp @a %s %s %s %d 22".formatted(view.feet().x, view.feet().y, view.feet().z, view.yaw()));
					context.waitTicks(60);
					context.takeScreenshot("debris_" + biome + "_" + i);
				}
			}
		}
	}

	/** The land from above, a line for each z: height, then what is there, for drawing where debris gathers. */
	private static String map(ServerLevel level, BlockPos middle) {
		StringBuilder out = new StringBuilder();
		for (int dz = -72; dz <= 72; dz++) {
			for (int dx = -72; dx <= 72; dx++) {
				BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(dx, 0, dz));
				String there = isDebris(level, pos) ? BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).getPath()
					: !level.getFluidState(pos.below()).isEmpty() ? "water"
					: level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ()) > pos.getY() + 1 ? "leaves" : "-";
				out.append(pos.getY()).append(':').append(there).append(dx == 72 ? '\n' : ' ');
			}
		}
		return out.toString();
	}

	private record View(Vec3 feet, int yaw, int seen) {}

	/** Two places to stand, well apart, with the most debris in open view ahead; a large piece counts for several. */
	private static List<View> views(ServerLevel level, BlockPos middle) {
		List<BlockPos> lying = new ArrayList<>();
		for (int dx = -72; dx <= 72; dx++) for (int dz = -72; dz <= 72; dz++) {
			BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(dx, 0, dz));
			if (isDebris(level, pos)) lying.add(pos);
		}
		List<View> all = new ArrayList<>();
		for (int dx = -60; dx <= 60; dx += 3) for (int dz = -60; dz <= 60; dz += 3) {
			BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.offset(dx, 0, dz));
			if (!level.getBlockState(feet.above()).isAir() || !level.getFluidState(feet.below()).isEmpty()) continue;
			Vec3 stand = Vec3.atBottomCenterOf(feet), eye = stand.add(0, 1.62, 0);
			for (int yaw = 0; yaw < 360; yaw += 45) {
				Vec3 ahead = Vec3.directionFromRotation(0, yaw);
				if (!clear(level, eye, eye.add(ahead.scale(3)))) continue;
				int seen = 0;
				for (BlockPos pos : lying) {
					Vec3 to = Vec3.atBottomCenterOf(pos).add(0, 0.3, 0).subtract(eye);
					if (to.length() < 2.5 || to.length() > 12 || to.normalize().dot(ahead) < 0.75 || !clear(level, eye, eye.add(to))) continue;
					seen += level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() ? 1 : 3;
				}
				all.add(new View(stand, yaw, seen));
			}
		}
		all.sort(Comparator.comparingInt(View::seen).reversed());
		List<View> best = new ArrayList<>();
		for (View view : all) if (best.size() < 2 && best.stream().allMatch(other -> other.feet().distanceTo(view.feet()) > 14)) best.add(view);
		return best;
	}

	/** Nothing at all in the way, leaves and grass included. */
	private static boolean clear(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		int steps = (int) (step.length() * 4);
		for (int i = 0; i < steps; i++) {
			BlockPos pos = BlockPos.containing(from.add(step.scale(i / (double) steps)));
			if (!level.getBlockState(pos).isAir() && !isDebris(level, pos)) return false;
		}
		return true;
	}

	private static boolean isDebris(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getBlock().getClass().getPackageName().endsWith("minicraft.debris");
	}

	/** A row of up to seven states as /setblock takes them, by picture. A real miniature stands at each end. */
	private static final List<String> ROWS = List.of(
		"pebbles pebbles[rock=stone] pebbles[rock=granite] pebbles[rock=diorite] pebbles[rock=andesite] pebbles[rock=sandstone] pebbles[rock=red_sandstone] pebbles[rock=stone]",
		"twigs twigs[wood=oak] twigs[wood=birch] twigs[wood=spruce] twigs[wood=cherry] twigs[wood=dark_oak] twigs[wood=pale_oak] twigs[wood=acacia]",
		"toadstools_and_bones toadstools toadstools toadstools toadstools bones bones bones",
		"boulders boulder[form=0,rock=stone] boulder[form=1,rock=granite] boulder[form=2,rock=andesite] boulder[form=3,rock=sandstone] boulder[form=4,rock=diorite] rubble[form=0,rock=stone] rubble[form=1,rock=red_sandstone]",
		"mossy boulder[form=0,mossy=true] boulder[form=1,mossy=true] boulder[form=2,mossy=true] boulder[form=3,mossy=true] boulder[form=4,mossy=true] rubble[form=2,rock=stone] rubble[form=0,rock=granite]",
		"branches oak_branch birch_branch spruce_branch cherry_branch dark_oak_branch orange_poplar_branch flowering_azalea_branch");

	private static void row(ClientGameTestContext context, TestServerContext server, String row) {
		String[] words = row.split(" ");
		server.runCommand("execute as @a at @s run tp @s 8 206 8 180 0");
		context.waitTicks(40);
		server.runCommand("fill -4 200 -8 20 200 16 minecraft:grass_block");
		server.runCommand("fill -4 201 -8 20 206 16 minecraft:air");
		for (int i = 1; i < words.length; i++) {
			// Two ranks, so the camera can stand close; the small ones differ by where they lie.
			int x = 4 + (i - 1) % 4 * 2, z = i < 5 ? 0 : 2;
			server.runCommand("setblock %d 201 %d %s:%s".formatted(x, z, Main.MOD_ID, words[i]));
		}
		server.runOnServer(s -> {
			MiniatureBlock.stand(s.overworld(), new BlockPos(11, 201, 2), Reveries.made(new Random(11)));
			MiniatureBlock.stand(s.overworld(), new BlockPos(13, 201, 0), Reveries.made(new Random(5)));
		});
		server.runCommand("tp @a 7.5 201.8 6 180 30");
		context.waitTicks(60);
		context.takeScreenshot("debris_close_" + words[0]);
	}

	/** The debris round a spot taken up and laid again as this land would have generated with the amount now set. */
	private static int relay(ServerLevel level, BlockPos middle) {
		var feature = level.registryAccess().lookupOrThrow(Registries.FEATURE)
			.getOrThrow(ResourceKey.create(Registries.FEATURE, Identifier.fromNamespaceAndPath(Main.MOD_ID, "debris"))).value();
		int laid = 0;
		for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
			ChunkPos chunk = new ChunkPos((middle.getX() >> 4) + dx, (middle.getZ() >> 4) + dz);
			for (int pass = 0; pass < 2; pass++) {
				if (pass == 1) feature.place(level, level.getChunkSource().getGenerator(), RandomSource.create(chunk.pack()), new BlockPos(chunk.getMinBlockX(), 0, chunk.getMinBlockZ()));
				for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
					BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(chunk.getMinBlockX() + x, 0, chunk.getMinBlockZ() + z));
					if (!isDebris(level, pos)) continue;
					if (pass == 0) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
					else laid++;
				}
			}
		}
		return laid;
	}
}
