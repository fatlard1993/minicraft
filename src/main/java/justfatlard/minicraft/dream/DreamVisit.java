package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Session;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * A dreamer's night, kept on the player as a workshop visit is: where they lay, what they were
 * carrying, how they played, and how they were (health and hunger, which waking puts back). In
 * their own save beside their inventory, so a crash between falling asleep and waking can lose
 * neither.
 */
public record DreamVisit(Session.Home home, BlockPos bed, List<Session.Slot> stash, String gameMode, boolean mayFly,
		float health, int food, float saturation) {
	static final Codec<DreamVisit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Session.Home.CODEC.fieldOf("home").forGetter(DreamVisit::home),
		BlockPos.CODEC.fieldOf("bed").forGetter(DreamVisit::bed),
		Session.Slot.CODEC.listOf().fieldOf("stash").forGetter(DreamVisit::stash),
		Codec.STRING.fieldOf("game_mode").forGetter(DreamVisit::gameMode),
		Codec.BOOL.fieldOf("may_fly").forGetter(DreamVisit::mayFly),
		Codec.FLOAT.fieldOf("health").forGetter(DreamVisit::health),
		Codec.INT.fieldOf("food").forGetter(DreamVisit::food),
		Codec.FLOAT.fieldOf("saturation").forGetter(DreamVisit::saturation)
	).apply(instance, DreamVisit::new));

	static final AttachmentType<DreamVisit> ATTACHMENT = AttachmentRegistry.<DreamVisit>builder()
		.persistent(CODEC)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream"));

	/** Nights slept since the last dream, which weighs the next roll. */
	static final AttachmentType<Integer> DRY_SPELL = AttachmentRegistry.<Integer>builder()
		.persistent(Codec.INT)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "dry_spell"));

	/** The game time this player was last rolled for a dream, so a night gives one roll however often they lie down. */
	static final AttachmentType<Long> LAST_ROLLED = AttachmentRegistry.<Long>builder()
		.persistent(Codec.LONG)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "last_rolled"));

	/** Loads the class, which registers the attachments; it must happen at init. */
	static void init() {}

	/** Whether this player is in a dream now. */
	public static boolean dreaming(ServerPlayer player) {
		return of(player) != null;
	}

	/** This player's dream, or null if they are not dreaming. */
	public static DreamVisit of(ServerPlayer player) {
		return player.getAttached(ATTACHMENT);
	}
}
