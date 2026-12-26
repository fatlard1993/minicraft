package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Bench;
import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * A miniature saved with a block, an item or a block beside it from a mod that is not here now is
 * saved again as it was, through a load, a break and a placing, and is whole when the mod is back.
 */
public final class KeptWithoutItsMod implements FabricClientGameTest {
	private static final String HERE = "minecraft:bricks", GONE = "gone-mod:bricks";

	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			ServerLevel level = server.overworld();
			HolderLookup.Provider registries = level.registryAccess();
			BlockPos at = session.player().blockPosition().above(12);
			byte[] cells = new byte[64];
			Arrays.fill(cells, 0, 32, (byte) 1);
			Miniature bricks = new Miniature(4, List.of(Blocks.BRICKS.defaultBlockState()), cells);
			level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState());
			BlockState state = level.getBlockState(at);
			BlockEntity placed = level.getBlockEntity(at);
			placed.applyComponentsFromItemStack(Bench.made(Looks.plain(bricks).withFunction(Optional.of(Items.CHEST)), new ItemStack(Items.CHEST), registries));
			CompoundTag whole = placed.saveWithFullMetadata(registries);
			CompoundTag stocked = parse(whole.toString().replace("Items:[]", "Items:[{Slot:0b,count:3,id:\"minecraft:diamond\"}]"));
			List<String> wrong = new ArrayList<>();
			if (!stocked.toString().contains("minecraft:diamond")) wrong.add("the test put no diamonds in: " + whole);

			CompoundTag gone = parse(stocked.toString().replace(HERE, GONE));
			CompoundTag again = saved(at, state, gone, registries);
			same(wrong, "built of a missing block", gone, again, "looks", "function");
			BlockEntity back = BlockEntity.loadStatic(at, state, parse(again.toString().replace(GONE, HERE)), registries);
			same(wrong, "once its mod was back", stocked, back.saveWithFullMetadata(registries), "looks", "function");

			CompoundTag works = parse(stocked.toString().replace("function:\"minecraft:chest\"", "function:\"gone-mod:chest\""));
			if (works.equals(stocked)) wrong.add("the test changed no function: " + stocked);
			same(wrong, "working as a missing item", works, saved(at, state, works, registries), "looks", "function");

			CompoundTag beside = stocked.copy();
			beside.put("other_half", parse("{block:\"gone-mod:slab\"}"));
			same(wrong, "beside a missing block", beside, saved(at, state, beside, registries), "looks", "function", "other_half");

			// Broken and put down again while the mod is gone.
			BlockEntity broken = BlockEntity.loadStatic(at, state, gone, registries);
			broken.setLevel(level);
			ItemStack item = new ItemStack(Main.MINIATURE_ITEM);
			item.applyComponents(broken.collectComponents());
			if (!item.has(DataComponents.CUSTOM_DATA)) wrong.add("broken without its mod, it dropped blank");
			BlockEntity down = BlockEntity.loadStatic(at, state, parse("{id:\"" + whole.getStringOr("id", "") + "\"}"), registries);
			down.setLevel(level);
			down.applyComponentsFromItemStack(item);
			same(wrong, "broken and placed", gone, down.saveWithFullMetadata(registries), "looks", "function");

			if (!wrong.isEmpty()) throw new AssertionError(String.join("; ", wrong));
		}));
	}

	private static CompoundTag saved(BlockPos at, BlockState state, CompoundTag tag, HolderLookup.Provider registries) {
		return BlockEntity.loadStatic(at, state, tag, registries).saveWithFullMetadata(registries);
	}

	private static void same(List<String> wrong, String when, CompoundTag was, CompoundTag is, String... keys) {
		for (String key : keys) {
			Tag before = was.get(key), after = is.get(key);
			if (before == null) wrong.add(when + ": the test has no " + key);
			else if (!before.equals(after)) wrong.add(when + ", its " + key + " went from " + before + " to " + after);
		}
	}

	private static CompoundTag parse(String text) {
		try {
			return TagParser.parseCompoundFully(text);
		} catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
			throw new AssertionError(e);
		}
	}
}
