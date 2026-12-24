package justfatlard.minicraft;

import justfatlard.pandorical.api.Capabilities;
import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the players of one world stand who see a miniature only as its display figures: a client
 * without Pandorical, Bedrock's among them. Every figure is an entity the server walks and tracks
 * each tick whether or not anybody is sent it, so none stand where nobody here is near.
 */
public record Onlookers(List<Vec3> eyes) {
	/** Figures go up within this many blocks: past the 38 a client draws them from by default. */
	static final double NEAR = 64;
	/** And come down past this many, so walking along the edge does not put them up and down. */
	static final double FAR = 80;

	/** How long a client has to say what it can draw, in ticks: until then a Pandorical one looks like any other. */
	private static final int HANDSHAKE_GRACE = 100;

	static Onlookers of(ServerLevel level) {
		List<Vec3> eyes = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (player.tickCount >= HANDSHAKE_GRACE && !drawsBuilds(player)) eyes.add(player.position());
		}
		return new Onlookers(eyes);
	}

	/** Whether this player's client draws a miniature itself, as a scaled structure. */
	public static boolean drawsBuilds(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, Capabilities.SCALED_STRUCTURES);
	}

	boolean near(BlockPos pos, double within) {
		for (Vec3 eye : eyes) if (eye.distanceToSqr(Vec3.atCenterOf(pos)) <= within * within) return true;
		return false;
	}
}
