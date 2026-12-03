package justfatlard.minicraft.dream;

import justfatlard.minicraft.Miniature;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

/**
 * For other mods: miniatures of their own for the dream to hide.
 *
 * <p>Register a {@link Maker} at init, guarded by {@code FabricLoader.isModLoaded("minicraft-justfatlard")}
 * when Minicraft is optional. Each time the dream makes a piece, a registered maker is drawn as
 * often as {@code weight} of Minicraft's own designs would be, and its piece is named "The
 * &lt;mood&gt; &lt;name&gt;". A maker may draw in the same eight-cell {@link Cells} Minicraft's pieces
 * are designed in, through {@link #sketch}, or build any {@link Miniature} it likes.
 *
 * <p>No code is needed for a piece built in the world: a structure template saved under
 * {@code data/<namespace>/structure/dream/} (a folder per family, if there are several) is drawn
 * from as the game's own houses are, and named from its file name.
 */
public final class DreamMiniatures {
	private DreamMiniatures() {}

	private static final Logger LOG = LoggerFactory.getLogger("minicraft-justfatlard");

	/** Cells across each axis of a sketch. */
	public static final int DESIGN = Reveries.DESIGN;

	/** Makes one piece from the draw, or returns null to let another be drawn. */
	@FunctionalInterface
	public interface Maker {
		Made make(Random random);
	}

	/**
	 * A piece and the name it goes by after its mood, such as "Clockwork Owl"; {@code notes} are
	 * tooltip lines under the name.
	 */
	public record Made(Miniature miniature, String name, List<Component> notes) {
		public Made(Miniature miniature, String name) {
			this(miniature, name, List.of());
		}
	}

	record Registered(Identifier id, int weight, Maker maker) {}

	private static final Map<Identifier, Registered> MAKERS = new LinkedHashMap<>();

	/** {@code weight} is how many of Minicraft's own designs this maker counts as, at least 1. */
	public static synchronized void register(Identifier id, int weight, Maker maker) {
		if (weight < 1) throw new IllegalArgumentException(id + ": weight must be at least 1");
		if (MAKERS.putIfAbsent(id, new Registered(id, weight, maker)) != null) {
			throw new IllegalStateException(id + " is already registered as a dream miniature");
		}
	}

	/** A sketch drawn in design cells, cut {@code cut} to a side (8 to 16; 8 fills the block). */
	public static Miniature sketch(int cut, Consumer<Cells> drawing) {
		if (cut < DESIGN || cut > Miniature.MAX_SIZE) throw new IllegalArgumentException("cut must be " + DESIGN + " to " + Miniature.MAX_SIZE);
		Cells cells = new Cells(cut);
		drawing.accept(cells);
		return cells.miniature();
	}

	/** A sketch at a cut drawn as Minicraft's own pieces are, so it does not always fill its block. */
	public static Miniature sketch(Random random, Consumer<Cells> drawing) {
		return sketch(Reveries.cut(random), drawing);
	}

	static synchronized List<Registered> registered() {
		return new ArrayList<>(MAKERS.values());
	}

	/** A registered maker's piece, or null if it passed or failed; a failure is logged, not thrown into the dream. */
	static Made make(Registered registered, Random random) {
		try {
			Made made = registered.maker().make(random);
			if (made == null || made.miniature() == null || made.miniature().isEmpty() || made.name() == null || made.name().isBlank()) return null;
			return made;
		} catch (RuntimeException e) {
			LOG.warn("Dream miniature {} failed to make a piece", registered.id(), e);
			return null;
		}
	}
}
