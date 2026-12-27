package justfatlard.minicraft.dream;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * That this is a dream, said where it cannot be missed: across the screen as it begins, and along the
 * top for as long as it lasts, with the way out and the time left. The line in chat scrolls away, and
 * somebody who missed it has only lost their things.
 */
public final class Telling {
	private Telling() {}

	/** Seconds in: the screen a player crosses worlds behind would hide the words. */
	private static final int TITLE_AT = 2;
	private static final Map<UUID, ServerBossEvent> bars = new HashMap<>();

	static void register() {
		// Checked rather than told: a dream can end by waking, by leaving, or by the world being gone.
		ServerTickEvents.END_SERVER_TICK.register(Telling::drop);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> bars.clear());
	}

	static void tick(ServerPlayer player) {
		if (player.tickCount % 20 != 0) return;
		int spent = player.getAttachedOrElse(Fading.SPENT, 0), lasts = Dreaming.minutes(player.level().getServer()) * 60;
		int left = Math.max(0, lasts - spent);
		ServerBossEvent bar = bars.computeIfAbsent(player.getUUID(),
			id -> new ServerBossEvent(UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS));
		bar.setName(words(lasts, left));
		bar.setProgress(lasts == 0 ? 1F : Math.min(1F, (float) left / lasts));
		bar.addPlayer(player);
		if (spent == TITLE_AT) {
			player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 80, 20));
			player.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatableWithFallback("minicraft-justfatlard.dream.subtitle", "Your own things are safe until you wake")));
			player.connection.send(new ClientboundSetTitleTextPacket(Component.translatableWithFallback("minicraft-justfatlard.dream.title", "You are dreaming").withStyle(ChatFormatting.LIGHT_PURPLE)));
		}
	}

	private static Component words(int lasts, int left) {
		if (lasts == 0) return Component.translatableWithFallback("minicraft-justfatlard.dream.bar", "You are dreaming: type /wake to wake");
		int minutes = (left + 59) / 60;
		return minutes <= 1
			? Component.translatableWithFallback("minicraft-justfatlard.dream.bar_last", "You are dreaming, under a minute left: type /wake to wake")
			: Component.translatableWithFallback("minicraft-justfatlard.dream.bar_minutes", "You are dreaming, %s minutes left: type /wake to wake", minutes);
	}

	private static void drop(MinecraftServer server) {
		if (bars.isEmpty()) return;
		bars.entrySet().removeIf(entry -> {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player != null && Dreaming.dreaming(player)) return false;
			entry.getValue().removeAllPlayers();
			return true;
		});
	}
}
