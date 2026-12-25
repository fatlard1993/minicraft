package justfatlard.minicraft.integration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Chest Utils, where it is installed, for a miniature that works as a chest: its lock and its
 * screen, as on the chest itself. It already keeps a locked miniature from being broken, as it does
 * any block with a lock on it; opening is what goes through here. Reached by name, so Minicraft
 * neither compiles nor runs against it.
 */
public final class ChestUtils {
	private ChestUtils() {}

	private static final Logger LOGGER = LoggerFactory.getLogger("minicraft-justfatlard");
	private static final Calls CALLS = find();

	private record Calls(Method locks, Method refuses, Method lockedBy, Method canShow, Method open) {}

	private static Calls find() {
		if (!FabricLoader.getInstance().isModLoaded("chest-utils")) return null;
		try {
			Class<?> locks = Class.forName("justfatlard.chest_utils.block.ChestLocks");
			Class<?> screens = Class.forName("justfatlard.chest_utils.screen.ChestScreens");
			return new Calls(locks.getMethod("get", ServerLevel.class),
				locks.getMethod("refuses", ServerPlayer.class, BlockState.class, BlockPos.class),
				locks.getMethod("lockedBy", BlockState.class, BlockPos.class),
				screens.getMethod("canShow", ServerPlayer.class),
				screens.getMethod("open", ServerPlayer.class, Container.class, Component.class, int.class, ServerLevel.class, BlockPos.class));
		} catch (ReflectiveOperationException e) {
			LOGGER.warn("This Chest Utils has no lock or screen a chest miniature can use", e);
			return null;
		}
	}

	/** Whether somebody else has locked the miniature here, in which case the player is told whose it is. */
	public static boolean refuses(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (CALLS == null) return false;
		BlockState state = level.getBlockState(pos);
		Object locks = call(CALLS.locks, null, level);
		if (!(boolean) call(CALLS.refuses, locks, player, state, pos)) return false;
		player.sendOverlayMessage(Component.literal("Locked by " + call(CALLS.lockedBy, locks, state, pos)));
		level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1.0F, 1.0F);
		return true;
	}

	/** Opens it on Chest Utils' screen; false where there is none, or this player's client cannot draw it. */
	public static boolean show(ServerPlayer player, Container container, Component title, int rows, ServerLevel level, BlockPos pos) {
		if (CALLS == null || !(boolean) call(CALLS.canShow, null, player)) return false;
		call(CALLS.open, null, player, container, title, rows, level, pos);
		return true;
	}

	/** A lock that cannot be read must not read as no lock, so what goes wrong in there goes on up. */
	private static Object call(Method method, Object on, Object... with) {
		try {
			return method.invoke(on, with);
		} catch (InvocationTargetException e) {
			throw new IllegalStateException("Chest Utils failed", e.getCause());
		} catch (IllegalAccessException e) {
			throw new IllegalStateException("Chest Utils cannot be reached", e);
		}
	}
}
