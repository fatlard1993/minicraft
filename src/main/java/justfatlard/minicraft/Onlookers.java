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
 * Where the players of one world stand whose client does not draw a miniature as part of the land,
 * and which of them cannot draw it as a scaled structure either: a client without Pandorical,
 * Bedrock's among them. Everything put up for them is an entity the server walks and tracks each
 * tick whether or not anybody is sent it, so none stands where nobody here is near.
 *
 * @param older everyone who needs something standing there
 * @param eyes  those of them who see a miniature only as its display figures
 */
public record Onlookers(List<Vec3> older, List<Vec3> eyes) {
	/** Figures go up within this many blocks: past the 38 a client draws them from by default. */
	static final double NEAR = 64;
	/** And come down past this many, so walking along the edge does not put them up and down. */
	static final double FAR = 80;
	/** The same for a structure, seen for as far as the game tells a client of a display: 160 blocks. */
	static final double OLDER_NEAR = 168, OLDER_FAR = 184;

	/** How long a client has to say what it can draw, in ticks: until then a Pandorical one looks like any other. */
	private static final int HANDSHAKE_GRACE = 100;

	static Onlookers of(ServerLevel level) {
		List<Vec3> older = new ArrayList<>(), eyes = new ArrayList<>();
		for (ServerPlayer player : level.players()) {
			if (PandoricalApi.blockCells().draws(player)) continue;
			boolean structures = drawsBuilds(player);
			if (!structures && player.tickCount < HANDSHAKE_GRACE) continue;
			older.add(player.position());
			if (!structures) eyes.add(player.position());
		}
		return new Onlookers(older, eyes);
	}

	/** Whether this player's client draws a miniature as a scaled structure, if it is not drawn into the land. */
	public static boolean drawsBuilds(ServerPlayer player) {
		return PandoricalApi.hasCapability(player, Capabilities.SCALED_STRUCTURES);
	}

	boolean figuresAt(BlockPos pos, boolean standing) {
		return near(eyes, pos, standing ? FAR : NEAR);
	}

	boolean olderAt(BlockPos pos, boolean standing) {
		return near(older, pos, standing ? OLDER_FAR : OLDER_NEAR);
	}

	private static boolean near(List<Vec3> players, BlockPos pos, double within) {
		for (Vec3 eye : players) if (eye.distanceToSqr(Vec3.atCenterOf(pos)) <= within * within) return true;
		return false;
	}
}
