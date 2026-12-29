package justfatlard.minicraft;

import justfatlard.pandorical.api.BlockRegistration;
import justfatlard.pandorical.api.ItemRegistration;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.api.VisitApi;
import net.minecraft.network.chat.Component;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.Set;

import net.minecraft.world.level.block.sounds.BlockSoundSets;
/**
 * Minicraft: a bench that turns a full-size build into one block.
 *
 * <p>Choose how finely a block is cut, load materials, step into a box in the workshop and build
 * at full size with exactly what was loaded, and come out with a block that is that build at
 * 1/N scale.
 */
public class Main implements ModInitializer {
	public static final String MOD_ID = "minicraft-justfatlard";

	public static final Identifier BENCH_ID = Identifier.fromNamespaceAndPath(MOD_ID, "bench");
	public static final Identifier MINIATURE_ID = Identifier.fromNamespaceAndPath(MOD_ID, "miniature");

	private static final float BENCH_STRENGTH = 2.5F;
	private static final float MINIATURE_STRENGTH = 0.8F;

	public static final BenchBlock BENCH = new BenchBlock(BlockBehaviour.Properties.of()
		.mapColor(MapColor.WOOD).strength(BENCH_STRENGTH).sound(BlockSoundSets.WOOD)
		.setId(ResourceKey.create(Registries.BLOCK, BENCH_ID)));
	public static final BlockEntityType<BenchBlockEntity> BENCH_BLOCK_ENTITY = new BlockEntityType<>(BenchBlockEntity::new, Set.of(BENCH));
	public static final Item BENCH_ITEM = new BlockItem(BENCH, new Item.Properties()
		.setId(ResourceKey.create(Registries.ITEM, BENCH_ID)).useBlockDescriptionPrefix());

	public static final MiniatureBlock MINIATURE = new MiniatureBlock(BlockBehaviour.Properties.of()
		.strength(MINIATURE_STRENGTH).sound(BlockSoundSets.STONE)
		.setId(ResourceKey.create(Registries.BLOCK, MINIATURE_ID)));
	public static final BlockEntityType<MiniatureBlockEntity> MINIATURE_BLOCK_ENTITY = new BlockEntityType<>(MiniatureBlockEntity::new, Set.of(MINIATURE));
	public static final Item MINIATURE_ITEM = new MiniatureItem(MINIATURE, new Item.Properties()
		.setId(ResourceKey.create(Registries.ITEM, MINIATURE_ID)).useBlockDescriptionPrefix().stacksTo(1));

