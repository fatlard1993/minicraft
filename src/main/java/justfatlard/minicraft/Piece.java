package justfatlard.minicraft;

import justfatlard.pandorical.api.PandoricalApi;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;

/**
 * One display standing at a miniature for the players whose client does not draw it as part of the
 * land, or for as long as it changes too often to be. Never saved: a miniature puts up what is
 * wanted as it loads. The game leaves an entity it does not save standing when its chunk unloads,
 * so the miniature takes its own down as it goes.
 */
final class Piece extends Display.BlockDisplay {
	enum For {
		/** A cell, for a client that draws no scaled structures. */
		FIGURE,
		/** What a scaled structure hangs from, or a block sharing the block: for a client that draws no builds in the land. */
		OLDER,
		/** What the structure of one that keeps changing hangs from: for a client that draws builds in the land, where this one is not for now. */
		LIVELY,
		/** What the land cannot draw. */
		EVERYONE
	}

	final For whom;
	/** Whether it draws what shares the block rather than the miniature keeping it. */
	final boolean other;

	Piece(ServerLevel level, For whom, boolean other) {
		super(EntityTypes.BLOCK_DISPLAY, level);
		this.whom = whom;
		this.other = other;
	}

	boolean seenBy(ServerPlayer player) {
		return switch (whom) {
			case FIGURE -> !Onlookers.drawsBuilds(player);
			case OLDER -> !PandoricalApi.blockCells().draws(player);
			case LIVELY -> PandoricalApi.blockCells().draws(player);
			case EVERYONE -> true;
		};
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}
}
