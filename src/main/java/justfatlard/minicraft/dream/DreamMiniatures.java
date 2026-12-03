package justfatlard.minicraft.dream;

import justfatlard.minicraft.Miniature;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 *
 * <p>A mod generating structures of its own can stand a miniature at a chosen spot in one with
 * {@link #standAt}: a model of itself (a ship in a bottle, a castle on a plinth), one of its
 * templates, or a piece fitting a theme. Only vanilla types cross, so it can be called through
 * reflection with no build dependency on Minicraft.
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

	/**
	 * Stands a miniature of {@code model} (indexed x, y, z; null or air for empty) at {@code pos}, once
	 * the chunk there stands loaded; safe to call from a structure piece as it generates. A model
	 * bigger than a block's 16 cells is scaled down to fit. {@code style}: "bottle" sets it in a glass
	 * bottle on a stand, "plinth" on a stone base, anything else as it is. Named "The &lt;mood&gt; &lt;name&gt;".
	 */
	public static void standAt(LevelAccessor level, BlockPos pos, BlockState[][][] model, String name, String style) {
		ServerLevel server = serverOf(level);
		if (server == null) return;
		Miniature miniature = Models.fit(model, style);
		if (miniature == null) {
			LOG.warn("A model of {} came to nothing at {}", name, pos);
			return;
		}
		Findings.owe(server, pos, new Findings.Owed(pos.asLong(), "", Optional.of(miniature), Optional.of(name)));
	}

	/**
	 * Stands a miniature at {@code pos} once the chunk there stands loaded: {@code what} is a template
	 * ({@code "template:a-mod:structure/dream/a_piece.nbt"}), a kind of Minicraft's own pieces
	 * ({@code "FURNITURE"}, {@code "CREATURE"}, {@code "HOARD"}, {@code "BONES"} and the rest of
	 * {@code Reveries.Kind}), or a theme a structure's finds lean to ({@code "VILLAGE"}, {@code "WRECK"},
	 * {@code "TEMPLE"} and the rest of {@link Haunt}).
	 */
	public static void standAt(LevelAccessor level, BlockPos pos, String what) {
		ServerLevel server = serverOf(level);
		if (server != null) Findings.owe(server, pos, new Findings.Owed(pos.asLong(), what, Optional.empty(), Optional.empty()));
	}

	private static ServerLevel serverOf(LevelAccessor level) {
		return level instanceof ServerLevelAccessor accessor ? accessor.getLevel() : null;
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
