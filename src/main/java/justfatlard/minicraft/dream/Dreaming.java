package justfatlard.minicraft.dream;

import justfatlard.minicraft.Main;
import justfatlard.minicraft.Session;
import justfatlard.pandorical.api.KeybindApi;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Falling asleep, sometimes, into the dream, landing on one of its {@link Landings}.
 *
 * <p>The dreamer arrives with nothing, their pack put aside, and wakes with it, as healthy and as
 * hungry as they lay down. Only miniatures come back ({@link Keeping}).
 *
 * <p>Waking: the wake key, {@code /wake}, a fall from the islands, or a blow that would kill. Alone
 * on the server the night waits, since nobody is left in a bed to skip it; waking lays the dreamer
 * back in their bed if it is still dark. With others on, dawn comes without them.
 */
public final class Dreaming {
	private Dreaming() {}

	public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream"));

	/** Ticks asleep before the dream takes them: the screen has mostly faded by then. */
	private static final int FALLING_ASLEEP = 60;
	/** Game ticks a roll lasts: longer than any night, shorter than a day, so each night gives one. */
	private static final long ROLL_LASTS = 12000;
	private static final String WAKE_KEY = Main.MOD_ID + ":wake";

	private static final int DEFAULT_RARITY = 24;
	private static final int DEFAULT_PRIZE_CHANCE = 35;
	private static SettingsApi.Setting<Boolean> enabled;
	private static SettingsApi.Setting<Integer> chance;
	private static SettingsApi.Setting<Integer> growth;
	private static SettingsApi.Setting<Integer> rarity;
	private static SettingsApi.Setting<Integer> prizeChance;
	private static SettingsApi.Setting<Boolean> structureMiniatures;
	private static SettingsApi.Setting<Integer> structureMiniatureChance;
	private static SettingsApi.Setting<Integer> villageChestMiniatureChance;

	/** Players lying down who will dream once they are asleep enough. */
	private static final Set<UUID> willDream = new HashSet<>();
	/** Players being laid back in bed on waking, whose lying down is no new night. */
	private static final Set<UUID> laidBack = new HashSet<>();

