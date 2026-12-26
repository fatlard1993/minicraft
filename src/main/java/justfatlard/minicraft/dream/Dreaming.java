package justfatlard.minicraft.dream;

import justfatlard.minicraft.Main;
import justfatlard.pandorical.api.DreamApi;
import justfatlard.pandorical.api.Pack;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.SettingsApi;
import justfatlard.pandorical.settings.ServerSettings;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * The dream: floating islands with miniatures hidden about them, one of the dreams Pandorical
 * rolls for, takes sleepers into and wakes them from ({@link DreamApi}). This mod brings where they
 * land ({@link Landings}), what comes back (miniatures), what may be done there ({@link Keeping}),
 * and what is hidden ({@link Hiding}, {@link Findings}).
 *
 * <p>Before the move onto Pandorical this mod kept its own dreamers and nights; a player saved
 * with those is handed over as they next join ({@link #handOver}), and an op's old odds once as
 * the server starts ({@link #carryOver}).
 */
public final class Dreaming {
	private Dreaming() {}

	public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION,
		Identifier.fromNamespaceAndPath(Main.MOD_ID, "dream"));
	/** The dream's id among Pandorical's, which also names its settings there. */
	public static final Identifier ISLANDS = Identifier.fromNamespaceAndPath(Main.MOD_ID, "islands");
	private static final int WEIGHT = 50;

	private static final int DEFAULT_RARITY = 24;
	private static final int DEFAULT_PRIZE_CHANCE = 35;
	private static final int DEFAULT_MINUTES = 10;
	private static SettingsApi.Setting<Integer> rarity;
	private static SettingsApi.Setting<Integer> prizeChance;
	private static SettingsApi.Setting<Integer> minutes;
	private static SettingsApi.Setting<Boolean> structureMiniatures;
	private static SettingsApi.Setting<Integer> structureMiniatureChance;
	private static final String VILLAGE_CHESTS = "villageChestMiniatures";
	private static SettingsApi.Setting<Boolean> villageChestMiniatures;
	private static SettingsApi.Setting<Integer> villageChestMiniatureChance;

	public static void register() {
		DreamVisit.init();
		Fading.init();
		Telling.register();
		SettingsApi.Group group = PandoricalApi.settings().serverGroup(Main.MOD_ID, "Minicraft");
		rarity = group.number("dreamMiniatureRarity", "Loose miniatures in the dream: one chunk in", 4, 200, 1, DEFAULT_RARITY)
			.describe("Higher is rarer. Holds for land dreamt after the change; land already dreamt keeps what it has");
		prizeChance = group.number("dreamChestPrizeChance", "Dream loot chests that hold a miniature", 0, 100, 1, DEFAULT_PRIZE_CHANCE)
			.describe("Per cent; the rest are simply gone. Holds for land dreamt after the change");
		minutes = group.number("dreamMinutes", "How long a dream lasts", 0, 120, 1, DEFAULT_MINUTES)
			.describe("Minutes, then the dreamer wakes with what they found; 0 for as long as they like");

		structureMiniatures = group.toggle("structureMiniatures", "Miniatures standing in structures", true)
			.describe("Now and then a miniature stands inside a village house, a temple, a wreck or a ruin, fitting the place. Holds for land generated after the change");
		structureMiniatureChance = group.number("structureMiniatureChance", "Structure pieces holding one", 1, 100, 1, 6)
			.describe("Per cent of the rooms and pieces of a structure with a miniature standing somewhere in them")
			.shownWhen(structureMiniatures, true);
		villageChestMiniatures = group.toggle(VILLAGE_CHESTS, "Miniatures for village loot", true)
			.describe("Now and then a village's loot chest is a miniature instead. Holds for land generated after the change");
		villageChestMiniatureChance = group.number("villageChestMiniatureChance", "Village chests that are a miniature", 0, 100, 1, 7)
			.describe("Per cent of a village's loot chests that are a miniature instead")
			.shownWhen(villageChestMiniatures, true);

		PandoricalApi.dreams().register(new DreamApi.Dream(ISLANDS,
			Component.translatableWithFallback("minicraft-justfatlard.dream.name", "Floating islands"), DIMENSION,
			true, WEIGHT,
			(player, level) -> {
				BlockPos at = Landings.arrival(level);
				return at == null ? null : new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
			},
			stack -> stack.is(Main.MINIATURE_ITEM),
			DreamApi.Rules.DEFAULT.nightVision(true),
			new DreamApi.Hooks() {
				@Override
				public Component arrived(ServerPlayer player, boolean rejoined, Component said) {
					if (!rejoined) player.removeAttached(Fading.SPENT);
					MutableComponent line = Component.translatableWithFallback("minicraft-justfatlard.dream.arrive",
						"You are dreaming. Miniatures are hidden here, and only they come back with you. Press your wake key (U unless you changed it) or type /wake to wake.");
					int lasts = minutes(player.level().getServer());
					if (rejoined || lasts == 0) return line;
					return line.append(" ").append(lasts == 1
						? Component.translatableWithFallback("minicraft-justfatlard.dream.lasts_one", "The dream lasts a minute.")
						: Component.translatableWithFallback("minicraft-justfatlard.dream.lasts", "The dream lasts %s minutes.", lasts));
				}

				@Override
				public void tick(ServerPlayer player) {
					Fading.tick(player);
					if (dreaming(player)) Telling.tick(player);
				}

				@Override
				public @Nullable Component woke(ServerPlayer player, DreamApi.Waking why, List<ItemStack> kept, @Nullable Component said) {
					if (Fading.over(player) && said != null) said = Component.translatableWithFallback("minicraft-justfatlard.dream.faded", "The dream faded, and you woke.");
					// Counted by the piece: something on the pointer was put into the pack on the way out.
					int found = 0;
					for (ItemStack stack : kept) found += stack.getCount();
					if (found == 0 || said == null) return said;
					return said.copy().append(" ").append(found == 1
						? Component.translatableWithFallback("minicraft-justfatlard.dream.kept_one", "A miniature came back with you.")
						: Component.translatableWithFallback("minicraft-justfatlard.dream.kept", "%s miniatures came back with you.", found));
				}
			}));

		// Before any join handler of Pandorical's, which reminds a dreamer where they are.
		ServerPlayConnectionEvents.INIT.register((handler, server) -> handOver(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STARTED.register(Dreaming::carryOver);
		// As the overworld loads, before a chunk of it can generate.
		ServerLevelEvents.LOAD.register((server, level) -> {
			if (level.dimension() == Level.OVERWORLD) splitVillageChests(server);
		});
		Keeping.register();
		Hiding.register();
		Templates.register();
		Findings.register();
		FoundMiniatureFunction.register();
	}

	/**
	 * A player saved dreaming, or with nights counted, by this mod's own dreams: handed to
	 * Pandorical's, which holds them from then on and wakes them with everything back, and the old
	 * records gone. Their pack was all in the inventory (the pointer and grid were put into it on
	 * the way in), so its slot numbers are the inventory's own.
	 */
	static void handOver(ServerPlayer player) {
		DreamVisit visit = player.getAttached(DreamVisit.ATTACHMENT);
		if (visit != null) {
			List<Pack.Slot> items = new ArrayList<>(visit.stash());
			Pack pack = new Pack(EnumSet.of(Pack.Part.INVENTORY, Pack.Part.HANDS, Pack.Part.GAME_MODE, Pack.Part.FLIGHT, Pack.Part.VITALS),
				items, List.of(), Pack.Experience.NONE, List.of(),
				new Pack.Vitals(visit.health(), visit.food(), visit.saturation(), 300, 0),
				visit.gameMode(), new Pack.Flight(visit.mayFly(), false));
			PandoricalApi.dreams().adopt(player, new DreamApi.Dreamer(ISLANDS, visit.home(), visit.bed(), pack));
			player.removeAttached(DreamVisit.ATTACHMENT);
		}
		Integer dry = player.getAttached(DreamVisit.DRY_SPELL);
		Long lastRolled = player.getAttached(DreamVisit.LAST_ROLLED);
		if (dry != null || lastRolled != null) {
			PandoricalApi.dreams().adoptNights(player, dry == null ? 0 : dry, lastRolled);
			player.removeAttached(DreamVisit.DRY_SPELL);
			player.removeAttached(DreamVisit.LAST_ROLLED);
		}
	}

	/** An op's dreams, chance and growth set under Minicraft, taken by Pandorical's where it holds none yet. */
	private static void carryOver(MinecraftServer server) {
		ServerSettings stored = ServerSettings.get(server);
		String on = stored.get(Main.MOD_ID + ":dreams");
		Integer chance = number(stored.get(Main.MOD_ID + ":dreamChance"));
		Integer growth = number(stored.get(Main.MOD_ID + ":dreamChanceGrowth"));
		if (on == null && chance == null && growth == null) return;
		PandoricalApi.dreams().carryOver(server, on == null ? null : Boolean.parseBoolean(on), chance, growth);
	}

	/**
	 * {@code structureMiniatures} once ruled the village chests too, so an op's "off" there is
	 * theirs as well. Stored whatever it was: with nothing stored, a later change to
	 * {@code structureMiniatures} alone would be taken for an old one at the next start.
	 */
	private static void splitVillageChests(MinecraftServer server) {
		ServerSettings stored = ServerSettings.get(server);
		String key = Main.MOD_ID + ":" + VILLAGE_CHESTS;
		if (stored.get(key) == null) stored.put(key, String.valueOf(structureMiniatures.get(server)));
	}

	private static @Nullable Integer number(@Nullable String stored) {
		if (stored == null) return null;
		try {
			return Integer.parseInt(stored.trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	/** One chunk in how many holds a loose miniature. */
	static int rarity(MinecraftServer server) {
		return rarity.get(server);
	}

	/** Minutes a dream lasts, or 0 for no end. */
	static int minutes(MinecraftServer server) {
		return minutes.get(server);
	}

	/** Per cent of loot chests that are a miniature. */
	static int prizeChance(MinecraftServer server) {
		return prizeChance.get(server);
	}

	static boolean structureMiniatures(MinecraftServer server) {
		return structureMiniatures.get(server);
	}

	static boolean villageChestMiniatures(MinecraftServer server) {
		return villageChestMiniatures.get(server);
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

	/** Whether this player is dreaming the islands now. */
	public static boolean dreaming(ServerPlayer player) {
		return PandoricalApi.dreams().dreaming(player, ISLANDS);
	}
}
