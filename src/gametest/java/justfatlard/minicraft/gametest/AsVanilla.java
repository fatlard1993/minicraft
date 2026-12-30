package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Onlookers;
import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * While open, the server takes this player's client for one that cannot draw a miniature itself, as
 * a vanilla or Bedrock one cannot; or, {@link #older}, for a Pandorical from before builds were
 * drawn in the land, which draws it as a scaled structure.
 */
final class AsVanilla implements AutoCloseable {
	private final UUID player;
	private final Set<String> before;

	AsVanilla(ServerPlayer player) {
		this(player, Set.of(Capabilities.BLOCK_CELLS, Capabilities.SCALED_STRUCTURES));
		if (Onlookers.drawsBuilds(player)) throw new AssertionError("the player still counts as drawing miniatures itself");
	}

	static AsVanilla older(ServerPlayer player) {
		return new AsVanilla(player, Set.of(Capabilities.BLOCK_CELLS));
	}

	/** One that cannot be shown a screen either. */
	static AsVanilla screenless(ServerPlayer player) {
		return new AsVanilla(player, Set.of(Capabilities.BLOCK_CELLS, Capabilities.SCALED_STRUCTURES, "screens"));
	}

	private AsVanilla(ServerPlayer player, Set<String> unknown) {
		this.player = player.getUUID();
		this.before = capabilities().get(this.player);
		Set<String> without = new HashSet<>(before);
		without.removeAll(unknown);
		capabilities().put(this.player, without);
		if (PandoricalApi.blockCells().draws(player)) throw new AssertionError("the player still counts as drawing builds in the land");
	}

	@Override
	public void close() {
		capabilities().put(player, before);
	}

	@SuppressWarnings("unchecked")
	private static Map<UUID, Set<String>> capabilities() {
		try {
			var field = PandoricalApi.class.getDeclaredField("playerCapabilities");
			field.setAccessible(true);
			return (Map<UUID, Set<String>>) field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("Pandorical keeps its players' capabilities somewhere else now", e);
		}
	}
}
