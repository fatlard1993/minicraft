package justfatlard.minicraft.gametest;

import justfatlard.minicraft.Looks;
import justfatlard.minicraft.Main;
import justfatlard.minicraft.Miniature;
import justfatlard.minicraft.MiniatureBlockEntity;
import justfatlard.minicraft.dream.Reveries;
import justfatlard.pandorical.gametest.Smoke;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.DataInputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What a miniature is solid as is what joining its cells one by one gives, whichever way it is
 * turned and wherever it sits in its block, and takes a fraction of the time: it is worked out for
 * every miniature in a chunk as the chunk loads. With {@code MINICRAFT_BUILDS} naming a file of
 * saved miniatures (length and block entity, one after another), those are checked as well.
 */
public final class ShapesInOnePass implements FabricClientGameTest {
	private static final int DREAMS = 60;

	private long ours, theirs, placed;
	private int looked, shapes;

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		Smoke.run(context, Main.MOD_ID, session -> session.onServer(server -> {
			try {
				Method cellsShape = MiniatureBlockEntity.class.getDeclaredMethod("cellsShape", Miniature.class, double.class, int.class);
				cellsShape.setAccessible(true);
				MiniatureBlockEntity any = new MiniatureBlockEntity(BlockPos.ZERO, Main.MINIATURE.defaultBlockState());
				Random random = new Random(5);
				for (int i = 0; i < DREAMS; i++) {
					ItemStack item = Reveries.dream(random, server);
					Miniature dreamt = Looks.of(item).orElseThrow().off();
					// The first few only warm it up.
					if (i == 10) ours = theirs = placed = 0;
					check(cellsShape, any, dreamt, "a dreamt miniature, " + i);
					// And as one that has been placed asks for it: four times, for the four turns the others are worked out in.
					for (int time = 0; time < 4; time++) {
						MiniatureBlockEntity stood = new MiniatureBlockEntity(BlockPos.ZERO, Main.MINIATURE.defaultBlockState());
						stood.applyComponentsFromItemStack(item);
						long from = System.nanoTime();
						stood.shape();
						placed += System.nanoTime() - from;
					}
				}
				System.out.printf("[shapes] %d dreamt, %d shapes: %d ms in one pass, %d ms joined one by one%n", looked, shapes, ours / 1_000_000, theirs / 1_000_000);
				if (ours * 3 > theirs) throw new AssertionError("working out shapes takes " + ours / 1_000_000 + " ms, joining cell by cell " + theirs / 1_000_000);
				System.out.printf("[shapes] as placed ones ask for them: %d ms%n", placed / 1_000_000);
				if (placed * 3 > theirs) throw new AssertionError("a placed miniature's shape takes " + placed / 1_000_000 + " ms, joining cell by cell " + theirs / 1_000_000);
				String saved = System.getenv("MINICRAFT_BUILDS");
				if (saved != null) saved(cellsShape, any, Path.of(saved));
			} catch (ReflectiveOperationException | IOException e) {
				throw new AssertionError(e);
			}
		}));
	}

	private void saved(Method cellsShape, MiniatureBlockEntity any, Path file) throws ReflectiveOperationException, IOException {
		looked = shapes = 0;
		ours = theirs = 0;
		int read = 0, unread = 0, count = 0;
		try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(file)))) {
			while (in.available() > 0) {
				byte[] one = in.readNBytes(in.readInt());
				CompoundTag tag = NbtIo.read(new DataInputStream(new java.io.ByteArrayInputStream(one)), NbtAccounter.unlimitedHeap());
				Looks looks = Looks.of(CustomData.of(tag.getCompoundOrEmpty("looks"))).orElse(null);
				if (looks == null) {
					unread++;
					continue;
				}
				read++;
				List<Miniature> all = new ArrayList<>(List.of(looks.off()));
				looks.powered().ifPresent(all::add);
				looks.handled().ifPresent(all::add);
				looks.handledPowered().ifPresent(all::add);
				for (Miniature look : all) check(cellsShape, any, look, "saved miniature " + count);
				count++;
			}
		}
		System.out.printf("[shapes] saved: %d read, %d not, %d looks, %d shapes, all the same: %d ms in one pass, %d ms joined one by one%n",
			read, unread, looked, shapes, ours / 1_000_000, theirs / 1_000_000);
	}

	private void check(Method cellsShape, MiniatureBlockEntity any, Miniature look, String what) throws ReflectiveOperationException {
		looked++;
		double top = (double) (look.n() - look.height()) / look.n();
		for (int turns = 0; turns < 4; turns++) for (double lift : top == 0 ? new double[] {0} : new double[] {0, top}) {
			long from = System.nanoTime();
			VoxelShape is = (VoxelShape) cellsShape.invoke(any, look, lift, turns);
			ours += System.nanoTime() - from;
			from = System.nanoTime();
			VoxelShape was = joined(look, lift, turns);
			theirs += System.nanoTime() - from;
			shapes++;
			String at = what + " turned " + turns + ", lifted " + lift;
			if (is.isEmpty() != was.isEmpty()) throw new AssertionError(at + ": " + (is.isEmpty() ? "nothing" : "something") + " to stand on");
			if (is.isEmpty()) continue;
			if (Shapes.joinIsNotEmpty(is, was, BooleanOp.NOT_SAME)) throw new AssertionError(at + ": solid somewhere else");
			if (!is.bounds().equals(was.bounds())) throw new AssertionError(at + ": reaches " + is.bounds() + ", not " + was.bounds());
			if (!is.toAabbs().equals(was.toAabbs())) throw new AssertionError(at + ": sent as other boxes: " + is.toAabbs().size() + ", not " + was.toAabbs().size());
			if (Block.isShapeFullBlock(is) != Block.isShapeFullBlock(was)) throw new AssertionError(at + ": a full block, or not");
		}
	}

	/** Its cells joined one by one, as the game joins shapes. */
	private static VoxelShape joined(Miniature look, double lift, int turns) {
		int n = look.n(), height = look.height();
		double cell = 1.0 / n;
		boolean[] whole = new boolean[n * height * n];
		List<AABB> partial = new ArrayList<>();
		List<int[]> partialAt = new ArrayList<>();
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; x++) {
			BlockState state = look.at(x, y, z);
			if (state.isAir()) continue;
			int tx = x, tz = z;
			for (int i = 0; i < turns; i++) {
				int was = tx;
				tx = n - 1 - tz;
				tz = was;
				state = state.rotate(Rotation.CLOCKWISE_90);
			}
			VoxelShape own = state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (own.isEmpty()) own = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			if (own.isEmpty()) continue;
			if (Block.isShapeFullBlock(own)) {
				whole[(y * n + tz) * n + tx] = true;
				continue;
			}
			for (AABB box : own.toAabbs()) {
				partial.add(box);
				partialAt.add(new int[] {tx, y, tz});
			}
		}
		VoxelShape out = Shapes.empty();
		for (int i = 0; i < partial.size(); i++) {
			int[] at = partialAt.get(i);
			AABB box = partial.get(i);
			if (partial.size() > 64) whole[(at[1] * n + at[2]) * n + at[0]] = true;
			else out = Shapes.joinUnoptimized(out, Shapes.box((at[0] + box.minX) * cell, (at[1] + box.minY) * cell + lift, (at[2] + box.minZ) * cell,
				(at[0] + box.maxX) * cell, (at[1] + box.maxY) * cell + lift, (at[2] + box.maxZ) * cell), BooleanOp.OR);
		}
		for (int y = 0; y < height; y++) for (int z = 0; z < n; z++) for (int x = 0; x < n; ) {
			if (!whole[(y * n + z) * n + x]) {
				x++;
				continue;
			}
			int from = x;
			while (x < n && whole[(y * n + z) * n + x]) x++;
			out = Shapes.joinUnoptimized(out, Shapes.box(from * cell, y * cell + lift, z * cell, x * cell, (y + 1) * cell + lift, (z + 1) * cell), BooleanOp.OR);
		}
		return out.optimize();
	}
}
