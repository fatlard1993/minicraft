package justfatlard.minicraft.dream;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.Home;
import justfatlard.pandorical.api.Pack;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;

import java.util.List;

/**
 * A dreamer's night as this mod kept it before its dream moved onto Pandorical's: where they lay,
 * what they were carrying, how they played, and how they were. Only read now, as a player saved
 * with one joins, to hand them over ({@link Dreaming#handOver}); registered for good, with the
 * nights beside it, so a player who has been away since still reads back whole.
 */
public record DreamVisit(Home home, BlockPos bed, List<Pack.Slot> stash, String gameMode, boolean mayFly,
		float health, int food, float saturation) {
	static final Codec<DreamVisit> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Home.CODEC.fieldOf("home").forGetter(DreamVisit::home),
		BlockPos.CODEC.fieldOf("bed").forGetter(DreamVisit::bed),
		Pack.Slot.CODEC.listOf().fieldOf("stash").forGetter(DreamVisit::stash),
		Codec.STRING.fieldOf("game_mode").forGetter(DreamVisit::gameMode),
		Codec.BOOL.fieldOf("may_fly").forGetter(DreamVisit::mayFly),
		Codec.FLOAT.fieldOf("health").forGetter(DreamVisit::health),
		Codec.INT.fieldOf("food").forGetter(DreamVisit::food),
		Codec.FLOAT.fieldOf("saturation").forGetter(DreamVisit::saturation)
	).apply(instance, DreamVisit::new));

	public static final AttachmentType<DreamVisit> ATTACHMENT = AttachmentRegistry.<DreamVisit>builder()
		.persistent(CODEC)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream"));

	/** Nights slept since the last dream, as this mod counted them. */
	public static final AttachmentType<Integer> DRY_SPELL = AttachmentRegistry.<Integer>builder()
		.persistent(Codec.INT)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "dry_spell"));

	/** The game time this mod last rolled the player for a dream. */
	public static final AttachmentType<Long> LAST_ROLLED = AttachmentRegistry.<Long>builder()
		.persistent(Codec.LONG)
		.copyOnDeath()
		.buildAndRegister(Identifier.fromNamespaceAndPath(Main.MOD_ID, "last_rolled"));

	/** Loads the class, which registers the attachments; it must happen at init. */
	static void init() {}
}