	public static void register() {
		DreamVisit.init();
		SettingsApi.Group group = PandoricalApi.settings().serverGroup(Main.MOD_ID, "Minicraft");
		enabled = group.toggle("dreams", "Dreams", false)
			.describe("A player who sleeps may wake in a dream: floating islands with miniatures hidden about them, to explore until they wake");
		chance = group.number("dreamChance", "Chance of a dream", 0, 100, 1, 10)
			.describe("Per cent, each night a player sleeps")
			.shownWhen(enabled, true);
		growth = group.number("dreamChanceGrowth", "More each dreamless night", 0, 50, 1, 5)
			.describe("Per cent added to that player's chance for every night slept without a dream, until they dream")
			.shownWhen(enabled, true);
		rarity = group.number("dreamMiniatureRarity", "Loose miniatures: one chunk in", 4, 200, 1, DEFAULT_RARITY)
			.describe("Higher is rarer. Holds for land dreamt after the change; land already dreamt keeps what it has")
			.shownWhen(enabled, true);
		prizeChance = group.number("dreamChestPrizeChance", "Loot chests that hold a miniature", 0, 100, 1, DEFAULT_PRIZE_CHANCE)
			.describe("Per cent; the rest are simply gone. Holds for land dreamt after the change")
			.shownWhen(enabled, true);

		structureMiniatures = group.toggle("structureMiniatures", "Miniatures in structures", false)
			.describe("Now and then a miniature stands inside a village house, a temple, a wreck or a ruin, fitting the place. Holds for land generated after the change");
		structureMiniatureChance = group.number("structureMiniatureChance", "Structure pieces holding one", 1, 100, 1, 6)
			.describe("Per cent of the rooms and pieces of a structure with a miniature standing somewhere in them")
			.shownWhen(structureMiniatures, true);
		villageChestMiniatureChance = group.number("villageChestMiniatureChance", "Village chests that are a miniature", 0, 100, 1, 15)
			.describe("Per cent of a village's loot chests that are a miniature instead")
			.shownWhen(structureMiniatures, true);

		EntitySleepEvents.START_SLEEPING.register((entity, bed) -> {
			if (entity instanceof ServerPlayer player) lieDown(player);
		});
		PandoricalApi.keybinds().register(WAKE_KEY, KeybindApi.letter('U'), "Wake from a dream", player -> wake(player, null));
		PandoricalApi.keybinds().bindByDefault(WAKE_KEY);
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> dispatcher.register(
			// Players only: anyone else is turned away by getPlayerOrException, with the game's own message.
			Commands.literal("wake").executes(command -> {
				ServerPlayer player = command.getSource().getPlayerOrException();
				if (!inDream(player)) return 0;
				wake(player, null);
				return 1;
			})));
		Keeping.register();
		ServerPlayerEvents.ALLOW_DEATH.register((player, source, amount) -> {
			if (!inDream(player)) return true;
			// Alive for the moment it takes to wake, where health is put back as it was.
			player.setHealth(1F);
			player.clearFire();
			player.resetFallDistance();
			wake(player, Component.translatableWithFallback("minicraft-justfatlard.dream.startled", "You woke with a start."));
			return false;
		});
		// Out of the dream by any way at all, another mod's teleport included: woken there and then.
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			DreamVisit visit = DreamVisit.of(player);
			if (visit != null && isDream(from) && !isDream(to)) finish(player, visit, null, true);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			if (inDream(player)) remind(player);
		});
		PandoricalApi.loans().register(player -> DreamVisit.of(player) == null ? null
			: Component.translatableWithFallback("minicraft-justfatlard.dream.on_loan", "dreaming"));
		ServerTickEvents.END_SERVER_TICK.register(Dreaming::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			willDream.clear();
			laidBack.clear();
		});
		Hiding.register();
		Templates.register();
		Findings.register();
	}

	/** One chunk in how many holds a loose miniature. */
	static int rarity(MinecraftServer server) {
		return rarity.get(server);
	}

	/** Per cent of loot chests that are a miniature. */
	static int prizeChance(MinecraftServer server) {
		return prizeChance.get(server);
	}

	static boolean structureMiniatures(MinecraftServer server) {
		return structureMiniatures.get(server);
	}

	static int structureMiniatureChance(MinecraftServer server) {
		return structureMiniatureChance.get(server);
	}

	static int villageChestMiniatureChance(MinecraftServer server) {
		return villageChestMiniatureChance.get(server);
	}

	public static boolean isDream(Level level) {
		return level.dimension().equals(DIMENSION);
	}

	private static boolean inDream(ServerPlayer player) {
		return DreamVisit.of(player) != null && isDream(player.level());
	}

	private static void lieDown(ServerPlayer player) {
		if (laidBack.remove(player.getUUID())) return;
		if (!enabled.get(player) || DreamVisit.of(player) != null || Session.of(player) != null) return;
		if (!player.level().dimension().equals(Level.OVERWORLD) || player.isSpectator()) return;
		long now = player.level().getGameTime();
		Long last = player.getAttached(DreamVisit.LAST_ROLLED);
		// A time behind the last roll is another world's clock (a copied save, a reset): rolled long ago.
		if (last != null && last <= now && now - last < ROLL_LASTS) return;
		player.setAttached(DreamVisit.LAST_ROLLED, now);
		int dry = player.getAttachedOrElse(DreamVisit.DRY_SPELL, 0);
		int odds = Math.min(100, chance.get(player) + dry * growth.get(player));
		if (ThreadLocalRandom.current().nextInt(100) < odds) {
			player.removeAttached(DreamVisit.DRY_SPELL);
			willDream.add(player.getUUID());
		} else {
			player.setAttached(DreamVisit.DRY_SPELL, dry + 1);
		}
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<UUID> it = willDream.iterator(); it.hasNext(); ) {
			ServerPlayer player = server.getPlayerList().getPlayer(it.next());
			if (player == null || !player.isSleeping()) {
				it.remove();
			} else if (player.getSleepTimer() >= FALLING_ASLEEP) {
				it.remove();
				fallIntoDream(player);
			}
		}
		if (server.getTickCount() % 20 != 0) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			DreamVisit visit = DreamVisit.of(player);
			if (visit == null) continue;
			if (!isDream(player.level())) {
				// A visit outliving its dream (a death another mod kept from waking them, a dream
				// gone from the server): the pack comes back, and nothing carried since is lost.
				finish(player, visit, List.of(), false);
				continue;
			}
			if (player.getY() < player.level().getMinY() - 8) {
				wake(player, Component.translatableWithFallback("minicraft-justfatlard.dream.fell", "You fell, and woke with a start."));
				continue;
			}
			if (!player.hasEffect(MobEffects.NIGHT_VISION)) seeInTheDark(player);
		}
	}

	// --- Falling asleep ---

	/** Into the dream now, as if asleep long enough, from a bed or not. False if there is nowhere yet to land. */
	public static boolean fallIntoDream(ServerPlayer player) {
		ServerLevel dream = player.level().getServer().getLevel(DIMENSION);
		if (dream == null) return false;
		BlockPos arrival = Landings.arrival(dream);
		if (arrival == null) return false;
		BlockPos bed = player.getSleepingPos().orElse(player.blockPosition());

		player.stopSleeping();
		Session.gatherIntoPack(player);
		player.setAttached(DreamVisit.ATTACHMENT, new DreamVisit(Session.Home.of(player), bed, Session.stashOf(player),
			player.gameMode().getName(), player.getAbilities().mayfly,
			player.getHealth(), player.getFoodData().getFoodLevel(), player.getFoodData().getSaturationLevel()));
		player.getInventory().clearContent();
		if (player.gameMode() != GameType.SURVIVAL) player.setGameMode(GameType.SURVIVAL);
		// Flight granted in the waking world (a mod, a command) stays there.
		player.getAbilities().mayfly = false;
		player.getAbilities().flying = false;
		player.onUpdateAbilities();

		player.teleportTo(dream, arrival.getX() + 0.5, arrival.getY(), arrival.getZ() + 0.5, Set.<Relative>of(),
			ThreadLocalRandom.current().nextFloat() * 360F, 0F, true);
		seeInTheDark(player);
		dream.playSound(null, arrival, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.7F);
		remind(player);
		return true;
	}

	/** In chat, which outlasts the loading screen and is there to scroll back to. */
	private static void remind(ServerPlayer player) {
		player.sendSystemMessage(Component.translatableWithFallback("minicraft-justfatlard.dream.arrive",
			"You are dreaming. Miniatures are hidden here, and only they come back with you. Press your wake key (U unless you changed it) or type /wake to wake."));
	}

	private static void seeInTheDark(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, MobEffectInstance.INFINITE_DURATION, 0, true, false));
	}

	// --- Waking ---

	/** Back to the bed. {@code why} is said first, or the plain waking if null. Only from the dream itself. */
	public static void wake(ServerPlayer player, Component why) {
		if (!inDream(player)) return;
		DreamVisit visit = DreamVisit.of(player);
		List<ItemStack> found = keepsakes(player);
		MinecraftServer server = player.level().getServer();
		Session.Home home = visit.home();
		ServerLevel there = server.getLevel(home.dimension());
		if (there == null) there = server.overworld();
		player.teleportTo(there, home.x(), home.y(), home.z(), Set.<Relative>of(), home.yaw(), home.pitch(), true);
		// Crossing out of the dream finishes the visit as it happens, keepsakes and all; finished once only.
		if (DreamVisit.of(player) != null) finish(player, visit, found, true);
		say(player, why, found.size());
		backToBed(player, there, visit.bed());
	}

	/** The miniatures among what they carry: in the pack, on the cursor, or in the little crafting grid. */
	private static List<ItemStack> keepsakes(ServerPlayer player) {
		List<ItemStack> found = new ArrayList<>();
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.is(Main.MINIATURE_ITEM)) found.add(stack.copy());
		}
		ItemStack carried = player.containerMenu.getCarried();
		if (carried.is(Main.MINIATURE_ITEM)) found.add(carried.copy());
		var grid = player.inventoryMenu.getCraftSlots();
		for (int slot = 0; slot < grid.getContainerSize(); slot++) {
			if (grid.getItem(slot).is(Main.MINIATURE_ITEM)) found.add(grid.getItem(slot).copy());
		}
		return found;
	}

	/**
	 * Everything about dreaming undone, wherever the player now is. {@code found} is given back after
	 * the pack, or gathered now if null. With {@code fromTheDream}, what they carry is the dream's and
	 * cleared; without, it is the waking world's and kept.
	 */
	private static void finish(ServerPlayer player, DreamVisit visit, List<ItemStack> found, boolean fromTheDream) {
		if (found == null) found = keepsakes(player);
		Session.handBack(player, visit.stash(), visit.gameMode(), visit.mayFly(), fromTheDream);
		player.setHealth(Math.min(visit.health(), player.getMaxHealth()));
		player.getFoodData().setFoodLevel(visit.food());
		player.getFoodData().setSaturation(visit.saturation());
		MobEffectInstance sight = player.getEffect(MobEffects.NIGHT_VISION);
		if (sight != null && sight.isInfiniteDuration()) player.removeEffect(MobEffects.NIGHT_VISION);
		player.removeAttached(DreamVisit.ATTACHMENT);
		give(player, found);
		player.containerMenu.broadcastChanges();
	}

	private static void give(ServerPlayer player, List<ItemStack> found) {
		for (ItemStack stack : found) {
			if (!player.getInventory().add(stack)) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	/** Lain back down if it is still dark and the bed is still there and free, so the night can end as nights do. */
	private static void backToBed(ServerPlayer player, ServerLevel level, BlockPos bed) {
		if (!level.isDarkOutside() || !level.getBlockState(bed).is(BlockTags.BEDS)) return;
		if (level.getBlockState(bed).getValue(net.minecraft.world.level.block.BedBlock.OCCUPIED)) return;
		laidBack.add(player.getUUID());
		if (player.startSleeping(bed)) level.updateSleepingPlayerList();
		laidBack.remove(player.getUUID());
	}

	private static void say(ServerPlayer player, Component why, int found) {
		Component woke = why != null ? why : Component.translatableWithFallback("minicraft-justfatlard.dream.woke", "You woke from a dream.");
		if (found > 0) {
			woke = woke.copy().append(" ").append(found == 1
				? Component.translatableWithFallback("minicraft-justfatlard.dream.kept_one", "A miniature came back with you.")
				: Component.translatableWithFallback("minicraft-justfatlard.dream.kept", "%s miniatures came back with you.", found));
		}
		player.sendOverlayMessage(woke);
	}
}
