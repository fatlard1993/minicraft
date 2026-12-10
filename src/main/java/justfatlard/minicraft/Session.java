package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import justfatlard.pandorical.api.Pack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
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
public record Session(int plot, justfatlard.pandorical.api.Home home, Pack pack) {

	/** What a visit puts aside on the way in. */
	static final Set<Pack.Part> PARTS = EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.ADDED_SLOTS,
		Pack.Part.EFFECTS, Pack.Part.GAME_MODE, Pack.Part.FLIGHT);

	/** Where to put somebody back from a dream: exactly where they stood. The workshop keeps Pandorical's {@code Home}. */
	public record Home(ResourceKey<Level> dimension, double x, double y, double z, float yaw, float pitch) {
		public static final Codec<Home> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Home::dimension),
			Codec.DOUBLE.fieldOf("x").forGetter(Home::x),
			Codec.DOUBLE.fieldOf("y").forGetter(Home::y),
			Codec.DOUBLE.fieldOf("z").forGetter(Home::z),
			Codec.FLOAT.fieldOf("yaw").forGetter(Home::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(Home::pitch)
		).apply(instance, Home::new));

		public static Home of(ServerPlayer player) {
			return new Home(player.level().dimension(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		}
	}

	public record Slot(int slot, ItemStack stack) {
		public static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.INT.fieldOf("slot").forGetter(Slot::slot),
			ItemStack.CODEC.fieldOf("item").forGetter(Slot::stack)
		).apply(instance, Slot::new));
	}

	public static final Codec<Session> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.INT.fieldOf("plot").forGetter(Session::plot),
		justfatlard.pandorical.api.Home.CODEC.fieldOf("home").forGetter(Session::home),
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

	/**
	 * Whatever is on the cursor or in the little crafting grid back into the pack, so it is put
	 * aside with the rest rather than turning up where the player is going and being cleared away.
	 */
	public static void gatherIntoPack(ServerPlayer player) {
		if (player.containerMenu != player.inventoryMenu) player.closeContainer();
		player.inventoryMenu.removed(player);
	}

	/**
	 * The pack put aside on the way in, given back, and the game mode and flight with it. With
	 * {@code replace}, whatever is carried now (the cursor and little crafting grid included) is
	 * cleared first; without, it is kept and the stash added round it.
	 */
	public static void handBack(ServerPlayer player, List<Slot> stash, String gameMode, boolean mayFly, boolean replace) {
		// Any window open is closed first, so what it hands back comes to the pack being cleared.
		if (player.containerMenu != player.inventoryMenu) player.closeContainer();
		Inventory inventory = player.getInventory();
		if (replace) {
			player.inventoryMenu.setCarried(ItemStack.EMPTY);
			player.inventoryMenu.getCraftSlots().clearContent();
			inventory.clearContent();
		}
		for (Slot slot : stash) {
			ItemStack stack = slot.stack().copy();
			if (slot.slot() >= 0 && slot.slot() < inventory.getContainerSize() && inventory.getItem(slot.slot()).isEmpty()) {
				inventory.setItem(slot.slot(), stack);
			} else if (!inventory.add(stack)) {
				player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		net.minecraft.world.level.GameType before = net.minecraft.world.level.GameType.byName(gameMode, net.minecraft.world.level.GameType.SURVIVAL);
		if (player.gameMode() != before) player.setGameMode(before);
		if (!player.gameMode().isCreative() && !player.isSpectator()) {
			player.getAbilities().mayfly = mayFly;
			if (!mayFly) player.getAbilities().flying = false;
			player.onUpdateAbilities();
		}
	}

	public static List<Slot> stashOf(ServerPlayer player) {
		List<Slot> stash = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty()) stash.add(new Slot(slot, stack.copy()));
		}
		return stash;
	}
}
