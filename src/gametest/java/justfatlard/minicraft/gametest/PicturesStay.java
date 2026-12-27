package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlock;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Letting go the pictures a ship or an older version left adrift takes those and nothing else: every
 * real miniature is drawn once and where it stands, whichever way it faces and with a stray lying
 * against it or over it, through its chunk being put away and loaded back, and a display that is no
 * miniature's is left alone. For a client that draws miniatures in the land, and for an older one,
 * for whom displays stand at them.
 */
public final class PicturesStay implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		stay(context, true);
		stay(context, false);
		System.out.println("[minicraft-test] PASSED PicturesStay");
	}

	private static void stay(ClientGameTestContext context, boolean older) {
		Smoke.run(context, Main.MOD_ID, session -> {
			BlockPos[] where = new BlockPos[1];
			AsVanilla[] old = new AsVanilla[1];
			List<String> real = new ArrayList<>();
			session.onServer(server -> {
				if (older) old[0] = AsVanilla.older(session.player());
				session.player().setGameMode(GameType.SPECTATOR);
				where[0] = session.player().blockPosition().above(20);
				ServerLevel level = server.overworld();
				int along = 0;
				for (Direction facing : Direction.Plane.HORIZONTAL) {
					BlockPos at = where[0].east(2 * along++);
					level.setBlockAndUpdate(at, Main.MINIATURE.defaultBlockState().setValue(MiniatureBlock.FACING, facing));
					((MiniatureBlockEntity) level.getBlockEntity(at)).applyComponentsFromItemStack(Looks.plain(new Miniature(2,
						List.of(Blocks.STONE.defaultBlockState()), new byte[] {1, 0, 0, 1, 0, 0, 0, 0})).toItem());
					if (older) real.add(Vec3.atLowerCornerOf(at).toString());
				}
			});
			Collections.sort(real);
			BlockPos first = where[0];
			context.waitTicks(5);
			four(context, session, older, real, "newly placed");

			UUID[] sign = new UUID[1];
			session.onServer(server -> {
				ServerLevel level = server.overworld();
				Display.BlockDisplay other = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
				other.setPos(Vec3.atLowerCornerOf(first.above(3)));
				level.addFreshEntity(other);
				sign[0] = other.getUUID();
				// On nothing, a hair off its corner as a ship leaves it, and over a miniature with a picture of its own.
				stray(level, Vec3.atLowerCornerOf(first.south()).add(0.000001, 0, 0));
				stray(level, Vec3.atLowerCornerOf(first.above(5)).add(0.4, 0, 0.2));
				stray(level, Vec3.atLowerCornerOf(first).add(0.000001, 0, 0));
			});
			context.waitTicks(3);
			four(context, session, older, real, "with strays about");

			awayAndBack(context, session, first);
			four(context, session, older, real, "put away and loaded back");
			session.onServer(server -> check(server.overworld().getEntity(sign[0]) != null, "a display that is no miniature's was taken away"));
			if (older) session.onServer(server -> old[0].close());
		});
	}

	private static void four(ClientGameTestContext context, Smoke.Session session, boolean older, List<String> real, String when) {
		int drawn = settled(context, session, older, 4);
		List<String> standing = pictures(session);
		check(standing.equals(real), when + ", the pictures stand at " + standing + ", not the four real ones " + real + AboardShip.watched(older));
		check(drawn == 4, when + ", four miniatures have " + drawn + " pictures" + AboardShip.watched(older));
	}

	private static void stray(ServerLevel level, Vec3 at) {
		Display.BlockDisplay stray = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		stray.setPos(at);
		stray.addTag(MiniatureBlockEntity.ANCHOR_TAG);
		level.addFreshEntity(stray);
	}

	/** Where the displays standing for miniatures are now. */
	private static List<String> pictures(Smoke.Session session) {
		List<String> found = new ArrayList<>();
		session.onServer(server -> {
			for (Entity entity : server.overworld().getAllEntities()) {
				if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(MiniatureBlockEntity.ANCHOR_TAG)) found.add(entity.position().toString());
			}
		});
		Collections.sort(found);
		return found;
	}

	/** How many drawings there are, the client given a while to hear of what it draws itself. */
	static int settled(ClientGameTestContext context, Smoke.Session session, boolean older, int wanted) {
		int drawn = AboardShip.drawings(context, session, older);
		for (int tick = 0; tick < 200 && drawn != wanted; tick += 5) {
			context.waitTicks(5);
			drawn = AboardShip.drawings(context, session, older);
		}
		return drawn;
	}

	/** Far enough off that the place is put away, and back to it. */
	static void awayAndBack(ClientGameTestContext context, Smoke.Session session, BlockPos place) {
		session.onServer(server -> session.player().teleportTo(server.overworld(), place.getX() + 2000, place.getY(), place.getZ(), Set.of(), 0, 0, true));
		boolean[] there = {true};
		for (int tick = 0; tick < 1200 && there[0]; tick += 5) {
			context.waitTicks(5);
			session.onServer(server -> there[0] = server.overworld().isLoaded(place));
		}
		check(!there[0], "the place was never put away");
		session.onServer(server -> session.player().teleportTo(server.overworld(), place.getX() + 0.5, place.getY() + 4, place.getZ() + 0.5, Set.of(), 0, 0, true));
		for (int tick = 0; tick < 400 && !there[0]; tick += 5) {
			context.waitTicks(5);
			session.onServer(server -> there[0] = server.overworld().isLoaded(place) && server.overworld().areEntitiesLoaded(net.minecraft.world.level.ChunkPos.pack(place)));
		}
		check(there[0], "the place never came back");
		context.waitTicks(20);
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
