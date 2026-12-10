package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.Pack;

import java.util.EnumSet;
import java.util.Set;

/**
 * A builder's time in the workshop, kept on the player: which plot, where they came from, and
 * what they were carrying, as Pandorical's shared {@link Pack}: their pack, pointer and crafting
 * grid, other mods' added slots, effects, game mode and flight.
 *
 * <p>On the player and not in the ledger, as pvp-dimensions keeps a visit: the player's own save
 * holds the stash and the inventory side by side, written together, so a crash can lose neither
 * and double neither. It survives a death too, and is how the pack comes back after one. Saved
 * with the field names it always had ({@code stash}, {@code game_mode}, {@code may_fly}), so a
 * visit saved before the pack moved onto Pandorical's reads back as it was.
 */
public record Session(int plot, Home home, Pack pack) {

	/** What a visit puts aside on the way in. */
	static final Set<Pack.Part> PARTS = EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.ADDED_SLOTS,
		Pack.Part.EFFECTS, Pack.Part.GAME_MODE, Pack.Part.FLIGHT);

	public static final Codec<Session> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.INT.fieldOf("plot").forGetter(Session::plot),
		Home.CODEC.fieldOf("home").forGetter(Session::home),
		Pack.mapCodec("stash").forGetter(Session::pack)
	).apply(instance, Session::new));

	public static final AttachmentType<Session> ATTACHMENT = AttachmentRegistry.<Session>builder()
		.persistent(CODEC)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "session"));

	/**
	 * How many times a builder has been told about the handle on stepping in; set past the limit
	 * once they have marked one, as then they know. Kept on the player, outside any visit.
	 */
	public static final AttachmentType<Integer> HANDLE_HINTS = AttachmentRegistry.<Integer>builder()
		.persistent(Codec.INT)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "handle_hints"));

	/** Loads the class, which registers the attachments; it must happen at init. */
	static void init() {}

	public static Session of(ServerPlayer player) {
		return player.getAttached(ATTACHMENT);
	}

	static void set(ServerPlayer player, Session session) {
		if (session == null) player.removeAttached(ATTACHMENT);
		else player.setAttached(ATTACHMENT, session);
	}
}
