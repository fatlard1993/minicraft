package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Miniatures on the deck of a real Big Boats ship that is moving the very tick she casts off: at sea
 * she draws them herself, so none of their own drawing may come along, and docked again each has one.
 * Big Boats is loaded with -Ptest.addMods and reached by name; without it this says so and leaves.
 */
public final class AboardShip implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		if (!FabricLoader.getInstance().isModLoaded("big-boats-justfatlard")) {
			System.out.println("[minicraft-test] SKIPPED AboardShip: Big Boats is not loaded");
			return;
		}
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] where = new BlockPos[1];
			session.onServer(server -> {
				session.player().setGameMode(GameType.SPECTATOR);
				where[0] = session.player().blockPosition().above(20);
			});
			BlockPos deck = where[0];
			run(session, "fill %d %d %d %d %d %d minecraft:oak_planks".formatted(deck.getX() - 3, deck.getY(), deck.getZ() - 4, deck.getX() + 3, deck.getY(), deck.getZ() + 4));
			run(session, "setblock %d %d %d minecraft:spruce_log".formatted(deck.getX(), deck.getY() + 1, deck.getZ() - 4));
			run(session, "setblock %d %d %d big-boats-justfatlard:helm".formatted(deck.getX(), deck.getY() + 2, deck.getZ() - 4));
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				for (int x : new int[] {-2, 2}) {
					BlockPos at = deck.offset(x, 1, 2);
					level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState());
					((MiniatureBlockEntity) level.getBlockEntity(at)).applyComponentsFromItemStack(Looks.plain(new Miniature(2,
						List.of(Blocks.STONE.defaultBlockState()), new byte[] {1, 0, 0, 1, 0, 0, 0, 0})).toItem());
				}
			});
			context.waitTicks(5);
			check(drawings(session) == 2, "two miniatures ashore have " + drawings(session) + " drawings");
			run(session, "summon big-boats-justfatlard:christening_bottle %d %d %d {Motion:[0.0,-0.4,0.0]}".formatted(deck.getX() + 1, deck.getY() + 7, deck.getZ()));
			context.waitTicks(60);
			session.onServer(server -> {
				Entity ship = ship(server);
				check(ship != null, "no ship: the scene never christened");
				var cow = EntityTypes.COW.create(server.overworld(), EntitySpawnReason.COMMAND);
				cow.snapTo(ship.getX(), ship.getY(), ship.getZ(), 0, 0);
				server.overworld().addFreshEntity(cow);
				check(cow.startRiding(ship, true, false), "nobody to keep her sailing");
				call(ship, "undock");
				thrust(ship);
			});
			for (int tick = 0; tick < 20; tick++) {
				session.onServer(server -> thrust(ship(server)));
				context.waitTicks(1);
			}
			check(server(session, server -> ship(server).position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(deck))) > 3, "she never got under way");
			int atSea = drawings(session);
			check(atSea == 0, atSea + " drawings of miniatures sail beside the ones she draws herself");
			session.onServer(server -> {
				Entity ship = ship(server);
				ship.ejectPassengers();
				call(ship, "dock");
			});
			context.waitTicks(20);
			int docked = drawings(session);
			check(docked == 2, "two miniatures docked again have " + docked + " drawings");
			// The same pictures again once the place they are moored has been put away and loaded back.
			var moored = PicturesStay.pictures(session);
			PicturesStay.awayAndBack(context, session, deck);
			check(PicturesStay.pictures(session).equals(moored), "aboard a docked ship, put away and loaded back, the pictures are " + PicturesStay.pictures(session) + ", not " + moored);
			System.out.println("[minicraft-test] PASSED AboardShip");
		});
	}

	private static int drawings(Smoke.Session session) {
		return server(session, server -> {
			int found = 0;
			for (Entity entity : server.overworld().getAllEntities()) {
				if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(MiniatureBlockEntity.ANCHOR_TAG)) found++;
			}
			return found;
		});
	}

	private static <T> T server(Smoke.Session session, java.util.function.Function<MinecraftServer, T> what) {
		Object[] out = new Object[1];
		session.onServer(server -> out[0] = what.apply(server));
		@SuppressWarnings("unchecked") T found = (T) out[0];
		return found;
	}

	private static void run(Smoke.Session session, String command) {
		session.onServer(server -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
	}

	private static Entity ship(MinecraftServer server) {
		for (Entity entity : server.overworld().getAllEntities()) {
			if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals("big-boats-justfatlard")
				&& entity.getClass().getSimpleName().equals("MultiBlockShipEntity")) return entity;
		}
		return null;
	}

	/** Full ahead, as a pilot holding forward gives her. */
	private static void thrust(Entity ship) {
		try {
			Object physics = field(ship, "physics");
			physics.getClass().getMethod("applyAcceleration", float.class, Direction.class, float.class)
				.invoke(physics, 1.0F, field(ship, "helmFacing"), field(ship, "yawRadians"));
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not drive the ship", e);
		}
	}

	private static Object field(Object owner, String name) throws ReflectiveOperationException {
		var field = owner.getClass().getDeclaredField(name);
		field.setAccessible(true);
		return field.get(owner);
	}

	private static void call(Entity ship, String name) {
		try {
			ship.getClass().getMethod(name).invoke(ship);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError("could not " + name + " the ship", e);
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
