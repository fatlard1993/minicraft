package justfatlard.minicraft;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.Consumer;

/**
 * What stands on a slab in Mixed Slabs, carried by a miniature slab: a torch, a carpet, a floor
 * board, a plate, a lever, a button, a redstone torch, a candle. Mixed Slabs says which blocks
 * those are and works them, so one on a miniature is the very one on a mixed slab; it is reached
 * by reflection behind a loaded check, as the suite reaches a neighbour it does not require.
 * Without it nothing is a topper, and a miniature slab shares its block with slabs and other
 * miniatures only.
 */
final class Toppers {
	private Toppers() {}

	private static final Logger LOGGER = LoggerFactory.getLogger(Main.MOD_ID);
	/** Which of Mixed Slabs' calls have failed and been said so, once each, so a fault is heard without filling the log every tick. */
	private static final java.util.Set<String> reported = java.util.concurrent.ConcurrentHashMap.newKeySet();

	private static void failed(String call, Throwable t) {
		if (reported.add(call)) LOGGER.warn("Mixed Slabs' " + call + " for a topper on a miniature failed; it is left as it was", t);
	}
	private static final String API = "justfatlard.mixed_slabs.MixedSlabsApi";

	enum Kind {
		/** Rests on a lower half: a torch, a carpet. */
		TOPPER,
		/** Rests on a lower half and has a bit: a plate, a lever, a button, a redstone torch, a candle. */
		SIGNAL,
		/** A floor board: rests on a lower half, or lies under an upper one. */
		FLOOR
	}

	private static boolean bound;
	private static MethodHandle kind, carried, use, tick, pressure;

	private static synchronized boolean bind() {
		if (bound) return kind != null;
		bound = true;
		if (!FabricLoader.getInstance().isModLoaded("mixed-slabs-justfatlard")) return false;
		try {
			Class<?> api = Class.forName(API);
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			kind = lookup.findStatic(api, "topperKind", MethodType.methodType(String.class, Block.class));
			carried = lookup.findStatic(api, "carried", MethodType.methodType(BlockState.class, Block.class, boolean.class));
			use = lookup.findStatic(api, "use", MethodType.methodType(boolean.class, Block.class, boolean.class, Level.class, BlockPos.class,
				Player.class, ItemStack.class, InteractionHand.class, Consumer.class));
			tick = lookup.findStatic(api, "tick", MethodType.methodType(void.class, Block.class, boolean.class, ServerLevel.class, BlockPos.class, Consumer.class));
			pressure = lookup.findStatic(api, "pressure", MethodType.methodType(void.class, Block.class, boolean.class, ServerLevel.class, BlockPos.class, Consumer.class));
			return true;
		} catch (ReflectiveOperationException | LinkageError older) {
			kind = null;
			LOGGER.warn("This Mixed Slabs cannot lend its toppers to a miniature slab: update it for torches, carpets and levers on miniatures");
			return false;
		}
	}

	/** What this block is as a topper, or null if it is none (or Mixed Slabs is not here to say). */
	static Kind kind(Block block) {
		if (!bind()) return null;
		try {
			String said = (String) kind.invokeExact(block);
			return said == null ? null : switch (said) {
				case "signal" -> Kind.SIGNAL;
				case "floor" -> Kind.FLOOR;
				case "topper" -> Kind.TOPPER;
				default -> null;
			};
		} catch (Throwable t) {
			return null;
		}
	}

	/** The topper as it is carried, standing on the slab with its bit. */
	static BlockState carried(Block block, boolean on) {
		if (bind()) {
			try {
				return (BlockState) carried.invokeExact(block, on);
			} catch (Throwable t) {
				// As it stands by default, below.
			}
		}
		return block.defaultBlockState();
	}

	/** Its one bit as the carried state spells it: powered, or lit. */
	static boolean on(BlockState carried) {
		if (carried.hasProperty(BlockStateProperties.POWERED)) return carried.getValue(BlockStateProperties.POWERED);
		if (carried.hasProperty(BlockStateProperties.LIT)) return carried.getValue(BlockStateProperties.LIT);
		return false;
	}

	static boolean use(BlockState carried, Level level, BlockPos pos, Player player, ItemStack held, InteractionHand hand, Consumer<Boolean> set) {
		if (!bind()) return false;
		try {
			return (boolean) use.invokeExact(carried.getBlock(), on(carried), level, pos, player, held, hand, set);
		} catch (Throwable t) {
			failed("use", t);
			return false;
		}
	}

	static void tick(BlockState carried, ServerLevel level, BlockPos pos, Consumer<Boolean> set) {
		if (!bind()) return;
		try {
			tick.invokeExact(carried.getBlock(), on(carried), level, pos, set);
		} catch (Throwable t) {
			failed("tick", t);
		}
	}

	static void pressure(BlockState carried, ServerLevel level, BlockPos pos, Consumer<Boolean> set) {
		if (!bind()) return;
		try {
			pressure.invokeExact(carried.getBlock(), on(carried), level, pos, set);
		} catch (Throwable t) {
			failed("pressure", t);
		}
	}
}
