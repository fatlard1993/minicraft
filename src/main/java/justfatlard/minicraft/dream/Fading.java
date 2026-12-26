package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.PandoricalApi;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** How long a dream lasts: counted only while the dreamer is on the server, so one who drops out comes back to what was left. */
public final class Fading {
	private Fading() {}

	/** Seconds this player has spent in the dream they are in. */
	public static final AttachmentType<Integer> SPENT = AttachmentRegistry.<Integer>builder()
		.persistent(Codec.INT)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream_spent"));

	/** Loads the class, which registers the attachment; it must happen at init. */
	static void init() {}

	static void tick(ServerPlayer player) {
		if (player.tickCount % 20 != 0) return;
		int spent = player.getAttachedOrElse(SPENT, 0) + 1;
		player.setAttached(SPENT, spent);
		int minutes = Dreaming.minutes(player.level().getServer());
		if (minutes == 0) return;
		int left = minutes * 60 - spent;
		if (left <= 0) {
			PandoricalApi.dreams().wake(player, DreamApi.Waking.PLAYER);
		} else if (left == 60) {
			player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.dream.minute_left", "The dream is fading: a minute left."));
		} else if (left == 10) {
			player.sendOverlayMessage(Component.translatableWithFallback("minicraft-justfatlard.dream.nearly_over", "You are about to wake."));
		}
	}

	/** The dream over, however it ended. True if it had run its time. */
	static boolean over(ServerPlayer player) {
		Integer spent = player.removeAttached(SPENT);
		int minutes = Dreaming.minutes(player.level().getServer());
		return minutes > 0 && spent != null && spent >= minutes * 60;
	}
}
