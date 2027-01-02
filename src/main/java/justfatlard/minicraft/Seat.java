package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * What somebody sitting on a miniature rides: there while they sit, and gone as they get up.
 *
 * <p>An empty block display to every client, so nothing is drawn over the build. A vanilla cushion
 * would be drawn, and could be hit for a free cushion.
 */
final class Seat extends Display.BlockDisplay {
	private static final String TAG = "minicraft_seat";

	private final MiniatureBlockEntity host;

	private Seat(MiniatureBlockEntity host, Level level) {
		super(EntityTypes.BLOCK_DISPLAY, level);
		this.host = host;
		addTag(TAG);
	}

	/** A miniature with a cushion in its functional slot: one sits on it at a time, as on a cushion. */
	static final class Sitting implements Function {
		private final MiniatureBlockEntity host;
		private Seat seat;

		Sitting(MiniatureBlockEntity host) {
			this.host = host;
		}

		@Override
		public void use(ServerPlayer player, ServerLevel level, BlockPos pos) {
			sit(player, level, pos);
		}

		boolean isTaken() {
			return seat != null && !seat.isRemoved();
		}

		/** Sits somebody down, a player or a mob; false when somebody sits there already, or they could not. */
		boolean sit(LivingEntity who, ServerLevel level, BlockPos pos) {
			if (isTaken()) return false;
			Seat made = new Seat(host, level);
			made.setPos(pos.getX() + 0.5, pos.getY() + height(host.shape()), pos.getZ() + 0.5);
			if (!level.addFreshEntity(made)) return false;
			if (!who.startRiding(made)) {
				made.discard();
				return false;
			}
			seat = made;
			Direction out = facing(host.shape(), who.getYRot());
			if (out != null) {
				who.forceSetRotation(out.toYRot(), false, 0, false);
				who.setYBodyRot(out.toYRot());
			}
			level.playSound(null, pos, SoundEvents.CUSHION_SIT, SoundSource.BLOCKS, 1.0F, 1.0F);
			return true;
		}

		@Override
		public void removed() {
			if (seat != null) seat.discard();
			seat = null;
		}
	}

	/**
	 * How high a build is sat on: the top of what is in its middle, the lowest of the four cells
	 * that meet there, so a chair cut two to a side is sat on by its seat and not its back. A build
	 * with nothing in its middle is sat on at its highest.
	 */
	static double height(VoxelShape shape) {
		double lowest = Double.POSITIVE_INFINITY;
		for (double z : new double[] {0.49, 0.51}) for (double x : new double[] {0.49, 0.51}) {
			double top = shape.max(Direction.Axis.Y, z, x);
			if (Double.isFinite(top)) lowest = Math.min(lowest, top);
		}
		return Double.isFinite(lowest) ? lowest : shape.max(Direction.Axis.Y);
	}

	/**
	 * The way out of a chair: away from its back, through a side with nothing standing above the
	 * seat. Of several, the one nearest to how the sitter looks already. Null for a stool, open all
	 * round, or a tub, closed all round: either is sat on looking wherever one was.
	 */
	static Direction facing(VoxelShape shape, float looking) {
		double seat = height(shape);
		Direction best = null;
		double least = Double.POSITIVE_INFINITY;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (rises(shape, side, seat) || !rises(shape, side.getOpposite(), seat)) continue;
			double turn = Math.abs(Mth.wrapDegrees(side.toYRot() - looking));
			if (turn < least) {
				least = turn;
				best = side;
			}
		}
		return best;
	}

	/** Whether the build stands higher than its seat anywhere from its middle out to this side. */
	private static boolean rises(VoxelShape shape, Direction side, double seat) {
		for (double out = 1 / 32.0; out < 0.5; out += 1 / 16.0) {
			double top = Double.POSITIVE_INFINITY;
			for (double across : new double[] {-0.01, 0.01}) {
				double x = 0.5 + side.getStepX() * out + side.getStepZ() * across;
				double z = 0.5 + side.getStepZ() * out + side.getStepX() * across;
				top = Math.min(top, shape.max(Direction.Axis.Y, z, x));
			}
			if (top > seat + 0.01) return true;
		}
		return false;
	}

	@Override
	public void tick() {
		super.tick();
		if (getPassengers().isEmpty() || host.isRemoved()) discard();
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		level().playSound(null, blockPosition(), SoundEvents.CUSHION_GET_UP, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		return standing(passenger, position(), host.getBlockPos());
	}

	/** Up onto the seat, if a chair's back or arms leave room to stand there; or else beside it, in front first; or else on top. */
	private static Vec3 standing(LivingEntity passenger, Vec3 seat, BlockPos at) {
		if (DismountHelper.canDismountTo(passenger.level(), seat, passenger, Pose.STANDING)) return seat;
		Direction ahead = passenger.getDirection();
		Vec3 front = beside(passenger, at.relative(ahead));
		if (front != null) return front;
		for (int[] offset : DismountHelper.offsetsForDirection(ahead)) {
			Vec3 side = beside(passenger, at.offset(offset[0], 0, offset[1]));
			if (side != null) return side;
		}
		return new Vec3(seat.x, at.getY() + 1, seat.z);
	}

	private static Vec3 beside(LivingEntity passenger, BlockPos spot) {
		Vec3 level = DismountHelper.findSafeDismountLocation(passenger.getType(), passenger.level(), spot, true);
		return level != null ? level : DismountHelper.findSafeDismountLocation(passenger.getType(), passenger.level(), spot.below(), true);
	}

	/**
	 * Not with its chunk, unless a mob sits on it: a rider is only ever saved with what it rides, and
	 * would be lost. A player who leaves while sitting is saved with it too: see {@link #loaded}.
	 */
	@Override
	public boolean shouldBeSaved() {
		return super.shouldBeSaved() && getFirstPassenger() != null && !(getFirstPassenger() instanceof Player);
	}

	/** Seats come back with somebody who left while sitting, to be got up from at the end of the tick. */
	private static final List<Entity> RETURNED = new ArrayList<>();

	/**
	 * A seat loaded is one a player was saved on, back as a plain display that nothing would remove.
	 * It is let stand until they are on it: saved sitting, they are a little under the floor, and
	 * only getting up puts them where there is room.
	 */
	static void loaded(Entity entity) {
		if (!(entity instanceof Seat) && entity.entityTags().contains(TAG)) RETURNED.add(entity);
	}

	static void upkeep() {
		if (RETURNED.isEmpty()) return;
		List<Entity> returned = List.copyOf(RETURNED);
		RETURNED.clear();
		for (Entity seat : returned) {
			for (Entity rider : List.copyOf(seat.getPassengers())) {
				rider.stopRiding();
				if (rider instanceof LivingEntity sitter) {
					Vec3 up = standing(sitter, seat.position(), seat.blockPosition());
					sitter.teleportTo(up.x, up.y, up.z);
				}
			}
			seat.discard();
		}
	}

	/** The server stopped: nothing of its worlds is kept for the next one's first tick. */
	static void forgetAll() {
		RETURNED.clear();
	}
}