	@Override
	public void onInitialize() {
		// A miniature built with gold in it is gold to a piglin, worn as a gold helmet would be
		PandoricalApi.rules().wornAsGold(stack -> stack.is(MINIATURE_ITEM) && Miniature.of(stack).map(Miniature::hasGold).orElse(false));
		// Worn as a carved pumpkin, a turtle shell, a golden helmet: that, wherever the game asks what is worn by what it is
		PandoricalApi.rules().wornAs(Worn::countsAs);
		PandoricalApi.content().registerBlock(BENCH_ID.toString(), new BlockRegistration()
			.baseBlock("minecraft:oak_planks")
			.interactive()
			.strength(BENCH_STRENGTH)
			.model(MOD_ID + ":block/bench"));
		// Glass for the stand-in: a full block, no properties of its own, and nothing drawn but
		// what this block's model draws, which is nothing. The build is drawn by displays.
		PandoricalApi.content().registerBlock(MINIATURE_ID.toString(), new BlockRegistration()
			.baseBlock("minecraft:glass")
			// A handle is worked and a function opened with a right-click: the client must not predict a placement.
			.interactive()
			.strength(MINIATURE_STRENGTH)
			.requiresCorrectTool(false)
			.model(MOD_ID + ":block/miniature"));
		PandoricalApi.content().registerItem(BENCH_ID.toString(), new ItemRegistration().model(MOD_ID + ":item/bench"));
		PandoricalApi.content().registerItem(MINIATURE_ID.toString(), new ItemRegistration().model(MOD_ID + ":item/miniature"));
		PandoricalApi.content().registerModAssets(MOD_ID);

		Registry.register(BuiltInRegistries.BLOCK, BENCH_ID, BENCH);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, BENCH_ID, BENCH_BLOCK_ENTITY);
		Registry.register(BuiltInRegistries.ITEM, BENCH_ID, BENCH_ITEM);
		Registry.register(BuiltInRegistries.BLOCK, MINIATURE_ID, MINIATURE);
		Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, MINIATURE_ID, MINIATURE_BLOCK_ENTITY);
		Registry.register(BuiltInRegistries.ITEM, MINIATURE_ID, MINIATURE_ITEM);

		// The bench after the last of vanilla's worktables. A miniature has no entry: a bare one
		// has no build on it and nothing to be, so it will not even place.
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output ->
			output.insertAfter(Items.LOOM, BENCH_ITEM));

		Session.init();
		BenchScreen.register();
		ConsoleScreen.register();
		ConstructScreen.register();
		MiniatureChoice.register();
		justfatlard.minicraft.dream.Dreaming.register();
		justfatlard.minicraft.debris.Debris.register();
		Finds.register();

		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
			if (blockEntity instanceof BenchBlockEntity && Bench.occupied(level, pos)) {
				if (player instanceof ServerPlayer told) Bench.tellBusy(told, level, pos);
				return false;
			}
			if (!(level instanceof ServerLevel server) || !Workshop.isWorkshop(server)) return true;
			// In the workshop a builder breaks only what is in their own box; nobody else breaks anything but in creative.
			if (!(player instanceof ServerPlayer builder)) return false;
			Session session = Session.of(builder);
			if (session == null) return builder.isCreative();
			Ledger.Project project = Ledger.get(server.getServer()).project(session.plot());
			return project != null && Workshop.inBox(pos, session.plot(), project.n(), project.n());
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server && Workshop.isWorkshop(server) && player instanceof ServerPlayer builder) {
				Visits.broke(builder, pos, state);
			}
		});

		// A handle worked with something in hand: the client, not knowing, uses the item in the air next.
		UseItemCallback.EVENT.register((player, level, hand) ->
			player instanceof ServerPlayer user && MiniatureBlockEntity.justWorkedWithItem(user) ? InteractionResult.FAIL : InteractionResult.PASS);
		// A sneaking click with something that is not a block works a miniature's handle; vanilla would hand it to the item.
		UseBlockCallback.EVENT.register(MiniatureBlock::sneakWithItem);
		// A slab, a topper or another miniature slab into a miniature slab's empty half, or a miniature slab into a slab's.
		UseBlockCallback.EVENT.register(Sharing::onUse);
		// Hitting what stands on a miniature knocks just that off.
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
			!(level instanceof ServerLevel server && state.is(MINIATURE) && Sharing.knockOff(server, player, pos)));

		// In the workshop the console and the chests beside the box open, a click after asking the
		// console marks the handle, and no other block opens a screen: a box is for building, and a
		// block worked there (an anvil, a crafting table, anything that holds things) would turn
		// windows into something, at the cost of the builder's own experience, or put material away
		// where it never comes back. Built, it is still placed and broken.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(level instanceof ServerLevel server) || !Workshop.isWorkshop(server) || !(player instanceof ServerPlayer builder)) return InteractionResult.PASS;
			if (Session.of(builder) == null) return intruding(player, level) ? InteractionResult.FAIL : InteractionResult.PASS;
			Session session = Session.of(builder);
			Ledger.Project project = Ledger.get(server.getServer()).project(session.plot());
			net.minecraft.core.BlockPos clicked = hit.getBlockPos();
			if (project != null && project.n() > 0) {
				if (clicked.equals(Stations.console(session.plot(), project.n()))) {
					if (hand == net.minecraft.world.InteractionHand.MAIN_HAND) ConsoleScreen.open(builder);
					return InteractionResult.SUCCESS;
				}
				if (Stations.pageAt(session.plot(), project, clicked) >= 0) {
					if (hand == net.minecraft.world.InteractionHand.MAIN_HAND) Stations.openChest(builder, session.plot(), project, clicked);
					return InteractionResult.SUCCESS;
				}
			}
			if (Visits.marking(builder)) {
				if (hand == net.minecraft.world.InteractionHand.MAIN_HAND) Visits.markHandle(builder, clicked);
				return InteractionResult.SUCCESS;
			}
			// A sneaking click with something in hand places it rather than working the block, as in vanilla.
			boolean placing = player.isSecondaryUseActive() && (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty());
			if (!placing && server.getBlockState(hit.getBlockPos()).getMenuProvider(server, hit.getBlockPos()) != null) return InteractionResult.FAIL;
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(Visits::watch);
		ServerTickEvents.END_SERVER_TICK.register(Stations::tick);
		ServerTickEvents.END_SERVER_TICK.register(Capture::tick);
		ServerTickEvents.START_SERVER_TICK.register(Chips::startTick);
		ServerTickEvents.END_SERVER_TICK.register(Chips::endTick);
		ServerTickEvents.END_SERVER_TICK.register(Breaking::tick);
		ServerTickEvents.END_SERVER_TICK.register(BenchScreen::tick);
		ServerTickEvents.END_SERVER_TICK.register(ConstructScreen::tick);
		ServerTickEvents.END_SERVER_TICK.register(Preview::tick);
		ServerTickEvents.END_SERVER_TICK.register(WorkshopModel::tick);
		ServerTickEvents.END_SERVER_TICK.register(MiniatureBlockEntity::upkeep);
		ServerTickEvents.END_SERVER_TICK.register(server -> Seat.upkeep());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> Seat.loaded(entity));
		PandoricalApi.structures().drawings().register(MiniatureDrawing::draw);
		// A builder's pack is windows onto the bench's supply, and their own things are put aside.
		PandoricalApi.loans().register(player -> Session.of(player) == null ? null
			: Component.translatableWithFallback("minicraft-justfatlard.on_loan", "building at a Miniature Bench"));
		// Stepped in from a world that waits for them (a PvP Dimensions demo), and sent back when it ends.
		PandoricalApi.sideTrips().host(new justfatlard.pandorical.api.SideTripApi.Host() {
			@Override
			public boolean holds(ServerPlayer player) {
				return Session.of(player) != null;
			}

			@Override
			public void sendBack(ServerPlayer player) {
				Visits.leave(player);
			}
		});
		// The workshop holds the builder's own things and is entered and left by the bench alone: no
		// teleport crosses its edge, so the pack of windows never goes anywhere the windows could be kept.
		PandoricalApi.realms().register(RealmApi.Realm.covering(Workshop.REALM,
			Component.translatableWithFallback("minicraft-justfatlard.realm.workshop", "the workshop"),
			Set.of(Workshop.DIMENSION), RealmApi.Trait.HOLDS_PACK, RealmApi.Trait.DOORS_ONLY));
		PandoricalApi.visits().register(new VisitApi.Keeper() {
			@Override
			public Identifier id() {
				return Workshop.REALM;
			}

			@Override
			public boolean holds(ServerPlayer player) {
				return Session.of(player) != null;
			}

			@Override
			public boolean leave(ServerPlayer player, VisitApi.Reason why) {
				Visits.leave(player);
				return Session.of(player) == null;
			}

			@Override
			public net.minecraft.network.chat.@org.jspecify.annotations.Nullable Component refuseTeleport(ServerPlayer player, ServerLevel to, net.minecraft.world.phys.Vec3 at) {
				if (Session.of(player) == null || !Workshop.isWorkshop(player.level())) return null;
				return Component.translatableWithFallback("minicraft-justfatlard.refuse_teleport",
					"%s is building in the workshop. Leaving is its own step: Back to the bench, on the bench beside the box", player.getName());
			}

			/** An operator looking on in creative or spectator comes and goes as they like; a builder never does. */
			@Override
			public boolean mayCross(ServerPlayer player, ServerLevel to) {
				return Session.of(player) == null && (player.isCreative() || player.isSpectator())
					&& (Workshop.isWorkshop(to) || Workshop.isWorkshop(player.level()));
			}

			// letsStepAside stays false: the workshop is where a player steps aside to, never from.
		});
		// Pandorical keeps structures in memory only: draw each miniature again as its anchor loads, and let it go as it unloads.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Display.BlockDisplay piece) MiniatureBlockEntity.loaded(piece);
			if (entity instanceof Display.BlockDisplay anchor && anchor.entityTags().contains(MiniatureBlockEntity.ANCHOR_TAG)
					&& level.getBlockEntity(anchor.blockPosition()) instanceof MiniatureBlockEntity miniature) {
				miniature.build(anchor);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Display.BlockDisplay anchor && anchor.entityTags().contains(MiniatureBlockEntity.ANCHOR_TAG)) {
				PandoricalApi.structures().despawn(MiniatureBlockEntity.structureId(anchor));
				PandoricalApi.blockShapes().clearShape(level, anchor.blockPosition());
				PandoricalApi.blockMaterials().clearMaterial(level, anchor.blockPosition());
			}
		});
		// A builder who died in the workshop wakes up outside it: put their pack back there. Heard after the
		// default phase, where Fabric copies the session onto the new body; in it, the session was there or
		// not by which mod happened to load first.
		Identifier respawned = Identifier.fromNamespaceAndPath(MOD_ID, "respawn");
		ServerPlayerEvents.AFTER_RESPAWN.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, respawned);
		ServerPlayerEvents.AFTER_RESPAWN.register(respawned, (before, after, alive) -> {
			Session session = Session.of(after);
			if (session != null && !Workshop.isWorkshop(after.level())) Visits.finish(after, session);
		});
		// Out of the workshop by any way at all (another mod's teleport, a door, a mount): the visit
		// ends there and then, so the pack of windows never goes anywhere the windows could be kept.
		net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			Session session = Session.of(player);
			if (session != null && Workshop.isWorkshop(from) && !Workshop.isWorkshop(to)) Visits.finish(player, session);
		});
		// Nobody dies building: a death would hand the pack of windows to whatever takes a dead
		// player's things, and lose the builder's own experience to a workshop where nothing drops.
		ServerPlayerEvents.ALLOW_DEATH.register((player, source, amount) -> {
			if (Session.of(player) == null || !Workshop.isWorkshop(player.level())) return true;
			player.setHealth(player.getMaxHealth());
			player.clearFire();
			player.resetFallDistance();
			Visits.leave(player);
			Bench.say(player, "minicraft-justfatlard.saved", "You were taken out of the box before you came to harm.");
			return false;
		});
		// Somebody in the workshop with no visit (brought by another mod) touches nothing on the way back out.
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> intruding(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> intruding(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> intruding(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		// Isolated in its own class and only reached from here: it names block-tip's types directly.
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("block-tip")) {
			justfatlard.minicraft.integration.MinicraftTips.register();
		}
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			BenchScreen.forget(handler.getPlayer().getUUID());
			ConstructScreen.forget(handler.getPlayer().getUUID());
			MiniatureChoice.forget(handler.getPlayer().getUUID());
			Preview.forget(handler.getPlayer().getUUID());
			MiniatureBlockEntity.forget(handler.getPlayer().getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Capture.forgetAll();
			Chips.forgetAll();
			MiniatureBlockEntity.forgetAll();
			Seat.forgetAll();
			WorkshopModel.forgetAll();
		});
	}

	/** In the workshop with no visit, and not an operator looking on in creative or spectator. */
	private static boolean intruding(net.minecraft.world.entity.player.Player player, net.minecraft.world.level.Level level) {
		return level instanceof ServerLevel server && Workshop.isWorkshop(server) && player instanceof ServerPlayer someone
			&& Session.of(someone) == null && !someone.isCreative() && !someone.isSpectator();
	}
}
