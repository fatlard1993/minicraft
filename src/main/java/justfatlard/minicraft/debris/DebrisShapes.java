package justfatlard.minicraft.debris;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The solid debris's shapes, as generate_debris.py wrote them from the cells it drew. */
final class DebrisShapes {
	private DebrisShapes() {}

	private static final JsonObject WRITTEN = read();

	/** For each form, its shape at none to three quarter turns clockwise, as a blockstate's {@code y} turns a model. */
	static List<VoxelShape[]> of(String name) {
		List<VoxelShape[]> forms = new ArrayList<>();
		for (JsonElement form : WRITTEN.getAsJsonArray(name)) {
			VoxelShape[] turned = new VoxelShape[4];
			for (int quarters = 0; quarters < 4; quarters++) {
				VoxelShape shape = Shapes.empty();
				for (JsonElement box : form.getAsJsonArray()) shape = Shapes.or(shape, turned(box.getAsJsonArray(), quarters));
				turned[quarters] = shape;
			}
			forms.add(turned);
		}
		return forms;
	}

	private static VoxelShape turned(JsonArray box, int quarters) {
		double x0 = box.get(0).getAsInt(), z0 = box.get(2).getAsInt(), x1 = box.get(3).getAsInt(), z1 = box.get(5).getAsInt();
		for (int i = 0; i < quarters; i++) {
			double west = 16 - z1, east = 16 - z0;
			z0 = x0;
			z1 = x1;
			x0 = west;
			x1 = east;
		}
		return Block.box(x0, box.get(1).getAsInt(), z0, x1, box.get(4).getAsInt(), z1);
	}

	private static JsonObject read() {
		try (var in = DebrisShapes.class.getResourceAsStream("/debris_shapes.json")) {
			if (in == null) throw new IllegalStateException("debris_shapes.json is missing from the jar");
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
