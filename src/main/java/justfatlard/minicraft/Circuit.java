package justfatlard.minicraft;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;

/**
 * What a chip does, as its build did it, one game tick at a time: every state the box was found
 * in, with how it looked and what it gave out of each output, and for every state and every
 * combination of inputs, the state the next tick brought. Found at the bench ({@link Chips}).
 *
 * <p>A state is the box's blocks, its scheduled ticks, and the inputs that were on when it was
 * reached; state 0 is the build as it stood when finished, nothing powering it. A combination
 * of inputs is a number whose bit i is input i. A state that the inputs as they are would leave
 * where it is is at rest, and a placed chip at rest does nothing until a neighbour changes.
 *
 * <p>Faces are the box's own, before any turn; a placed chip maps them through its
 * {@link Transform}. Looks are kept once each, states pointing into them: a pulse still on its
 * way through a repeater is a state of its own that looks like the one before it.
 */
public record Circuit(List<Direction> inputs, List<Direction> outputs, List<Miniature> looks, List<Integer> stateLooks,
		List<Integer> strengths, List<Integer> next) {
	/** Five inputs is 32 combinations from every state; the sixth face is the output's. */
	public static final int MAX_INPUTS = 5;

	public static final Codec<Circuit> CODEC = RecordCodecBuilder.<Circuit>create(instance -> instance.group(
		Direction.CODEC.listOf().fieldOf("inputs").forGetter(Circuit::inputs),
		Direction.CODEC.listOf().fieldOf("outputs").forGetter(Circuit::outputs),
		Miniature.CODEC.listOf().fieldOf("looks").forGetter(Circuit::looks),
		Codec.INT.listOf().fieldOf("states").forGetter(Circuit::stateLooks),
		Codec.INT.listOf().fieldOf("strengths").forGetter(Circuit::strengths),
		Codec.INT.listOf().fieldOf("next").forGetter(Circuit::next)
	).apply(instance, Circuit::new)).validate(Circuit::check);

	private static DataResult<Circuit> check(Circuit circuit) {
		int states = circuit.stateLooks.size();
		boolean fits = circuit.inputs.size() <= MAX_INPUTS && !circuit.looks.isEmpty() && states > 0
			&& circuit.strengths.size() == states * circuit.outputs.size()
			&& circuit.next.size() == states * circuit.combinations()
			&& circuit.stateLooks.stream().allMatch(look -> look >= 0 && look < circuit.looks.size())
			&& circuit.next.stream().allMatch(to -> to >= 0 && to < states);
		return fits ? DataResult.success(circuit) : DataResult.error(() -> "a chip's states do not fit together");
	}

	/** The same circuit wearing other looks, one for each it had. */
	Circuit withLooks(List<Miniature> others) {
		return new Circuit(inputs, outputs, List.copyOf(others), stateLooks, strengths, next);
	}

	public int states() {
		return stateLooks.size();
	}

	public int combinations() {
		return 1 << inputs.size();
	}

	public Miniature look(int state) {
		return looks.get(stateLooks.get(state));
	}

	/** Which of its looks a state wears, for keeping one shape per look. */
	public int lookIndex(int state) {
		return stateLooks.get(state);
	}

	/** The strength given out of this face of the box in this state: nothing out of a face that is not an output. */
	public int strength(int state, Direction boxFace) {
		int output = outputs.indexOf(boxFace);
		return output < 0 ? 0 : strengths.get(state * outputs.size() + output);
	}

	/** The state one tick brings, with these inputs on. */
	public int next(int state, int inputs) {
		return next.get(state * combinations() + inputs);
	}

	public boolean atRest(int state, int inputs) {
		return next(state, inputs) == state;
	}

	/**
	 * Where these inputs, held, bring this state to rest; -1 if they never do (a clock). A chain
	 * of distinct states can be no longer than the number of states, so that many steps settle it.
	 */
	public int settle(int state, int inputs) {
		for (int i = 0; i <= states(); i++) {
			int to = next(state, inputs);
			if (to == state) return state;
			state = to;
		}
		return -1;
	}

	/** States found one at a time, their looks kept once each, their next states filled in as each is tried. */
	static final class Builder {
		private final List<Direction> inputs;
		private final List<Direction> outputs;
		private final List<Miniature> looks = new ArrayList<>();
		private final List<Integer> stateLooks = new ArrayList<>();
		private final List<Integer> strengths = new ArrayList<>();
		private final List<Integer> next = new ArrayList<>();

		Builder(List<Direction> inputs, List<Direction> outputs) {
			this.inputs = List.copyOf(inputs);
			this.outputs = List.copyOf(outputs);
		}

		int combinations() {
			return 1 << inputs.size();
		}

		int states() {
			return stateLooks.size();
		}

		/** A state not seen before, and its number. */
		int state(Miniature look, int[] out) {
			int index = -1;
			for (int i = 0; i < looks.size() && index < 0; i++) if (same(looks.get(i), look)) index = i;
			if (index < 0) {
				looks.add(look);
				index = looks.size() - 1;
			}
			stateLooks.add(index);
			for (int strength : out) strengths.add(strength);
			for (int i = 0; i < combinations(); i++) next.add(-1);
			return stateLooks.size() - 1;
		}

		void step(int from, int inputs, int to) {
			next.set(from * combinations() + inputs, to);
		}

		Circuit build() {
			return new Circuit(inputs, outputs, List.copyOf(looks), List.copyOf(stateLooks), List.copyOf(strengths), List.copyOf(next));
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
