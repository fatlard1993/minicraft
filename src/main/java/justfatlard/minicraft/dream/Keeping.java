package justfatlard.minicraft.dream;

import justfatlard.minicraft.Main;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * What a dreamer may do: look, wander, dig, and take its miniatures. What they dig leaves nothing;
 * doors, trapdoors and gates open for them, and buttons and levers work; they open no chest, place
 * nothing and strike nothing. Somebody there without a dream (brought by
 * another mod, with their own things) breaks nothing. Operators in creative or spectator are not held to any of it. The
 * structures' own traps still go off: they are the dream's, not the dreamer's doing.
 *
 * <p>Nothing lives there but sheep named jeb_, and few of them: every other mob, a structure's
 * villagers and pillagers included, is a sheep a tick after it loads, or simply gone where there are
 * sheep enough around it already, and the sheep cannot be hurt, so nothing ever drops. A sheep that
 * loads where there are sheep enough is gone too. Sheep never despawn, and the monsters that become them
 * stop counting against the cap that keeps monsters spawning, so without that they only gather.
 */
final class Keeping {
	private Keeping() {}

	private static final String JEB = "jeb_";
	private static final int FLOCK = 3;
	private static final double FLOCK_REACH = 48;

	private static final List<Mob> changing = new ArrayList<>();

	static void register() {
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) ->
			!held(player, level) || dreamer(player));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) ->
			// Only the server knows who is dreaming, so in singleplayer the client's own asking is let by.
			!level.isClientSide() && held(player, level) && !dreamer(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!held(player, level)) return InteractionResult.PASS;
			// Worked here rather than let by: what the door does not take would go on to place what is held.
			BlockState state = level.getBlockState(hit.getBlockPos());
			// A crouched click with something in hand comes once for each hand, and the second would shut the door again.
			return hand == InteractionHand.MAIN_HAND && opens(state.getBlock()) && state.useWithoutItem(level, player, hit).consumesAction() ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			held(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			held(player, level) ? InteractionResult.FAIL : InteractionResult.PASS);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!Dreaming.isDream(level) || !(entity instanceof Mob mob)) return;
			if (mob instanceof Sheep sheep) jeb(sheep);
			changing.add(mob);
		});
		ServerTickEvents.END_SERVER_TICK.register(Keeping::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> changing.clear());
	}

	/** In the dream and held to its rules: anyone but an operator in creative or spectator. */
	private static boolean held(Player player, Level level) {
		return Dreaming.isDream(level) && !player.isCreative() && !player.isSpectator();
	}

	/** What a wanderer opens on their way through, or works to open it. */
	private static boolean opens(Block block) {
		return block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock
			|| block instanceof ButtonBlock || block instanceof LeverBlock;
	}

	private static boolean dreamer(Player player) {
		return player instanceof ServerPlayer someone && Dreaming.dreaming(someone);
	}

	private static void jeb(Sheep sheep) {
		if (sheep.getCustomName() == null || !JEB.equals(sheep.getCustomName().getString())) sheep.setCustomName(Component.literal(JEB));
		sheep.setPermanentlyInvulnerable(true);
	}

	private static boolean flocked(ServerLevel level, Mob mob) {
		AABB around = mob.getBoundingBox().inflate(FLOCK_REACH, level.getHeight(), FLOCK_REACH);
		return level.getEntitiesOfClass(Sheep.class, around, sheep -> sheep != mob && !sheep.isRemoved()).size() >= FLOCK;
	}

	/** Swapped a tick after they load: an entity removed while the level is still adding it would be half added. */
	private static void tick(MinecraftServer server) {
		if (changing.isEmpty()) return;
		List<Mob> now = List.copyOf(changing);
		changing.clear();
		for (Mob mob : now) {
			if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) continue;
			if (flocked(level, mob)) {
				mob.discard();
				continue;
			}
			if (mob instanceof Sheep) continue;
			Sheep sheep = EntityTypes.SHEEP.create(level, EntitySpawnReason.CONVERSION);
			mob.discard();
			if (sheep == null) continue;
			sheep.snapTo(mob.getX(), mob.getY(), mob.getZ(), mob.getYRot(), mob.getXRot());
			if (mob.isBaby()) sheep.setBaby(true);
			level.addFreshEntity(sheep);
		}
	}
}
