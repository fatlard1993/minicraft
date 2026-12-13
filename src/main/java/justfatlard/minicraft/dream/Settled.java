package justfatlard.minicraft.dream;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.function.LongConsumer;

/**
 * Setting a block updates its neighbours, and a neighbour in a chunk not yet loaded makes the server
 * thread wait for that chunk; at the edge of what is loaded that wait never ends and the watchdog kills
 * the server. Work owed to a chunk waits until the chunks around it are loaded too.
 */
final class Settled {
	private Settled() {}

	static boolean around(ServerLevel level, ChunkPos chunk) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!level.hasChunk(chunk.x() + dx, chunk.z() + dz)) return false;
			}
		}
		return true;
	}

	/** Each chunk whose surroundings a chunk's loading may have completed: itself and the eight around it. */
	static void completedBy(ChunkPos loaded, LongConsumer chunk) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) chunk.accept(ChunkPos.pack(loaded.x() + dx, loaded.z() + dz));
		}
	}
}
