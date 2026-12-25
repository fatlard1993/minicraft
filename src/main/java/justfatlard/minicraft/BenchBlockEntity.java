package justfatlard.minicraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A bench remembers which plot is its own; the ledger has everything else. Only while it has no
 * plot, just placed or just broken, does it hold its {@link Leftovers} itself.
 */
public class BenchBlockEntity extends BlockEntity {
	private int plot = -1;
	private Leftovers leftovers = Leftovers.NONE;

	public BenchBlockEntity(BlockPos pos, BlockState state) {
		super(Main.BENCH_BLOCK_ENTITY, pos, state);
	}

	/**
	 * The bench's plot, opened the first time it is asked for. Never for the bench standing beside
	 * a box in the workshop, which is that box's console ({@link Stations}) and has no plot of its own.
	 */
	public int plot() {
		if (plot < 0 && level instanceof ServerLevel server && !Workshop.isWorkshop(server)) {
			Ledger ledger = Ledger.get(server.getServer());
			plot = ledger.open();
			if (!leftovers.isEmpty()) ledger.restore(plot, leftovers);
			leftovers = Leftovers.NONE;
			setChanged();
		}
		return plot;
	}

	/** What is less than a whole block here. Loot asks before the bench is gone (an explosion) or after (a player breaking it). */
	Leftovers leftovers() {
		if (plot < 0 || !(level instanceof ServerLevel server)) return leftovers;
		Ledger.Project project = Ledger.get(server.getServer()).project(plot);
		return project == null ? Leftovers.NONE : Leftovers.of(project);
	}

	/** Gone with its world rather than broken: its plot given back with nothing handed out, and never this bench's again. */
	public void forget() {
		if (plot < 0 || !(level instanceof ServerLevel server)) return;
		Bench.forget(server.getServer(), plot);
		plot = -1;
		setChanged();
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		super.preRemoveSideEffects(pos, state);
		if (plot < 0 || !(level instanceof ServerLevel server)) return;
		leftovers = leftovers();
		Bench.broken(server, pos, plot);
		plot = -1;
	}

	@Override
	protected void applyImplicitComponents(DataComponentGetter components) {
		super.applyImplicitComponents(components);
		// The lines on the item are read only so they are not kept: they are written anew for what is left then.
		components.get(DataComponents.LORE);
		Leftovers carried = Leftovers.of(components.get(DataComponents.CUSTOM_DATA));
		if (plot < 0) leftovers = carried;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		leftovers().put(components);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.putInt("plot", plot);
		if (!leftovers.isEmpty()) output.store("leftovers", Leftovers.CODEC, leftovers);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		plot = input.getIntOr("plot", -1);
		leftovers = input.read("leftovers", Leftovers.CODEC).orElse(Leftovers.NONE);
	}
}
