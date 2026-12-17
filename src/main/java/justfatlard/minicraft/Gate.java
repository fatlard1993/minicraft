package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * What a chip does: for every combination of its inputs, the look its build settled into and
 * the strength it gave out of each output face, all captured at the bench ({@link Chips}).
 *
 * <p>Faces are the box's own, before any turn; a placed chip maps them through its
 * {@link Transform}. Inputs are on or off. A combination is a number whose bit i is input i,
 * so row 0 is every input off. Looks are kept once each, rows pointing into them, since most
 * combinations of a gate look like some other one.
 */
public record Gate(List<Direction> inputs, List<Direction> outputs, List<Miniature> looks, List<Integer> rowLooks, List<Integer> strengths) {
	/** Five inputs is 32 combinations to try, a few seconds each at most; a sixth face is the output's. */
	public static final int MAX_INPUTS = 5;

	public static final Codec<Gate> CODEC = RecordCodecBuilder.<Gate>create(instance -> instance.group(
		Direction.CODEC.listOf().fieldOf("inputs").forGetter(Gate::inputs),
		Direction.CODEC.listOf().fieldOf("outputs").forGetter(Gate::outputs),
		Miniature.CODEC.listOf().fieldOf("looks").forGetter(Gate::looks),
		Codec.INT.listOf().fieldOf("rows").forGetter(Gate::rowLooks),
		Codec.INT.listOf().fieldOf("strengths").forGetter(Gate::strengths)
	).apply(instance, Gate::new)).validate(Gate::check);

	private static DataResult<Gate> check(Gate gate) {
		int rows = 1 << gate.inputs.size();
		if (gate.inputs.size() > MAX_INPUTS || gate.looks.isEmpty() || gate.rowLooks.size() != rows
			|| gate.strengths.size() != rows * gate.outputs.size()
			|| gate.rowLooks.stream().anyMatch(look -> look < 0 || look >= gate.looks.size())) {
			return DataResult.error(() -> "a chip's table does not fit its faces");
		}
		return DataResult.success(gate);
	}

	public int rows() {
		return 1 << inputs.size();
	}

	public Miniature look(int row) {
		return looks.get(rowLooks.get(row));
	}

	/** Which of its looks a row wears, for keeping one shape per look. */
	public int lookIndex(int row) {
		return rowLooks.get(row);
	}

	/** The strength given out of this face of the box in this row: nothing out of a face that is not an output. */
	public int strength(int row, Direction boxFace) {
		int output = outputs.indexOf(boxFace);
		return output < 0 ? 0 : strengths.get(row * outputs.size() + output);
	}

	/** Rows captured one at a time, in order, their looks kept once each. */
	static final class Builder {
		private final List<Direction> inputs;
		private final List<Direction> outputs;
		private final List<Miniature> looks = new ArrayList<>();
		private final List<Integer> rowLooks = new ArrayList<>();
		private final List<Integer> strengths = new ArrayList<>();

		Builder(List<Direction> inputs, List<Direction> outputs) {
			this.inputs = List.copyOf(inputs);
			this.outputs = List.copyOf(outputs);
		}

		int rowsWanted() {
			return 1 << inputs.size();
		}

		void row(Miniature look, int[] out) {
			int index = -1;
			for (int i = 0; i < looks.size() && index < 0; i++) if (same(looks.get(i), look)) index = i;
			if (index < 0) {
				looks.add(look);
				index = looks.size() - 1;
			}
			rowLooks.add(index);
			for (int strength : out) strengths.add(strength);
		}

		Gate build() {
			return new Gate(inputs, outputs, List.copyOf(looks), List.copyOf(rowLooks), List.copyOf(strengths));
		}
	}

	/** Cell for cell the same build: a miniature's cells are an array, which a record compares by reference. */
	static boolean same(Miniature a, Miniature b) {
		if (a.n() != b.n() || a.height() != b.height()) return false;
		for (int y = 0; y < a.height(); y++) for (int z = 0; z < a.n(); z++) for (int x = 0; x < a.n(); x++) {
			if (a.at(x, y, z) != b.at(x, y, z)) return false;
		}
		return true;
	}
}
